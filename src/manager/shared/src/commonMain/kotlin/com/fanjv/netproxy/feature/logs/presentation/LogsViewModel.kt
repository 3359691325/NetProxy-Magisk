package com.fanjv.netproxy.feature.logs.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fanjv.netproxy.core.config.ConfigRepository
import com.fanjv.netproxy.core.ui.userMessage
import com.fanjv.netproxy.feature.apps.data.AndroidApp
import com.fanjv.netproxy.feature.apps.data.AndroidUserApps
import com.fanjv.netproxy.feature.apps.data.AppIconCache
import com.fanjv.netproxy.feature.apps.data.AppPackageRepository
import com.fanjv.netproxy.feature.apps.data.LocalAppResolver
import com.fanjv.netproxy.feature.logs.data.ConnectionFormatters
import com.fanjv.netproxy.feature.logs.data.ConnectionItemDto
import com.fanjv.netproxy.feature.logs.data.IpGeoCache
import com.fanjv.netproxy.feature.logs.data.LogType
import com.fanjv.netproxy.feature.logs.data.ModuleLogRepository
import com.fanjv.netproxy.feature.logs.data.NetworkConnectionItem
import com.fanjv.netproxy.feature.logs.data.currentEpochMillis
import com.fanjv.netproxy.feature.routing.model.MAIN_CONFIG
import com.fanjv.netproxy.feature.routing.model.NativeRules
import com.fanjv.netproxy.feature.routing.model.RuleDns
import com.fanjv.netproxy.feature.routing.model.RuleField
import com.fanjv.netproxy.feature.routing.model.RuleTarget
import com.fanjv.netproxy.feature.routing.model.policyRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ConnectionSample(
    val upload: Long,
    val download: Long,
    val timestampMs: Long,
)

private const val COMPLETED_RETENTION_MS = 3 * 60 * 1000L
private const val MAX_COMPLETED_ITEMS = 80

