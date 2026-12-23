package com.fanjv.netproxy.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import com.fanjv.netproxy.core.ui.component.LiquidGlassBackdropState
import com.fanjv.netproxy.core.ui.component.LocalLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.component.LocalManagerWindow
import com.fanjv.netproxy.core.ui.component.ManagerNavigationBar
import com.fanjv.netproxy.core.ui.component.ManagerReadablePane
import com.fanjv.netproxy.core.ui.component.ManagerWindow
import com.fanjv.netproxy.core.ui.component.platformSupportsLiquidGlassLens
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun ManagerHomePager(
    destinations: List<AppDestination>,
    state: MainPagerState,
    page: @Composable (AppDestination, Dp, Boolean) -> Unit,
) {
    val compact = LocalManagerWindow.current == ManagerWindow.Compact
    ManagerHomeScaffold(destinations, state.selectedPage, { state.animateToPage(it) }) { modifier, bottomPadding ->
        HorizontalPager(
            state = state.pagerState,
            key = { destinations[it] },
            beyondViewportPageCount = 1,
            userScrollEnabled = compact && destinations.size > 1,
            modifier = modifier,
        ) { index ->
            val destination = destinations[index]
            ManagerReadablePane { page(destination, bottomPadding, state.selectedPage == index) }
        }
    }
}

@Composable
internal fun ManagerHomeScaffold(
    destinations: List<AppDestination>,
    selected: Int,
    onSelect: (Int) -> Unit,
    content: @Composable (Modifier, Dp) -> Unit,
) {
    val compact = LocalManagerWindow.current == ManagerWindow.Compact
    val pageSurface = colorScheme.surface
    val backdrop = if (compact) rememberBlurBackdrop() else null
    val useLensCapture = compact && platformSupportsLiquidGlassLens()
    val captureLayer = if (useLensCapture) rememberGraphicsLayer() else null
    var contentRootOffset by remember { mutableStateOf(Offset.Zero) }
    val lensState = remember(captureLayer) {
        captureLayer?.let { LiquidGlassBackdropState(layer = it, rootOffset = { contentRootOffset }) }
    }

    CompositionLocalProvider(LocalLiquidGlassBackdrop provides lensState) {
        Scaffold(bottomBar = {
            if (compact) {
                val items = destinations.map { NavigationItem(stringResource(it.labelRes), it.icon) }
                ManagerNavigationBar(items, selected, onSelect, backdrop, Modifier)
            }
        }) { insets ->
            val lensModifier = if (captureLayer != null) {
                Modifier
                    .onGloballyPositioned { coords -> contentRootOffset = coords.positionInRoot() }
                    .drawWithContent {
                        captureLayer.record {
                            drawRect(pageSurface)
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(captureLayer)
                    }
            } else {
                Modifier
            }
            val contentModifier = Modifier
                .fillMaxSize()
                .then(lensModifier)
                .then(if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop))
            content(contentModifier, insets.calculateBottomPadding())
        }
    }
}
