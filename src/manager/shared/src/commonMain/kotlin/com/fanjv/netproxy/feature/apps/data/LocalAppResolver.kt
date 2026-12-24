package com.fanjv.netproxy.feature.apps.data

data class LocalAppInfo(
    val packageName: String,
    val label: String,
    val iconKey: String,
)

/**
 * 平台本地应用快速解析器（例如 Android 端通过 PackageManager 按需查询单个包名/UID 或快速枚举应用），
 * 避免在 `/android/apps` 全量扫描完成前连接页与应用代理页长时间等待或显示占位图标。
 */
interface LocalAppResolver {
    fun resolveCached(packageName: String, uid: Int): LocalAppInfo?
    suspend fun resolveBatch(requests: Collection<Pair<String, Int>>): Boolean
    suspend fun listInstalledApps(): List<AndroidApp> = emptyList()
}
