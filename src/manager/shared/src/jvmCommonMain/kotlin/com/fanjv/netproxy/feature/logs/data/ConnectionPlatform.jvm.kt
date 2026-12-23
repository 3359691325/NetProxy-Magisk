package com.fanjv.netproxy.feature.logs.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val GEO_CONNECT_TIMEOUT_MS = 3_000
private const val GEO_READ_TIMEOUT_MS = 3_500
private val geoJson = Json { ignoreUnknownKeys = true }
private val localDateTimeSpaceFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
private val clockTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

internal actual fun currentEpochMillis(): Long = System.currentTimeMillis()

internal actual fun parseConnectionTimestampMs(raw: String): Long {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return 0L
    val zoneId = ZoneId.systemDefault()
    runCatching { return OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
    runCatching { return Instant.parse(trimmed).toEpochMilli() }
    runCatching {
        val normalized = trimmed.replace('T', ' ').take(19)
        return LocalDateTime.parse(normalized, localDateTimeSpaceFormatter)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }
    return 0L
}

internal actual fun formatConnectionClockTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return clockTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
}

internal actual fun classifyLocalIpAddress(ip: String): String? {
    val clean = ip.trim().trimStart('[').trimEnd(']')
    if (clean.isEmpty()) return null
    val addr = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return null
    if (addr.isLoopbackAddress) return "本机"
    if (addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress) return "局域网"
    if (addr.isMulticastAddress) return "组播地址"
    if (addr is Inet4Address) {
        val b = addr.address
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        if (b0 == 100 && (b1 in 64..127)) return "运营商内网"
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return "测试内网"
    } else if (addr is Inet6Address) {
        val b0 = addr.address[0].toInt() and 0xFF
        if ((b0 and 0xFE) == 0xFC) return "局域网"
    }
    return null
}

internal actual suspend fun fetchIpGeoLocation(ip: String): String = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(ip, "UTF-8")
    if (!ip.contains(':')) {
        val baidu = httpGet("https://opendata.baidu.com/api.php?query=$encoded&co=&resource_id=6006&oe=utf8")
        if (baidu != null) {
            val parsed = parseBaiduLocation(baidu)
            if (parsed.isNotEmpty()) return@withContext parsed
        }
    }
    val ipSb = httpGet("https://api.ip.sb/geoip/$encoded")
    if (ipSb != null) {
        val parsed = parseGeoJsonLocation(ipSb)
        if (parsed.isNotEmpty()) return@withContext parsed
    }
    val ipWho = httpGet("https://ipwho.is/$encoded")
    if (ipWho != null) {
        val parsed = parseGeoJsonLocation(ipWho)
        if (parsed.isNotEmpty()) return@withContext parsed
    }
    ""
}

private fun formatCountryCodeZh(code: String): String {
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

private fun parseBaiduLocation(body: String): String {
    val root = runCatching { geoJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return ""
    val data = root["data"]?.jsonArray ?: return ""
    val first = data.firstOrNull()?.jsonObject ?: return ""
    val raw = first["location"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    return raw.replace(Regex("""\s+"""), " ").take(24)
}

private fun parseGeoJsonLocation(body: String): String {
    val root = runCatching { geoJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return ""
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

private fun httpGet(urlString: String): String? {
    val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
    return try {
        conn.requestMethod = "GET"
        conn.connectTimeout = GEO_CONNECT_TIMEOUT_MS
        conn.readTimeout = GEO_READ_TIMEOUT_MS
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
