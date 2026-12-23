package com.fanjv.netproxy.feature.proxy.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fanjv.netproxy.core.config.policyGroupTypes
import com.fanjv.netproxy.core.ui.component.AppBarButton
import com.fanjv.netproxy.core.ui.component.AppBottomSheet
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppDialog as OverlayDialog
import com.fanjv.netproxy.core.ui.component.AppDialogButton
import com.fanjv.netproxy.core.ui.component.AppDropdown as OverlayDropdownPreference
import com.fanjv.netproxy.core.ui.component.AppOverlayList
import com.fanjv.netproxy.core.ui.component.AppOverlayListDivider
import com.fanjv.netproxy.core.ui.component.AppSnackbarHost
import com.fanjv.netproxy.core.ui.component.AppTopAppBar as TopAppBar
import com.fanjv.netproxy.core.ui.component.BlurredBar
import com.fanjv.netproxy.core.ui.component.ContentStatus
import com.fanjv.netproxy.core.ui.component.DialogActionRole
import com.fanjv.netproxy.core.ui.component.EmptyCatalog
import com.fanjv.netproxy.core.ui.component.ManagerMenu
import com.fanjv.netproxy.core.ui.component.SnackbarNoticeEffect
import com.fanjv.netproxy.core.ui.component.TelegramBadgeColors
import com.fanjv.netproxy.core.ui.component.TelegramIconBadge
import com.fanjv.netproxy.core.ui.component.appBarOverscroll
import com.fanjv.netproxy.core.ui.component.captureLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.component.deferredTopPadding
import com.fanjv.netproxy.core.ui.component.rememberAppSnackbarHostState
import com.fanjv.netproxy.core.ui.component.rememberBlurBackdrop
import com.fanjv.netproxy.core.ui.component.rememberLiquidGlassBackdrop
import com.fanjv.netproxy.core.ui.resolve
import com.fanjv.netproxy.core.ui.theme.isInDarkTheme
import com.fanjv.netproxy.feature.proxy.data.PolicyGroup
import com.fanjv.netproxy.feature.proxy.data.PolicyMember
import com.fanjv.netproxy.navigation.LocalNavigator
import com.fanjv.netproxy.navigation.Route
import com.fanjv.netproxy.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun PolicyScreen(
    bottomPadding: Dp,
    isActive: Boolean,
    viewModel: PolicyViewModel,
    preferences: PolicyDisplayPreferences,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val snackbar = rememberAppSnackbarHostState()
    val scroll = MiuixScrollBehavior()
    val pullToRefresh = rememberPullToRefreshState()
    val coroutineScope = rememberCoroutineScope()
    val refreshTexts = listOf(
        stringResource(Res.string.refresh_pulling),
        stringResource(Res.string.refresh_release),
        stringResource(Res.string.refresh_refresh),
        stringResource(Res.string.refresh_complete),
    )
    val backdrop = rememberBlurBackdrop()
    val liquidBackdrop = rememberLiquidGlassBackdrop()
    var layout by remember { mutableIntStateOf(preferences.getInt("layout_style", 0).coerceIn(0, 1)) }
    var density by remember { mutableIntStateOf(preferences.getInt("density", preferences.getInt("columns", 2) - 1).coerceIn(0, 2)) }
    var cardSize by remember { mutableIntStateOf(preferences.getInt("item_size", 0).coerceIn(0, 2)) }
    var sort by remember { mutableIntStateOf(preferences.getInt("sort", 3).coerceIn(0, 3)) }
    var selectedTag by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var showDisplay by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var onlyAvailable by rememberSaveable { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<PolicyGroup?>(null) }
    var nodeActions by remember { mutableStateOf<PolicyMember?>(null) }
    var addNode by remember { mutableStateOf<PolicyMember?>(null) }

    val groups = state.snapshot?.groups.orEmpty()
    val selectedIndex = groups.indexOfFirst { it.tag == selectedTag }.coerceAtLeast(0)
    val current = groups.getOrNull(selectedIndex)
    val openTags = expanded ?: listOfNotNull(current?.tag)
    val tabbed = layout == 0
    val activeNodeLatency = remember(state.live, state.nodeLatency, state.nodeLatencyIdentity, state.snapshot?.coreIdentity) {
        if (state.live && state.nodeLatencyIdentity == state.snapshot?.coreIdentity) state.nodeLatency else emptyMap()
    }
    val canTest = state.live && !state.operating
    val canManageCurrent = !state.stale && !state.operating && current?.type in policyGroupTypes
    val subscriptionSuffix = stringResource(Res.string.policy_subscription_group_suffix)

    val pagerState = rememberPagerState(
        initialPage = selectedIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)),
        pageCount = { groups.size.coerceAtLeast(1) },
    )
    LaunchedEffect(pagerState.currentPage, groups) {
        if (tabbed && groups.isNotEmpty()) {
            val tag = groups.getOrNull(pagerState.currentPage)?.tag
            if (!tag.isNullOrBlank() && tag != selectedTag) {
                selectedTag = tag
            }
        }
    }
    LaunchedEffect(selectedIndex, tabbed, groups.size) {
        if (tabbed && groups.isNotEmpty() && selectedIndex in groups.indices && pagerState.currentPage != selectedIndex) {
            pagerState.animateScrollToPage(selectedIndex)
        }
    }

    SnackbarNoticeEffect(state.noticeId, state.notice.resolve(), state.noticeIsError, snackbar, viewModel::clearNotice)

    nodeActions?.let { member ->
        AppBottomSheet(show = true, title = member.displayName, onDismissRequest = { nodeActions = null }) {
            AppOverlayList(Modifier.navigationBarsPadding()) {
                BasicComponent(
                    title = stringResource(Res.string.node_test_delay),
                    onClick = if (state.live && member.runtimeAvailable && !state.operating) ({
                        nodeActions = null
                        viewModel.testNode(member)
                    }) else null,
                )
                AppOverlayListDivider()
                BasicComponent(
                    title = stringResource(Res.string.policy_node_add_to_groups),
                    onClick = {
                        nodeActions = null
                        addNode = member
                    },
                )
            }
        }
    }
    addNode?.let { member ->
        val targets = groups.filter { it.type in policyGroupTypes && it.tag != member.tag }.map { it.tag }
        NodePolicyGroupPicker(targets, { addNode = null }) { tags ->
            addNode = null
            viewModel.addNodeToGroups(member, tags)
        }
    }

    ManagerMenu(
        entries = listOf(DropdownEntry(items = listOf(
            DropdownItem(
                text = stringResource(Res.string.node_test_current_group),
                enabled = canTest && current?.items?.any { it.runtimeAvailable } == true,
                onClick = { current?.let { viewModel.delay(it.tag) } },
            ),
            DropdownItem(
                text = stringResource(Res.string.node_display_settings),
                onClick = { showDisplay = true },
            ),
            DropdownItem(
                text = stringResource(Res.string.policy_manage_groups),
                children = listOf(
                    DropdownItem(
                        text = stringResource(Res.string.policy_add_group),
                        enabled = !state.operating,
                        onClick = { navigator.push(Route.PolicyGroupEdit()) },
                    ),
                    DropdownItem(
                        text = stringResource(Res.string.policy_create_subscription_groups),
                        enabled = !state.stale && !state.operating,
                        onClick = { viewModel.createSubscriptionGroups(subscriptionSuffix) },
                    ),
                    DropdownItem(
                        text = stringResource(Res.string.policy_edit_current_group),
                        enabled = canManageCurrent,
                        onClick = { current?.let { navigator.push(Route.PolicyGroupEdit(it.tag)) } },
                    ),
                    DropdownItem(
                        text = stringResource(Res.string.policy_delete_current_group),
                        enabled = canManageCurrent,
                        onClick = { deleteTarget = current },
                    ),
                ),
            ),
        ))),
        description = stringResource(Res.string.more_actions),
    ) { moreButton ->
        Scaffold(
            snackbarHost = { AppSnackbarHost(snackbar, Modifier.padding(bottom = bottomPadding)) },
            topBar = {
                BlurredBar(backdrop, liquidBackdrop) {
                    TopAppBar(
                        title = stringResource(Res.string.proxies),
                        scrollBehavior = scroll,
                        actions = {
                            if (groups.isNotEmpty()) {
                                AppBarButton(
                                    onClick = {
                                        if (showSearch) {
                                            searchQuery = ""
                                            showSearch = false
                                        } else {
                                            showSearch = true
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                        contentDescription = stringResource(Res.string.policy_search_hint),
                                        tint = if (showSearch || searchQuery.isNotBlank()) colorScheme.primary else colorScheme.onSurface,
                                    )
                                }
                                AppBarButton(
                                    enabled = canTest && current?.items?.any { it.runtimeAvailable } == true,
                                    onClick = { current?.let { viewModel.delay(it.tag) } },
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                        contentDescription = stringResource(Res.string.node_test_current_group),
                                        tint = colorScheme.onSurface,
                                    )
                                }
                            }
                            moreButton()
                        },
                        bottomContent = {
                            if (tabbed && groups.isNotEmpty()) {
                                PolicyGroupTabs(
                                    labels = groups.map { it.tag },
                                    selectedIndex = selectedIndex,
                                    onSelect = { index ->
                                        groups.getOrNull(index)?.let { selectedTag = it.tag }
                                        coroutineScope.launch {
                                            if (index in groups.indices) pagerState.animateScrollToPage(index)
                                        }
                                    },
                                    backdrop = backdrop,
                                    modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp)
                                        .deferredTopPadding { 12.dp * (1f - scroll.state.collapsedFraction) },
                                )
                            }
                        },
                    )
                }
            },
            contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
        ) { padding ->
            val direction = LocalLayoutDirection.current
            Box(
                Modifier.fillMaxSize()
                    .captureLiquidGlassBackdrop(liquidBackdrop)
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            ) {
                PullToRefresh(
                    isRefreshing = state.refreshing,
                    onRefresh = { viewModel.refresh(showProgress = true) },
                    pullToRefreshState = pullToRefresh,
                    topAppBarScrollBehavior = scroll,
                    refreshTexts = refreshTexts,
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + if (tabbed) 6.dp else 0.dp,
                        start = padding.calculateStartPadding(direction),
                        end = padding.calculateEndPadding(direction),
                    ),
                ) {
                    if (groups.isEmpty() && isActive) {
                        ContentStatus(
                            padding = PaddingValues(top = padding.calculateTopPadding(), bottom = bottomPadding),
                            text = stringResource(if (state.stale) Res.string.nodes_read_failed else Res.string.policy_empty),
                            loading = state.loading,
                        )
                    } else if (tabbed && groups.isNotEmpty()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                        ) { page ->
                            val group = groups.getOrNull(page) ?: return@HorizontalPager
                            val sortedMembers = remember(group.items, sort, state.live, activeNodeLatency, searchQuery, onlyAvailable) {
                                group.displayMembers(sort, state.live, activeNodeLatency).filterMembers(
                                    query = searchQuery,
                                    onlyAvailable = onlyAvailable,
                                    live = state.live,
                                    nodeLatency = activeNodeLatency,
                                )
                            }
                            val spacing = if (density == 2) 8.dp else 10.dp
                            val gridState = rememberLazyGridState()
                            val selectedMemberTag = state.selectedMember(group)
                            val selectedMemberName = group.items.firstOrNull { it.tag == selectedMemberTag }?.displayName
                                ?: selectedMemberTag
                            val groupCanTest = canTest && group.items.any { it.runtimeAvailable }
                            val groupCanEdit = !state.stale && !state.operating && group.type in policyGroupTypes
                            val headerOffset = (if (state.stale || state.data.runtimeUnavailable) 1 else 0) +
                                (if (showSearch) 1 else 0) + 2 +
                                (if (group.unavailableProviders.isNotEmpty()) 1 else 0)

                            LazyVerticalGrid(
                                columns = GridCells.Fixed(density + 1),
                                state = gridState,
                                modifier = Modifier.fillMaxSize().scrollEndHaptic().appBarOverscroll(scroll)
                                    .nestedScroll(scroll.nestedScrollConnection),
                                contentPadding = PaddingValues(
                                    start = padding.calculateStartPadding(direction) + 12.dp,
                                    top = padding.calculateTopPadding() + 6.dp,
                                    end = padding.calculateEndPadding(direction) + 12.dp,
                                    bottom = padding.calculateBottomPadding() + bottomPadding + 84.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                overscrollEffect = null,
                            ) {
                                if (state.stale || state.data.runtimeUnavailable) {
                                    item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                                        SmallTitle(stringResource(
                                            if (state.stale) Res.string.nodes_read_failed else Res.string.policy_runtime_unavailable
                                        ))
                                    }
                                }
                                if (showSearch) {
                                    item(key = "search_bar", span = { GridItemSpan(maxLineSpan) }) {
                                        PolicySearchBar(
                                            query = searchQuery,
                                            onQueryChange = { searchQuery = it },
                                            onClose = {
                                                searchQuery = ""
                                                showSearch = false
                                            },
                                        )
                                    }
                                }
                                item(key = "quick_chips", span = { GridItemSpan(maxLineSpan) }) {
                                    PolicyQuickControlBar(
                                        sort = sort,
                                        onlyAvailable = onlyAvailable,
                                        onSelectSort = { nextSort ->
                                            sort = nextSort
                                            preferences.putInt("sort", nextSort)
                                        },
                                        onToggleAvailable = { onlyAvailable = !onlyAvailable },
                                    )
                                }
                                item(key = "banner:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                    PolicyGroupSummaryBanner(
                                        group = group,
                                        selectedName = selectedMemberName,
                                        canTest = groupCanTest,
                                        canEdit = groupCanEdit,
                                        onTest = { viewModel.delay(group.tag) },
                                        onEdit = { navigator.push(Route.PolicyGroupEdit(group.tag)) },
                                        onLocateSelected = selectedMemberTag.takeIf { it.isNotBlank() }?.let { targetTag ->
                                            {
                                                val idx = sortedMembers.indexOfFirst { it.tag == targetTag }
                                                if (idx >= 0) {
                                                    coroutineScope.launch {
                                                        gridState.animateScrollToItem(headerOffset + idx)
                                                    }
                                                }
                                            }
                                        },
                                    )
                                }
                                if (group.unavailableProviders.isNotEmpty()) {
                                    item(key = "providers:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                        SmallTitle(stringResource(Res.string.policy_providers_unavailable, group.unavailableProviders.joinToString()))
                                    }
                                }
                                if (sortedMembers.isEmpty()) {
                                    item(key = "empty:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                        EmptyCatalog(
                                            text = stringResource(
                                                if (group.items.isNotEmpty() && (searchQuery.isNotBlank() || onlyAvailable)) {
                                                    Res.string.policy_no_search_results
                                                } else {
                                                    Res.string.node_group_empty
                                                }
                                            ),
                                            onRefresh = null,
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                        )
                                    }
                                }
                                items(sortedMembers, key = { member ->
                                    "member:${group.tag.length}:${group.tag}${member.tag}"
                                }) { member ->
                                    val memberLatency = activeNodeLatency[member.tag]
                                        ?: member.delay.takeIf { state.live && it > 0 }?.toString()
                                    PolicyNodeCard(
                                        title = member.displayName,
                                        protocol = member.type.uppercase(),
                                        latency = memberLatency,
                                        selected = selectedMemberTag == member.tag,
                                        enabled = state.canSelect(group, member),
                                        itemSize = cardSize,
                                        onClick = { viewModel.select(group.tag, member.tag) },
                                        onLongClick = { nodeActions = member },
                                    )
                                }
                            }
                        }
                    } else {
                        val spacing = if (density == 2) 8.dp else 10.dp
                        val gridState = key(layout) { rememberLazyGridState() }
                        val shown = groups.map { group ->
                            if (group.tag !in openTags) group
                            else key(group.tag) {
                                val members = remember(group.items, sort, state.live, activeNodeLatency, searchQuery, onlyAvailable) {
                                    group.displayMembers(sort, state.live, activeNodeLatency).filterMembers(
                                        query = searchQuery,
                                        onlyAvailable = onlyAvailable,
                                        live = state.live,
                                        nodeLatency = activeNodeLatency,
                                    )
                                }
                                group.copy(items = members)
                            }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(density + 1),
                            state = gridState,
                            modifier = Modifier.fillMaxSize().scrollEndHaptic().appBarOverscroll(scroll)
                                .nestedScroll(scroll.nestedScrollConnection),
                            contentPadding = PaddingValues(
                                start = padding.calculateStartPadding(direction) + 12.dp,
                                top = padding.calculateTopPadding() + 12.dp,
                                end = padding.calculateEndPadding(direction) + 12.dp,
                                bottom = padding.calculateBottomPadding() + bottomPadding + 84.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            verticalArrangement = Arrangement.spacedBy(spacing),
                            overscrollEffect = null,
                        ) {
                            if (groups.isNotEmpty() && (state.stale || state.data.runtimeUnavailable)) {
                                item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                                    SmallTitle(stringResource(
                                        if (state.stale) Res.string.nodes_read_failed else Res.string.policy_runtime_unavailable
                                    ))
                                }
                            }
                            if (showSearch) {
                                item(key = "search_bar", span = { GridItemSpan(maxLineSpan) }) {
                                    PolicySearchBar(
                                        query = searchQuery,
                                        onQueryChange = { searchQuery = it },
                                        onClose = {
                                            searchQuery = ""
                                            showSearch = false
                                        },
                                    )
                                }
                            }
                            item(key = "quick_chips", span = { GridItemSpan(maxLineSpan) }) {
                                PolicyQuickControlBar(
                                    sort = sort,
                                    onlyAvailable = onlyAvailable,
                                    onSelectSort = { nextSort ->
                                        sort = nextSort
                                        preferences.putInt("sort", nextSort)
                                    },
                                    onToggleAvailable = { onlyAvailable = !onlyAvailable },
                                )
                            }
                            shown.forEach { group ->
                                val rawGroup = groups.firstOrNull { it.tag == group.tag } ?: group
                                val open = group.tag in openTags
                                val selectedMemberTag = state.selectedMember(rawGroup)
                                val selectedMemberName = rawGroup.items.firstOrNull { it.tag == selectedMemberTag }?.displayName
                                    ?: selectedMemberTag
                                val groupCanTest = canTest && rawGroup.items.any { it.runtimeAvailable }
                                val groupCanEdit = !state.stale && !state.operating && rawGroup.type in policyGroupTypes
                                item(key = "group:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                    PolicyGroupHeader(
                                        group = rawGroup,
                                        selectedName = selectedMemberName,
                                        expanded = open,
                                        canTest = groupCanTest,
                                        canEdit = groupCanEdit,
                                        onTest = { viewModel.delay(group.tag) },
                                        onEdit = { navigator.push(Route.PolicyGroupEdit(group.tag)) },
                                        onClick = {
                                            selectedTag = group.tag
                                            expanded = if (open) openTags - group.tag else openTags + group.tag
                                        },
                                    )
                                }
                                if (open) {
                                    if (group.unavailableProviders.isNotEmpty()) {
                                        item(key = "providers:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                            SmallTitle(stringResource(Res.string.policy_providers_unavailable, group.unavailableProviders.joinToString()))
                                        }
                                    }
                                    if (group.items.isEmpty()) {
                                        item(key = "empty:${group.tag}", span = { GridItemSpan(maxLineSpan) }) {
                                            EmptyCatalog(
                                                text = stringResource(
                                                    if (rawGroup.items.isNotEmpty() && (searchQuery.isNotBlank() || onlyAvailable)) {
                                                        Res.string.policy_no_search_results
                                                    } else {
                                                        Res.string.node_group_empty
                                                    }
                                                ),
                                                onRefresh = null,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                            )
                                        }
                                    }
                                    items(group.items, key = { member ->
                                        "member:${group.tag.length}:${group.tag}${member.tag}"
                                    }) { member ->
                                        val memberLatency = activeNodeLatency[member.tag]
                                            ?: member.delay.takeIf { state.live && it > 0 }?.toString()
                                        PolicyNodeCard(
                                            title = member.displayName,
                                            protocol = member.type.uppercase(),
                                            latency = memberLatency,
                                            selected = selectedMemberTag == member.tag,
                                            enabled = state.canSelect(rawGroup, member),
                                            itemSize = cardSize,
                                            onClick = { viewModel.select(group.tag, member.tag) },
                                            onLongClick = { nodeActions = member },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = deleteTarget
    OverlayDialog(
        show = target != null,
        title = stringResource(Res.string.policy_delete_current_group),
        summary = target?.let { stringResource(Res.string.policy_delete_group_summary, it.tag) },
        onDismissRequest = { deleteTarget = null },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppDialogButton(
                text = stringResource(Res.string.common_cancel),
                onClick = { deleteTarget = null },
                modifier = Modifier.weight(1f),
            )
            AppDialogButton(
                text = stringResource(Res.string.common_delete),
                onClick = {
                    deleteTarget = null
                    target?.let { viewModel.deleteGroup(it.tag, it.type) }
                },
                enabled = target != null && !state.stale && !state.operating,
                modifier = Modifier.weight(1f),
                role = DialogActionRole.Destructive,
            )
        }
    }

    OverlayDialog(
        show = showDisplay,
        title = stringResource(Res.string.node_display_settings),
        onDismissRequest = { showDisplay = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppOverlayList(Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = stringResource(Res.string.node_layout_style),
                    items = listOf(stringResource(Res.string.node_layout_tabs), stringResource(Res.string.node_layout_list)),
                    selectedIndex = layout,
                    onSelectedIndexChange = { layout = it; preferences.putInt("layout_style", it) },
                )
                AppOverlayListDivider()
                OverlayDropdownPreference(
                    title = stringResource(Res.string.node_sort),
                    items = listOf(Res.string.node_sort_default, Res.string.node_sort_name, Res.string.node_sort_protocol,
                        Res.string.node_sort_latency).map { stringResource(it) },
                    selectedIndex = sort,
                    onSelectedIndexChange = { sort = it; preferences.putInt("sort", it) },
                )
                AppOverlayListDivider()
                OverlayDropdownPreference(
                    title = stringResource(Res.string.node_density),
                    items = listOf(Res.string.node_density_spacious, Res.string.node_density_standard,
                        Res.string.node_density_compact).map { stringResource(it) },
                    selectedIndex = density,
                    onSelectedIndexChange = { density = it; preferences.putInt("density", it) },
                )
                AppOverlayListDivider()
                OverlayDropdownPreference(
                    title = stringResource(Res.string.node_card_size),
                    items = listOf(Res.string.node_card_size_standard, Res.string.node_card_size_compact,
                        Res.string.node_card_size_minimal).map { stringResource(it) },
                    selectedIndex = cardSize,
                    onSelectedIndexChange = { cardSize = it; preferences.putInt("item_size", it) },
                )
            }
            AppDialogButton(
                text = stringResource(Res.string.common_done),
                modifier = Modifier.fillMaxWidth(),
                role = DialogActionRole.Primary,
                onClick = { showDisplay = false },
            )
        }
    }
}

@Composable
private fun PolicySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    GlassTextField(
        value = query,
        onValueChange = onQueryChange,
        label = stringResource(Res.string.policy_search_hint),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .clickable(onClick = onClose)
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        },
    )
}

