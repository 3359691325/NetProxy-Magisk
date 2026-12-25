package com.fanjv.netproxy.feature.kernel.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fanjv.netproxy.core.ui.component.AdaptiveTopAppBar
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppSnackbarHost
import com.fanjv.netproxy.core.ui.component.BackIconButton
import com.fanjv.netproxy.core.ui.component.BlurredBar
import com.fanjv.netproxy.core.ui.component.CardItem
import com.fanjv.netproxy.core.ui.component.ContentStatus
import com.fanjv.netproxy.core.ui.component.TelegramBadgeColors
import com.fanjv.netproxy.core.ui.component.TelegramIconBadge
import com.fanjv.netproxy.core.ui.component.firstSectionTitleTopPadding
import com.fanjv.netproxy.core.ui.component.groupedCardSection
import com.fanjv.netproxy.core.ui.component.rememberAppSnackbarHostState
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import com.fanjv.netproxy.core.ui.component.rememberLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.component.captureLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.userMessage
import com.fanjv.netproxy.feature.catalog.presentation.subscriptions.formatDate
import com.fanjv.netproxy.navigation.LocalNavigator
import com.fanjv.netproxy.navigation.Route
import com.fanjv.netproxy.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val CoreConfigSections = setOf(
    "log",
    "dns",
    "route",
    "inbounds",
    "outbounds",
    "experimental",
)

