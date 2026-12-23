package com.fanjv.netproxy.feature.catalog.presentation.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fanjv.netproxy.core.ui.UiText
import com.fanjv.netproxy.core.ui.component.AppBarButton
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppDialog as OverlayDialog
import com.fanjv.netproxy.core.ui.component.AppDialogButton
import com.fanjv.netproxy.core.ui.component.AppDropdown as OverlayDropdownPreference
import com.fanjv.netproxy.core.ui.component.AppSnackbarHost
import com.fanjv.netproxy.core.ui.component.AppTopAppBar as TopAppBar
import com.fanjv.netproxy.core.ui.component.BackIconButton
import com.fanjv.netproxy.core.ui.component.BlurredBar
import com.fanjv.netproxy.core.ui.component.SnackbarNoticeEffect
import com.fanjv.netproxy.core.ui.component.captureLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.component.dialogTextFieldColors
import com.fanjv.netproxy.core.ui.component.rememberAppSnackbarHostState
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import com.fanjv.netproxy.core.ui.component.rememberLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.formatInterval
import com.fanjv.netproxy.core.ui.resolve
import com.fanjv.netproxy.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SubscriptionEditorScreen(
    id: String,
    onBack: () -> Unit,
    viewModel: SubscriptionEditorViewModel
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft = state.draft
    val snackbarHostState = rememberAppSnackbarHostState()
    val backdrop = rememberBlurBackdrop()
    val liquidBackdrop = rememberLiquidGlassBackdrop()
    val scrollBehavior = MiuixScrollBehavior()
    var proxyNodePickerTarget by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(id) { viewModel.load(id) }
    LaunchedEffect(state.saved) {
        if (state.saved) onBack()
    }
    SnackbarNoticeEffect(
        eventId = state.noticeId,
        message = state.error.resolve(),
        isError = state.error !is UiText.Empty,
        hostState = snackbarHostState,
        onConsumed = viewModel::clearError
    )

    Scaffold(
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        topBar = {
            BlurredBar(backdrop, liquidBackdrop) {
                TopAppBar(
                    title = stringResource(
                        if (state.id.isBlank()) Res.string.subscription_editor_add_title
                        else Res.string.subscription_editor_edit_title
                    ),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackIconButton(onClick = onBack) },
                    actions = {
                        AppBarButton(
                            enabled = !state.saving && !state.loading,
                            onClick = viewModel::save
                        ) {
                            if (state.saving) {
                                InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
                            } else {
                                Icon(
                                    MiuixIcons.Symbol.Ok.toImageVector(),
                                    contentDescription = stringResource(Res.string.save_text)
                                )
                            }
                        }
                    }
                )
            }
        },
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        if (state.loading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding), contentAlignment = Alignment.Center
            ) {
                InfiniteProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .captureLiquidGlassBackdrop(liquidBackdrop)
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                overscrollEffect = null
            ) {
                item { SectionLabel(stringResource(Res.string.subscription_editor_basic_section)) }
                item {
                    TextField(
                        value = draft.name,
                        onValueChange = { value ->
                            viewModel.update { it.copy(name = value) }
                        },
                        label = stringResource(
                            if (state.id.isBlank()) Res.string.subscription_editor_name_auto
                            else Res.string.subscription_editor_name
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    TextField(
                        value = draft.url,
                        onValueChange = { value ->
                            viewModel.update { it.copy(url = value) }
                        },
                        label = stringResource(Res.string.subscription_editor_url),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4
                    )
                }
                item {
                    AppContentCard(modifier = Modifier.fillMaxWidth()) {
                        val intervals = subscriptionIntervalOptions(draft.updateIntervalSeconds)
                        val intervalLabels = intervals.mapIndexed { index, interval ->
                            if (index < subscriptionPresets.size) formatInterval(interval)
                            else stringResource(Res.string.subscription_interval_custom_seconds, interval)
                        }
                        OverlayDropdownPreference(
                            title = stringResource(Res.string.subscription_editor_update_interval),
                            items = intervalLabels,
                            selectedIndex = intervals.indexOf(draft.updateIntervalSeconds),
                            onSelectedIndexChange = { index ->
                                viewModel.update {
                                    it.copy(updateIntervalSeconds = intervals[index])
                                }
                            }
                        )
                        SwitchPreference(
                            title = stringResource(Res.string.subscription_editor_auto_update),
                            checked = draft.autoUpdate,
                            onCheckedChange = { enabled ->
                                viewModel.update { it.copy(autoUpdate = enabled) }
                            }
                        )
                        val viaValues = listOf("auto", "always", "never")
                        OverlayDropdownPreference(
                            title = stringResource(Res.string.subscription_editor_update_network),
                            items = listOf(
                                stringResource(Res.string.subscription_editor_network_auto),
                                stringResource(Res.string.subscription_editor_network_proxy),
                                stringResource(Res.string.subscription_editor_network_direct)
                            ),
                            selectedIndex = viaValues.indexOf(draft.updateViaProxy)
                                .coerceAtLeast(0),
                            onSelectedIndexChange = { index ->
                                viewModel.update {
                                    it.copy(updateViaProxy = viaValues[index])
                                }
                            }
                        )
                        if (draft.updateViaProxy != "never") {
                            ArrowPreference(
                                title = stringResource(Res.string.subscription_editor_proxy_node),
                                summary = draft.updateProxyNode.ifBlank {
                                    stringResource(Res.string.subscription_editor_proxy_node_default)
                                },
                                onClick = { viewModel.loadProxyNodeChoices(); proxyNodePickerTarget = 0 }
                            )
                            ArrowPreference(
                                title = stringResource(Res.string.subscription_editor_proxy_fallback_node),
                                summary = if (draft.updateProxyFallbackNode.isNotBlank()) {
                                    draft.updateProxyFallbackNode
                                } else {
                                    stringResource(Res.string.subscription_editor_proxy_fallback_hint)
                                },
                                onClick = { viewModel.loadProxyNodeChoices(); proxyNodePickerTarget = 1 }
                            )
                        }
                    }
                }
                item { SectionLabel(stringResource(Res.string.subscription_editor_filter_section)) }
                item {
                    TextField(
                        value = draft.include,
                        onValueChange = { value ->
                            viewModel.update { it.copy(include = value) }
                        },
                        label = stringResource(Res.string.subscription_editor_include),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    TextField(
                        value = draft.exclude,
                        onValueChange = { value ->
                            viewModel.update { it.copy(exclude = value) }
                        },
                        label = stringResource(Res.string.subscription_editor_exclude),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    AppContentCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = stringResource(Res.string.subscription_editor_allow_insecure),
                            summary = stringResource(Res.string.subscription_editor_allow_insecure_summary),
                            checked = draft.allowInsecure,
                            onCheckedChange = { enabled ->
                                viewModel.update { it.copy(allowInsecure = enabled) }
                            }
                        )
                    }
                }
                item { SectionLabel(stringResource(Res.string.subscription_editor_advanced_section)) }
                item {
                    TextField(
                        value = draft.userAgent,
                        onValueChange = { value ->
                            viewModel.update { it.copy(userAgent = value) }
                        },
                        label = stringResource(Res.string.subscription_editor_user_agent),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    TextField(
                        value = draft.hwid,
                        onValueChange = { value ->
                            viewModel.update { it.copy(hwid = value) }
                        },
                        label = stringResource(Res.string.subscription_editor_hwid),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    TextField(
                        value = state.headersText,
                        onValueChange = viewModel::updateHeaders,
                        label = stringResource(Res.string.subscription_editor_headers),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 8
                    )
                }
                item {
                    TextField(
                        value = draft.timeoutSeconds.toString(),
                        onValueChange = { value ->
                            value.toIntOrNull()?.let { seconds ->
                                viewModel.update { it.copy(timeoutSeconds = seconds) }
                            }
                        },
                        label = stringResource(Res.string.subscription_editor_timeout),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        }
    }

    proxyNodePickerTarget?.let { target ->
        val isFallback = target == 1
        val currentSelection = if (isFallback) draft.updateProxyFallbackNode else draft.updateProxyNode
        var searchQuery by remember(target) { mutableStateOf("") }
        val filteredNodes = remember(state.availableProxyNodes, searchQuery, isFallback, draft.updateProxyNode) {
            val trimmed = searchQuery.trim()
            state.availableProxyNodes.filter { tag ->
                (!isFallback || tag != draft.updateProxyNode) &&
                    (trimmed.isEmpty() || tag.contains(trimmed, ignoreCase = true))
            }
        }
        OverlayDialog(
            show = true,
            title = stringResource(
                if (isFallback) Res.string.subscription_editor_proxy_fallback_node
                else Res.string.subscription_editor_proxy_node
            ),
            onDismissRequest = { proxyNodePickerTarget = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    colors = dialogTextFieldColors(),
                    label = stringResource(Res.string.policy_search_hint),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    item(key = "__default__") {
                        BasicComponent(
                            title = stringResource(
                                if (isFallback) Res.string.subscription_editor_proxy_fallback_none
                                else Res.string.subscription_editor_proxy_node_default
                            ),
                            endActions = {
                                if (currentSelection.isBlank()) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            onClick = {
                                viewModel.update {
                                    if (isFallback) it.copy(updateProxyFallbackNode = "")
                                    else it.copy(updateProxyNode = "")
                                }
                                proxyNodePickerTarget = null
                            }
                        )
                    }
                    items(filteredNodes, key = { it }) { tag ->
                        BasicComponent(
                            title = tag,
                            endActions = {
                                if (currentSelection == tag) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            onClick = {
                                viewModel.update {
                                    if (isFallback) {
                                        it.copy(updateProxyFallbackNode = tag)
                                    } else {
                                        val nextFallback = if (it.updateProxyFallbackNode == tag) "" else it.updateProxyFallbackNode
                                        it.copy(updateProxyNode = tag, updateProxyFallbackNode = nextFallback)
                                    }
                                }
                                proxyNodePickerTarget = null
                            }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppDialogButton(
                        text = stringResource(Res.string.common_cancel),
                        modifier = Modifier.weight(1f),
                        onClick = { proxyNodePickerTarget = null }
                    )
                }
            }
        }
    }
}
