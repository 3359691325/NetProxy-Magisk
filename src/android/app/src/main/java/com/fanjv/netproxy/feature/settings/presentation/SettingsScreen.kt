package com.fanjv.netproxy.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContactPage
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fanjv.netproxy.BuildConfig
import com.fanjv.netproxy.R
import com.fanjv.netproxy.core.di.netProxyViewModel
import com.fanjv.netproxy.core.ui.component.AppTopAppBar as TopAppBar
import com.fanjv.netproxy.core.ui.component.BlurredBar
import com.fanjv.netproxy.core.ui.component.CardItem
import com.fanjv.netproxy.core.ui.component.LocalModuleAvailability
import com.fanjv.netproxy.core.ui.component.TelegramBadgeColors
import com.fanjv.netproxy.core.ui.component.TelegramIconBadge
import com.fanjv.netproxy.core.ui.component.appBarOverscroll
import com.fanjv.netproxy.core.ui.component.groupedCardSection
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import com.fanjv.netproxy.navigation.LocalNavigator
import com.fanjv.netproxy.navigation.Route
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 设置页：Nekogram / Telegram 风格居中品牌头与彩色圆角图标分组卡片。 */
@Composable
internal fun SettingsScreen(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    isActive: Boolean = true,
    viewModel: SettingsViewModel = netProxyViewModel()
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val available = LocalModuleAvailability.current?.available == true
    val navigator = LocalNavigator.current

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val blurActive = backdrop != null
    val barColor = if (blurActive) Color.Transparent else colorScheme.surface

    LifecycleResumeEffect(isActive, available) {
        viewModel.setVisible(isActive && available)
        onPauseOrDispose { if (isActive && available) viewModel.setVisible(false) }
    }

    Scaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.settings),
                    scrollBehavior = scrollBehavior
                )
            }
        },
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .appBarOverscroll(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 14.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                item(key = "settings_hero_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            colorScheme.primary.copy(alpha = 0.24f),
                                            colorScheme.primary.copy(alpha = 0.10f),
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = BuildConfig.VERSION_NAME,
                            fontSize = 13.sp,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                groupedCardSection(
                    keyPrefix = "settings_entries",
                    title = { stringResource(R.string.settings_section_proxy) },
                    titleTopPadding = 12.dp,
                    items = listOf(
                        CardItem("inbound") {
                            ArrowPreference(
                                title = stringResource(R.string.inbound_settings),
                                summary = stringResource(R.string.inbound_settings_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.Router,
                                        backgroundColor = TelegramBadgeColors.Blue,
                                    )
                                },
                                onClick = { navigator.push(Route.InboundSettings) }
                            )
                        },
                        CardItem("network") {
                            ArrowPreference(
                                title = stringResource(R.string.network_matching),
                                summary = stringResource(R.string.network_matching_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.Wifi,
                                        backgroundColor = TelegramBadgeColors.Cyan,
                                    )
                                },
                                onClick = { navigator.push(Route.NetworkMatching) }
                            )
                        },
                        CardItem("routing") {
                            ArrowPreference(
                                title = stringResource(R.string.routing_rules),
                                summary = stringResource(R.string.routing_rules_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.AutoMirrored.Rounded.AltRoute,
                                        backgroundColor = TelegramBadgeColors.Green,
                                    )
                                },
                                onClick = { navigator.push(Route.RoutingRules) }
                            )
                        },
                        CardItem("kernel") {
                            ArrowPreference(
                                title = stringResource(R.string.kernel_settings),
                                summary = stringResource(R.string.kernel_settings_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.Memory,
                                        backgroundColor = TelegramBadgeColors.Orange,
                                    )
                                },
                                onClick = { navigator.push(Route.KernelSettings) }
                            )
                        },
                    ),
                )

                groupedCardSection(
                    keyPrefix = "settings_general",
                    title = { stringResource(R.string.settings_section_general) },
                    items = buildList {
                        if (available) add(CardItem("autoStart") {
                            SwitchPreference(
                                title = stringResource(R.string.auto_start),
                                summary = stringResource(R.string.auto_start_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.PowerSettingsNew,
                                        backgroundColor = TelegramBadgeColors.Green,
                                    )
                                },
                                checked = settings.autoStartEnabled,
                                enabled = settings.hasLoaded,
                                onCheckedChange = { viewModel.setAutoStartEnabled(it) }
                            )
                        })
                        add(CardItem("theme") {
                            ArrowPreference(
                                title = stringResource(R.string.settings_theme),
                                summary = stringResource(R.string.settings_theme_summary),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.Palette,
                                        backgroundColor = TelegramBadgeColors.Purple,
                                    )
                                },
                                onClick = { navigator.push(Route.ThemeSettings) }
                            )
                        })
                    },
                )

                groupedCardSection(
                    keyPrefix = "settings_support",
                    title = { stringResource(R.string.settings_section_support) },
                    outerBottomPadding = 12.dp,
                    items = listOf(
                        CardItem("logs") {
                            ArrowPreference(
                                title = stringResource(R.string.logs),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.BugReport,
                                        backgroundColor = TelegramBadgeColors.Red,
                                    )
                                },
                                onClick = { navigator.push(Route.Logs) }
                            )
                        },
                        CardItem("about") {
                            ArrowPreference(
                                title = stringResource(R.string.about),
                                startAction = {
                                    TelegramIconBadge(
                                        imageVector = Icons.Rounded.ContactPage,
                                        backgroundColor = TelegramBadgeColors.Teal,
                                    )
                                },
                                onClick = { navigator.push(Route.About) }
                            )
                        },
                    ),
                )
                item {
                    Spacer(Modifier.height(80.dp + bottomPadding))
                }
            }
        }
    }
}
