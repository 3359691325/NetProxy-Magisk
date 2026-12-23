package com.fanjv.netproxy.feature.logs.data

internal expect fun currentEpochMillis(): Long
internal expect fun parseConnectionTimestampMs(raw: String): Long
internal expect fun formatConnectionClockTime(epochMs: Long): String
internal expect fun classifyLocalIpAddress(ip: String): String?
internal expect suspend fun fetchIpGeoLocation(ip: String): String
