package com.fanjv.netproxy.core.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun elevatedCardFill(): Color = if (colorScheme.background.luminance() < 0.5f) {
    colorScheme.surfaceContainer
} else {
    Color.White
}

@Composable
internal fun AppContentCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val radius = cornerRadius + 6.dp
    val isDark = colorScheme.background.luminance() < 0.5f
    val surface = elevatedCardFill()
    val fill = if (selected) colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.10f).compositeOver(surface) else surface
    val rim = if (selected) colorScheme.primary.copy(alpha = 0.52f) else contentCardRim()
    val shape = RoundedCornerShape(radius)
    Card(
        modifier = modifier
            .then(
                if (!isDark) {
                    Modifier.shadow(
                        elevation = 2.dp,
                        shape = shape,
                        ambientColor = Color(0x14000000),
                        spotColor = Color(0x12000000),
                    )
                } else {
                    Modifier
                }
            )
            .border(
                width = if (selected) 1.dp else 0.6.dp,
                color = rim,
                shape = shape,
            ),
        cornerRadius = radius,
        insideMargin = insideMargin,
        colors = CardDefaults.defaultColors(color = fill),
        pressFeedbackType = if (onClick != null || onLongPress != null) PressFeedbackType.Sink else PressFeedbackType.None,
        showIndication = true,
        onClick = onClick,
        onLongPress = onLongPress,
        content = content,
    )
}

@Composable
internal fun contentCardRim(): Color = if (colorScheme.background.luminance() < 0.5f) {
    Color.White.copy(alpha = 0.12f)
} else {
    Color(0x0F000000)
}

internal fun Modifier.contentCardSegmentRim(radius: Dp, first: Boolean, last: Boolean, color: Color): Modifier =
    drawWithCache {
        val width = 0.5.dp.toPx()
        val inset = width / 2
        val corner = CornerRadius((radius.toPx() - inset).coerceAtLeast(0f))
        val path = Path().apply {
            addRoundRect(RoundRect(
                left = inset,
                top = if (first) inset else -width,
                right = size.width - inset,
                bottom = if (last) size.height - inset else size.height + width,
                topLeftCornerRadius = if (first) corner else CornerRadius.Zero,
                topRightCornerRadius = if (first) corner else CornerRadius.Zero,
                bottomLeftCornerRadius = if (last) corner else CornerRadius.Zero,
                bottomRightCornerRadius = if (last) corner else CornerRadius.Zero,
            ))
        }
        onDrawWithContent {
            drawContent()
            // Open edges only draw the sides, so consecutive lazy rows have no outer horizontal seam.
            if (size.width > width && size.height > width) {
                clipRect { drawPath(path, color, style = Stroke(width)) }
            }
        }
    }
