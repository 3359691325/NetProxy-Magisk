package com.fanjv.netproxy.feature.apps.data

data class LocalAppInfo(
    val packageName: String,
    val label: String,
    val iconKey: String,
)

/**
 * 平台本地应用快速解析器（例如 Android 端通过 PackageManager 按需查询单个包名/UID），
 * 避免在 `/android/apps` 全量扫描完成前连接页长时间显示原始包名与占位图标。
 */
interface LocalAppResolver {
    fun resolveCached(packageName: String, uid: Int): LocalAppInfo?
    suspend fun resolveBatch(requests: Collection<Pair<String, Int>>): Boolean
}
