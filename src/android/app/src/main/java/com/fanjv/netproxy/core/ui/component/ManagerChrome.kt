package com.fanjv.netproxy.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.layout.DialogDefaults
import com.fanjv.netproxy.core.ui.theme.GlassBlurStyle
import com.fanjv.netproxy.core.ui.theme.LocalGlassBlurStyle
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import top.yukonga.miuix.kmp.utils.overScrollVertical


@Composable
internal fun AppDialogButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, role: DialogActionRole = DialogActionRole.Normal,
) {
    GlassDialogButton(
        onClick, modifier, enabled = enabled,
        role = when (role) {
            DialogActionRole.Normal -> GlassDialogButtonRole.Normal
            DialogActionRole.Primary -> GlassDialogButtonRole.Primary
            DialogActionRole.Destructive -> GlassDialogButtonRole.Destructive
        },
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, style = textStyles.button, textAlign = TextAlign.Center)
    }
}

internal fun Modifier.appBarOverscroll(scroll: ScrollBehavior) =
    overScrollVertical(onOffsetChanged = { scroll.state.overscrollOffset = it })

@Composable
internal fun ManagerDropdown(
    title: String, items: List<String>, selectedIndex: Int, enabled: Boolean, modifier: Modifier,
    startAction: (@Composable () -> Unit)?, insideMargin: PaddingValues, onSelectedIndexChange: (Int) -> Unit,
) {
    GlassDropdownPreference(title = title, items = items, selectedIndex = selectedIndex,
        enabled = enabled, modifier = modifier, startAction = startAction, insideMargin = insideMargin,
        backdrop = glassBackdrop(LocalManagerBackdrop.current), onSelectedIndexChange = onSelectedIndexChange)
}

@Composable
internal fun AppBarButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    // Upstream has no enabled parameter; keep the operation guard without replacing its surface.
    GlassIconButton(
        onClick = { if (enabled) onClick() },
        backdrop = glassBackdrop(LocalBarBackdrop.current),
        modifier = if (enabled) Modifier else Modifier.semantics { disabled() },
        content = content,
    )
}

@Composable
internal fun ManagerNavigationBar(items: List<NavigationItem>, selected: Int, onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?, modifier: Modifier) {
    val blurStyle = LocalGlassBlurStyle.current
    val scene = if (blurStyle == GlassBlurStyle.Off) null else glassBackdrop(backdrop)
    val isDark = colorScheme.background.luminance() < 0.5f
    val barAlpha = when (blurStyle) {
        GlassBlurStyle.Crystal -> 0.72f
        GlassBlurStyle.Liquid -> 0.88f
        else -> 1f
    }
    val barMaterial = when (blurStyle) {
        GlassBlurStyle.Liquid -> GlassMaterial(
            blurRadius = 28.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x30000000) else Color(0x18FFFFFF),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x40FFFFFF) else Color(0x70FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Crystal -> GlassMaterial(
            blurRadius = 12.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x1C000000) else Color(0x12FFFFFF),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x28FFFFFF) else Color(0x45FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Frosted -> GlassMaterial(
            blurRadius = 56.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x66121216) else Color(0x88F6F6FA),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x44808088) else Color(0x80FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Tinted -> GlassMaterial(
            blurRadius = 32.dp,
            first = GlassColorLayer(
                colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.16f),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x440B0B10) else Color(0x66FFFFFF),
                GlassColorBlendMode.SrcOver,
            ),
        )
        GlassBlurStyle.Off -> null
    }
    val rimBrush = when (blurStyle) {
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            listOf(
                colorScheme.primary.copy(alpha = if (isDark) 0.65f else 0.45f),
                colorScheme.primary.copy(alpha = 0.16f),
                Color.White.copy(alpha = if (isDark) 0.30f else 0.55f),
            )
        )
        GlassBlurStyle.Off -> Brush.verticalGradient(
            listOf(
                colorScheme.onSurface.copy(alpha = 0.14f),
                colorScheme.onSurface.copy(alpha = 0.06f),
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.46f else 0.85f),
                Color.White.copy(alpha = if (isDark) 0.10f else 0.28f),
                Color.White.copy(alpha = if (isDark) 0.26f else 0.60f),
            )
        )
    }
    val indicatorAlpha = when (blurStyle) {
        GlassBlurStyle.Tinted -> if (isDark) 0.30f else 0.20f
        GlassBlurStyle.Crystal -> if (isDark) 0.20f else 0.14f
        else -> if (isDark) 0.22f else 0.14f
    }
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassNavigationBar(
            items.map { GlassNavigationItem(chromeIcon(it.icon), it.label, it.label) },
            selected,
            onSelect,
            backdrop = scene,
            alpha = barAlpha,
            material = barMaterial,
            height = 60.dp,
            selectedColor = colorScheme.primary,
            unselectedColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.78f else 0.70f),
            indicatorColor = colorScheme.primary.copy(alpha = indicatorAlpha),
            indicatorPressedColor = colorScheme.primary.copy(alpha = (indicatorAlpha + 0.14f).coerceAtMost(0.45f)),
            modifier = Modifier
                .padding(horizontal = if (maxWidth < 360.dp) 14.dp else 18.dp)
                .widthIn(max = 420.dp)
                .border(width = 1.dp, brush = rimBrush, shape = CircleShape),
        )
    }
}