/** 主配置分区、本地规则和只读运行时共用配置工作台。 */
@Composable
fun SingBoxKernelSettingsScreen(
    viewModel: SingBoxConfigViewModel,
    onBack: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val snackbarHostState = rememberAppSnackbarHostState()
    val coroutineScope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val liquidBackdrop = rememberLiquidGlassBackdrop()

    LaunchedEffect(Unit) {
        viewModel.refreshDocuments()
        viewModel.refreshDnsStrategy()
    }

    val configDocuments = state.documents.filter {
        it.category == SingBoxDocumentCategory.Config
    }
    val coreConfigDocuments = configDocuments.filter { it.section in CoreConfigSections }
    val advancedConfigDocuments = configDocuments.filter { it.section !in CoreConfigSections }
    val runtimeDocuments = state.documents.filter {
        it.category == SingBoxDocumentCategory.Runtime
    }
    val checkSuccess = stringResource(Res.string.singbox_check_success)
    val checkFailed = stringResource(Res.string.singbox_check_failed)
    val triggerRemoteRulesUpdate: () -> Unit = {
        viewModel.updateRemoteRules { result ->
            coroutineScope.launch {
                val (message, isError) = result.fold(
                    onSuccess = { summary ->
                        if (summary.failed > 0) {
                            getString(
                                Res.string.singbox_update_remote_rules_partial,
                                summary.updated,
                                summary.total,
                                summary.failed,
                            ) to true
                        } else {
                            getString(
                                Res.string.singbox_update_remote_rules_success,
                                summary.updated,
                                summary.total,
                            ) to false
                        }
                    },
                    onFailure = { error ->
                        getString(
                            Res.string.singbox_update_remote_rules_failed,
                            error.userMessage(),
                        ) to true
                    },
                )
                snackbarHostState.showSnackbar(
                    message = message,
                    withDismissAction = isError,
                    duration = if (isError) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            }
        }
    }
    val triggerCheckConfig: () -> Unit = {
        viewModel.checkConfig { success ->
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message = if (success) checkSuccess else checkFailed,
                    withDismissAction = !success,
                    duration = if (success) SnackbarDuration.Short else SnackbarDuration.Long,
                )
            }
        }
    }
    val triggerIpv4OnlyDns: (Boolean) -> Unit = { enabled ->
        viewModel.setIpv4OnlyDns(enabled) { result ->
            coroutineScope.launch {
                val (message, isError) = result.fold(
                    onSuccess = { applied ->
                        getString(
                            if (applied) Res.string.singbox_ipv4_only_dns_enabled
                            else Res.string.singbox_ipv4_only_dns_disabled
                        ) to false
                    },
                    onFailure = { error ->
                        getString(
                            Res.string.singbox_ipv4_only_dns_failed,
                            error.userMessage(),
                        ) to true
                    },
                )
                snackbarHostState.showSnackbar(
                    message = message,
                    withDismissAction = isError,
                    duration = if (isError) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            }
        }
    }

    Scaffold(
        snackbarHost = { AppSnackbarHost(snackbarHostState) },
        topBar = {
            BlurredBar(backdrop, liquidBackdrop) {
                AdaptiveTopAppBar(
                    title = stringResource(Res.string.kernel_settings),
                    navigationIcon = { BackIconButton(onClick = onBack) },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .captureLiquidGlassBackdrop(liquidBackdrop).then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            if (state.documents.isEmpty()) {
                ContentStatus(
                    innerPadding,
                    stringResource(
                        if (state.documentsError) Res.string.singbox_documents_load_failed
                        else Res.string.singbox_documents_empty,
                    ),
                    loading = state.isLoadingDocuments,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .scrollEndHaptic()
                        .overScrollVertical()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .padding(horizontal = 12.dp),
                    contentPadding = innerPadding,
                    overscrollEffect = null,
                ) {
                    item(key = "kernel_quick_actions") {
                        KernelQuickActionsCard(
                            isUpdatingRemoteRules = state.isUpdatingRemoteRules,
                            remoteRulesLastUpdated = state.remoteRulesLastUpdated?.let(::formatDate),
                            onCheckConfig = triggerCheckConfig,
                            onUpdateRules = triggerRemoteRulesUpdate,
                            onRestartCore = viewModel::restartService,
                        )
                    }
                    item(key = "kernel_ipv4_only_dns") {
                        AppContentCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 4.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            SwitchPreference(
                                title = stringResource(Res.string.singbox_ipv4_only_dns),
                                summary = stringResource(Res.string.singbox_ipv4_only_dns_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = MiuixIcons.Symbol.GlobalVpn.toImageVector(),
                                        backgroundColor = TelegramBadgeColors.Blue,
                                    )
                                },
                                checked = state.ipv4OnlyDns,
                                enabled = state.hasLoadedDnsStrategy && !state.isUpdatingDnsStrategy,
                                onCheckedChange = triggerIpv4OnlyDns,
                            )
                        }
                    }
                    if (coreConfigDocuments.isNotEmpty()) {
                        documentSection(
                            keyPrefix = "singbox_core",
                            title = { stringResource(Res.string.singbox_section_core) },
                            documents = coreConfigDocuments,
                            first = true,
                            onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                        )
                    }
                    if (advancedConfigDocuments.isNotEmpty()) {
                        documentSection(
                            keyPrefix = "singbox_advanced",
                            title = { stringResource(Res.string.singbox_section_advanced) },
                            documents = advancedConfigDocuments,
                            first = coreConfigDocuments.isEmpty(),
                            onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                        )
                    }
                    if (runtimeDocuments.isNotEmpty()) {
                        documentSection(
                            keyPrefix = "singbox_runtime",
                            title = { stringResource(Res.string.singbox_runtime_configs) },
                            documents = runtimeDocuments,
                            first = coreConfigDocuments.isEmpty() && advancedConfigDocuments.isEmpty(),
                            onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
private fun KernelQuickActionsCard(
    isUpdatingRemoteRules: Boolean,
    remoteRulesLastUpdated: String?,
    onCheckConfig: () -> Unit,
    onUpdateRules: () -> Unit,
    onRestartCore: () -> Unit,
) {
    AppContentCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
        insideMargin = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KernelActionTile(
                icon = MiuixIcons.Symbol.Ok.toImageVector(),
                label = stringResource(Res.string.singbox_action_check),
                accent = TelegramBadgeColors.Green,
                enabled = true,
                onClick = onCheckConfig,
                modifier = Modifier.weight(1f),
            )
            KernelActionTile(
                icon = MiuixIcons.Symbol.CloudFill.toImageVector(),
                label = stringResource(
                    if (isUpdatingRemoteRules) Res.string.singbox_action_updating
                    else Res.string.singbox_action_update_rules,
                ),
                accent = TelegramBadgeColors.Blue,
                enabled = !isUpdatingRemoteRules,
                onClick = onUpdateRules,
                modifier = Modifier.weight(1f),
            )
            KernelActionTile(
                icon = MiuixIcons.Symbol.Refresh.toImageVector(),
                label = stringResource(Res.string.singbox_action_restart),
                accent = TelegramBadgeColors.Orange,
                enabled = true,
                onClick = onRestartCore,
                modifier = Modifier.weight(1f),
            )
        }
        if (!remoteRulesLastUpdated.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.singbox_remote_rules_last_updated, remoteRulesLastUpdated),
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun KernelActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeAccent = if (enabled) accent else colorScheme.onSurfaceVariantSummary
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(activeAccent.copy(alpha = 0.11f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = activeAccent,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun documentBadge(document: SingBoxDocument): Pair<ImageVector, Color> = when (
    document.section.ifEmpty { document.id }
) {
    "log" -> MiuixIcons.Symbol.Document.toImageVector() to TelegramBadgeColors.Teal
    "dns" -> MiuixIcons.Symbol.GlobalVpn.toImageVector() to TelegramBadgeColors.Blue
    "route" -> MiuixIcons.Symbol.MindMap.toImageVector() to TelegramBadgeColors.Green
    "inbounds" -> MiuixIcons.Symbol.Router.toImageVector() to TelegramBadgeColors.Cyan
    "outbounds" -> MiuixIcons.Symbol.Wlan.toImageVector() to TelegramBadgeColors.Indigo
    "experimental" -> MiuixIcons.Symbol.Processor.toImageVector() to TelegramBadgeColors.Purple
    "providers" -> MiuixIcons.Symbol.CloudFill.toImageVector() to TelegramBadgeColors.Blue
    "endpoints" -> MiuixIcons.Symbol.Link.toImageVector() to TelegramBadgeColors.Orange
    "ntp" -> MiuixIcons.Symbol.Info.toImageVector() to TelegramBadgeColors.Teal
    "certificate" -> MiuixIcons.Symbol.Ok.toImageVector() to TelegramBadgeColors.Green
    "certificate_providers" -> MiuixIcons.Symbol.AppSettings.toImageVector() to TelegramBadgeColors.Green
    "network_namespaces" -> MiuixIcons.Symbol.GridView.toImageVector() to TelegramBadgeColors.Purple
    "http_clients" -> MiuixIcons.Symbol.Link.toImageVector() to TelegramBadgeColors.Orange
    "services" -> MiuixIcons.Symbol.Settings.toImageVector() to TelegramBadgeColors.Pink
    "singbox/config.json" -> MiuixIcons.Symbol.Document.toImageVector() to TelegramBadgeColors.Indigo
    else -> when (document.category) {
        SingBoxDocumentCategory.Runtime -> MiuixIcons.Symbol.Power.toImageVector() to TelegramBadgeColors.Teal
        else -> MiuixIcons.Symbol.Document.toImageVector() to TelegramBadgeColors.Blue
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.documentSection(
    keyPrefix: String,
    title: @Composable () -> String,
    documents: List<SingBoxDocument>,
    first: Boolean,
    onOpen: (SingBoxDocument) -> Unit,
) {
    groupedCardSection(
        keyPrefix = keyPrefix,
        title = title,
        titleTopPadding = if (first) firstSectionTitleTopPadding else 20.dp,
        items = documents.map { document ->
            val (icon, color) = documentBadge(document)
            CardItem(document.id) {
                ArrowPreference(
                    title = documentTitle(document),
                    summary = documentSummary(document),
                    startAction = {
                        TelegramIconBadge(
                            imageVector = icon,
                            backgroundColor = color,
                        )
                    },
                    onClick = { onOpen(document) },
                )
            }
        },
    )
}

@Composable
fun documentTitle(document: SingBoxDocument): String = when (
    if (document.id == "inbound" || document.id.startsWith("inbound/")) document.id
    else document.section.ifEmpty { document.id }
) {
    "inbound" -> stringResource(Res.string.inbound_full_json)
    "inbound/backend" -> stringResource(Res.string.inbound_backend)
    "inbound/root_policy" -> stringResource(Res.string.inbound_root_processes)
    "inbound/ebpf" -> stringResource(Res.string.ebpf_core_settings)
    "inbound/tun" -> stringResource(Res.string.tun_settings)
    "singbox/config.json" -> stringResource(Res.string.singbox_document_full)
    "outbounds" -> stringResource(Res.string.singbox_document_outbounds)
    "log" -> stringResource(Res.string.singbox_document_log)
    "experimental" -> stringResource(Res.string.singbox_document_experimental)
    "dns" -> stringResource(Res.string.singbox_document_dns)
    "inbounds" -> stringResource(Res.string.singbox_document_inbounds)
    "providers" -> stringResource(Res.string.singbox_document_providers)
    "endpoints" -> stringResource(Res.string.singbox_document_endpoints)
    "ntp" -> stringResource(Res.string.singbox_document_ntp)
    "certificate" -> stringResource(Res.string.singbox_document_certificate)
    "certificate_providers" -> stringResource(Res.string.singbox_document_certificate_providers)
    "network_namespaces" -> stringResource(Res.string.singbox_document_network_namespaces)
    "route" -> stringResource(Res.string.singbox_document_route)
    "http_clients" -> stringResource(Res.string.singbox_document_http_clients)
    "services" -> stringResource(Res.string.singbox_document_services)
    else -> document.filename
}

@Composable
private fun documentSummary(document: SingBoxDocument): String {
    val description = when (document.section.ifEmpty { document.id }) {
        "singbox/config.json" -> stringResource(Res.string.singbox_document_full_summary)
        "outbounds" -> stringResource(Res.string.singbox_document_outbounds_summary)
        "log" -> stringResource(Res.string.singbox_document_log_summary)
        "experimental" -> stringResource(Res.string.singbox_document_experimental_summary)
        "dns" -> stringResource(Res.string.singbox_document_dns_summary)
        "inbounds" -> stringResource(Res.string.singbox_document_inbounds_summary)
        "providers" -> stringResource(Res.string.singbox_document_providers_summary)
        "endpoints" -> stringResource(Res.string.singbox_document_endpoints_summary)
        "ntp" -> stringResource(Res.string.singbox_document_ntp_summary)
        "certificate" -> stringResource(Res.string.singbox_document_certificate_summary)
        "certificate_providers" -> stringResource(Res.string.singbox_document_certificate_providers_summary)
        "network_namespaces" -> stringResource(Res.string.singbox_document_network_namespaces_summary)
        "route" -> stringResource(Res.string.singbox_document_route_summary)
        "http_clients" -> stringResource(Res.string.singbox_document_http_clients_summary)
        "services" -> stringResource(Res.string.singbox_document_services_summary)
        else -> when (document.category) {
            SingBoxDocumentCategory.Runtime -> stringResource(Res.string.singbox_document_runtime_summary)
            SingBoxDocumentCategory.Config -> stringResource(Res.string.singbox_document_custom_summary)
            SingBoxDocumentCategory.Inbound -> stringResource(Res.string.inbound_full_json)
        }
    }
    return if (document.editable) {
        "${document.filename} · $description"
    } else {
        "${document.filename} · ${stringResource(Res.string.read_only)} · $description"
    }
}
