package com.fanjv.netproxy.feature.proxy.presentation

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.platformNoFontPadding
import com.fanjv.netproxy.core.ui.theme.isInDarkTheme
import com.fanjv.netproxy.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** 单个节点卡片，带选中态质感层次、协议徽标与延迟色块。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PolicyNodeCard(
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
        1 -> 12.dp
        2 -> 10.dp
        else -> 14.dp
    }
    val cardRadius = cornerRadius + 4.dp
    val innerHorizontalPadding = when (itemSize) {
        1 -> 11.dp
        2 -> 9.dp
        else -> 13.dp
    }
    val innerVerticalPadding = when (itemSize) {
        1 -> 10.dp
        2 -> 8.dp
        else -> 12.dp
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
        platformStyle = platformNoFontPadding(),
        lineHeightStyle = lineHeightStyle
    )
    val detailStyle = MiuixTheme.textStyles.body2.copy(
        fontSize = detailFontSize.sp,
        lineHeight = (detailFontSize + 4).sp,
        platformStyle = platformNoFontPadding(),
        lineHeightStyle = lineHeightStyle
    )
    val density = LocalDensity.current
    val titleHeight = with(density) { titleStyle.lineHeight.toDp() }
    val detailHeight = with(density) { (detailStyle.lineHeight.toDp() + 6.dp).coerceAtLeast(18.dp) }

    val selectedBorderModifier = if (selected) {
        Modifier.border(
            width = 1.5.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    colorScheme.primary.copy(alpha = if (isDark) 0.92f else 0.85f),
                    colorScheme.primary.copy(alpha = if (isDark) 0.48f else 0.42f),
                )
            ),
            shape = RoundedCornerShape(cardRadius)
        )
    } else {
        Modifier
    }

    val selectedSheenModifier = if (selected) {
        Modifier.background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.08f),
                    colorScheme.primary.copy(alpha = if (isDark) 0.03f else 0.01f),
                )
            )
        )
    } else {
        Modifier
    }

    AppContentCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(selectedBorderModifier)
            .semantics { this.selected = selected },
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        selected = selected,
        onClick = if (enabled) onClick else null,
        onLongPress = onLongClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(selectedSheenModifier)
                .padding(horizontal = innerHorizontalPadding, vertical = innerVerticalPadding)
        ) {
            // 内容槽独立于文字度量，避免中文、emoji 和测速状态改变卡片高度。
            Row(
                modifier = Modifier.height(titleHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(if (itemSize == 2) 11.dp else 14.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(colorScheme.primary)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    color = if (selected) colorScheme.primary else colorScheme.onSurface,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(if (itemSize == 2) 15.dp else 17.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                            contentDescription = null,
                            modifier = Modifier.size(if (itemSize == 2) 9.dp else 10.dp),
                            tint = colorScheme.onPrimary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(if (itemSize == 0) 9.dp else if (itemSize == 1) 6.dp else 4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(detailHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (protocol.isNotBlank()) {
                    val pillBg = if (selected) {
                        colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.12f)
                    } else {
                        colorScheme.onSurface.copy(alpha = if (isDark) 0.09f else 0.055f)
                    }
                    val pillText = if (selected) {
                        colorScheme.primary
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .background(pillBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = protocol,
                            color = pillText,
                            style = detailStyle.copy(
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (latency != null) {
                    val accent = latencyColor(latency)
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = if (isDark) 0.18f else 0.11f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = latencyLabel(latency),
                            color = accent,
                            style = detailStyle.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun latencyLabel(value: String): String = when (value) {
    "testing..." -> stringResource(Res.string.latency_testing)
    "failed" -> stringResource(Res.string.latency_failed)
    "timeout" -> stringResource(Res.string.latency_timeout)
    else -> "$value ms"
}

@Composable
private fun latencyColor(value: String): Color = when (value) {
    "testing..." -> colorScheme.primary
    "failed", "timeout" -> if (MiuixTheme.isDynamicColor) colorScheme.error else Color(0xFFEF4444)
    else -> when (value.toIntOrNull() ?: Int.MAX_VALUE) {
        in 0..150 -> Color(0xFF22C55E)
        in 151..350 -> Color(0xFFF59E0B)
        else -> if (MiuixTheme.isDynamicColor) colorScheme.error else Color(0xFFEF4444)
    }
}
