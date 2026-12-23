@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.fanjv.netproxy.feature.logs.data

@JsFun("() => Date.now()")
private external fun jsNowMillis(): Double

@JsFun("""(raw) => {
    if (!raw) return 0;
    const ms = Date.parse(raw);
    return Number.isNaN(ms) ? 0 : ms;
}""")
private external fun jsParseTimestamp(raw: String): Double

@JsFun("""(ms) => {
    if (!ms || ms <= 0) return '';
    const date = new Date(ms);
    if (Number.isNaN(date.valueOf())) return '';
    const pad = n => String(n).padStart(2, '0');
    return pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds());
}""")
private external fun jsFormatClockTime(ms: Double): String

internal actual fun currentEpochMillis(): Long = jsNowMillis().toLong()

internal actual fun parseConnectionTimestampMs(raw: String): Long = jsParseTimestamp(raw.trim()).toLong()

internal actual fun formatConnectionClockTime(epochMs: Long): String =
    if (epochMs <= 0L) "" else jsFormatClockTime(epochMs.toDouble())

internal actual fun classifyLocalIpAddress(ip: String): String? {
    val clean = ip.trim().trimStart('[').trimEnd(']').lowercase()
    if (clean.isEmpty()) return null
    if (clean == "::1" || clean.startsWith("127.")) return "本机"
    if (clean.startsWith("10.") || clean.startsWith("192.168.") || clean.startsWith("169.254.") ||
        clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")
    ) {
        return "局域网"
    }
    val parts = clean.split('.')
    if (parts.size == 4) {
        val b0 = parts[0].toIntOrNull() ?: return null
        val b1 = parts[1].toIntOrNull() ?: return null
        if (b0 == 172 && b1 in 16..31) return "局域网"
        if (b0 == 100 && b1 in 64..127) return "运营商内网"
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return "测试内网"
        if (b0 in 224..239) return "组播地址"
    }
    return null
}

internal actual suspend fun fetchIpGeoLocation(ip: String): String = ""
