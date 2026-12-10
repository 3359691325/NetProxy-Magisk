package com.fanjv.netproxy.feature.logs.data

import androidx.compose.runtime.Immutable
import com.fanjv.netproxy.feature.routing.model.RuleField
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
internal data class ConnectionsSnapshotDto(
    val running: Boolean = false,
    @SerialName("download_total") val downloadTotal: Long = 0L,
    @SerialName("upload_total") val uploadTotal: Long = 0L,
    val connections: List<ConnectionItemDto> = emptyList(),
)

@Serializable
internal data class ConnectionItemDto(
    val id: String = "",
    val active: Boolean = true,
    val upload: Long = 0L,
    val download: Long = 0L,
    val start: String = "",
    val chains: List<String> = emptyList(),
    val rule: String = "",
    @SerialName("rule_payload") val rulePayload: String = "",
    val metadata: ConnectionMetadataDto = ConnectionMetadataDto(),
)

@Serializable
internal data class ConnectionMetadataDto(
    val network: String = "",
    val type: String = "",
    @SerialName("source_ip") val sourceIp: String = "",
    @SerialName("destination_ip") val destinationIp: String = "",
    @SerialName("source_port") val sourcePort: String = "",
    @SerialName("destination_port") val destinationPort: String = "",
    val host: String = "",
    @SerialName("sniff_host") val sniffHost: String = "",
    @SerialName("dns_mode") val dnsMode: String = "",
    val uid: Int = -1,
    val process: String = "",
    @SerialName("process_path") val processPath: String = "",
)

internal enum class ConnectionRouteKind {
    NODE,
    DIRECT,
    BLOCK,
    DEFAULT,
}

@Immutable
internal data class NetworkConnectionItem(
    val id: String,
    val appLabel: String,
    val packageName: String,
    val iconKey: String = "",
    val uid: Int,
    val host: String,
    val destinationIp: String,
    val destinationPort: String,
    val targetDisplay: String,
    val network: String,
    val inboundType: String,
    val routeKind: ConnectionRouteKind,
    val isDefaultRule: Boolean,
    val nodeName: String,
    val chainDisplay: String,
    val ruleDisplay: String,
    val uploadBytes: Long,
    val downloadBytes: Long,
    val uploadSpeedBps: Long,
    val downloadSpeedBps: Long,
    val startTime: String,
    val active: Boolean = true,
    val completedAtMs: Long = 0L,
    val completedTime: String = "",
)

@Immutable
internal data class QuickRuleOption(
    val field: RuleField,
    val value: String,
)

internal data class ConnectionRouteClassification(
    val kind: ConnectionRouteKind,
    val isDefaultRule: Boolean,
    val nodeName: String,
    val chainDisplay: String,
)

internal object ConnectionFormatters {
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val packageNameRegex = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")
    private val localDateTimeSpaceFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val clockTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    private val twoPartTlds = setOf(
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "co.uk", "org.uk", "ac.uk", "co.jp", "ne.jp", "or.jp",
        "com.hk", "com.tw", "com.sg", "com.au", "co.kr",
    )

    fun classifyRoute(chains: List<String>, rule: String): ConnectionRouteClassification {
        val cleaned = chains.map(String::trim).filter(String::isNotEmpty)
        val finalOutbound = cleaned.firstOrNull().orEmpty()
        val chainDisplay = cleaned.asReversed().joinToString(" → ")
        val isDefault = rule.isBlank() ||
            rule.equals("final", ignoreCase = true) ||
            rule.equals("match", ignoreCase = true)
        val kind = when {
            finalOutbound.isEmpty() -> ConnectionRouteKind.DEFAULT
            finalOutbound.equals("direct", ignoreCase = true) -> ConnectionRouteKind.DIRECT
            finalOutbound.equals("block", ignoreCase = true) ||
                finalOutbound.equals("reject", ignoreCase = true) -> ConnectionRouteKind.BLOCK
            else -> ConnectionRouteKind.NODE
        }
        val nodeName = if (kind == ConnectionRouteKind.NODE) finalOutbound else ""
        return ConnectionRouteClassification(
            kind = kind,
            isDefaultRule = isDefault,
            nodeName = nodeName,
            chainDisplay = chainDisplay,
        )
    }

    fun parseTimestampMs(raw: String, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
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

    fun formatClockTime(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs <= 0L) return ""
        return clockTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))
    }

    private val clockTimeRegex = Regex("^\\d{2}:\\d{2}:\\d{2}$")

    fun formatShortTime(raw: String, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (clockTimeRegex.matches(trimmed)) return trimmed
        val parsed = parseTimestampMs(trimmed, zoneId)
        if (parsed > 0L) return formatClockTime(parsed, zoneId)
        return trimmed.substringAfter('T', trimmed.substringAfter(' ', "")).take(8)
    }

    fun isIpAddress(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        return ipv4Regex.matches(trimmed) || trimmed.contains(':')
    }

    fun isValidPackageName(value: String): Boolean = packageNameRegex.matches(value.trim())

    fun extractPackageName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val candidate = if (trimmed.endsWith(")")) {
            val idx = trimmed.lastIndexOf(" (")
            if (idx > 0) trimmed.substring(0, idx).trim() else trimmed
        } else {
            trimmed
        }
        return if (isValidPackageName(candidate)) candidate else ""
    }

    fun extractDomainSuffix(host: String): String? {
        val clean = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (clean.isEmpty() || isIpAddress(clean) || !clean.contains('.')) return null
        val parts = clean.split('.').filter(String::isNotEmpty)
        if (parts.size <= 2) return clean
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in twoPartTlds && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    fun buildQuickRuleOptions(item: NetworkConnectionItem): List<QuickRuleOption> {
        val options = mutableListOf<QuickRuleOption>()
        val cleanHost = item.host.trim().trimEnd('.')
        if (cleanHost.isNotEmpty() && !isIpAddress(cleanHost) && RuleField.Domain.inputError(cleanHost) == null) {
            val suffix = extractDomainSuffix(cleanHost)
            if (suffix != null && RuleField.DomainSuffix.inputError(suffix) == null) {
                options += QuickRuleOption(RuleField.DomainSuffix, suffix)
            }
            if (cleanHost != suffix) {
                options += QuickRuleOption(RuleField.Domain, cleanHost)
            }
        }
        val pkg = item.packageName.trim()
        if (pkg.isNotEmpty() && isValidPackageName(pkg) && RuleField.PackageName.inputError(pkg) == null) {
            options += QuickRuleOption(RuleField.PackageName, pkg)
        }
        val ip = item.destinationIp.trim()
        if (ip.isNotEmpty() && isIpAddress(ip)) {
            val cidr = if (ip.contains(':')) "$ip/128" else "$ip/32"
            options += QuickRuleOption(RuleField.IpCidr, cidr)
        }
        return options
    }

    fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun wellKnownUidLabel(uid: Int): String? = when (uid) {
        0 -> "root"
        1000 -> "Android 系统"
        1001 -> "电话服务"
        1051 -> "netd"
        1073 -> "网络栈"
        else -> null
    }
}
