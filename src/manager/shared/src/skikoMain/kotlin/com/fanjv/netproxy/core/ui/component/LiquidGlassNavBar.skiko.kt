package com.fanjv.netproxy.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.fanjv.netproxy.feature.theme.presentation.GlassBlurStyle
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem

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
