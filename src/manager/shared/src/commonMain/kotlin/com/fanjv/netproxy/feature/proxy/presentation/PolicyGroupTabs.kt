package com.fanjv.netproxy.feature.proxy.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.fanjv.netproxy.core.ui.component.liquidGlassSurface
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PolicyGroupTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return

    val selectedTab = selectedIndex.coerceIn(labels.indices)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedTab)
    LaunchedEffect(listState, selectedTab, labels[selectedTab]) {
        // A bring-into-view request here also moves the main pager when it precomposes this page.
        val layout = listState.layoutInfo
        val tab = layout.visibleItemsInfo.firstOrNull { it.index == selectedTab }
        if (tab == null) {
            listState.animateScrollToItem(selectedTab)
        } else {
            val delta = when {
                tab.offset < layout.viewportStartOffset -> tab.offset - layout.viewportStartOffset
                tab.offset + tab.size > layout.viewportEndOffset -> tab.offset + tab.size - layout.viewportEndOffset
                else -> 0
            }
            if (delta != 0) listState.animateScrollBy(delta.toFloat())
        }
    }

    val defaults = GlassSegmentedTabRowDefaults
    val shape = defaults.shape()
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val activePillColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.46f)

    // 通透液态玻璃轨道（不叠加不透明灰底），标签与选中态胶囊在玻璃表面平滑滑动。
    BoxWithConstraints(
        modifier.fillMaxWidth().height(defaults.Height).clip(shape)
            .liquidGlassSurface(cornerRadius = 999.dp).padding(defaults.TrackPadding),
    ) {
        val viewportWidth = maxWidth
        val equalShare = (viewportWidth - defaults.TabGap * (labels.size - 1)) / labels.size
        val minTabWidth = maxOf(72.dp, equalShare).coerceAtMost(viewportWidth)
        val tabShape = defaults.shape(defaults.Height - defaults.TrackPadding * 2)
        LazyRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(defaults.TabGap, Alignment.CenterHorizontally),
        ) {
            itemsIndexed(labels) { index, label ->
                val active = index == selectedTab
                Box(
                    modifier = Modifier
                        .widthIn(min = minTabWidth, max = viewportWidth)
                        .fillMaxHeight()
                        .clip(tabShape)
                        .then(if (active) Modifier.background(activePillColor) else Modifier)
                        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                        .padding(horizontal = defaults.TabPaddingHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (active) MiuixTheme.textStyles.subtitle else MiuixTheme.textStyles.body2,
                        color = if (active) colors.primary else colors.onSurface.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