@Composable
internal fun ManagerAppBar(
    title: String, backdrop: LayerBackdrop?, compact: Boolean,
    modifier: Modifier, color: Color, titleColor: Color, subtitle: String, subtitleColor: Color,
    scrollBehavior: ScrollBehavior?, navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit, bottomContent: @Composable () -> Unit,
    contentOffset: (() -> Float)? = null,
) {
    val state = scrollBehavior?.state
    val scrolled by remember(state, contentOffset) {
        derivedStateOf {
            contentOffset?.invoke()?.let { it < 0f }
                ?: (state == null || minOf(state.contentOffset, state.heightOffset) < 0f)
        }
    }
    GlassTopAppBar(
        title = title, isContentScrolled = scrolled, modifier = modifier,
        expandable = !compact,
        backdrop = if (LocalGlassBlurStyle.current == GlassBlurStyle.Off) null else glassBackdrop(backdrop),
        largeTitle = if (compact) "" else title,
        subtitle = subtitle, scrollBehavior = scrollBehavior, titleAlpha = { titleColor.alpha },
        progressiveBlur = LocalGlassBlurStyle.current != GlassBlurStyle.Off && backdrop != null && Build.VERSION.SDK_INT >= 33,
        navigationIcon = navigationIcon,
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        },
        bottomContent = bottomContent)
}

@Composable
internal fun ManagerDialog(show: Boolean, title: String?, summary: String?, onDismissRequest: (() -> Unit)?,
    onDismissFinished: (() -> Unit)?, insideMargin: DpSize?, content: @Composable () -> Unit) {
    GlassDialog(onDismissRequest = { onDismissRequest?.invoke() }, show = show,
        backdrop = glassBackdrop(LocalManagerBackdrop.current), title = title, summary = summary,
        onDismissFinished = onDismissFinished, insideMargin = insideMargin ?: DialogDefaults.insideMargin,
        content = content)
}

@Composable
internal fun ManagerSheet(
    show: Boolean, title: String?, onDismissRequest: () -> Unit, allowDismiss: Boolean,
    onDismissFinished: (() -> Unit)?, startAction: (@Composable () -> Unit)?, endAction: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    GlassBottomSheet(
        onDismissRequest = onDismissRequest,
        show = show,
        backdrop = glassBackdrop(LocalManagerBackdrop.current),
        title = title,
        allowDismiss = allowDismiss,
        onDismissFinished = onDismissFinished,
        startAction = startAction,
        endAction = endAction,
        modifier = Modifier.windowInsetsPadding(
            WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ),
    ) {
        // Keep the glass behind the gesture bar, but keep the sheet's controls above it.
        Box(Modifier.navigationBarsPadding()) { content() }
    }
}

@Composable
internal fun AppSheetMoreMenu(entry: DropdownEntry, description: String) {
    val expanded = remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val icon = MiuixIcons.Symbol.More.toImageVector()
    val backdrop = glassBackdrop(LocalManagerBackdrop.current)
    GlassIconButton(
        onClick = { expanded.value = !expanded.value },
        modifier = Modifier.glassPopupAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2, floating = true),
    ) {
        Icon(icon, description, Modifier.glassPopupAnchorContent(anchor), tint = colorScheme.onSurface)
    }
    // The sheet header only has button-sized bounds. Host the popup outside those bounds.
    PopupLayout(visible = expanded, enableWindowDim = false, enableBackHandler = false) {
        Box(Modifier.fillMaxSize()) {
            GlassIconDropdownMenu(
                show = expanded.value, onDismissRequest = { expanded.value = false }, anchor = anchor,
                anchorContent = { Icon(icon, null, tint = colorScheme.onSurface) },
                entries = listOf(entry), backdrop = backdrop,
            )
        }
    }
}

@Composable
internal fun ManagerMenu(entries: List<DropdownEntry>, description: String, page: @Composable (@Composable () -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val scene = rememberBlurBackdrop()
    Box(Modifier.fillMaxSize()) {
        // Record the page and its anchor, never the popup that samples that recording.
        Box(Modifier.fillMaxSize().then(if (scene == null) Modifier else Modifier.layerBackdrop(scene))) {
            page {
                GlassIconButton(onClick = { expanded = !expanded },
                    modifier = Modifier.glassPopupAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2, floating = true)) {
                    Icon(MiuixIcons.Symbol.More.toImageVector(), description, Modifier.glassPopupAnchorContent(anchor), tint = colorScheme.onSurface)
                }
            }
        }
        GlassIconDropdownMenu(show = expanded, onDismissRequest = { expanded = false }, anchor = anchor,
            anchorContent = { Icon(MiuixIcons.Symbol.More.toImageVector(), null, tint = colorScheme.onSurface) },
            entries = entries, backdrop = glassBackdrop(scene),
            collapseOnSelection = true)
    }
}


private fun glassBackdrop(backdrop: LayerBackdrop?): LayerBackdrop? = backdrop?.takeIf { Build.VERSION.SDK_INT >= 33 }
