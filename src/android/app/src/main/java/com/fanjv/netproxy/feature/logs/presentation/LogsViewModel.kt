package com.fanjv.netproxy.feature.logs.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fanjv.netproxy.core.ui.userMessage
import com.fanjv.netproxy.feature.apps.data.AndroidApp
import com.fanjv.netproxy.feature.apps.data.AppIconCache
import com.fanjv.netproxy.feature.apps.data.AppPackageRepository
import com.fanjv.netproxy.feature.logs.data.ConnectionFormatters
import com.fanjv.netproxy.feature.logs.data.LogRepository
import com.fanjv.netproxy.feature.logs.data.LogType
import com.fanjv.netproxy.feature.logs.data.NetworkConnectionItem
import com.fanjv.netproxy.feature.routing.model.LocalRuleDocument
import com.fanjv.netproxy.feature.routing.model.LocalRuleSet
import com.fanjv.netproxy.feature.routing.model.RuleField
import com.fanjv.netproxy.feature.routing.model.simpleRule
import com.fanjv.netproxy.feature.settings.data.ConfigRepository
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
import java.io.File

private data class ConnectionSample(
    val upload: Long,
    val download: Long,
    val timestampMs: Long,
)

/** 通过 netproxyctl 读取、清理并导出脱敏日志，以及查看实时网络连接并快捷创建规则。 */
internal class LogsViewModel(
    private val repository: LogRepository,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val configRepository: ConfigRepository? = null,
    private val appPackageRepository: AppPackageRepository? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel(scope) {
    private val _state = MutableStateFlow(LogsUiState())
    val state: StateFlow<LogsUiState> = _state.asStateFlow()
    private val reads = mutableMapOf<LogType, Job>()
    private val revisions = mutableMapOf<LogType, Long>()

    private var connectionSamples: Map<String, ConnectionSample> = emptyMap()
    private var lastTotalSample: ConnectionSample? = null
    @Volatile private var appByPackage: Map<String, AndroidApp> = emptyMap()
    @Volatile private var appByUid: Map<Int, AndroidApp> = emptyMap()
    @Volatile private var appByAppId: Map<Int, AndroidApp> = emptyMap()
    private var appsLoadJob: Job? = null

    init {
        seedAppsFromCache()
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

    suspend fun refreshConnections() {
        preloadApps()
        runCatching {
            repository.readConnections()
        }.onSuccess { snapshot ->
            currentCoroutineContext().ensureActive()
            val nowMs = clockMs()
            val previousSamples = connectionSamples
            val nextSamples = HashMap<String, ConnectionSample>(snapshot.connections.size)

            val items = withContext(Dispatchers.Default) {
                snapshot.connections.map { dto ->
                    val (upBps, downBps) = if (dto.active) {
                        val prev = previousSamples[dto.id]
                        nextSamples[dto.id] = ConnectionSample(dto.upload, dto.download, nowMs)
                        computeSpeedBps(prev, dto.upload, dto.download, nowMs)
                    } else {
                        0L to 0L
                    }

                    val meta = dto.metadata
                    val resolvedApp = resolveAppInfo(meta.processPath, meta.process, meta.uid)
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
                    NetworkConnectionItem(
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
                        startTime = dto.start,
                        active = dto.active,
                    )
                }.sortedWith(
                    compareByDescending<NetworkConnectionItem> { it.active }
                        .thenByDescending { it.uploadSpeedBps + it.downloadSpeedBps }
                        .thenByDescending { it.uploadBytes + it.downloadBytes }
                        .thenByDescending { it.startTime }
                )
            }

            val (totalUpBps, totalDownBps) = computeSpeedBps(
                lastTotalSample,
                snapshot.uploadTotal,
                snapshot.downloadTotal,
                nowMs,
            )
            connectionSamples = nextSamples
            lastTotalSample = if (snapshot.running) {
                ConnectionSample(snapshot.uploadTotal, snapshot.downloadTotal, nowMs)
            } else {
                null
            }

            val iconKeys = items.mapNotNull { it.iconKey.takeIf(String::isNotEmpty) }
            if (iconKeys.isNotEmpty() && appPackageRepository != null) {
                viewModelScope.launch {
                    AppIconCache.loadMissing(iconKeys, appPackageRepository)
                }
            }

            _state.update {
                it.copy(
                    connections = ConnectionsContent(
                        running = snapshot.running,
                        items = items,
                        uploadTotal = snapshot.uploadTotal,
                        downloadTotal = snapshot.downloadTotal,
                        uploadSpeedTotalBps = totalUpBps,
                        downloadSpeedTotalBps = totalDownBps,
                        loading = false,
                        error = "",
                    )
                )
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

    fun createQuickRule(
        target: LocalRuleSet,
        field: RuleField,
        value: String,
        onResult: (success: Boolean, alreadyExists: Boolean, errorMessage: String?) -> Unit,
    ) {
        val repo = configRepository
        if (repo == null) {
            onResult(false, false, "配置服务未初始化")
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
                val snapshot = repo.readSnapshot(target.target)
                val document = withContext(Dispatchers.Default) {
                    LocalRuleDocument.parse(snapshot.content, nativeRoute = target == LocalRuleSet.Policy)
                }
                val exists = document.rules.any { element ->
                    val simple = element.simpleRule()
                    simple != null && simple.field == field && trimmed in simple.values
                }
                if (exists) {
                    _state.update { it.copy(savingRule = false) }
                    onResult(true, true, null)
                    return@launch
                }
                val updated = withContext(Dispatchers.Default) {
                    document.replace(index = null, rule = field.rule(trimmed)).content()
                }
                repo.apply(target.target, updated, snapshot.revision)
                _state.update { it.copy(savingRule = false) }
                onResult(true, false, null)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update { it.copy(savingRule = false) }
                onResult(false, false, error.userMessage())
            }
        }
    }

    private var freshAppsLoaded: Boolean = false

    private fun seedAppsFromCache() {
        val repo = appPackageRepository ?: return
        val cached = repo.cachedSnapshotOrNull() ?: return
        val maps = indexApps(cached.users)
        if (maps.first.isNotEmpty()) {
            appByPackage = maps.first
            appByUid = maps.second
            appByAppId = maps.third
        }
    }

    private fun indexApps(users: List<com.fanjv.netproxy.feature.apps.data.AndroidUserApps>): Triple<Map<String, AndroidApp>, Map<Int, AndroidApp>, Map<Int, AndroidApp>> {
        val byPkg = HashMap<String, AndroidApp>()
        val byUid = HashMap<Int, AndroidApp>()
        val byAppId = HashMap<Int, AndroidApp>()
        for (user in users.sortedBy { it.id }) {
            for (app in user.apps) {
                byPkg.putIfAbsent(app.packageName, app)
                byUid.putIfAbsent(app.uid, app)
                byAppId.putIfAbsent(app.uid % 100_000, app)
            }
        }
        return Triple(byPkg, byUid, byAppId)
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

    private fun enrichDisplayedConnections(repo: AppPackageRepository) {
        val currentItems = _state.value.connections.items
        if (currentItems.isEmpty()) return
        val iconKeys = ArrayList<String>()
        val updatedItems = currentItems.map { item ->
            val resolved = resolveAppInfo(item.packageName, item.appLabel, item.uid)
            if (resolved.third.isNotEmpty()) {
                iconKeys.add(resolved.third)
            }
            if (resolved.first != item.appLabel || resolved.second != item.packageName || resolved.third != item.iconKey) {
                item.copy(
                    appLabel = resolved.first,
                    packageName = resolved.second,
                    iconKey = resolved.third,
                )
            } else {
                item
            }
        }
        _state.update { it.copy(connections = it.connections.copy(items = updatedItems)) }
        if (iconKeys.isNotEmpty()) {
            viewModelScope.launch {
                AppIconCache.loadMissing(iconKeys, repo)
            }
        }
    }

    private fun resolveAppInfo(processPath: String, process: String, uid: Int): Triple<String, String, String> {
        val candidatePkg = ConnectionFormatters.extractPackageName(processPath)
            .ifEmpty { ConnectionFormatters.extractPackageName(process) }
        val app = (if (candidatePkg.isNotEmpty()) appByPackage[candidatePkg] else null)
            ?: (if (uid > 0) appByUid[uid] ?: appByAppId[uid % 100_000] else null)

        if (app != null) {
            val label = app.label.ifBlank { app.packageName }
            return Triple(label, app.packageName, app.iconKey)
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

    suspend fun createReport(): File {
        return repository.createReport()
    }
}
