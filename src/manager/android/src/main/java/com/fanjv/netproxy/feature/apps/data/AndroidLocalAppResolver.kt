package com.fanjv.netproxy.feature.apps.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Android 端直接基于 PackageManager 的按需快速解析器：
 * 连接页仅按需查询当前出现的少量包名/UID，应用代理页首屏也可直接枚举本地应用并按可见区加载图标，
 * 无需等待后端全量扫描与 PNG 压缩完成。
 */
internal class AndroidLocalAppResolver(context: Context) : LocalAppResolver {
    private val packageManager: PackageManager = context.applicationContext.packageManager
    private val byPackage = ConcurrentHashMap<String, LocalAppInfo>()
    private val byUid = ConcurrentHashMap<Int, LocalAppInfo>()
    private val missedPackages = ConcurrentHashMap.newKeySet<String>()
    private val missedUids = ConcurrentHashMap.newKeySet<Int>()
    private val slots = Semaphore(6)

    override fun resolveCached(packageName: String, uid: Int): LocalAppInfo? {
        if (packageName.isNotEmpty()) {
            byPackage[packageName]?.let { return it }
        }
        if (uid > 0) {
            byUid[uid]?.let { return it }
        }
        return null
    }

    override suspend fun listInstalledApps(): List<AndroidApp> = withContext(Dispatchers.IO) {
        runCatching {
            val installed = packageManager.getInstalledPackages(0)
            installed.mapNotNull { pkgInfo ->
                val info = pkgInfo.applicationInfo ?: return@mapNotNull null
                val pkg = info.packageName
                val label = runCatching {
                    packageManager.getApplicationLabel(info).toString().trim()
                }.getOrNull().orEmpty().ifBlank { pkg }
                val iconKey = AppIconCache.localKey(pkg)
                val entry = LocalAppInfo(packageName = pkg, label = label, iconKey = iconKey)
                byPackage.putIfAbsent(pkg, entry)
                if (info.uid > 0) byUid.putIfAbsent(info.uid, entry)
                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }
                AndroidApp(
                    packageName = pkg,
                    label = label,
                    uid = info.uid,
                    system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    versionCode = versionCode,
                    lastUpdateTime = pkgInfo.lastUpdateTime,
                    iconKey = iconKey,
                )
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun resolveBatch(requests: Collection<Pair<String, Int>>): Boolean {
        val pending = ArrayList<Pair<String, Int>>()
        val seen = HashSet<Pair<String, Int>>()
        for ((rawPkg, uid) in requests) {
            val pkg = rawPkg.trim()
            if (pkg.isEmpty() && uid <= 0) continue
            val existing = resolveCached(pkg, uid)
            if (existing != null && AppIconCache.cachedIcon(existing.iconKey) != null) continue
            if (existing == null) {
                val pkgMissed = pkg.isEmpty() || pkg in missedPackages
                val uidMissed = uid <= 0 || uid in missedUids
                if (pkgMissed && uidMissed) continue
            }
            val pair = pkg to uid
            if (seen.add(pair)) {
                pending.add(pair)
            }
        }
        if (pending.isEmpty()) return false

        val decodedIcons = ConcurrentHashMap<String, ImageBitmap>()
        val changed = AtomicBoolean(false)

        withContext(Dispatchers.IO) {
            coroutineScope {
                pending.map { (pkg, uid) ->
                    async {
                        slots.withPermit {
                            try {
                                val info = lookupApplicationInfo(pkg, uid)
                                if (info == null) {
                                    if (pkg.isNotEmpty()) missedPackages.add(pkg)
                                    if (uid > 0) missedUids.add(uid)
                                    return@withPermit
                                }
                                val resolvedPkg = info.packageName
                                val iconKey = AppIconCache.localKey(resolvedPkg)
                                val existingEntry = byPackage[resolvedPkg]
                                val entry = existingEntry ?: run {
                                    val label = runCatching {
                                        packageManager.getApplicationLabel(info).toString().trim()
                                    }.getOrNull().orEmpty().ifBlank { resolvedPkg }
                                    LocalAppInfo(
                                        packageName = resolvedPkg,
                                        label = label,
                                        iconKey = iconKey,
                                    ).also { created ->
                                        byPackage[resolvedPkg] = created
                                        changed.set(true)
                                    }
                                }
                                if (info.uid > 0 && byUid.putIfAbsent(info.uid, entry) == null) {
                                    changed.set(true)
                                }
                                if (uid > 0 && byUid.putIfAbsent(uid, entry) == null) {
                                    changed.set(true)
                                }
                                if (iconKey.isNotEmpty() && AppIconCache.cachedIcon(iconKey) == null) {
                                    val bitmap = runCatching {
                                        val drawable = packageManager.getApplicationIcon(info)
                                        renderDrawable(drawable, ICON_SIZE_PX)
                                    }.getOrNull()
                                    if (bitmap != null) {
                                        decodedIcons[iconKey] = bitmap
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                if (pkg.isNotEmpty()) missedPackages.add(pkg)
                                if (uid > 0) missedUids.add(uid)
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        if (decodedIcons.isNotEmpty()) {
            AppIconCache.putAll(decodedIcons)
            changed.set(true)
        }
        return changed.get()
    }

    private fun lookupApplicationInfo(packageName: String, uid: Int): ApplicationInfo? {
        if (packageName.isNotEmpty()) {
            runCatching { packageManager.getApplicationInfo(packageName, 0) }
                .getOrNull()
                ?.let { return it }
        }
        if (uid > 0) {
            val packages = runCatching { packageManager.getPackagesForUid(uid) }.getOrNull()
            val primary = packages?.firstOrNull()
            if (!primary.isNullOrEmpty()) {
                runCatching { packageManager.getApplicationInfo(primary, 0) }
                    .getOrNull()
                    ?.let { return it }
            }
        }
        return null
    }

    private fun renderDrawable(drawable: Drawable, maxSize: Int): ImageBitmap? {
        if (drawable is BitmapDrawable) {
            val source = drawable.bitmap
            if (source != null && !source.isRecycled && source.width > 0 && source.height > 0) {
                return if (source.width <= maxSize && source.height <= maxSize) {
                    source.asImageBitmap()
                } else {
                    val scale = maxSize.toFloat() / maxOf(source.width, source.height)
                    val targetW = (source.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (source.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(source, targetW, targetH, true).asImageBitmap()
                }
            }
        }
        val width = drawable.intrinsicWidth.takeIf { it in 1..maxSize } ?: maxSize
        val height = drawable.intrinsicHeight.takeIf { it in 1..maxSize } ?: maxSize
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    private companion object {
        const val ICON_SIZE_PX = 128
    }
}
