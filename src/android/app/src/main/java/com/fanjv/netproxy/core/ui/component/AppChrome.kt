package com.fanjv.netproxy.core.ui.component

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.core.ui.theme.GlassBlurStyle
import com.fanjv.netproxy.core.ui.theme.LocalGlassBlurIntensity
import com.fanjv.netproxy.core.ui.theme.LocalGlassBlurStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import top.yukonga.miuix.kmp.utils.overScrollVertical

internal val LocalBarBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }
internal val LocalManagerBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

internal enum class DialogActionRole { Normal, Primary, Destructive }

@Composable
internal fun dialogTextFieldColors(isError: Boolean = false): TextFieldColors {
    return GlassTextFieldDefaults.textFieldColors(
        borderColor = if (isError) colorScheme.error else colorScheme.primary,
    )
}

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
internal fun AppDropdown(
    title: String, items: List<String>, selectedIndex: Int,
    modifier: Modifier = Modifier, enabled: Boolean = true, startAction: (@Composable () -> Unit)? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin, onSelectedIndexChange: (Int) -> Unit,
) {
    GlassDropdownPreference(title = title, items = items, selectedIndex = selectedIndex,
        enabled = enabled, modifier = modifier, startAction = startAction, insideMargin = insideMargin,
        backdrop = glassBackdrop(LocalManagerBackdrop.current), onSelectedIndexChange = onSelectedIndexChange)
}

