package com.fanjv.netproxy.core.ui.component

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.fanjv.netproxy.core.ui.theme.GlassBlurStyle
import com.fanjv.netproxy.core.ui.theme.LocalGlassBlurIntensity
import com.fanjv.netproxy.core.ui.theme.LocalGlassBlurStyle
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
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
internal fun ManagerNavigationBar(
    items: List<NavigationItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier,
) {
    val blurStyle = LocalGlassBlurStyle.current
    val blurIntensity = LocalGlassBlurIntensity.current.coerceIn(0f, 1f)
    val scene = if (blurStyle == GlassBlurStyle.Off) null else glassBackdrop(backdrop)
    val isDark = colorScheme.background.luminance() < 0.5f
    val baseBlurDp = (blurIntensity * 80f).coerceIn(0f, 96f)

    // Uniform full-width GPU Gaussian blur + translucent glass tint (no opaque whiteout) with native drag-to-switch.
    val barMaterial = when (blurStyle) {
        GlassBlurStyle.Liquid -> GlassMaterial(
            blurRadius = baseBlurDp.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x3A0B0E16) else Color(0x28121C30),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x20FFFFFF) else Color(0x24FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Crystal -> GlassMaterial(
            blurRadius = (baseBlurDp * 0.45f).dp,
            first = GlassColorLayer(
                if (isDark) Color(0x1E080A10) else Color(0x14121C30),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x14FFFFFF) else Color(0x14FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Frosted -> GlassMaterial(
            blurRadius = (baseBlurDp * 1.35f).coerceAtMost(96f).dp,
            first = GlassColorLayer(
                if (isDark) Color(0x5E141822) else Color(0x46C0CCE0),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x2AFFFFFF) else Color(0x34FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Tinted -> GlassMaterial(
            blurRadius = baseBlurDp.dp,
            first = GlassColorLayer(
                colorScheme.primary.copy(alpha = if (isDark) 0.30f else 0.22f),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x20FFFFFF) else Color(0x22FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Off -> null
    }

    val indicatorAlpha = when (blurStyle) {
        GlassBlurStyle.Tinted -> if (isDark) 0.30f else 0.20f
        GlassBlurStyle.Crystal -> if (isDark) 0.20f else 0.14f
        else -> if (isDark) 0.24f else 0.16f
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassNavigationBar(
            items.map { GlassNavigationItem(chromeIcon(it.icon), it.label, it.label) },
            selected,
            onSelect,
            backdrop = scene,
            alpha = 1f,
            material = barMaterial,
            stroke = if (blurStyle == GlassBlurStyle.Off) null else GlassNavigationBarDefaults.stroke(),
            height = 60.dp,
            selectedColor = colorScheme.primary,
            unselectedColor = colorScheme.onSurface.copy(alpha = if (isDark) 0.80f else 0.74f),
            indicatorColor = colorScheme.primary.copy(alpha = indicatorAlpha),
            indicatorPressedColor = colorScheme.primary.copy(alpha = (indicatorAlpha + 0.14f).coerceAtMost(0.45f)),
            modifier = Modifier
                .padding(horizontal = if (maxWidth < 360.dp) 14.dp else 18.dp)
                .widthIn(max = 420.dp),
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
