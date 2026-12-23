package com.fanjv.netproxy.feature.logs.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.fanjv.netproxy.core.api.withModuleLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 异步 IP 属地查询内存缓存：私有/内网 IP 离线秒出，公网 IP 后台并发查询，不阻塞网络连接列表刷新。
 */
internal object IpGeoCache {
    private const val MAX_CACHE_ENTRIES = 800
    private const val FAILED_RETRY_COOLDOWN_MS = 60_000L

    private val lock = Any()
    private val cache = LinkedHashMap<String, String>()
    private val inFlight = HashSet<String>()
    private val failedAt = HashMap<String, Long>()
    private val concurrency = Semaphore(4)

    var revision by mutableIntStateOf(0)
        private set

    fun cachedLocation(ip: String): String {
        val clean = normalizeIp(ip)
        if (clean.isEmpty()) return ""
        withModuleLock(lock) { cache[clean] }?.let { return it }
        val local = classifyLocalIpAddress(clean)
        if (local != null) {
            withModuleLock(lock) { cache[clean] = local }
            return local
        }
        return ""
    }

    suspend fun loadMissing(ips: Collection<String>) {
        val now = currentEpochMillis()
        val targets = ArrayList<String>()
        withModuleLock(lock) {
            for (raw in ips) {
                val clean = normalizeIp(raw)
                if (clean.isEmpty()) continue
                if (clean in cache) continue
                val local = classifyLocalIpAddress(clean)
                if (local != null) {
                    cache[clean] = local
                    continue
                }
                val lastFail = failedAt[clean]
                if (lastFail != null && now - lastFail < FAILED_RETRY_COOLDOWN_MS) continue
                if (inFlight.add(clean)) {
                    targets.add(clean)
                }
            }
        }
        if (targets.isEmpty()) return

        var resolvedAny = false
        coroutineScope {
            for (ip in targets) {
                launch {
                    try {
                        val location = concurrency.withPermit {
                            fetchIpGeoLocation(ip)
                        }
                        if (location.isNotEmpty()) {
                            withModuleLock(lock) {
                                cache[ip] = location
                                failedAt.remove(ip)
                                trimCacheLocked()
                            }
                            resolvedAny = true
                        } else {
                            withModuleLock(lock) {
                                failedAt[ip] = currentEpochMillis()
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        withModuleLock(lock) {
                            failedAt[ip] = currentEpochMillis()
                        }
                    } finally {
                        withModuleLock(lock) {
                            inFlight.remove(ip)
                        }
                    }
                }
            }
        }

        if (resolvedAny) {
            revision++
        }
    }

    private fun normalizeIp(ip: String): String {
        val trimmed = ip.trim().trimStart('[').trimEnd(']')
        if (trimmed.isEmpty()) return ""
        return if (ConnectionFormatters.isIpAddress(trimmed)) trimmed else ""
    }

    private fun trimCacheLocked() {
        if (cache.size <= MAX_CACHE_ENTRIES) return
        var removeCount = cache.size - (MAX_CACHE_ENTRIES * 3 / 4)
        val iter = cache.entries.iterator()
        while (iter.hasNext() && removeCount > 0) {
            iter.next()
            iter.remove()
            removeCount--
        }
    }
}
