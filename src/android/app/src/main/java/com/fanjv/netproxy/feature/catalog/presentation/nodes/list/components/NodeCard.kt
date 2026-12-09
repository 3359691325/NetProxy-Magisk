package com.fanjv.netproxy.feature.catalog.presentation.nodes.list.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.R
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.theme.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** 单个节点卡片：带选中高亮描边、协议胶囊与彩色延迟标签。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NodeCard(
    title: String,
    protocol: String,
    latency: String? = null,
    selected: Boolean,
    enabled: Boolean,
    itemSize: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val isDark = isInDarkTheme()
    val cornerRadius = when (itemSize) {
        1 -> 14.dp
        2 -> 10.dp
        else -> 18.dp
    }
    val innerPadding = when (itemSize) {
        1 -> PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        2 -> PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        else -> PaddingValues(horizontal = 14.dp, vertical = 13.dp)
    }
    val titleFontSize = when (itemSize) {
        1 -> 13
        2 -> 12
        else -> 14
    }
    val detailFontSize = when (itemSize) {
        1 -> 10
        2 -> 9
        else -> 11
    }
    val lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None
    )
    val titleStyle = MiuixTheme.textStyles.body1.copy(
        fontSize = titleFontSize.sp,
        lineHeight = (titleFontSize + 6).sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = lineHeightStyle
    )
    val detailStyle = MiuixTheme.textStyles.body2.copy(
        fontSize = detailFontSize.sp,
        lineHeight = (detailFontSize + 4).sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = lineHeightStyle
    )
    val density = LocalDensity.current
    val titleHeight = with(density) { titleStyle.lineHeight.toDp() }
    val badgeRowHeight = if (itemSize == 2) 18.dp else 21.dp
    val shape = RoundedCornerShape(cornerRadius)
    val borderColor = if (selected) {
        colorScheme.primary.copy(alpha = if (isDark) 0.72f else 0.55f)
    } else {
        colorScheme.outline.copy(alpha = if (isDark) 0.16f else 0.12f)
    }

    AppContentCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .border(width = if (selected) 1.5.dp else 0.75.dp, color = borderColor, shape = shape),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        selected = selected,
        onClick = if (enabled) onClick else null,
        onLongPress = onLongClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(titleHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    color = if (selected) colorScheme.primary else colorScheme.onSurface,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(if (itemSize == 2) 16.dp else 18.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary.copy(alpha = if (isDark) 0.28f else 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                            contentDescription = null,
                            modifier = Modifier.size(if (itemSize == 2) 10.dp else 12.dp),
                            tint = colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (itemSize == 0) 9.dp else if (itemSize == 1) 6.dp else 4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(badgeRowHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (protocol.isNotBlank()) {
                    val protoBg = if (selected) {
                        colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.12f)
                    } else {
                        colorScheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f)
                    }
                    val protoFg = if (selected) colorScheme.primary else colorScheme.onSurfaceVariantSummary
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .background(protoBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = protocol,
                            color = protoFg,
                            style = detailStyle.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (latency != null) {
                    val fg = latencyColor(latency)
                    val bg = fg.copy(alpha = if (isDark) 0.20f else 0.11f)
                    Box(
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(bg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = latencyLabel(latency),
                            color = fg,
                            style = detailStyle.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun latencyLabel(value: String): String = when (value) {
    "testing..." -> stringResource(R.string.latency_testing)
    "failed" -> stringResource(R.string.latency_failed)
    "timeout" -> stringResource(R.string.latency_timeout)
    else -> "$value ms"
}

@Composable
private fun latencyColor(value: String): Color = when (value) {
    "testing..." -> colorScheme.primary
    "failed", "timeout" -> if (MiuixTheme.isDynamicColor) colorScheme.error else Color(0xFFE53935)
    else -> when (value.toIntOrNull() ?: Int.MAX_VALUE) {
        in 0..799 -> Color(0xFF2E9E4F)
        in 800..1499 -> Color(0xFFDF8B14)
        else -> if (MiuixTheme.isDynamicColor) colorScheme.error else Color(0xFFE53935)
    }
}
