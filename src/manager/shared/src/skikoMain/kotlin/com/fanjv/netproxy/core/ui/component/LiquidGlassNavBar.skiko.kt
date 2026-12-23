package com.fanjv.netproxy.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fanjv.netproxy.feature.theme.presentation.GlassBlurStyle
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import kotlin.math.min

internal actual fun platformSupportsLiquidGlassLens(): Boolean = false

@Composable
internal actual fun PlatformLiquidGlassNavBar(
    items: List<NavigationItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    glassConfig: GlassNavConfig,
    modifier: Modifier,
) {
    val activeBackdrop = if (glassConfig.style == GlassBlurStyle.OFF) null else backdrop
    GlassNavigationBar(
        items = items.map { GlassNavigationItem(it.icon, it.label, it.label) },
        selectedIndex = selected,
        onSelect = onSelect,
        backdrop = activeBackdrop,
        modifier = modifier,
    )
}

@Composable
actual fun Modifier.liquidGlassSurface(
    cornerRadius: Dp,
    backdropState: LiquidGlassBackdropState?,
): Modifier {
    val glassConfig = LocalGlassNavConfig.current
    val surfaceColor = colorScheme.surface
    val primaryColor = colorScheme.primary
    val isDark = surfaceColor.luminance() < 0.5f
    val density = LocalDensity.current
    if (glassConfig.style == GlassBlurStyle.OFF) {
        val plainBg = surfaceColor.copy(alpha = 0.92f)
        val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
        return this.drawBehind {
            val r = min(with(density) { cornerRadius.toPx() }, min(size.width, size.height) / 2f)
            drawRoundRect(color = plainBg, cornerRadius = CornerRadius(r, r))
            val strokeW = with(density) { 0.75.dp.toPx() }
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(strokeW / 2f, strokeW / 2f),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = strokeW),
            )
        }
    }
    val veilColor = when (glassConfig.style) {
        GlassBlurStyle.TINTED -> primaryColor.copy(alpha = if (isDark) 0.14f else 0.10f)
        GlassBlurStyle.FROSTED -> Color.White.copy(alpha = if (isDark) 0.14f else 0.44f)
        GlassBlurStyle.CRYSTAL -> Color.White.copy(alpha = if (isDark) 0.06f else 0.24f)
        else -> Color.White.copy(alpha = if (isDark) 0.10f else 0.34f)
    }
    val rimBorderColor = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.65f)
    return this.drawBehind {
        val r = min(with(density) { cornerRadius.toPx() }, min(size.width, size.height) / 2f)
        drawRoundRect(color = veilColor, cornerRadius = CornerRadius(r, r))
        val strokeW = with(density) { 0.75.dp.toPx() }
        drawRoundRect(
            color = rimBorderColor,
            topLeft = Offset(strokeW / 2f, strokeW / 2f),
            size = Size(size.width - strokeW, size.height - strokeW),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokeW),
        )
    }
}
