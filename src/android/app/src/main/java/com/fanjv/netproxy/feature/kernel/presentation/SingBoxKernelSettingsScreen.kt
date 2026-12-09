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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.MiscellaneousServices
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Output
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Rule
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fanjv.netproxy.R
import com.fanjv.netproxy.core.ui.component.AdaptiveTopAppBar
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppSnackbarHost
import com.fanjv.netproxy.core.ui.component.BackIconButton
import com.fanjv.netproxy.core.ui.component.BlurredBar
import com.fanjv.netproxy.core.ui.component.CardItem
import com.fanjv.netproxy.core.ui.component.ContentStatus
import com.fanjv.netproxy.core.ui.component.TelegramBadgeColors
import com.fanjv.netproxy.core.ui.component.TelegramIconBadge
import com.fanjv.netproxy.core.ui.component.TopBarMenuAction
import com.fanjv.netproxy.core.ui.component.TopBarMoreMenu
import com.fanjv.netproxy.core.ui.component.groupedCardSection
import com.fanjv.netproxy.core.ui.component.rememberAppSnackbarHostState
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import com.fanjv.netproxy.navigation.LocalNavigator
import com.fanjv.netproxy.navigation.Route
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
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
internal fun SingBoxKernelSettingsScreen(
    viewModel: SingBoxConfigViewModel = com.fanjv.netproxy.core.di.netProxyViewModel(),
    onBack: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val snackbarHostState = rememberAppSnackbarHostState()
    val coroutineScope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface

    LaunchedEffect(Unit) { viewModel.refreshDocuments() }

    val configDocuments = state.documents.filter {
        it.category == SingBoxDocumentCategory.Config
    }
    val coreConfigDocuments = configDocuments.filter { it.section in CoreConfigSections }
    val advancedConfigDocuments = configDocuments.filter { it.section !in CoreConfigSections }
    val localRuleDocuments = state.documents.filter {
        it.category == SingBoxDocumentCategory.LocalRule
    }
    val runtimeDocuments = state.documents.filter {
        it.category == SingBoxDocumentCategory.Runtime
    }
    val checkSuccess = stringResource(R.string.singbox_check_success)
    val checkFailed = stringResource(R.string.singbox_check_failed)
    val updateRemoteRulesLabel = stringResource(R.string.singbox_update_remote_rules)
    val updateRemoteRulesSummary = stringResource(R.string.singbox_update_remote_rules_summary)
    val updatingRemoteRulesLabel = stringResource(R.string.singbox_updating_remote_rules)
    val resources = androidx.compose.ui.platform.LocalResources.current
    val triggerRemoteRuleUpdate: () -> Unit = {
        viewModel.updateRemoteRules { total, updated, failed, errorMessage ->
            coroutineScope.launch {
                val message = when {
                    errorMessage != null -> resources.getString(R.string.singbox_update_remote_rules_failed, errorMessage)
                    failed > 0 -> resources.getString(R.string.singbox_update_remote_rules_partial, updated, total, failed)
                    else -> resources.getString(R.string.singbox_update_remote_rules_success, updated, total)
                }
                val isError = errorMessage != null || failed > 0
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

    TopBarMoreMenu(
        actions = listOf(
            TopBarMenuAction(
                text = updateRemoteRulesLabel,
                enabled = state.documents.isNotEmpty() && !state.isUpdatingRemoteRules,
                onClick = triggerRemoteRuleUpdate,
            ),
            TopBarMenuAction(
                text = stringResource(R.string.restart_core),
                enabled = state.documents.isNotEmpty(),
                onClick = viewModel::restartService,
            ),
            TopBarMenuAction(
                text = stringResource(R.string.singbox_check_all),
                enabled = state.documents.isNotEmpty(),
                onClick = triggerCheckConfig,
            ),
        ),
        contentDescription = stringResource(R.string.more_actions),
    ) { moreButton ->
        Scaffold(
            snackbarHost = { AppSnackbarHost(snackbarHostState) },
            topBar = {
                BlurredBar(backdrop) {
                    AdaptiveTopAppBar(
                        color = barColor,
                        title = stringResource(R.string.kernel_settings),
                        navigationIcon = { BackIconButton(onClick = onBack) },
                        scrollBehavior = scrollBehavior,
                        actions = { moreButton() },
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
            ) {
                if (state.documents.isEmpty()) {
                    ContentStatus(
                        innerPadding,
                        stringResource(
                            if (state.documentsError) R.string.singbox_documents_load_failed
                            else R.string.singbox_documents_empty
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
                                onCheckConfig = triggerCheckConfig,
                                onUpdateRules = triggerRemoteRuleUpdate,
                                onRestartCore = viewModel::restartService,
                            )
                        }
                        if (coreConfigDocuments.isNotEmpty()) {
                            documentSection(
                                keyPrefix = "singbox_core",
                                title = { stringResource(R.string.singbox_section_core) },
                                documents = coreConfigDocuments,
                                onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                            )
                        }
                        if (localRuleDocuments.isNotEmpty()) {
                            groupedCardSection(
                                keyPrefix = "singbox_local_rules",
                                title = { stringResource(R.string.singbox_rule_files) },
                                items = listOf(
                                    CardItem("remote_rules_update") {
                                        ArrowPreference(
                                            title = updateRemoteRulesLabel,
                                            summary = when {
                                                state.isUpdatingRemoteRules -> updatingRemoteRulesLabel
                                                state.remoteRulesLastUpdated != null -> stringResource(
                                                    R.string.singbox_remote_rules_last_updated,
                                                    state.remoteRulesLastUpdated.orEmpty(),
                                                )
                                                else -> updateRemoteRulesSummary
                                            },
                                            enabled = !state.isUpdatingRemoteRules,
                                            startAction = {
                                                TelegramIconBadge(
                                                    imageVector = Icons.Rounded.CloudDownload,
                                                    backgroundColor = TelegramBadgeColors.Blue,
                                                )
                                            },
                                            onClick = triggerRemoteRuleUpdate,
                                        )
                                    }
                                ) + localRuleDocuments.map { document ->
                                    val (icon, tint) = documentBadge(document)
                                    CardItem(document.id) {
                                        ArrowPreference(
                                            title = documentTitle(document),
                                            summary = documentSummary(document),
                                            startAction = {
                                                TelegramIconBadge(
                                                    imageVector = icon,
                                                    backgroundColor = tint,
                                                )
                                            },
                                            onClick = { navigator.push(Route.JsonEdit(document.id)) },
                                        )
                                    }
                                },
                            )
                        }
                        if (advancedConfigDocuments.isNotEmpty()) {
                            documentSection(
                                keyPrefix = "singbox_advanced",
                                title = { stringResource(R.string.singbox_section_advanced) },
                                documents = advancedConfigDocuments,
                                onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                            )
                        }
                        if (runtimeDocuments.isNotEmpty()) {
                            documentSection(
                                keyPrefix = "singbox_runtime",
                                title = { stringResource(R.string.singbox_runtime_configs) },
                                documents = runtimeDocuments,
                                onOpen = { navigator.push(Route.JsonEdit(it.id)) },
                            )
                        }
                        item { Spacer(Modifier.height(80.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KernelQuickActionsCard(
    isUpdatingRemoteRules: Boolean,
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
                icon = Icons.Rounded.Verified,
                label = stringResource(R.string.singbox_action_check),
                accent = TelegramBadgeColors.Green,
                enabled = true,
                onClick = onCheckConfig,
                modifier = Modifier.weight(1f),
            )
            KernelActionTile(
                icon = Icons.Rounded.CloudDownload,
                label = stringResource(
                    if (isUpdatingRemoteRules) R.string.singbox_action_updating
                    else R.string.singbox_action_update_rules
                ),
                accent = TelegramBadgeColors.Blue,
                enabled = !isUpdatingRemoteRules,
                onClick = onUpdateRules,
                modifier = Modifier.weight(1f),
            )
            KernelActionTile(
                icon = Icons.Rounded.RestartAlt,
                label = stringResource(R.string.singbox_action_restart),
                accent = TelegramBadgeColors.Orange,
                enabled = true,
                onClick = onRestartCore,
                modifier = Modifier.weight(1f),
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

private fun androidx.compose.foundation.lazy.LazyListScope.documentSection(
    keyPrefix: String,
    title: @Composable () -> String,
    documents: List<SingBoxDocument>,
    onOpen: (SingBoxDocument) -> Unit,
) {
    groupedCardSection(
        keyPrefix = keyPrefix,
        title = title,
        items = documents.map { document ->
            val (icon, tint) = documentBadge(document)
            CardItem(document.id) {
                ArrowPreference(
                    title = documentTitle(document),
                    summary = documentSummary(document),
                    startAction = {
                        TelegramIconBadge(
                            imageVector = icon,
                            backgroundColor = tint,
                        )
                    },
                    onClick = { onOpen(document) },
                )
            }
        },
    )
}

internal fun documentBadge(document: SingBoxDocument): Pair<ImageVector, Color> {
    val key = document.section.ifEmpty { document.id }
    return when (key) {
        "log" -> Icons.Rounded.Description to TelegramBadgeColors.Teal
        "dns" -> Icons.Rounded.Dns to TelegramBadgeColors.Blue
        "route" -> Icons.AutoMirrored.Rounded.AltRoute to TelegramBadgeColors.Green
        "inbounds" -> Icons.Rounded.Input to TelegramBadgeColors.Cyan
        "outbounds" -> Icons.Rounded.Output to TelegramBadgeColors.Indigo
        "experimental" -> Icons.Rounded.Science to TelegramBadgeColors.Purple
        "singbox/config.json" -> Icons.Rounded.DataObject to TelegramBadgeColors.Orange
        "providers" -> Icons.Rounded.CloudQueue to TelegramBadgeColors.Blue
        "endpoints" -> Icons.Rounded.Hub to TelegramBadgeColors.Cyan
        "services" -> Icons.Rounded.MiscellaneousServices to TelegramBadgeColors.Purple
        "http_clients" -> Icons.Rounded.Http to TelegramBadgeColors.Teal
        "ntp" -> Icons.Rounded.Schedule to TelegramBadgeColors.Orange
        "certificate" -> Icons.Rounded.VerifiedUser to TelegramBadgeColors.Green
        "certificate_providers" -> Icons.Rounded.Security to TelegramBadgeColors.Indigo
        "network_namespaces" -> Icons.Rounded.Lan to TelegramBadgeColors.Pink
        else -> when (document.category) {
            SingBoxDocumentCategory.LocalRule -> {
                val lower = document.filename.lowercase()
                when {
                    "proxy" in lower -> Icons.Rounded.Public to TelegramBadgeColors.Blue
                    "direct" in lower -> Icons.Rounded.NearMe to TelegramBadgeColors.Green
                    "block" in lower || "reject" in lower -> Icons.Rounded.Block to TelegramBadgeColors.Red
                    else -> Icons.Rounded.Rule to TelegramBadgeColors.Orange
                }
            }
            SingBoxDocumentCategory.Runtime -> Icons.Rounded.Visibility to TelegramBadgeColors.Indigo
            SingBoxDocumentCategory.Config -> Icons.Rounded.Tune to TelegramBadgeColors.Blue
            SingBoxDocumentCategory.Inbound -> Icons.Rounded.Input to TelegramBadgeColors.Cyan
        }
    }
}

@Composable
internal fun documentTitle(document: SingBoxDocument): String = when (
    if (document.id == "inbound" || document.id.startsWith("inbound/")) document.id
    else document.section.ifEmpty { document.id }
) {
    "inbound" -> stringResource(R.string.inbound_full_json)
    "inbound/backend" -> stringResource(R.string.inbound_backend)
    "inbound/root_policy" -> stringResource(R.string.inbound_root_processes)
    "inbound/ipv6" -> stringResource(R.string.inbound_ipv6)
    "inbound/ebpf" -> stringResource(R.string.ebpf_core_settings)
    "inbound/tun" -> stringResource(R.string.tun_settings)
    "singbox/config.json" -> stringResource(R.string.singbox_document_full)
    "outbounds" -> stringResource(R.string.singbox_document_outbounds)
    "log" -> stringResource(R.string.singbox_document_log)
    "experimental" -> stringResource(R.string.singbox_document_experimental)
    "dns" -> stringResource(R.string.singbox_document_dns)
    "inbounds" -> stringResource(R.string.singbox_document_inbounds)
    "providers" -> stringResource(R.string.singbox_document_providers)
    "endpoints" -> stringResource(R.string.singbox_document_endpoints)
    "ntp" -> stringResource(R.string.singbox_document_ntp)
    "certificate" -> stringResource(R.string.singbox_document_certificate)
    "certificate_providers" -> stringResource(R.string.singbox_document_certificate_providers)
    "network_namespaces" -> stringResource(R.string.singbox_document_network_namespaces)
    "route" -> stringResource(R.string.singbox_document_route)
    "http_clients" -> stringResource(R.string.singbox_document_http_clients)
    "services" -> stringResource(R.string.singbox_document_services)
    else -> document.filename
}

@Composable
private fun documentSummary(document: SingBoxDocument): String {
    val description = when (document.section.ifEmpty { document.id }) {
        "singbox/config.json" -> stringResource(R.string.singbox_document_full_summary)
        "outbounds" -> stringResource(R.string.singbox_document_outbounds_summary)
        "log" -> stringResource(R.string.singbox_document_log_summary)
        "experimental" -> stringResource(R.string.singbox_document_experimental_summary)
        "dns" -> stringResource(R.string.singbox_document_dns_summary)
        "inbounds" -> stringResource(R.string.singbox_document_inbounds_summary)
        "providers" -> stringResource(R.string.singbox_document_providers_summary)
        "endpoints" -> stringResource(R.string.singbox_document_endpoints_summary)
        "ntp" -> stringResource(R.string.singbox_document_ntp_summary)
        "certificate" -> stringResource(R.string.singbox_document_certificate_summary)
        "certificate_providers" -> stringResource(R.string.singbox_document_certificate_providers_summary)
        "network_namespaces" -> stringResource(R.string.singbox_document_network_namespaces_summary)
        "route" -> stringResource(R.string.singbox_document_route_summary)
        "http_clients" -> stringResource(R.string.singbox_document_http_clients_summary)
        "services" -> stringResource(R.string.singbox_document_services_summary)
        else -> when (document.category) {
            SingBoxDocumentCategory.LocalRule -> stringResource(R.string.singbox_document_source_summary)
            SingBoxDocumentCategory.Runtime -> stringResource(R.string.singbox_document_runtime_summary)
            SingBoxDocumentCategory.Config -> stringResource(R.string.singbox_document_custom_summary)
            SingBoxDocumentCategory.Inbound -> stringResource(R.string.inbound_full_json)
        }
    }
    return if (document.editable) {
        "${document.filename} · $description"
    } else {
        "${document.filename} · ${stringResource(R.string.read_only)} · $description"
    }
}
