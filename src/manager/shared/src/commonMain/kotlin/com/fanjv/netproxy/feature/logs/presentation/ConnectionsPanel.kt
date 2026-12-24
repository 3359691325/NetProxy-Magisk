package com.fanjv.netproxy.feature.logs.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.shared.resources.*
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppDialog
import com.fanjv.netproxy.core.ui.component.AppDialogButton
import com.fanjv.netproxy.core.ui.component.DialogActionRole
import com.fanjv.netproxy.core.ui.theme.isInDarkTheme
import com.fanjv.netproxy.feature.apps.data.AppIconCache
import com.fanjv.netproxy.feature.logs.data.ConnectionFormatters
import com.fanjv.netproxy.feature.logs.data.IpGeoCache
import com.fanjv.netproxy.feature.logs.data.ConnectionRouteKind
import com.fanjv.netproxy.feature.logs.data.NetworkConnectionItem
import com.fanjv.netproxy.feature.routing.model.RuleTarget
import com.fanjv.netproxy.feature.routing.model.RuleField
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class ConnectionFilter {
    ALL,
    NODE,
    DIRECT,
    BLOCK,
}

internal enum class ConnectionStatusFilter {
    ALL,
    ACTIVE,
    COMPLETED,
}

@Composable
internal fun ConnectionsSummaryCard(
    content: ConnectionsContent,
    filter: ConnectionFilter,
    statusFilter: ConnectionStatusFilter,
    onSelectFilter: (ConnectionFilter) -> Unit,
    onSelectStatusFilter: (ConnectionStatusFilter) -> Unit,
    onClearConnections: () -> Unit,
) {
    AppContentCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val activeTotal = remember(content.items) { content.items.count { it.active } }
            val completedTotal = content.items.size - activeTotal

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.connections_summary_counts, activeTotal, completedTotal),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "↑ ${ConnectionFormatters.formatSpeed(content.uploadSpeedTotalBps)}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        text = "↓ ${ConnectionFormatters.formatSpeed(content.downloadSpeedTotalBps)}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = connectionSpeedDownColor(),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.connections_hint),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                ClearConnectionsButton(
                    enabled = content.items.isNotEmpty(),
                    onClick = onClearConnections,
                )
            }

            val routeScopedItems = remember(content.items, statusFilter) {
                when (statusFilter) {
                    ConnectionStatusFilter.ALL -> content.items
                    ConnectionStatusFilter.ACTIVE -> content.items.filter { it.active }
                    ConnectionStatusFilter.COMPLETED -> content.items.filter { !it.active }
                }
            }
            val routeCounts = remember(routeScopedItems) {
                var node = 0
                var direct = 0
                var block = 0
                for (item in routeScopedItems) {
                    when (item.routeKind) {
                        ConnectionRouteKind.NODE -> node++
                        ConnectionRouteKind.DIRECT -> direct++
                        ConnectionRouteKind.BLOCK -> block++
                        ConnectionRouteKind.DEFAULT -> Unit
                    }
                }
                Triple(node, direct, block)
            }

            val statusScopedItems = remember(content.items, filter) {
                when (filter) {
                    ConnectionFilter.ALL -> content.items
                    ConnectionFilter.NODE -> content.items.filter { it.routeKind == ConnectionRouteKind.NODE }
                    ConnectionFilter.DIRECT -> content.items.filter { it.routeKind == ConnectionRouteKind.DIRECT }
                    ConnectionFilter.BLOCK -> content.items.filter { it.routeKind == ConnectionRouteKind.BLOCK }
                }
            }
            val statusActiveCount = remember(statusScopedItems) { statusScopedItems.count { it.active } }
            val statusCompletedCount = statusScopedItems.size - statusActiveCount

            fun chipLabel(base: String, count: Int): String = if (count > 0) "$base ($count)" else base

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_filter_all), routeScopedItems.size),
                    selected = filter == ConnectionFilter.ALL,
                    onClick = { onSelectFilter(ConnectionFilter.ALL) },
                )
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_filter_node), routeCounts.first),
                    selected = filter == ConnectionFilter.NODE,
                    onClick = { onSelectFilter(ConnectionFilter.NODE) },
                )
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_filter_direct), routeCounts.second),
                    selected = filter == ConnectionFilter.DIRECT,
                    onClick = { onSelectFilter(ConnectionFilter.DIRECT) },
                )
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_filter_block), routeCounts.third),
                    selected = filter == ConnectionFilter.BLOCK,
                    onClick = { onSelectFilter(ConnectionFilter.BLOCK) },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_status_all), statusScopedItems.size),
                    selected = statusFilter == ConnectionStatusFilter.ALL,
                    onClick = { onSelectStatusFilter(ConnectionStatusFilter.ALL) },
                )
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_status_active), statusActiveCount),
                    selected = statusFilter == ConnectionStatusFilter.ACTIVE,
                    onClick = { onSelectStatusFilter(ConnectionStatusFilter.ACTIVE) },
                )
                ConnectionFilterChip(
                    label = chipLabel(stringResource(Res.string.connections_status_completed), statusCompletedCount),
                    selected = statusFilter == ConnectionStatusFilter.COMPLETED,
                    onClick = { onSelectStatusFilter(ConnectionStatusFilter.COMPLETED) },
                )
            }
        }
    }
}