@Composable
private fun PolicyQuickControlBar(
    sort: Int,
    onlyAvailable: Boolean,
    onSelectSort: (Int) -> Unit,
    onToggleAvailable: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "sort_latency") {
            PolicyFilterChip(
                text = stringResource(Res.string.policy_sort_latency),
                selected = sort == 3,
                onClick = { onSelectSort(3) },
            )
        }
        item(key = "sort_default") {
            PolicyFilterChip(
                text = stringResource(Res.string.policy_sort_default),
                selected = sort == 0,
                onClick = { onSelectSort(0) },
            )
        }
        item(key = "sort_name") {
            PolicyFilterChip(
                text = stringResource(Res.string.policy_sort_name),
                selected = sort == 1,
                onClick = { onSelectSort(1) },
            )
        }
        item(key = "filter_available") {
            PolicyFilterChip(
                text = stringResource(Res.string.policy_filter_available),
                selected = onlyAvailable,
                accent = TelegramBadgeColors.Green,
                onClick = onToggleAvailable,
            )
        }
    }
}

@Composable
private fun PolicyFilterChip(
    text: String,
    selected: Boolean,
    accent: Color = colorScheme.primary,
    onClick: () -> Unit,
) {
    val isDark = isInDarkTheme()
    val bgColor = if (selected) {
        accent.copy(alpha = if (isDark) 0.24f else 0.14f)
    } else {
        colorScheme.surfaceContainer
    }
    val textColor = if (selected) accent else colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun NodePolicyGroupPicker(groups: List<String>, dismiss: () -> Unit, save: (Set<String>) -> Unit) {
    var checked by remember { mutableStateOf(emptySet<String>()) }
    OverlayDialog(show = true, title = stringResource(Res.string.policy_node_add_to_groups), onDismissRequest = dismiss) {
        if (groups.isEmpty()) Text(stringResource(Res.string.policy_group_no_choices))
        LazyColumn(Modifier.heightIn(max = 320.dp)) {
            items(groups, key = { it }) { tag ->
                CheckboxPreference(
                    title = tag,
                    checked = tag in checked,
                    onCheckedChange = { value -> checked = if (value) checked + tag else checked - tag },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppDialogButton(stringResource(Res.string.common_cancel), modifier = Modifier.weight(1f), onClick = dismiss)
            AppDialogButton(
                stringResource(Res.string.common_done),
                modifier = Modifier.weight(1f),
                enabled = checked.isNotEmpty(),
                onClick = { save(checked) },
            )
        }
    }
}

@Composable
private fun policyGroupVisual(type: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color> = when (type.lowercase()) {
    "urltest" -> MiuixIcons.Symbol.MindMap.toImageVector() to TelegramBadgeColors.Green
    "selector" -> MiuixIcons.Symbol.Settings.toImageVector() to TelegramBadgeColors.Blue
    else -> MiuixIcons.Symbol.Router.toImageVector() to TelegramBadgeColors.Purple
}

@Composable
private fun policyGroupTypeLabel(type: String): String = when (type.lowercase()) {
    "selector" -> stringResource(Res.string.policy_type_selector)
    "urltest" -> stringResource(Res.string.policy_type_urltest)
    "fallback" -> stringResource(Res.string.policy_type_fallback)
    else -> type.uppercase().ifBlank { "GROUP" }
}

@Composable
private fun PolicyGroupSummaryBanner(
    group: PolicyGroup,
    selectedName: String,
    canTest: Boolean,
    canEdit: Boolean,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onLocateSelected: (() -> Unit)? = null,
) {
    val isDark = isInDarkTheme()
    val (icon, badgeColor) = policyGroupVisual(group.type)
    AppContentCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onLocateSelected,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TelegramIconBadge(
                imageVector = icon,
                backgroundColor = badgeColor,
                size = 38.dp,
                iconSize = 20.dp,
                modifier = Modifier.padding(end = 0.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = group.tag,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = if (isDark) 0.22f else 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = policyGroupTypeLabel(group.type),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            maxLines = 1,
                        )
                    }
                }
                val countLabel = policyGroupMemberCountLabel(group)
                val subtitle = buildString {
                    if (selectedName.isNotBlank()) {
                        append(stringResource(Res.string.policy_current_selected, selectedName))
                        append(" · ")
                    }
                    append(countLabel)
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = if (onLocateSelected != null) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canEdit) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f))
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Edit.toImageVector(),
                        contentDescription = stringResource(Res.string.policy_edit_group_action),
                        tint = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (canTest) colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.12f)
                        else colorScheme.surfaceContainer.copy(alpha = 0.6f)
                    )
                    .clickable(enabled = canTest, onClick = onTest)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                    contentDescription = stringResource(Res.string.node_test_current_group),
                    tint = if (canTest) colorScheme.primary else colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(Res.string.policy_quick_test),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canTest) colorScheme.primary else colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PolicyGroupHeader(
    group: PolicyGroup,
    selectedName: String,
    expanded: Boolean,
    canTest: Boolean,
    canEdit: Boolean,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onClick: () -> Unit,
) {
    val isDark = isInDarkTheme()
    val (icon, badgeColor) = policyGroupVisual(group.type)
    AppContentCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
        onClick = onClick,
        onLongPress = if (canEdit) onEdit else null,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TelegramIconBadge(
                imageVector = icon,
                backgroundColor = badgeColor,
                size = 34.dp,
                iconSize = 18.dp,
                modifier = Modifier.padding(end = 0.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = group.tag,
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(badgeColor.copy(alpha = if (isDark) 0.22f else 0.12f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = policyGroupTypeLabel(group.type),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            maxLines = 1,
                        )
                    }
                }
                val countLabel = policyGroupMemberCountLabel(group)
                val subtitle = buildString {
                    if (selectedName.isNotBlank()) {
                        append(selectedName)
                        append(" · ")
                    }
                    append(countLabel)
                }
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canEdit) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(colorScheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f))
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Edit.toImageVector(),
                        contentDescription = stringResource(Res.string.policy_edit_group_action),
                        modifier = Modifier.size(15.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (canTest) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.11f))
                        .clickable(onClick = onTest)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                        contentDescription = stringResource(Res.string.node_test_current_group),
                        modifier = Modifier.size(16.dp),
                        tint = colorScheme.primary,
                    )
                }
            }
            Icon(
                imageVector = if (expanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore1.toImageVector(),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colorScheme.onSurfaceVariantActions,
            )
        }
    }
}

