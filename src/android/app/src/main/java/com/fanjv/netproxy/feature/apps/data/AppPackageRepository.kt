package com.fanjv.netproxy.feature.apps.data

import com.fanjv.netproxy.core.api.ModuleApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
internal data class AndroidApp(
    @SerialName("package_name") val packageName: String,
    val label: String,
    val uid: Int,
    val system: Boolean,
    @SerialName("version_code") val versionCode: Long,
    @SerialName("last_update_time") val lastUpdateTime: Long,
    @SerialName("icon_key") val iconKey: String,
    val domestic: Boolean? = null,
)

@Serializable
internal data class AndroidUserApps(val id: Int, val name: String, val revision: String, val apps: List<AndroidApp>)
@Serializable
internal data class AndroidAppsSnapshot(val users: List<AndroidUserApps>)

internal class AppPackageRepository(
    private val client: ModuleApiClient,
    private val cacheDir: File? = null,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Generation {
        val query = Mutex()
        var snapshot: AndroidAppsSnapshot? = null
    }
    private var generation = Generation()
    @Volatile private var diskSnapshot: AndroidAppsSnapshot? = null
    @Volatile private var diskSnapshotRead: Boolean = false

    private val snapshotCacheFile: File?
        get() = cacheDir?.let { File(it, "android_apps_snapshot.json") }

    private val iconsCacheDir: File?
        get() = cacheDir?.let { File(it, "app_icons") }

    fun cachedSnapshotOrNull(): AndroidAppsSnapshot? {
        generation.snapshot?.let { return it }
        diskSnapshot?.let { return it }
        if (diskSnapshotRead) return null
        diskSnapshotRead = true
        val file = snapshotCacheFile ?: return null
        if (!file.isFile) return null
        val loaded = runCatching {
            json.decodeFromString<AndroidAppsSnapshot>(file.readText())
        }.getOrNull()
        diskSnapshot = loaded
        return loaded
    }

    fun warmup() {
        backgroundScope.launch {
            runCatching { snapshot() }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    suspend fun classify(): Map<String, Boolean> {
        val result = client.read<AndroidAppsSnapshot>("/android/apps", mapOf("smart" to "true"))
        return buildMap {
            for (user in result.users) for (app in user.apps) {
                put("${user.id}:${app.packageName}", requireNotNull(app.domestic))
            }
        }
    }

    suspend fun snapshot(): AndroidAppsSnapshot {
        val current = mutex.withLock { generation }
        return current.query.withLock {
            current.snapshot?.let { return@withLock it }
            val result = client.read<AndroidAppsSnapshot>("/android/apps")
            // 旧请求只填充旧代的快照，不得覆盖失效后创建的新缓存。
            current.snapshot = result
            diskSnapshot = result
            diskSnapshotRead = true
            persistSnapshot(result)
            result
        }
    }

    suspend fun icon(key: String): ByteArray {
        val cached = readCachedIcon(key)
        if (cached != null) return cached
        val bytes = client.image("/android/icons/$key")
        if (bytes.isNotEmpty()) {
            writeCachedIcon(key, bytes)
        }
        return bytes
    }

    suspend fun invalidatePackageListingCaches() = mutex.withLock {
        generation = Generation()
        diskSnapshot = null
        diskSnapshotRead = false
        withContext(Dispatchers.IO) {
            runCatching { snapshotCacheFile?.delete() }
        }
    }

    private suspend fun persistSnapshot(snapshot: AndroidAppsSnapshot) {
        val file = snapshotCacheFile ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(AndroidAppsSnapshot.serializer(), snapshot))
                if (!tmp.renameTo(file)) {
                    file.writeBytes(tmp.readBytes())
                    tmp.delete()
                }
            }
        }
    }

    private suspend fun readCachedIcon(key: String): ByteArray? {
        if (!isSafeIconKey(key)) return null
        val dir = iconsCacheDir ?: return null
        return withContext(Dispatchers.IO) {
            val file = File(dir, key)
            if (file.isFile && file.length() > 0L) {
                runCatching { file.readBytes() }.getOrNull()
            } else {
                null
            }
        }
    }

    private suspend fun writeCachedIcon(key: String, bytes: ByteArray) {
        if (!isSafeIconKey(key)) return
        val dir = iconsCacheDir ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                dir.mkdirs()
                val target = File(dir, key)
                val tmp = File(dir, "$key.tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    target.writeBytes(bytes)
                    tmp.delete()
                }
            }
        }
    }

    private fun isSafeIconKey(key: String): Boolean =
        key.isNotEmpty() && key.all { it in '0'..'9' || it in 'a'..'f' }
}