@Composable
private fun ClearConnectionsButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bgColor = if (enabled) {
        MiuixTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
    }
    val contentColor = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
            contentDescription = stringResource(Res.string.connections_clear),
            tint = contentColor,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = stringResource(Res.string.connections_clear),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun ConnectionFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NetworkConnectionCard(
    item: NetworkConnectionItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    AppContentCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
        insideMargin = PaddingValues(13.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConnectionAppIcon(
                    iconKey = item.iconKey,
                    packageName = item.packageName,
                    appLabel = item.appLabel,
                    size = 36.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.appLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val appSubtitle = when {
                        item.packageName.isNotEmpty() && item.packageName != item.appLabel -> item.packageName
                        item.uid > 0 -> "UID ${item.uid}"
                        else -> ""
                    }
                    if (appSubtitle.isNotEmpty()) {
                        Text(
                            text = appSubtitle,
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ConnectionBadge(
                        text = stringResource(
                            if (item.active) Res.string.connections_status_active else Res.string.connections_status_completed
                        ),
                        tone = if (item.active) ConnectionBadgeTone.SUCCESS else ConnectionBadgeTone.NEUTRAL,
                    )
                    ConnectionBadge(
                        text = item.network,
                        tone = ConnectionBadgeTone.NEUTRAL,
                    )
                }
            }

            val geoRevision = IpGeoCache.revision
            val ipLocation = remember(item.destinationIp, geoRevision) {
                if (item.destinationIp.isNotEmpty()) IpGeoCache.cachedLocation(item.destinationIp) else ""
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.targetDisplay,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (ipLocation.isNotEmpty()) {
                    ConnectionBadge(
                        text = ipLocation,
                        tone = ConnectionBadgeTone.NEUTRAL,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val (routeLabel, routeTone) = routeBadgeInfo(item)
                    ConnectionBadge(text = routeLabel, tone = routeTone)

                    if (item.routeKind == ConnectionRouteKind.NODE) {
                        val nodeInfo = item.chainDisplay.ifBlank { item.nodeName }
                        if (nodeInfo.isNotEmpty()) {
                            Text(
                                text = nodeInfo,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                val liveTotalSpeed = item.uploadSpeedBps + item.downloadSpeedBps
                val totalBytes = item.uploadBytes + item.downloadBytes
                val completedTimeDisplay = item.completedTime.ifEmpty {
                    ConnectionFormatters.formatShortTime(item.startTime)
                }
                val trafficText = when {
                    !item.active && completedTimeDisplay.isNotEmpty() ->
                        stringResource(Res.string.connections_completed_at_short, completedTimeDisplay)
                    !item.active && totalBytes > 0L -> ConnectionFormatters.formatBytes(totalBytes)
                    !item.active -> "-"
                    liveTotalSpeed > 0L -> if (item.downloadSpeedBps >= item.uploadSpeedBps) {
                        "↓${ConnectionFormatters.formatSpeed(item.downloadSpeedBps)}"
                    } else {
                        "↑${ConnectionFormatters.formatSpeed(item.uploadSpeedBps)}"
                    }
                    totalBytes > 0L -> ConnectionFormatters.formatBytes(totalBytes)
                    else -> ConnectionFormatters.formatShortTime(item.startTime).ifEmpty { "0 B" }
                }
                Text(
                    text = trafficText,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (item.active && liveTotalSpeed > 0L) {
                        connectionSpeedDownColor()
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun ConnectionDetailDialog(
    item: NetworkConnectionItem?,
    isClosed: Boolean,
    onDismiss: () -> Unit,
    onCreateRule: (NetworkConnectionItem) -> Unit,
) {
    AppDialog(
        show = item != null,
        title = stringResource(Res.string.connections_detail_title),
        onDismissRequest = onDismiss,
    ) {
        if (item == null) return@AppDialog
        val completed = isClosed || !item.active
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ConnectionAppIcon(
                    iconKey = item.iconKey,
                    packageName = item.packageName,
                    appLabel = item.appLabel,
                    size = 40.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.appLabel,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.targetDisplay,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ConnectionBadge(
                    text = stringResource(
                        if (completed) Res.string.connections_status_completed else Res.string.connections_status_active
                    ),
                    tone = if (completed) ConnectionBadgeTone.NEUTRAL else ConnectionBadgeTone.SUCCESS,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpeedStatTile(
                    label = stringResource(Res.string.connections_upload_speed),
                    speed = "↑ ${ConnectionFormatters.formatSpeed(if (completed) 0L else item.uploadSpeedBps)}",
                    total = stringResource(Res.string.connections_total_upload, ConnectionFormatters.formatBytes(item.uploadBytes)),
                    accentColor = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                SpeedStatTile(
                    label = stringResource(Res.string.connections_download_speed),
                    speed = "↓ ${ConnectionFormatters.formatSpeed(if (completed) 0L else item.downloadSpeedBps)}",
                    total = stringResource(Res.string.connections_total_download, ConnectionFormatters.formatBytes(item.downloadBytes)),
                    accentColor = connectionSpeedDownColor(),
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val appValue = buildString {
                    append(item.appLabel)
                    if (item.packageName.isNotEmpty() && item.packageName != item.appLabel) {
                        append(" (").append(item.packageName).append(")")
                    }
                    if (item.uid > 0) {
                        append(" · UID ").append(item.uid)
                    }
                }
                DetailRow(
                    label = stringResource(Res.string.connections_field_status),
                    value = stringResource(
                        if (completed) Res.string.connections_status_completed else Res.string.connections_status_active
                    ),
                )
                val startDisplay = ConnectionFormatters.formatShortTime(item.startTime)
                if (startDisplay.isNotEmpty()) {
                    DetailRow(
                        label = stringResource(Res.string.connections_field_start_time),
                        value = startDisplay,
                    )
                }
                if (completed) {
                    val completedDisplay = item.completedTime.ifEmpty { startDisplay }
                    if (completedDisplay.isNotEmpty()) {
                        DetailRow(
                            label = stringResource(Res.string.connections_field_completed_time),
                            value = completedDisplay,
                        )
                    }
                }
                DetailRow(label = stringResource(Res.string.connections_field_app), value = appValue)
                val detailGeoRevision = IpGeoCache.revision
                val detailIpLocation = remember(item.destinationIp, detailGeoRevision) {
                    if (item.destinationIp.isNotEmpty()) IpGeoCache.cachedLocation(item.destinationIp) else ""
                }
                DetailRow(
                    label = stringResource(Res.string.connections_field_target),
                    value = "${item.targetDisplay} (${item.network})",
                )
                if (item.destinationIp.isNotEmpty() && detailIpLocation.isNotEmpty()) {
                    val ipGeoValue = if (item.host.isNotEmpty() && item.host != item.destinationIp) {
                        "${item.destinationIp} · $detailIpLocation"
                    } else {
                        detailIpLocation
                    }
                    DetailRow(
                        label = stringResource(Res.string.connections_field_ip_location),
                        value = ipGeoValue,
                    )
                }
                val (routeLabel, _) = routeBadgeInfo(item)
                DetailRow(label = stringResource(Res.string.connections_field_outbound), value = routeLabel)
                if (item.chainDisplay.isNotEmpty()) {
                    DetailRow(
                        label = stringResource(Res.string.connections_field_node_chain),
                        value = item.chainDisplay,
                    )
                }
                DetailRow(
                    label = stringResource(Res.string.connections_field_rule),
                    value = item.ruleDisplay.ifBlank { stringResource(Res.string.connections_rule_default_outbound) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppDialogButton(
                    text = stringResource(Res.string.connections_create_rule),
                    modifier = Modifier.weight(1f),
                    role = DialogActionRole.Primary,
                    onClick = { onCreateRule(item) },
                )
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
internal fun QuickRuleDialog(
    item: NetworkConnectionItem?,
    saving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (target: RuleTarget, field: RuleField, value: String) -> Unit,
) {
    val options = remember(item) {
        item?.let(ConnectionFormatters::buildQuickRuleOptions).orEmpty()
    }
    var selectedTarget by remember(item) {
        mutableStateOf(
            if (item?.routeKind == ConnectionRouteKind.NODE) RuleTarget.Direct else RuleTarget.Proxy
        )
    }
    var selectedOptionIndex by remember(item) { mutableIntStateOf(0) }

    LaunchedEffect(options) {
        if (selectedOptionIndex !in options.indices) selectedOptionIndex = 0
    }

    AppDialog(
        show = item != null,
        title = stringResource(Res.string.connections_quick_rule_title),
        onDismissRequest = { if (!saving) onDismiss() },
    ) {
        if (item == null) return@AppDialog
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ConnectionAppIcon(
                    iconKey = item.iconKey,
                    packageName = item.packageName,
                    appLabel = item.appLabel,
                    size = 34.dp,
                )
                Text(
                    text = "${item.appLabel} · ${item.targetDisplay}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (options.isEmpty()) {
                Text(
                    text = stringResource(Res.string.connections_quick_rule_unavailable),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss,
                )
                return@AppDialog
            }

            Text(
                text = stringResource(Res.string.connections_quick_rule_action),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RuleTargetChoice(
                    label = stringResource(Res.string.connections_quick_rule_proxy),
                    selected = selectedTarget == RuleTarget.Proxy,
                    enabled = !saving,
                    onClick = { selectedTarget = RuleTarget.Proxy },
                    modifier = Modifier.weight(1f),
                )
                RuleTargetChoice(
                    label = stringResource(Res.string.connections_quick_rule_direct),
                    selected = selectedTarget == RuleTarget.Direct,
                    enabled = !saving,
                    onClick = { selectedTarget = RuleTarget.Direct },
                    modifier = Modifier.weight(1f),
                )
                RuleTargetChoice(
                    label = stringResource(Res.string.connections_quick_rule_block),
                    selected = selectedTarget == RuleTarget.Block,
                    enabled = !saving,
                    onClick = { selectedTarget = RuleTarget.Block },
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = stringResource(Res.string.connections_quick_rule_match),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEachIndexed { index, option ->
                    val selected = index == selectedOptionIndex
                    val borderColor = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
                    }
                    val bgColor = if (selected) {
                        MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                    } else {
                        MiuixTheme.colorScheme.surfaceContainer
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor)
                            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                            .clickable(enabled = !saving) { selectedOptionIndex = index }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        val quickGeoRevision = IpGeoCache.revision
                        val quickIpLocation = remember(item.destinationIp, quickGeoRevision) {
                            if (item.destinationIp.isNotEmpty()) IpGeoCache.cachedLocation(item.destinationIp) else ""
                        }
                        val fieldTitle = if (option.field == RuleField.IpCidr && quickIpLocation.isNotEmpty()) {
                            "${ruleFieldLabel(option.field)} · $quickIpLocation"
                        } else {
                            ruleFieldLabel(option.field)
                        }
                        Text(
                            text = fieldTitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                        Text(
                            text = option.value,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    modifier = Modifier.weight(1f),
                    enabled = !saving,
                    onClick = onDismiss,
                )
                AppDialogButton(
                    text = stringResource(
                        if (saving) Res.string.connections_quick_rule_saving else Res.string.connections_quick_rule_save
                    ),
                    modifier = Modifier.weight(1f),
                    role = DialogActionRole.Primary,
                    enabled = !saving,
                    onClick = {
                        val chosen = options.getOrNull(selectedOptionIndex) ?: return@AppDialogButton
                        onConfirm(selectedTarget, chosen.field, chosen.value)
                    },
                )
            }
        }
    }
}

@Composable
private fun RuleTargetChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun SpeedStatTile(
    label: String,
    speed: String,
    total: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = speed,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = total,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun routeBadgeInfo(item: NetworkConnectionItem): Pair<String, ConnectionBadgeTone> =
    when (item.routeKind) {
        ConnectionRouteKind.NODE -> {
            val label = stringResource(
                if (item.isDefaultRule) Res.string.connections_route_default_node else Res.string.connections_route_node
            )
            label to ConnectionBadgeTone.PRIMARY
        }
        ConnectionRouteKind.DIRECT -> {
            val label = stringResource(
                if (item.isDefaultRule) Res.string.connections_route_default_direct else Res.string.connections_route_direct
            )
            label to ConnectionBadgeTone.SUCCESS
        }
        ConnectionRouteKind.BLOCK -> stringResource(Res.string.connections_route_block) to ConnectionBadgeTone.ERROR
        ConnectionRouteKind.DEFAULT -> stringResource(Res.string.connections_route_default) to ConnectionBadgeTone.NEUTRAL
    }

@Composable
private fun ruleFieldLabel(field: RuleField): String = when (field) {
    RuleField.DomainSuffix -> stringResource(Res.string.connections_quick_rule_domain_suffix)
    RuleField.Domain -> stringResource(Res.string.connections_quick_rule_domain)
    RuleField.PackageName -> stringResource(Res.string.connections_quick_rule_package)
    RuleField.IpCidr -> stringResource(Res.string.connections_quick_rule_ip)
    else -> field.key
}

@Composable
private fun connectionSpeedDownColor(): Color =
    if (isInDarkTheme()) Color(0xFF81C784) else Color(0xFF2E7D32)

private enum class ConnectionBadgeTone {
    SUCCESS, WARNING, ERROR, NEUTRAL, PRIMARY
}

@Composable
private fun ConnectionBadge(text: String, tone: ConnectionBadgeTone) {
    val isDark = isInDarkTheme()
    val (bg, fg) = when (tone) {
        ConnectionBadgeTone.SUCCESS -> if (isDark) {
            Color(0xFF1B5E20).copy(alpha = 0.3f) to Color(0xFF81C784)
        } else {
            Color(0xFFE8F5E9) to Color(0xFF2E7D32)
        }
        ConnectionBadgeTone.WARNING -> if (isDark) {
            Color(0xFFE65100).copy(alpha = 0.3f) to Color(0xFFFFB74D)
        } else {
            Color(0xFFFFF3E0) to Color(0xFFE65100)
        }
        ConnectionBadgeTone.ERROR -> if (isDark) {
            Color(0xFFB71C1C).copy(alpha = 0.3f) to Color(0xFFE57373)
        } else {
            Color(0xFFFFEBEE) to Color(0xFFC62828)
        }
        ConnectionBadgeTone.NEUTRAL -> MiuixTheme.colorScheme.run {
            onSurface.copy(alpha = 0.08f) to onSurfaceVariantSummary
        }
        ConnectionBadgeTone.PRIMARY -> MiuixTheme.colorScheme.primary.let { color ->
            color.copy(alpha = if (isDark) 0.3f else 0.12f) to color
        }
    }
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ConnectionAppIcon(
    iconKey: String,
    packageName: String = "",
    appLabel: String,
    size: Dp = 36.dp,
) {
    val iconRevision = AppIconCache.revision
    val bitmap = remember(iconKey, packageName, iconRevision) {
        (if (iconKey.isNotEmpty()) AppIconCache.cachedIcon(iconKey) else null)
            ?: if (packageName.isNotEmpty()) AppIconCache.cachedIcon(AppIconCache.localKey(packageName)) else null
    }
    val shape = RoundedCornerShape(10.dp)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = appLabel,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(MiuixTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.GlobalVpn.toImageVector(),
                contentDescription = appLabel,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}
