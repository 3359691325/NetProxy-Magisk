package com.fanjv.netproxy.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import com.fanjv.netproxy.feature.theme.presentation.GlassBlurStyle
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop

@Immutable
data class GlassNavConfig(
    val style: GlassBlurStyle = GlassBlurStyle.LIQUID,
    val intensity: Float = 1.0f,
)

internal class LiquidGlassBackdropState(
    val layer: GraphicsLayer,
    val rootOffset: () -> Offset,
)

internal val LocalGlassNavConfig = staticCompositionLocalOf { GlassNavConfig() }
internal val LocalLiquidGlassBackdrop = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }

internal expect fun platformSupportsLiquidGlassLens(): Boolean

@Composable
internal expect fun PlatformLiquidGlassNavBar(
    items: List<NavigationItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    glassConfig: GlassNavConfig,
    modifier: Modifier,
)