@Composable
internal fun AppBarButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    // GlassIconButton 不提供 enabled，保留点击保护和无障碍禁用语义。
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
    val blurIntensity = LocalGlassBlurIntensity.current.coerceIn(0f, 1f)
    val scene = if (blurStyle == GlassBlurStyle.Off) null else glassBackdrop(backdrop)
    val isDark = colorScheme.background.luminance() < 0.5f
    val primary = colorScheme.primary
    val capsuleShape = remember {
        GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50))
    }

    val blurRadiusDp = when (blurStyle) {
        GlassBlurStyle.Liquid -> blurIntensity * 64f
        GlassBlurStyle.Crystal -> blurIntensity * 28f
        GlassBlurStyle.Frosted -> (blurIntensity * 84f).coerceAtMost(BlurDefaults.MaxBlurRadius)
        GlassBlurStyle.Tinted -> blurIntensity * 56f
        GlassBlurStyle.Off -> 0f
    }

    val bodyTintBrush = when (blurStyle) {
        GlassBlurStyle.Liquid -> Brush.verticalGradient(
            0.0f to (if (isDark) Color(0x52FFFFFF) else Color(0x94FFFFFF)),
            0.22f to (if (isDark) Color(0x381A202E) else Color(0x46F4F7FC)),
            0.78f to (if (isDark) Color(0x44121620) else Color(0x3CDFE8F6)),
            1.0f to (if (isDark) Color(0x48FFFFFF) else Color(0x78FFFFFF)),
        )
        GlassBlurStyle.Crystal -> Brush.verticalGradient(
            0.0f to (if (isDark) Color(0x3CFFFFFF) else Color(0x72FFFFFF)),
            0.22f to (if (isDark) Color(0x20141822) else Color(0x22F4F8FF)),
            0.80f to (if (isDark) Color(0x2610141C) else Color(0x20DCE6F6)),
            1.0f to (if (isDark) Color(0x30FFFFFF) else Color(0x55FFFFFF)),
        )
        GlassBlurStyle.Frosted -> Brush.verticalGradient(
            0.0f to (if (isDark) Color(0x64FFFFFF) else Color(0xB8FFFFFF)),
            0.25f to (if (isDark) Color(0x681A1F2B) else Color(0x76EEF3FA)),
            0.78f to (if (isDark) Color(0x72141822) else Color(0x6CE2EAF6)),
            1.0f to (if (isDark) Color(0x4CFFFFFF) else Color(0x8EFFFFFF)),
        )
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = if (isDark) 0.34f else 0.62f),
            0.25f to primary.copy(alpha = if (isDark) 0.34f else 0.22f),
            0.80f to primary.copy(alpha = if (isDark) 0.26f else 0.16f),
            1.0f to Color.White.copy(alpha = if (isDark) 0.24f else 0.48f),
        )
        GlassBlurStyle.Off -> Brush.verticalGradient(
            listOf(colorScheme.surfaceContainer, colorScheme.surfaceContainer)
        )
    }

    val rimBrush = when (blurStyle) {
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.72f else 0.96f),
                primary.copy(alpha = if (isDark) 0.42f else 0.36f),
                Color.White.copy(alpha = if (isDark) 0.40f else 0.75f),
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
                Color.White.copy(alpha = if (isDark) 0.68f else 0.98f),
                if (isDark) Color.White.copy(alpha = 0.16f) else Color(0x448599B8),
                if (isDark) Color.White.copy(alpha = 0.38f) else Color(0x88FFFFFF),
            )
        )
    }

    val indicatorBrush = when (blurStyle) {
        GlassBlurStyle.Tinted -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.30f else 0.65f),
                primary.copy(alpha = if (isDark) 0.38f else 0.24f),
            )
        )
        GlassBlurStyle.Off -> Brush.verticalGradient(
            listOf(
                primary.copy(alpha = if (isDark) 0.22f else 0.14f),
                primary.copy(alpha = if (isDark) 0.16f else 0.10f),
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isDark) 0.28f else 0.78f),
                primary.copy(alpha = if (isDark) 0.26f else 0.16f),
            )
        )
    }
    val indicatorBorder = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (isDark) 0.45f else 0.92f),
            primary.copy(alpha = if (isDark) 0.24f else 0.22f),
        )
    )

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val onSelectState by rememberUpdatedState(onSelect)

    var dragging by remember { mutableStateOf(false) }
    var activeIndex by remember { mutableIntStateOf(safeSelected) }
    val indicatorX = remember { Animatable(0f) }

    val pressedScale by animateFloatAsState(
        targetValue = if (dragging) 1.045f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "glassIndicatorScale",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val horizontalMargin = if (maxWidth < 360.dp) 14.dp else 18.dp
        val barHeight = 62.dp

        val backdropModifier = if (scene != null) {
            Modifier.drawBackdrop(
                backdrop = scene,
                shape = { CircleShape },
                effects = {
                    val radiusPx = blurRadiusDp.coerceIn(0f, BlurDefaults.MaxBlurRadius) * this.density
                    if (radiusPx > 0.5f) {
                        blur(radiusPx)
                    }
                },
            )
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .padding(horizontal = horizontalMargin)
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(barHeight)
                .glassShadow(capsuleShape, GlassShadows.Float)
                .then(backdropModifier)
                .clip(CircleShape)
                .background(bodyTintBrush)
                .border(width = 1.2.dp, brush = rimBrush, shape = CircleShape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val contentWidthPx = with(density) { maxWidth.toPx() }
                val slotWidthDp = maxWidth / items.size
                val slotWidthPx = if (items.isNotEmpty()) contentWidthPx / items.size else 0f

                LaunchedEffect(safeSelected, slotWidthPx, dragging) {
                    if (!dragging && slotWidthPx > 0f) {
                        activeIndex = safeSelected
                        val targetX = safeSelected * slotWidthPx
                        indicatorX.animateTo(
                            targetValue = targetX,
                            animationSpec = spring(
                                dampingRatio = 0.76f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(indicatorX.value.roundToInt(), 0) }
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = pressedScale
                            scaleY = pressedScale
                        }
                        .clip(CircleShape)
                        .background(indicatorBrush)
                        .border(width = 0.85.dp, brush = indicatorBorder, shape = CircleShape),
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .selectableGroup()
                        .pointerInput(items.size, slotWidthPx, layoutDirection) {
                            if (slotWidthPx <= 0f) return@pointerInput
                            val maxOffset = (size.width - slotWidthPx).coerceAtLeast(0f)
                            fun logicalX(x: Float): Float =
                                if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
                            fun indexForX(x: Float): Int =
                                (x / slotWidthPx).toInt().coerceIn(0, items.lastIndex)

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val downX = logicalX(down.position.x)
                                var currentIdx = indexForX(downX)
                                dragging = true
                                activeIndex = currentIdx
                                scope.launch {
                                    indicatorX.animateTo(
                                        targetValue = (downX - slotWidthPx * 0.5f).coerceIn(0f, maxOffset),
                                        animationSpec = spring(
                                            dampingRatio = 0.82f,
                                            stiffness = Spring.StiffnessHigh,
                                        ),
                                    )
                                }
                                var completed = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val px = logicalX(change.position.x)
                                        currentIdx = indexForX(px)
                                        activeIndex = currentIdx
                                        if (change.changedToUp()) {
                                            completed = true
                                            break
                                        }
                                        if (!change.pressed) break
                                        val targetOffset = (px - slotWidthPx * 0.5f).coerceIn(0f, maxOffset)
                                        scope.launch { indicatorX.snapTo(targetOffset) }
                                    }
                                } finally {
                                    dragging = false
                                    val finalIdx = if (completed) currentIdx else safeSelected
                                    activeIndex = finalIdx
                                    scope.launch {
                                        indicatorX.animateTo(
                                            targetValue = finalIdx * slotWidthPx,
                                            animationSpec = spring(
                                                dampingRatio = 0.76f,
                                                stiffness = Spring.StiffnessMedium,
                                            ),
                                        )
                                    }
                                    if (completed) {
                                        onSelectState(finalIdx)
                                    }
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val displayedSelected = if (dragging) activeIndex else safeSelected
                    items.forEachIndexed { index, item ->
                        val isSelected = index == displayedSelected
                        val tint by animateColorAsState(
                            targetValue = if (isSelected) {
                                primary
                            } else {
                                colorScheme.onSurface.copy(alpha = if (isDark) 0.82f else 0.76f)
                            },
                            animationSpec = tween(durationMillis = 160),
                            label = "glassNavTint",
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    this.selected = isSelected
                                    this.role = Role.Tab
                                    onClick {
                                        onSelectState(index)
                                        true
                                    }
                                },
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
internal fun AppTopAppBar(
    title: String, modifier: Modifier = Modifier, compact: Boolean = false,
    subtitle: String = "", scrollBehavior: ScrollBehavior? = null,
    navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    contentOffset: (() -> Float)? = null,
    titleAlpha: () -> Float = { 1f },
) {
    val backdrop = LocalBarBackdrop.current
    val state = scrollBehavior?.state
    val scrolled by remember(state, contentOffset) {
        derivedStateOf {
            contentOffset?.invoke()?.let { it < 0f }
                ?: (state == null || minOf(state.contentOffset, state.heightOffset) < 0f)
        }
    }
    val blurEnabled = LocalGlassBlurStyle.current != GlassBlurStyle.Off
    GlassTopAppBar(
        title = title, isContentScrolled = scrolled, modifier = modifier,
        expandable = !compact,
        backdrop = if (blurEnabled) glassBackdrop(backdrop) else null,
        largeTitle = if (compact) "" else title,
        subtitle = subtitle, scrollBehavior = scrollBehavior, titleAlpha = titleAlpha,
        progressiveBlur = blurEnabled && backdrop != null && Build.VERSION.SDK_INT >= 33,
        navigationIcon = navigationIcon,
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        },
        bottomContent = bottomContent)
}

@Composable
internal fun AppDialog(
    show: Boolean, title: String? = null, summary: String? = null,
    onDismissRequest: (() -> Unit)? = null, onDismissFinished: (() -> Unit)? = null,
    insideMargin: DpSize? = null, content: @Composable () -> Unit,
) {
    GlassDialog(onDismissRequest = { onDismissRequest?.invoke() }, show = show,
        backdrop = glassBackdrop(LocalManagerBackdrop.current), title = title, summary = summary,
        onDismissFinished = onDismissFinished, insideMargin = insideMargin ?: DialogDefaults.insideMargin,
        content = content)
}

@Composable
internal fun AppBottomSheet(
    show: Boolean, title: String? = null, onDismissRequest: () -> Unit,
    allowDismiss: Boolean = true, onDismissFinished: (() -> Unit)? = null,
    startAction: (@Composable () -> Unit)? = null, endAction: (@Composable () -> Unit)? = null,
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
        // 玻璃延伸至手势栏，控件留在安全区内。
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
    // 在弹窗外承载菜单，避免被标题按钮的尺寸裁剪。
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
internal fun ManagerMenu(
    entries: List<DropdownEntry>,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector = MiuixIcons.Symbol.More.toImageVector(),
    page: @Composable (@Composable () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val scene = rememberBlurBackdrop()
    Box(Modifier.fillMaxSize()) {
        // 采样只包含页面和锚点，不包含浮层本身。
        Box(Modifier.fillMaxSize().then(if (scene == null) Modifier else Modifier.layerBackdrop(scene))) {
            page {
                GlassIconButton(onClick = { expanded = !expanded },
                    modifier = Modifier.glassPopupAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2, floating = true)) {
                    Icon(icon, description, Modifier.glassPopupAnchorContent(anchor), tint = colorScheme.onSurface)
                }
            }
        }
        GlassIconDropdownMenu(show = expanded, onDismissRequest = { expanded = false }, anchor = anchor,
            anchorContent = { Icon(icon, null, tint = colorScheme.onSurface) },
            entries = entries, backdrop = glassBackdrop(scene),
            collapseOnSelection = true)
    }
}

private fun glassBackdrop(backdrop: LayerBackdrop?): LayerBackdrop? = backdrop?.takeIf { Build.VERSION.SDK_INT >= 33 }
