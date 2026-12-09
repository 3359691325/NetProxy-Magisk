package com.fanjv.netproxy.feature.logs.presentation

import androidx.compose.runtime.Immutable
import com.fanjv.netproxy.feature.logs.data.LogItem
import com.fanjv.netproxy.feature.logs.data.LogType
import com.fanjv.netproxy.feature.logs.data.NetworkConnectionItem

@Immutable
internal data class LogContent(
    val entries: List<LogItem> = emptyList(),
    val loading: Boolean = true,
    val error: String = "",
)

@Immutable
internal data class ConnectionsContent(
    val running: Boolean = true,
    val items: List<NetworkConnectionItem> = emptyList(),
    val uploadTotal: Long = 0L,
    val downloadTotal: Long = 0L,
    val uploadSpeedTotalBps: Long = 0L,
    val downloadSpeedTotalBps: Long = 0L,
    val loading: Boolean = true,
    val error: String = "",
)

@Immutable
internal data class LogsUiState(
    val service: LogContent = LogContent(),
    val kernel: LogContent = LogContent(),
    val connections: ConnectionsContent = ConnectionsContent(),
    val savingRule: Boolean = false,
) {
    operator fun get(type: LogType): LogContent = if (type == LogType.SERVICE) service else kernel
    fun with(type: LogType, content: LogContent): LogsUiState =
        if (type == LogType.SERVICE) copy(service = content) else copy(kernel = content)
}
