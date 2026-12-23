package com.fanjv.netproxy.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fanjv.netproxy.feature.theme.presentation.GlassBlurStyle
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Immutable
data class GlassNavConfig(
    val style: GlassBlurStyle = GlassBlurStyle.LIQUID,
    val intensity: Float = 1.0f,
)

class LiquidGlassBackdropState(
    val layer: GraphicsLayer,
    val rootOffset: () -> Offset,
    internal val updateRootOffset: (Offset) -> Unit = {},
)

internal val LocalGlassNavConfig = staticCompositionLocalOf { GlassNavConfig() }
internal val LocalLiquidGlassBackdrop = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }
internal val LocalBarLiquidGlassBackdrop = staticCompositionLocalOf<LiquidGlassBackdropState?> { null }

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

/**
 * 通用通透苹果液态玻璃表面修饰符（绝不在玻璃下方叠加不透明灰底）。
 * Android 13+ 上有背景捕获层时使用 AGSL 光学透镜实时折射；否则使用通透微光与 0.75dp 玻璃高光描边。
 */
@Composable
expect fun Modifier.liquidGlassSurface(
    cornerRadius: Dp = 20.dp,
    backdropState: LiquidGlassBackdropState? = null,
): Modifier

/** 为页面内容层创建独立的液态玻璃背景捕获状态（仅在支持光学透镜的平台上分配 GraphicsLayer）。 */
@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdropState? {
    if (!platformSupportsLiquidGlassLens()) return null
    val layer = rememberGraphicsLayer()
    var offset by remember { mutableStateOf(Offset.Zero) }
    return remember(layer) {
        LiquidGlassBackdropState(
            layer = layer,
            rootOffset = { offset },
            updateRootOffset = { offset = it },
        )
    }
}

/** 将滚动正文捕获到 [backdropState]，供上方悬浮顶栏按钮、分段胶囊等组件做实时液态玻璃折射。 */
@Composable
fun Modifier.captureLiquidGlassBackdrop(backdropState: LiquidGlassBackdropState?): Modifier {
    if (backdropState == null) return this
    val pageSurface = colorScheme.surface
    return this
        .onGloballyPositioned { coords -> backdropState.updateRootOffset(coords.positionInRoot()) }
        .drawWithContent {
            backdropState.layer.record {
                drawRect(pageSurface)
                this@drawWithContent.drawContent()
            }
            drawLayer(backdropState.layer)
        }
}

/** 通透液态玻璃分段切换胶囊（无灰底），用于日志/连接等顶部多页签切换。 */
@Composable
fun LiquidGlassSegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val safeSelected = selectedIndex.coerceIn(tabs.indices)
    val isDark = colorScheme.surface.luminance() < 0.5f
    val activePillColor = if (isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.46f)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .liquidGlassSurface(cornerRadius = 999.dp)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            val active = index == safeSelected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .then(if (active) Modifier.background(activePillColor) else Modifier)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = if (active) MiuixTheme.textStyles.subtitle else MiuixTheme.textStyles.body2,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) colorScheme.primary else colorScheme.onSurface.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