/** 通过 netproxyd 读取、清理并导出脱敏日志，以及查看实时网络连接并快捷创建规则。 */
class LogsViewModel(
    private val repository: ModuleLogRepository,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val configRepository: ConfigRepository? = null,
    private val appPackageRepository: AppPackageRepository? = null,
    private val localAppResolver: LocalAppResolver? = null,
    private val clockMs: () -> Long = ::currentEpochMillis,
) : ViewModel(scope) {
    private val _state = MutableStateFlow(LogsUiState())
    val state: StateFlow<LogsUiState> = _state.asStateFlow()
    private val reads = mutableMapOf<LogType, Job>()
    private val revisions = mutableMapOf<LogType, Long>()

    private var connectionSamples: Map<String, ConnectionSample> = emptyMap()
    private var lastTotalSample: ConnectionSample? = null
    private var previousActiveItems: Map<String, NetworkConnectionItem> = emptyMap()
    private val completedHistory: LinkedHashMap<String, NetworkConnectionItem> = LinkedHashMap()
    private var clearedAtMs: Long = 0L
    private val clearedActiveIds: MutableSet<String> = mutableSetOf()
    private val clearedLogIds: MutableSet<String> = mutableSetOf()
    private var lastSnapshotActiveIds: Set<String> = emptySet()
    private var lastSnapshotLogIds: Set<String> = emptySet()

    private var appByPackage: Map<String, AndroidApp> = emptyMap()
    private var appByUid: Map<Int, AndroidApp> = emptyMap()
    private var appByAppId: Map<Int, AndroidApp> = emptyMap()
    private var appsLoadJob: Job? = null
    private var localResolveJob: Job? = null
    private var freshAppsLoaded: Boolean = false

    init {
        seedCachedApps()
        preloadApps()
    }

    private fun invalidate(type: LogType): Long {
        reads.remove(type)?.cancel()
        val revision = (revisions[type] ?: 0) + 1
        revisions[type] = revision
        return revision
    }

    fun refresh(type: LogType) {
        val revision = invalidate(type)
        _state.update { it.with(type, it[type].copy(loading = true, error = "")) }
        reads[type] = viewModelScope.launch {
            runCatching {
                repository.read(type)
            }.onSuccess { logs ->
                currentCoroutineContext().ensureActive()
                if (revisions[type] != revision) return@onSuccess
                _state.update { it.with(type, LogContent(entries = logs, loading = false)) }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                if (revisions[type] != revision) return@onFailure
                _state.update { it.with(type, it[type].copy(loading = false, error = error.userMessage())) }
            }
        }
    }

    fun clearConnections() {
        clearedAtMs = clockMs()
        clearedActiveIds.addAll(lastSnapshotActiveIds)
        clearedLogIds.addAll(lastSnapshotLogIds)
        previousActiveItems = emptyMap()
        completedHistory.clear()
        _state.update {
            it.copy(
                connections = it.connections.copy(
                    items = emptyList(),
                    loading = false,
                    error = "",
                )
            )
        }
    }

    suspend fun refreshConnections() {
        preloadApps()
        runCatching {
            repository.readConnections()
        }.onSuccess { snapshot ->
            currentCoroutineContext().ensureActive()
            val nowMs = clockMs()
            val previousSamples = connectionSamples
            val nextSamples = HashMap<String, ConnectionSample>(snapshot.connections.size)

            val rawActiveIds = HashSet<String>(snapshot.connections.size)
            val rawLogIds = HashSet<String>()
            for (dto in snapshot.connections) {
                if (dto.active) rawActiveIds.add(dto.id) else rawLogIds.add(dto.id)
            }
            lastSnapshotActiveIds = rawActiveIds
            lastSnapshotLogIds = rawLogIds

            clearedActiveIds.retainAll(rawActiveIds)
            if (clearedLogIds.size > 512) {
                clearedLogIds.retainAll(rawLogIds)
            }

            val suppressedActive = clearedActiveIds.toSet()
            val suppressedLogs = clearedLogIds.toSet()
            val clearCutoffMs = clearedAtMs
            val prevActiveSnapshot = previousActiveItems
            val existingCompleted = completedHistory.toMap()
            val byPkgSnapshot = appByPackage
            val byUidSnapshot = appByUid
            val byAppIdSnapshot = appByAppId

            val computed = withContext(Dispatchers.Default) {
                val activeList = ArrayList<NetworkConnectionItem>(snapshot.connections.size)
                val activeById = LinkedHashMap<String, NetworkConnectionItem>(snapshot.connections.size)
                val logItems = ArrayList<NetworkConnectionItem>()

                for (dto in snapshot.connections) {
                    if (dto.active) {
                        if (dto.id in suppressedActive) continue
                        val prev = previousSamples[dto.id]
                        nextSamples[dto.id] = ConnectionSample(dto.upload, dto.download, nowMs)
                        val (upBps, downBps) = computeSpeedBps(prev, dto.upload, dto.download, nowMs)
                        val item = mapConnectionItem(
                            dto = dto,
                            upBps = upBps,
                            downBps = downBps,
                            active = true,
                            completedAtMs = 0L,
                            completedTime = "",
                            fallbackStartTime = prevActiveSnapshot[dto.id]?.startTime?.takeIf(String::isNotEmpty)
                                ?: ConnectionFormatters.formatClockTime(nowMs),
                            byPkg = byPkgSnapshot,
                            byUid = byUidSnapshot,
                            byAppId = byAppIdSnapshot,
                        )
                        activeList.add(item)
                        activeById[item.id] = item
                    } else {
                        if (dto.id in suppressedLogs) continue
                        val tsMs = ConnectionFormatters.parseTimestampMs(dto.start)
                        if (clearCutoffMs > 0L) {
                            val clearSecondMs = (clearCutoffMs / 1000L) * 1000L
                            if (tsMs == 0L || tsMs < clearSecondMs) continue
                        }
                        if (tsMs > 0L && nowMs > tsMs && (nowMs - tsMs) > COMPLETED_RETENTION_MS) {
                            continue
                        }
                        val completedTime = if (tsMs > 0L) {
                            ConnectionFormatters.formatClockTime(tsMs)
                        } else {
                            ConnectionFormatters.formatShortTime(dto.start)
                        }
                        logItems.add(
                            mapConnectionItem(
                                dto = dto,
                                upBps = 0L,
                                downBps = 0L,
                                active = false,
                                completedAtMs = tsMs,
                                completedTime = completedTime,
                                fallbackStartTime = "",
                                byPkg = byPkgSnapshot,
                                byUid = byUidSnapshot,
                                byAppId = byAppIdSnapshot,
                            )
                        )
                    }
                }

                val nextCompleted = LinkedHashMap<String, NetworkConnectionItem>()
                for ((id, item) in existingCompleted) {
                    if (id in activeById || id in suppressedActive) continue
                    if (clearCutoffMs > 0L && item.completedAtMs in 1..clearCutoffMs) continue
                    if (item.completedAtMs > 0L && nowMs > item.completedAtMs && (nowMs - item.completedAtMs) > COMPLETED_RETENTION_MS) {
                        continue
                    }
                    nextCompleted[id] = item
                }
                val finishedTime = ConnectionFormatters.formatClockTime(nowMs)
                for ((id, prevItem) in prevActiveSnapshot) {
                    if (id !in activeById && id !in suppressedActive) {
                        nextCompleted[id] = prevItem.copy(
                            active = false,
                            uploadSpeedBps = 0L,
                            downloadSpeedBps = 0L,
                            completedAtMs = nowMs,
                            completedTime = finishedTime,
                        )
                    }
                }

                val occupiedTargets = HashSet<String>(activeList.size + nextCompleted.size)
                for (item in activeList) {
                    occupiedTargets.add(targetDedupeKey(item))
                }
                for (item in nextCompleted.values) {
                    occupiedTargets.add(targetDedupeKey(item))
                }
                val mergedCompleted = ArrayList<NetworkConnectionItem>(nextCompleted.size + logItems.size)
                mergedCompleted.addAll(nextCompleted.values)
                for (logItem in logItems) {
                    if (occupiedTargets.add(targetDedupeKey(logItem))) {
                        mergedCompleted.add(logItem)
                    }
                }

                val sortedActive = activeList.sortedWith(
                    compareByDescending<NetworkConnectionItem> { it.uploadSpeedBps + it.downloadSpeedBps }
                        .thenByDescending { it.uploadBytes + it.downloadBytes }
                        .thenByDescending { it.startTime }
                )
                val sortedCompleted = mergedCompleted
                    .sortedWith(
                        compareByDescending<NetworkConnectionItem> { it.completedAtMs }
                            .thenByDescending { it.startTime }
                    )
                    .take(MAX_COMPLETED_ITEMS)

                val retainedCompleted = LinkedHashMap<String, NetworkConnectionItem>(nextCompleted.size)
                nextCompleted.values
                    .sortedByDescending { it.completedAtMs }
                    .take(MAX_COMPLETED_ITEMS)
                    .forEach { retainedCompleted[it.id] = it }

                Triple(sortedActive + sortedCompleted, activeById, retainedCompleted)
            }

            val items = computed.first
            previousActiveItems = computed.second
            completedHistory.clear()
            completedHistory.putAll(computed.third)

            val (coreUpBps, coreDownBps) = computeSpeedBps(
                lastTotalSample,
                snapshot.uploadTotal,
                snapshot.downloadTotal,
                nowMs,
            )
            var directUpBps = 0L
            var directDownBps = 0L
            var directUploadBytes = 0L
            var directDownloadBytes = 0L
            for (item in items) {
                if (item.active && item.id.startsWith("kernel:")) {
                    directUpBps += item.uploadSpeedBps
                    directDownBps += item.downloadSpeedBps
                    directUploadBytes += item.uploadBytes
                    directDownloadBytes += item.downloadBytes
                }
            }
            val totalUpBps = coreUpBps + directUpBps
            val totalDownBps = coreDownBps + directDownBps
            connectionSamples = nextSamples
            lastTotalSample = if (snapshot.running) {
                ConnectionSample(snapshot.uploadTotal, snapshot.downloadTotal, nowMs)
            } else {
                null
            }

            _state.update {
                it.copy(
                    connections = ConnectionsContent(
                        running = snapshot.running,
                        items = items,
                        uploadTotal = snapshot.uploadTotal + directUploadBytes,
                        downloadTotal = snapshot.downloadTotal + directDownloadBytes,
                        uploadSpeedTotalBps = totalUpBps,
                        downloadSpeedTotalBps = totalDownBps,
                        loading = false,
                        error = "",
                    )
                )
            }

            scheduleLocalResolution(items)
            scheduleRemoteIcons(items)
            val destIps = items.mapNotNull { it.destinationIp.takeIf(String::isNotEmpty) }
            if (destIps.isNotEmpty()) {
                viewModelScope.launch {
                    IpGeoCache.loadMissing(destIps)
                }
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            _state.update {
                it.copy(
                    connections = it.connections.copy(
                        loading = false,
                        error = error.userMessage(),
                    )
                )
            }
        }
    }

    private fun scheduleLocalResolution(items: List<NetworkConnectionItem>) {
        val resolver = localAppResolver ?: return
        val pending = ArrayList<Pair<String, Int>>()
        for (item in items) {
            val hasIcon = item.iconKey.isNotEmpty() && AppIconCache.cachedIcon(item.iconKey) != null
            val hasLocalFallback = item.packageName.isNotEmpty() &&
                AppIconCache.cachedIcon(AppIconCache.localKey(item.packageName)) != null
            val needsLabel = item.iconKey.isEmpty() || item.appLabel == item.packageName
            if ((needsLabel || (!hasIcon && !hasLocalFallback)) && (item.packageName.isNotEmpty() || item.uid > 0)) {
                pending.add(item.packageName to item.uid)
            }
        }
        if (pending.isEmpty()) return
        if (localResolveJob?.isActive == true) return
        localResolveJob = viewModelScope.launch {
            runCatching {
                if (resolver.resolveBatch(pending)) {
                    currentCoroutineContext().ensureActive()
                    enrichDisplayedConnections(appPackageRepository)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        }
    }

    private fun scheduleRemoteIcons(items: List<NetworkConnectionItem>) {
        val repo = appPackageRepository ?: return
        val missing = items.mapNotNull { item ->
            val key = item.iconKey
            if (key.isEmpty() || key.startsWith(AppIconCache.LOCAL_ICON_PREFIX)) null
            else if (AppIconCache.cachedIcon(key) != null) null
            else key
        }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            AppIconCache.loadMissing(missing, repo)
        }
    }

    private fun targetDedupeKey(item: NetworkConnectionItem): String =
        "${item.routeKind}|${item.host.lowercase()}|${item.destinationIp}:${item.destinationPort}"

    private fun mapConnectionItem(
        dto: ConnectionItemDto,
        upBps: Long,
        downBps: Long,
        active: Boolean,
        completedAtMs: Long,
        completedTime: String,
        fallbackStartTime: String,
        byPkg: Map<String, AndroidApp>,
        byUid: Map<Int, AndroidApp>,
        byAppId: Map<Int, AndroidApp>,
    ): NetworkConnectionItem {
        val meta = dto.metadata
        val resolvedApp = resolveAppInfo(meta.processPath, meta.process, meta.uid, byPkg, byUid, byAppId)
        val route = ConnectionFormatters.classifyRoute(dto.chains, dto.rule)
        val host = meta.host.trim().ifEmpty { meta.sniffHost.trim() }
        val destIp = meta.destinationIp.trim()
        val destPort = meta.destinationPort.trim()
        val targetHost = host.ifEmpty { destIp }
        val targetDisplay = when {
            targetHost.isEmpty() -> "-"
            destPort.isEmpty() -> targetHost
            targetHost.contains(':') && !targetHost.startsWith("[") -> "[$targetHost]:$destPort"
            else -> "$targetHost:$destPort"
        }
        val ruleDisplay = when {
            dto.rule.isBlank() -> ""
            dto.rulePayload.isBlank() -> dto.rule
            else -> "${dto.rule} (${dto.rulePayload})"
        }
        val effectiveStart = dto.start.ifBlank { fallbackStartTime }
        return NetworkConnectionItem(
            id = dto.id,
            appLabel = resolvedApp.first,
            packageName = resolvedApp.second,
            iconKey = resolvedApp.third,
            uid = meta.uid,
            host = host,
            destinationIp = destIp,
            destinationPort = destPort,
            targetDisplay = targetDisplay,
            network = meta.network.uppercase().ifEmpty { "TCP" },
            inboundType = meta.type,
            routeKind = route.kind,
            isDefaultRule = route.isDefaultRule,
            nodeName = route.nodeName,
            chainDisplay = route.chainDisplay,
            ruleDisplay = ruleDisplay,
            uploadBytes = dto.upload,
            downloadBytes = dto.download,
            uploadSpeedBps = upBps,
            downloadSpeedBps = downBps,
            startTime = effectiveStart,
            active = active,
            completedAtMs = completedAtMs,
            completedTime = completedTime,
        )
    }

    fun createQuickRule(
        target: RuleTarget,
        field: RuleField,
        value: String,
        onResult: (success: Boolean, alreadyExists: Boolean, errorMessage: String?) -> Unit,
    ) {
        val repo = configRepository
        if (repo == null) {
            onResult(false, false, "配置仓库不可用")
            return
        }
        val trimmed = value.trim()
        if (field.inputError(trimmed) != null) {
            onResult(false, false, "规则值格式无效")
            return
        }
        if (_state.value.savingRule) return
        _state.update { it.copy(savingRule = true) }
        viewModelScope.launch {
            try {
                val snapshot = repo.readSnapshot(MAIN_CONFIG)
                val document = withContext(Dispatchers.Default) {
                    NativeRules.parse(snapshot.content)
                }
                val exists = document.rules.any { element ->
                    val parsed = element.policyRule()
                    parsed != null && parsed.first == target.tag && parsed.second.field == field && trimmed in parsed.second.values
                }
                if (exists) {
                    _state.update { it.copy(savingRule = false) }
                    onResult(true, true, null)
                    return@launch
                }
                val newRule = field.policyRule(trimmed, target.tag)
                val updated = withContext(Dispatchers.Default) {
                    document.change(
                        index = null,
                        rule = newRule,
                        dnsChoice = if (document.canSetDns(null, newRule, RuleDns.Follow)) RuleDns.Follow else RuleDns.Unchanged,
                    ).content()
                }
                repo.apply(MAIN_CONFIG, updated, snapshot.revision)
                _state.update { it.copy(savingRule = false) }
                onResult(true, false, null)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update { it.copy(savingRule = false) }
                onResult(false, false, error.userMessage())
            }
        }
    }

    private fun indexApps(users: List<AndroidUserApps>): Triple<Map<String, AndroidApp>, Map<Int, AndroidApp>, Map<Int, AndroidApp>> {
        val byPkg = HashMap<String, AndroidApp>()
        val byUid = HashMap<Int, AndroidApp>()
        val byAppId = HashMap<Int, AndroidApp>()
        for (user in users.sortedBy { it.id }) {
            for (app in user.apps) {
                if (app.packageName !in byPkg) byPkg[app.packageName] = app
                if (app.uid !in byUid) byUid[app.uid] = app
                val appId = app.uid % 100_000
                if (appId !in byAppId) byAppId[appId] = app
            }
        }
        return Triple(byPkg, byUid, byAppId)
    }

    private fun seedCachedApps() {
        val repo = appPackageRepository ?: return
        viewModelScope.launch {
            runCatching {
                val cached = withContext(Dispatchers.Default) { repo.cachedSnapshot() } ?: return@runCatching
                val maps = withContext(Dispatchers.Default) { indexApps(cached.users) }
                currentCoroutineContext().ensureActive()
                if (!freshAppsLoaded && maps.first.isNotEmpty()) {
                    appByPackage = maps.first
                    appByUid = maps.second
                    appByAppId = maps.third
                    enrichDisplayedConnections(repo)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        }
    }

    private fun preloadApps() {
        val repo = appPackageRepository ?: return
        if (freshAppsLoaded) return
        if (appsLoadJob?.isActive == true) return
        appsLoadJob = viewModelScope.launch {
            runCatching {
                val snapshot = repo.snapshot()
                val maps = withContext(Dispatchers.Default) { indexApps(snapshot.users) }
                currentCoroutineContext().ensureActive()
                appByPackage = maps.first
                appByUid = maps.second
                appByAppId = maps.third
                if (maps.first.isNotEmpty()) {
                    freshAppsLoaded = true
                    enrichDisplayedConnections(repo)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        }
    }

    private fun enrichItem(item: NetworkConnectionItem): NetworkConnectionItem {
        val resolved = resolveAppInfo(item.packageName, item.appLabel, item.uid, appByPackage, appByUid, appByAppId)
        return if (resolved.first != item.appLabel || resolved.second != item.packageName || resolved.third != item.iconKey) {
            item.copy(
                appLabel = resolved.first,
                packageName = resolved.second,
                iconKey = resolved.third,
            )
        } else {
            item
        }
    }

    private fun enrichDisplayedConnections(repo: AppPackageRepository?) {
        if (previousActiveItems.isNotEmpty()) {
            previousActiveItems = previousActiveItems.mapValues { (_, item) -> enrichItem(item) }
        }
        if (completedHistory.isNotEmpty()) {
            val entries = completedHistory.entries.toList()
            for ((key, item) in entries) {
                completedHistory[key] = enrichItem(item)
            }
        }
        val currentItems = _state.value.connections.items
        if (currentItems.isEmpty()) return
        val updatedItems = currentItems.map(::enrichItem)
        _state.update { it.copy(connections = it.connections.copy(items = updatedItems)) }
        if (repo != null) {
            scheduleRemoteIcons(updatedItems)
        }
    }

    private fun resolveAppInfo(
        processPath: String,
        process: String,
        uid: Int,
        byPkg: Map<String, AndroidApp>,
        byUid: Map<Int, AndroidApp>,
        byAppId: Map<Int, AndroidApp>,
    ): Triple<String, String, String> {
        val candidatePkg = ConnectionFormatters.extractPackageName(processPath)
            .ifEmpty { ConnectionFormatters.extractPackageName(process) }
        val app = (if (candidatePkg.isNotEmpty()) byPkg[candidatePkg] else null)
            ?: (if (uid > 0) byUid[uid] ?: byAppId[uid % 100_000] else null)

        if (app != null) {
            val label = app.label.ifBlank { app.packageName }
            return Triple(label, app.packageName, app.iconKey)
        }
        val local = localAppResolver?.resolveCached(candidatePkg, uid)
        if (local != null) {
            return Triple(local.label, local.packageName, local.iconKey)
        }
        if (candidatePkg.isNotEmpty()) {
            return Triple(candidatePkg, candidatePkg, "")
        }
        val wellKnown = if (uid >= 0) ConnectionFormatters.wellKnownUidLabel(uid) else null
        if (wellKnown != null) {
            val sub = processPath.ifBlank { process }
            return Triple(wellKnown, ConnectionFormatters.extractPackageName(sub), "")
        }
        val rawProcess = processPath.ifBlank { process }.trim()
        if (rawProcess.isNotEmpty()) {
            return Triple(rawProcess, "", "")
        }
        return Triple(if (uid > 0) "UID $uid" else "未知应用", "", "")
    }

    private fun computeSpeedBps(
        prev: ConnectionSample?,
        upload: Long,
        download: Long,
        nowMs: Long,
    ): Pair<Long, Long> {
        if (prev == null) return 0L to 0L
        val dtMs = nowMs - prev.timestampMs
        if (dtMs <= 0L) return 0L to 0L
        val deltaUp = (upload - prev.upload).coerceAtLeast(0L)
        val deltaDown = (download - prev.download).coerceAtLeast(0L)
        val upBps = (deltaUp * 1000L) / dtMs
        val downBps = (deltaDown * 1000L) / dtMs
        return upBps to downBps
    }

    fun clear(type: LogType, onResult: (Boolean) -> Unit = {}) {
        val revision = invalidate(type)
        viewModelScope.launch {
            runCatching { repository.clear(type) }
                .onSuccess {
                    currentCoroutineContext().ensureActive()
                    invalidate(type)
                    _state.update { it.with(type, LogContent(loading = false)) }
                    onResult(true)
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    if (revisions[type] != revision) return@onFailure
                    _state.update { it.with(type, it[type].copy(loading = false)) }
                    onResult(false)
                }
        }
    }
}