val PolicyMember.displayName: String
    get() = name.ifEmpty { tag }

fun PolicyGroup.displayMembers(sort: Int, live: Boolean): List<PolicyMember> =
    displayMembers(sort, live, emptyMap())

fun PolicyGroup.displayMembers(
    sort: Int,
    live: Boolean,
    nodeLatency: Map<String, String>,
): List<PolicyMember> = when (sort) {
    1, 2 -> {
        // 每个名称只做一次 Unicode 小写转换，同名成员仍按配置顺序排列。
        val keyed = items.map { it to it.displayName.lowercase() }
        keyed.sortedWith(compareBy({ if (sort == 2) it.first.type else "" }, { it.second })).map { it.first }
    }
    3 -> if (live) {
        items.sortedBy { member ->
            val single = nodeLatency[member.tag]?.toIntOrNull()?.takeIf { it > 0 }
            val groupDelay = member.delay.takeIf { it > 0 }
            single ?: groupDelay ?: Int.MAX_VALUE
        }
    } else items
    else -> items
}

private fun List<PolicyMember>.filterMembers(
    query: String,
    onlyAvailable: Boolean,
    live: Boolean,
    nodeLatency: Map<String, String>,
): List<PolicyMember> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() && !onlyAvailable) return this
    return filter { member ->
        val matchesQuery = trimmed.isEmpty() ||
            member.displayName.contains(trimmed, ignoreCase = true) ||
            member.tag.contains(trimmed, ignoreCase = true) ||
            member.type.contains(trimmed, ignoreCase = true)
        val matchesAvailable = if (!onlyAvailable) {
            true
        } else if (live) {
            val single = nodeLatency[member.tag]
            val singleMs = single?.toIntOrNull()
            when {
                singleMs != null -> singleMs > 0
                single == "failed" || single == "timeout" -> false
                member.delay > 0 -> true
                else -> false
            }
        } else {
            member.runtimeAvailable
        }
        matchesQuery && matchesAvailable
    }
}

private val PolicyBuiltInOrGroupTypes = setOf(
    "direct", "block", "reject", "dns", "selector", "urltest", "fallback",
)

internal fun PolicyMember.isRealProxyNode(): Boolean =
    type.isNotBlank() && type.lowercase() !in PolicyBuiltInOrGroupTypes

@Composable
private fun policyGroupMemberCountLabel(group: PolicyGroup): String {
    val nodeCount = group.items.count { it.isRealProxyNode() }
    val policyCount = group.items.size - nodeCount
    return when {
        nodeCount > 0 && policyCount > 0 -> stringResource(Res.string.policy_nodes_and_policies, nodeCount, policyCount)
        nodeCount > 0 -> stringResource(Res.string.node_count, nodeCount)
        policyCount > 0 -> stringResource(Res.string.policy_item_count, policyCount)
        else -> stringResource(Res.string.node_count, 0)
    }
}
