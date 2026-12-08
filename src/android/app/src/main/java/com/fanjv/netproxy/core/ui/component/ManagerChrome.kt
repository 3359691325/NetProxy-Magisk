package com.fanjv.netproxy.core.ui.component

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.core.ui.theme.GlassBlurStyle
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
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyles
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
    if (items.isEmpty()) return
    val safeSelected = selected.coerceIn(0, items.lastIndex)
    val blurStyle = LocalGlassBlurStyle.current
    val scene = if (blurStyle == GlassBlurStyle.Off) null else glassBackdrop(backdrop)
    val isDark = colorScheme.background.luminance() < 0.5f
    val capsuleShape = remember {
        GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50))
    }

    // Use real AGSL liquid glass refraction (shading = true) so edge lens bending & specular rim light are active.
    val glassStyle = when (blurStyle) {
        GlassBlurStyle.Liquid -> if (isDark) GlassStyles.CommonMediumBoldDark else GlassStyles.CommonMediumBoldLight
        GlassBlurStyle.Crystal -> GlassStyles.CommonSmallThin
        GlassBlurStyle.Frosted -> if (isDark) GlassStyles.CommonMediumRegularDark else GlassStyles.CommonMediumRegularLowLight
        GlassBlurStyle.Tinted -> if (isDark) GlassStyles.CommonMediumBoldDark else GlassStyles.CommonMediumBoldLight
        GlassBlurStyle.Off -> if (isDark) GlassStyles.CommonMediumRegularDark else GlassStyles.CommonMediumRegularLowLight
    }

    val barMaterial = when (blurStyle) {
        GlassBlurStyle.Liquid -> GlassMaterial(
            blurRadius = 22.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x3C0D1018) else Color(0x2CDCE6F5),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x36FFFFFF) else Color(0x52FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Crystal -> GlassMaterial(
            blurRadius = 8.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x20090C12) else Color(0x16DCE6F8),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x24FFFFFF) else Color(0x30FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Frosted -> GlassMaterial(
            blurRadius = 56.dp,
            first = GlassColorLayer(
                if (isDark) Color(0x78141720) else Color(0x88EAEFF8),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x408A92A6) else Color(0x74FFFFFF),
                GlassColorBlendMode.SoftLight,
            ),
        )
        GlassBlurStyle.Tinted -> GlassMaterial(
            blurRadius = 28.dp,
            first = GlassColorLayer(
                colorScheme.primary.copy(alpha = if (isDark) 0.34f else 0.24f),
                GlassColorBlendMode.SrcOver,
            ),
            second = GlassColorLayer(
                if (isDark) Color(0x400A0C12) else Color(0x54FFFFFF),
                GlassColorBlendMode.SrcOver,
            ),
        )
        GlassBlurStyle.Off -> null
    }

    // Glossy inner liquid-glass sheen so the capsule visibly reads as translucent curved glass on light & dark backgrounds.
    val glossOverlay = when (blurStyle) {
        GlassBlurStyle.Off -> null
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.22f else 0.50f),
                colorScheme.primary.copy(alpha = if (isDark) 0.08f else 0.06f),
                colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
            )
        )
        GlassBlurStyle.Crystal -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.20f else 0.45f),
                Color.Transparent,
                Color.White.copy(alpha = if (isDark) 0.08f else 0.18f),
            )
        )
        else -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.22f else 0.58f),
                if (isDark) Color(0x0A000000) else Color(0x0E90A4C8),
                if (isDark) Color(0x14FFFFFF) else Color(0x28D6E2F5),
            )
        )
    }

    val rimBrush = when (blurStyle) {
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.55f else 0.90f),
                colorScheme.primary.copy(alpha = if (isDark) 0.35f else 0.28f),
                colorScheme.primary.copy(alpha = if (isDark) 0.55f else 0.42f),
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
                Color.White.copy(alpha = if (isDark) 0.56f else 0.95f),
                if (isDark) Color.White.copy(alpha = 0.12f) else Color(0x408EA0BC),
                if (isDark) Color.White.copy(alpha = 0.28f) else Color(0x70A5B6D2),
            )
        )
    }

    val indicatorBrush = when (blurStyle) {
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.28f else 0.52f),
                colorScheme.primary.copy(alpha = if (isDark) 0.36f else 0.22f),
            )
        )
        GlassBlurStyle.Off -> Brush.verticalGradient(
            listOf(
                colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.14f),
                colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.10f),
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.22f else 0.65f),
                colorScheme.primary.copy(alpha = if (isDark) 0.26f else 0.16f),
            )
        )
    }
    val indicatorBorder = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (isDark) 0.34f else 0.85f),
            colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.18f),
        )
    )

    val glassStroke = if (blurStyle == GlassBlurStyle.Off) {
        null
    } else {
        GlassEdgeStrokes.forTheme(isDark = isDark)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val horizontalMargin = if (maxWidth < 360.dp) 14.dp else 18.dp
        val barHeight = 62.dp

        Box(
            modifier = Modifier
                .padding(horizontal = horizontalMargin)
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(barHeight)
                .glassPanel(
                    backdrop = scene,
                    shape = capsuleShape,
                    style = glassStyle,
                    alpha = 1f,
                    material = barMaterial,
                    stroke = glassStroke,
                    shadow = GlassShadows.Float,
                    shading = scene != null,
                    fallback = Modifier
                        .clip(CircleShape)
                        .background(
                            if (blurStyle == GlassBlurStyle.Off) {
                                colorScheme.surfaceContainer
                            } else if (isDark) {
                                Color(0xCC181B24)
                            } else {
                                Color(0xD8EEF3FA)
                            }
                        ),
                )
                .clip(CircleShape)
                .then(if (glossOverlay != null) Modifier.background(glossOverlay) else Modifier)
                .border(width = 1.dp, brush = rimBrush, shape = CircleShape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val slotWidth = maxWidth / items.size
                val indicatorOffset by animateDpAsState(
                    targetValue = slotWidth * safeSelected,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "glassNavIndicatorOffset",
                )

                // Sliding translucent glass indicator capsule
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(indicatorBrush)
                        .border(width = 0.75.dp, brush = indicatorBorder, shape = CircleShape),
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        val isSelected = index == safeSelected
                        val tint by animateColorAsState(
                            targetValue = if (isSelected) {
                                colorScheme.primary
                            } else {
                                colorScheme.onSurface.copy(alpha = if (isDark) 0.78f else 0.72f)
                            },
                            animationSpec = tween(durationMillis = 180),
                            label = "glassNavTint",
                        )
                        val interactionSource = remember { MutableInteractionSource() }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .semantics { this.selected = isSelected }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelect(index) },
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = chromeIcon(item.icon),
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(23.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                color = tint,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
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
