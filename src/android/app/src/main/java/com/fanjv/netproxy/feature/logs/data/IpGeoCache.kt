package com.fanjv.netproxy.feature.logs.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 异步、带本地磁盘缓存的 IP 属地查询缓存。
 * 私有/内网 IP 零延迟离线识别；公网 IP 后台并发查询并持久化，不阻塞网络连接列表刷新。
 */
internal object IpGeoCache {
    private const val MAX_CACHE_ENTRIES = 800
    private const val FAILED_RETRY_COOLDOWN_MS = 60_000L
    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 3_500

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, String>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val concurrency = Semaphore(4)

    @Volatile private var diskFile: File? = null
    @Volatile private var diskLoaded = false

    /** 每次有新属地解析完成时递增，供 Compose 观察刷新。 */
    var revision by mutableIntStateOf(0)
        private set

    fun init(cacheDir: File) {
        if (diskFile == null) {
            diskFile = File(cacheDir, "ip_geo_cache.json")
        }
        if (!diskLoaded) {
            diskLoaded = true
            loadFromDisk()
        }
    }

    fun cachedLocation(ip: String): String {
        val clean = normalizeIp(ip)
        if (clean.isEmpty()) return ""
        cache[clean]?.let { return it }
        classifyLocalIp(clean)?.let { local ->
            cache.putIfAbsent(clean, local)
            return local
        }
        return ""
    }

    suspend fun loadMissing(ips: Collection<String>) {
        val now = System.currentTimeMillis()
        val missing = ips.asSequence()
            .map(::normalizeIp)
            .filter { it.isNotEmpty() }
            .distinct()
            .filter { ip ->
                if (cache.containsKey(ip)) return@filter false
                val local = classifyLocalIp(ip)
                if (local != null) {
                    cache.putIfAbsent(ip, local)
                    return@filter false
                }
                val lastFail = failedAt[ip]
                if (lastFail != null && now - lastFail < FAILED_RETRY_COOLDOWN_MS) return@filter false
                inFlight.add(ip)
            }
            .toList()
        if (missing.isEmpty()) return

        var resolvedAny = false
        withContext(Dispatchers.IO) {
            coroutineScope {
                for (ip in missing) {
                    launch {
                        try {
                            val location = concurrency.withPermit { queryGeoLocation(ip) }
                            if (location.isNotEmpty()) {
                                trimCacheIfNeeded()
                                cache[ip] = location
                                failedAt.remove(ip)
                                resolvedAny = true
                                withContext(Dispatchers.Main.immediate) {
                                    revision++
                                }
                            } else {
                                failedAt[ip] = System.currentTimeMillis()
                            }
                        } catch (_: Exception) {
                            failedAt[ip] = System.currentTimeMillis()
                        } finally {
                            inFlight.remove(ip)
                        }
                    }
                }
            }
            if (resolvedAny) {
                persistToDisk()
            }
        }
    }

    internal fun classifyLocalIp(ip: String): String? {
        val clean = normalizeIp(ip)
        if (clean.isEmpty()) return null
        val addr = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return null
        if (addr.isLoopbackAddress) return "本机"
        if (addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress) return "局域网"
        if (addr.isMulticastAddress) return "组播地址"
        if (addr is Inet4Address) {
            val b = addr.address
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            // CGNAT 100.64.0.0/10
            if (b0 == 100 && (b1 in 64..127)) return "运营商内网"
            // Carrier / benchmark / reserved
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return "测试内网"
        } else if (addr is Inet6Address) {
            val b0 = addr.address[0].toInt() and 0xFF
            // Unique Local Address fc00::/7
            if ((b0 and 0xFE) == 0xFC) return "局域网"
        }
        return null
    }

