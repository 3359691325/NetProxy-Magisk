package com.fanjv.netproxy.feature.apps.data

import androidx.collection.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.fanjv.netproxy.core.api.withModuleLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal expect fun decodeAppIcon(bytes: ByteArray): ImageBitmap?

object AppIconCache {
    const val LOCAL_ICON_PREFIX = "local:"

    private val slots = Semaphore(8)
    private val inFlight = mutableSetOf<String>()
    private val cache = object : LruCache<String, ImageBitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height * 4 + 1023) / 1024).coerceAtLeast(1).toInt()
    }
    private var cacheRevision by mutableLongStateOf(0L)
    private var cacheGeneration by mutableLongStateOf(0L)
    val revision: Long get() = cacheRevision
    val generation: Long get() = cacheGeneration

    fun localKey(packageName: String): String =
        if (packageName.isNotEmpty()) "$LOCAL_ICON_PREFIX$packageName" else ""

    fun cachedIcon(key: String): ImageBitmap? = withModuleLock(cache) { cache[key] }

    fun putAll(entries: Map<String, ImageBitmap>) {
        if (entries.isEmpty()) return
        withModuleLock(cache) {
            var added = false
            for ((key, bitmap) in entries) {
                if (key.isNotEmpty() && cache[key] == null) {
                    cache.put(key, bitmap)
                    added = true
                }
            }
            if (added) {
                cacheRevision++
            }
        }
    }

    suspend fun loadMissing(keys: Collection<String>, repository: AppPackageRepository) {
        val (expectedGeneration, toLoad) = withModuleLock(cache) {
            val gen = cacheGeneration
            val claimed = ArrayList<String>()
            for (key in keys) {
                if (key.isEmpty() || key.startsWith(LOCAL_ICON_PREFIX)) continue
                if (cache[key] != null || key in inFlight) continue
                if (inFlight.add(key)) {
                    claimed.add(key)
                }
            }
            gen to claimed
        }
        if (toLoad.isEmpty()) return

        try {
            coroutineScope {
                toLoad.map { key ->
                    async {
                        try {
                            slots.withPermit {
                                if (generation != expectedGeneration || cachedIcon(key) != null) return@withPermit
                                val bytes = repository.icon(key)
                                val image = withContext(Dispatchers.Default) { decodeAppIcon(bytes) } ?: return@withPermit
                                currentCoroutineContext().ensureActive()
                                withModuleLock(cache) {
                                    if (generation == expectedGeneration) {
                                        cache.put(key, image)
                                        cacheRevision++
                                    }
                                }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                        } finally {
                            withModuleLock(cache) { inFlight.remove(key) }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            withModuleLock(cache) {
                for (key in toLoad) inFlight.remove(key)
            }
        }
    }

    fun clear() = withModuleLock(cache) {
        cacheGeneration++
        cacheRevision++
        inFlight.clear()
        cache.evictAll()
    }
}