    internal fun formatCountryCodeZh(code: String): String {
        val upper = code.trim().uppercase(Locale.ROOT)
        if (upper.length != 2) return ""
        return when (upper) {
            "CN" -> "中国"
            "HK" -> "中国香港"
            "TW" -> "中国台湾"
            "MO" -> "中国澳门"
            else -> runCatching {
                Locale.Builder().setRegion(upper).build().getDisplayCountry(Locale.SIMPLIFIED_CHINESE)
            }.getOrDefault("").ifBlank { upper }
        }
    }

    internal fun parseBaiduLocation(body: String): String {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return ""
        val data = root["data"]?.jsonArray ?: return ""
        val first = data.firstOrNull()?.jsonObject ?: return ""
        val raw = first["location"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return raw.replace(Regex("""\s+"""), " ").take(24)
    }

    internal fun parseGeoJsonLocation(body: String): String {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return ""
        if (root["success"]?.jsonPrimitive?.booleanOrNull == false) return ""
        val code = root["country_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val country = formatCountryCodeZh(code).ifEmpty {
            root["country"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        }
        if (country.isEmpty()) return ""
        val region = root["region"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val city = root["city"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val detail = when {
            region.isNotEmpty() && !region.equals(country, ignoreCase = true) -> region
            city.isNotEmpty() && !city.equals(country, ignoreCase = true) -> city
            else -> ""
        }
        return if (detail.isNotEmpty() && code !in setOf("HK", "MO", "SG")) {
            "$country · $detail".take(26)
        } else {
            country
        }
    }

    private fun queryGeoLocation(ip: String): String {
        val encoded = URLEncoder.encode(ip, "UTF-8")
        // IPv4 优先走百度公开归属地接口（国内直连快、纯中文且带运营商）
        if (!ip.contains(':')) {
            val baidu = httpGet("https://opendata.baidu.com/api.php?query=$encoded&co=&resource_id=6006&oe=utf8")
            if (baidu != null) {
                val parsed = parseBaiduLocation(baidu)
                if (parsed.isNotEmpty()) return parsed
            }
        }
        // IPv6 或兜底：api.ip.sb (HTTPS，支持 IPv4/IPv6)
        val ipSb = httpGet("https://api.ip.sb/geoip/$encoded")
        if (ipSb != null) {
            val parsed = parseGeoJsonLocation(ipSb)
            if (parsed.isNotEmpty()) return parsed
        }
        // 二级兜底：ipwho.is
        val ipWho = httpGet("https://ipwho.is/$encoded")
        if (ipWho != null) {
            val parsed = parseGeoJsonLocation(ipWho)
            if (parsed.isNotEmpty()) return parsed
        }
        return ""
    }

    private fun httpGet(urlString: String): String? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "NetProxy-Manager")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun normalizeIp(ip: String): String {
        val trimmed = ip.trim().trimStart('[').trimEnd(']')
        if (trimmed.isEmpty()) return ""
        return if (ConnectionFormatters.isIpAddress(trimmed)) trimmed else ""
    }

    private fun trimCacheIfNeeded() {
        if (cache.size <= MAX_CACHE_ENTRIES) return
        val iterator = cache.keys.iterator()
        var removeCount = cache.size - (MAX_CACHE_ENTRIES * 3 / 4)
        while (removeCount > 0 && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
            removeCount--
        }
    }

    private fun loadFromDisk() {
        val file = diskFile ?: return
        if (!file.isFile) return
        runCatching {
            val obj = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            for ((k, v) in obj) {
                val loc = v.jsonPrimitive.contentOrNull?.trim().orEmpty()
                if (k.isNotEmpty() && loc.isNotEmpty()) {
                    cache.putIfAbsent(k, loc)
                }
            }
        }
    }

    private fun persistToDisk() {
        val file = diskFile ?: return
        runCatching {
            val snapshot = HashMap<String, kotlinx.serialization.json.JsonElement>(cache.size)
            for ((k, v) in cache) {
                snapshot[k] = kotlinx.serialization.json.JsonPrimitive(v)
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(JsonObject(snapshot).toString(), Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }
}
