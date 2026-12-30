package com.sukisu.ultra.ui.screen.superuser

import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AppInfo
import com.sukisu.ultra.ui.component.AppIconImage
import com.sukisu.ultra.ui.component.ScrollToTopOnChange
import com.sukisu.ultra.ui.component.SearchEmptyHintMiuix
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.GlassActionMenuOrFallback
import com.sukisu.ultra.ui.component.miuix.GlassPopupAnchorIcon
import com.sukisu.ultra.ui.component.miuix.SearchBarFake
import com.sukisu.ultra.ui.component.miuix.SearchBox
import com.sukisu.ultra.ui.component.miuix.SearchPager
import com.sukisu.ultra.ui.component.statustag.StatusTag
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.horizontalOnly
import com.sukisu.ultra.ui.util.verticalOnly
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.ownerNameForUid
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.expandTopBar
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.viewmodel.AppSortType
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem as GlassDropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.layerBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val AppIconShape = RoundedCornerShape(14.dp)

@Composable
private fun SuperUserHeader(
    grantedCount: Int,
    totalCount: Int,
    filter: AppFilter,
    onFilterChange: (AppFilter) -> Unit,
    showSystemApps: Boolean,
    onToggleShowSystemApps: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current

    @Composable
    fun Chip(selected: Boolean, label: String, onClick: () -> Unit) {
        Text(
            text = label,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) colorScheme.primary else colorScheme.surfaceContainer)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onClick()
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceVariantSummary,
        )
    }

    Column(
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.superuser_granted_summary, grantedCount, totalCount),
            modifier = Modifier.padding(horizontal = 4.dp),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip(filter == AppFilter.All, stringResource(R.string.superuser_filter_all)) {
                onFilterChange(AppFilter.All)
            }
            Chip(filter == AppFilter.Root, stringResource(R.string.superuser_filter_root)) { onFilterChange(AppFilter.Root) }
            Chip(filter == AppFilter.Custom, stringResource(R.string.profile_custom)) {
                onFilterChange(AppFilter.Custom)
            }
            Chip(showSystemApps, stringResource(R.string.superuser_filter_system), onToggleShowSystemApps)
        }
    }
}

@Composable
fun SuperUserPagerMiuix(
    uiState: SuperUserUiState,
    actions: SuperUserActions,
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val searchStatus = uiState.searchStatus.copy(label = stringResource(R.string.search_apps))
    val enableBlur = LocalEnableBlur.current
    val density = LocalDensity.current

    val scrollBehavior = MiuixScrollBehavior()
    val dynamicTopPadding by remember {
        derivedStateOf { 12.dp * (1f - scrollBehavior.state.collapsedFraction) }
    }

    val backdrop = rememberBlurBackdrop(enableBlur, registerForOverlays = isCurrentPage)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        // The expanded search pager already paints its own scrim; hiding the bar keeps its
        // surface and blur band from showing through the scrim as a dark rectangle.
        topBarVisible = !searchStatus.shouldExpand(),
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                searchStatus.TopAppBarAnim(backgroundColor = barColor) {
                    TopAppBar(
                        color = barColor,
                        title = customText(CustomTextKey.PAGE_SUPERUSER),
                        navigationIcon = {
                            TopBarIconButton(
                                onClick = actions.onOpenSulog,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.LogProfile),
                                    tint = colorScheme.onSurface,
                                    contentDescription = stringResource(R.string.settings_sulog)
                                )
                            }
                        },
                        actions = {
                            val showSortPopup = remember { mutableStateOf(false) }
                            val sortEntries = listOf(
                                AppSortType.NAME to R.string.sort_by_name,
                                AppSortType.PACKAGE_NAME to R.string.sort_by_package_name,
                                AppSortType.INSTALL_TIME to R.string.sort_by_install_time,
                                AppSortType.UPDATE_TIME to R.string.sort_by_update_time,
                            )
                            val sortConfig = uiState.sortConfig
                            val sortGroupSize = sortEntries.size + 1
                            GlassActionMenuOrFallback(
                                show = showSortPopup.value,
                                onDismissRequest = { showSortPopup.value = false },
                                anchorContent = {
                                    TopBarIconButton(
                                        onClick = { showSortPopup.value = true },
                                        holdDownState = showSortPopup.value,
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                            tint = colorScheme.onSurface,
                                            contentDescription = stringResource(R.string.menu_sort)
                                        )
                                    }
                                },
                                glassAnchorIcon = {
                                    GlassPopupAnchorIcon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                        contentDescription = stringResource(R.string.menu_sort),
                                        tint = colorScheme.onSurface,
                                    )
                                },
                                backdrop = backdrop,
                                glassEntries = listOf(
                                    DropdownEntry(
                                        items = sortEntries.map { (type, resId) ->
                                            GlassDropdownItem(
                                                text = stringResource(resId),
                                                selected = sortConfig.sortType == type,
                                                onClick = {
                                                    actions.onUpdateSortConfig(sortConfig.withType(type))
                                                    showSortPopup.value = false
                                                },
                                            )
                                        } + GlassDropdownItem(
                                            text = stringResource(R.string.sort_reverse),
                                            selected = sortConfig.reversed,
                                            onClick = {
                                                actions.onUpdateSortConfig(sortConfig.toggleReversed())
                                                showSortPopup.value = false
                                            },
                                        ),
                                    ),
                                ),
                                fallbackColumn = {
                                    sortEntries.forEachIndexed { index, (type, resId) ->
                                        DropdownImpl(
                                            text = stringResource(resId),
                                            optionSize = sortGroupSize,
                                            isSelected = sortConfig.sortType == type,
                                            index = index,
                                            onSelectedIndexChange = {
                                                actions.onUpdateSortConfig(sortConfig.withType(type))
                                                showSortPopup.value = false
                                            }
                                        )
                                    }

                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                                        thickness = 1.5.dp,
                                    )

                                    DropdownImpl(
                                        text = stringResource(R.string.sort_reverse),
                                        optionSize = sortGroupSize,
                                        isSelected = sortConfig.reversed,
                                        index = sortEntries.size,
                                        onSelectedIndexChange = {
                                            actions.onUpdateSortConfig(sortConfig.toggleReversed())
                                            showSortPopup.value = false
                                        }
                                    )
                                },
                            )

                            val showTopPopup = remember { mutableStateOf(false) }
                            val isMultiUser = uiState.userIds.size > 1
                            val size = if (isMultiUser) 2 else 1
                            GlassActionMenuOrFallback(
                                show = showTopPopup.value,
                                onDismissRequest = { showTopPopup.value = false },
                                anchorContent = {
                                    TopBarIconButton(
                                        onClick = {
                                            showTopPopup.value = true
                                        },
                                        holdDownState = showTopPopup.value
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                            tint = colorScheme.onSurface,
                                            contentDescription = stringResource(R.string.action_more_options)
                                        )
                                    }
                                },
                                glassAnchorIcon = {
                                    GlassPopupAnchorIcon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                        contentDescription = stringResource(R.string.action_more_options),
                                        tint = colorScheme.onSurface,
                                    )
                                },
                                backdrop = backdrop,
                                glassEntries = listOf(
                                    DropdownEntry(
                                        items = listOfNotNull(
                                            GlassDropdownItem(
                                                text = stringResource(R.string.show_system_apps),
                                                selected = uiState.showSystemApps,
                                                onClick = {
                                                    actions.onToggleShowSystemApps()
                                                    showTopPopup.value = false
                                                },
                                            ),
                                            if (isMultiUser) {
                                                GlassDropdownItem(
                                                    text = stringResource(R.string.show_only_primary_user_apps),
                                                    selected = uiState.showOnlyPrimaryUserApps,
                                                    onClick = {
                                                        actions.onToggleShowOnlyPrimaryUserApps()
                                                        showTopPopup.value = false
                                                    },
                                                )
                                            } else null,
                                        ),
                                    ),
                                ),
                                fallbackColumn = {
                                    DropdownImpl(
                                        text = stringResource(R.string.show_system_apps),
                                        isSelected = uiState.showSystemApps,
                                        optionSize = size,
                                        onSelectedIndexChange = {
                                            actions.onToggleShowSystemApps()
                                            showTopPopup.value = false
                                        },
                                        index = 0
                                    )
                                    if (isMultiUser) {
                                        DropdownImpl(
                                            text = stringResource(R.string.show_only_primary_user_apps),
                                            isSelected = uiState.showOnlyPrimaryUserApps,
                                            optionSize = size,
                                            onSelectedIndexChange = {
                                                actions.onToggleShowOnlyPrimaryUserApps()
                                                showTopPopup.value = false
                                            },
                                            index = 1
                                        )
                                    }
                                },
                            )
                        },
                        scrollBehavior = scrollBehavior,
                        bottomContent = {
                            Box(
                                modifier = Modifier
                                    .onGloballyPositioned { coordinates ->
                                        with(density) {
                                            val newOffsetY = coordinates.positionInWindow().y.toDp()
                                            if (searchStatus.offsetY != newOffsetY) {
                                                actions.onSearchStatusChange(searchStatus.copy(offsetY = newOffsetY))
                                            }
                                        }
                                    }
                                    .then(
                                        if (searchStatus.isCollapsed()) {
                                            Modifier.pointerInput(Unit) {
                                                detectTapGestures {
                                                    actions.onSearchStatusChange(searchStatus.copy(current = SearchStatus.Status.EXPANDING))
                                                }
                                            }
                                        } else Modifier,
                                    ),
                            ) {
                                SearchBarFake(searchStatus.label, dynamicTopPadding, backdrop)
                            }
                        }
                    )
                }
            }
        },
        popupHost = {
            val expandedSearchUids = remember { mutableStateOf(setOf<Int>()) }
            LaunchedEffect(uiState.searchResults) {
                expandedSearchUids.value = uiState.searchResults
                    .filter { it.apps.size > 1 }
                    .map { it.uid }
                    .toSet()
            }
            val searchResultListState = rememberLazyListState()
            searchStatus.SearchPager(
                onSearchStatusChange = actions.onSearchStatusChange,
                resultListState = searchResultListState,
                defaultResult = {
                    val imeBottomPadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                    if (uiState.recentlyInstalledResults.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .overScrollVertical(),
                            overscrollEffect = null,
                        ) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.recently_installed),
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                                )
                            }
                            items(uiState.recentlyInstalledResults, key = { it.uid }, contentType = { "recent-group" }) { group ->
                                Column {
                                    GroupItem(
                                        group = group,
                                        onToggleExpand = {},
                                    ) {
                                        actions.onOpenProfile(group)
                                    }
                                    RevealAnimatedVisibility(
                                        visible = group.apps.size > 1,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column {
                                            group.apps.forEach { app ->
                                                SimpleAppItem(app = app)
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(maxOf(bottomInnerPadding, imeBottomPadding)))
                            }
                        }
                    }
                },
                searchBarTopPadding = dynamicTopPadding,
            ) {
                val imeBottomPadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                LazyColumn(
                    state = searchResultListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(),
                    overscrollEffect = null,
                ) {
                    item {
                        Spacer(Modifier.height(6.dp))
                    }
                    if (uiState.searchResults.isEmpty() && uiState.searchStatus.searchText.isNotEmpty()) {
                        item(key = "search_empty") {
                            SearchEmptyHintMiuix(
                                text = stringResource(
                                    R.string.search_no_results,
                                    uiState.searchStatus.searchText,
                                ),
                            )
                        }
                    } else {
                        items(uiState.searchResults, key = { it.uid }, contentType = { "group" }) { group ->
                            val expanded = expandedSearchUids.value.contains(group.uid)
                            RevealAnimatedVisibility(
                                visible = uiState.searchResults.isNotEmpty(),
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column {
                                    GroupItem(
                                        group = group,
                                        onToggleExpand = {
                                            if (group.apps.size > 1) {
                                                expandedSearchUids.value =
                                                    if (expanded) expandedSearchUids.value - group.uid else expandedSearchUids.value + group.uid
                                            }
                                        },
                                    ) {
                                        actions.onOpenProfile(group)
                                    }
                                    RevealAnimatedVisibility(
                                        visible = expanded && group.apps.size > 1,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column {
                                            group.apps.forEach { app ->
                                                SimpleAppItem(
                                                    app = app,
                                                    matched = group.matchedIdentifiers.contains(app.displayIdentifier),
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(maxOf(bottomInnerPadding, imeBottomPadding)))
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        val verticalPadding = innerPadding.verticalOnly()
        val lazyListState = rememberLazyListState()
        searchStatus.SearchBox {
            val refreshTick = remember { mutableIntStateOf(0) }
            var filter by rememberSaveable { mutableStateOf(AppFilter.All) }
            val visibleApps = remember(uiState.groupedApps, filter) {
                when (filter) {
                    AppFilter.All -> uiState.groupedApps
                    AppFilter.Root -> uiState.groupedApps.filter { it.anyAllowSu }
                    AppFilter.Custom -> uiState.groupedApps.filter { it.anyCustom }
                }
            }
            val latestGroupedApps = rememberUpdatedState(visibleApps)
            val latestRefreshing = rememberUpdatedState(uiState.isRefreshing)
            ScrollToTopOnChange(
                lazyListState,
                uiState.sortConfig,
                uiState.showSystemApps,
                uiState.showOnlyPrimaryUserApps,
                filter,
                refreshTick.intValue,
                isBusy = { latestRefreshing.value },
                onBeforeJump = { scrollBehavior.expandTopBar() },
            ) { latestGroupedApps.value }
            val pullToRefreshState = rememberPullToRefreshState()
            val refreshTexts = listOf(
                stringResource(R.string.refresh_pulling),
                stringResource(R.string.refresh_release),
                stringResource(R.string.refresh_refresh),
                stringResource(R.string.refresh_complete),
            )

            val expandedUids = remember { mutableStateOf(setOf<Int>()) }
            Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            PullToRefresh(
                modifier = Modifier.padding(innerPadding.horizontalOnly()),
                isRefreshing = uiState.isRefreshing,
                pullToRefreshState = pullToRefreshState,
                onRefresh = {
                    actions.onRefresh()
                    refreshTick.intValue++
                },
                refreshTexts = refreshTexts,
                contentPadding = PaddingValues(
                    top = verticalPadding.calculateTopPadding() + 6.dp
                ),
            ) {
                Box {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier
                            // 必须显式占满宽度：列表为空时（只有表头）LazyColumn 会按最宽的子项
                            // 收缩，录制层跟着变窄，顶栏搜索胶囊右半截采样越界就出黑块。
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .scrollEndHaptic()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(
                            top = verticalPadding.calculateTopPadding() + 6.dp
                        ),
                        overscrollEffect = null,
                    ) {
                        item(key = "header", contentType = "header") {
                            SuperUserHeader(
                                grantedCount = uiState.groupedApps.count { it.anyAllowSu },
                                totalCount = uiState.groupedApps.size,
                                filter = filter,
                                onFilterChange = { filter = it },
                                showSystemApps = uiState.showSystemApps,
                                onToggleShowSystemApps = actions.onToggleShowSystemApps,
                            )
                        }
                        // 加载失败要在列表上可见：展示错误原因 + 重试按钮，不能静默渲染成"没有应用"。
                        uiState.error?.let { error ->
                            item(key = "error", contentType = "error") {
                                // 之前没给宽度：Miuix 的 Card 默认按内容收缩，错误卡片就缩成左边一小块。
                                // 这里拉伸到整行，文字和按钮都居中，和列表其它卡片对齐。
                                AppCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    insideMargin = PaddingValues(20.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.operation_failed),
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            text = error.localizedMessage.orEmpty().ifBlank {
                                                stringResource(R.string.horizon_unknown_error)
                                            },
                                            color = colorScheme.onSurfaceVariantSummary,
                                            textAlign = TextAlign.Center,
                                        )
                                        TextButton(
                                            text = stringResource(R.string.network_retry),
                                            enabled = !uiState.isRefreshing,
                                            onClick = actions.onRefresh,
                                        )
                                    }
                                }
                            }
                        }
                        items(visibleApps, key = { it.uid }, contentType = { "group" }) { group ->
                            val expanded = expandedUids.value.contains(group.uid)
                            Column {
                                GroupItem(
                                    group = group,
                                    onToggleExpand = {
                                        if (group.apps.size > 1) {
                                            expandedUids.value =
                                                if (expanded) expandedUids.value - group.uid else expandedUids.value + group.uid
                                        }
                                    }
                                ) {
                                    actions.onOpenProfile(group)
                                }
                                RevealAnimatedVisibility(
                                    visible = expanded && group.apps.size > 1,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column {
                                        group.apps.forEach { app ->
                                            SimpleAppItem(app = app)
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }
                                }
                            }
                        }
                        item {
                            Spacer(Modifier.height(bottomInnerPadding))
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SimpleAppItem(
    app: AppInfo,
    matched: Boolean = false,
) {
    Row {
        Box(
            modifier = Modifier
                .padding(start = 12.dp)
                .width(6.dp)
                .height(24.dp)
                .align(Alignment.CenterVertically)
                .squircleClip(16.dp)
                .background(if (matched) colorScheme.primary else colorScheme.primaryContainer)
        )
        AppCard(
            modifier = Modifier
                .padding(start = 6.dp, end = 12.dp, bottom = 6.dp),
            colors = backgroundAwareCardColors(),
        ) {
            BasicComponent(
                title = app.label,
                summary = app.displayIdentifier,
                startAction = {
                    AppIconImage(
                        packageInfo = app.packageInfo,
                        label = app.label,
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(40.dp)
                            .clip(AppIconShape)
                    )
                },
                insideMargin = PaddingValues(horizontal = 9.dp)
            )
        }
    }
}

@Composable
private fun GroupItem(
    group: GroupedApps,
    onToggleExpand: () -> Unit,
    onClickPrimary: () -> Unit,
) {
    val isInDarkTheme = isInDarkTheme()
    val bg = colorScheme.secondaryContainer.copy(alpha = 0.8f)
    val rootBg = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val unmountBg = if (isInDarkTheme) Color.White.copy(alpha = 0.4f) else Color.Black.copy(alpha = 0.3f)
    val fg = colorScheme.onSecondaryContainer
    val rootFg = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
    val unmountFg = if (isInDarkTheme) Color.Black.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.8f)

    val userId = group.uid / 100000
    val tags = remember(group.anyAllowSu, group.shouldUmount, group.anyCustom, userId) {
        buildList {
            if (group.anyAllowSu) add(StatusMeta("ROOT", rootBg, rootFg))
            if (group.shouldUmount) add(StatusMeta("UMOUNT", unmountBg, unmountFg))
            if (group.anyCustom) add(StatusMeta("CUSTOM", bg, fg))
            if (userId != 0) add(StatusMeta("USER $userId", bg, fg))
        }
    }
    AppCard(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        colors = backgroundAwareCardColors(),
        onClick = onClickPrimary,
        onLongPress = if (group.apps.size > 1) onToggleExpand else null,
        showIndication = true,
        insideMargin = PaddingValues(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageInfo = group.primary.packageInfo,
                label = group.primary.label,
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(48.dp)
                    .clip(AppIconShape)
            )
            Column(
                modifier = Modifier
                    .weight(1f),
            ) {
                Text(
                    text = if (group.apps.size > 1) ownerNameForUid(group.uid) else group.primary.label,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (group.apps.size > 1) {
                        stringResource(R.string.group_contains_apps, group.apps.size)
                    } else {
                        group.primary.displayIdentifier
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    fontFamily = if (group.apps.size > 1) null else FontFamily.Monospace,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (tags.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(start = 16.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tags.forEach { tag ->
                        StatusTag(
                            label = tag.label,
                            backgroundColor = tag.bg,
                            contentColor = tag.fg
                        )
                    }
                }
            }
            val layoutDirection = LocalLayoutDirection.current
            Image(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(width = 10.dp, height = 16.dp)
                    .wrapContentSize(unbounded = true)
                    .size(width = 12.dp, height = 32.dp)
                    .graphicsLayer {
                        if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                    },
                painter = rememberSymbolPainter(
                    MiuixIcons.Symbol.Next,
                    weight = SymbolWeights.Light,
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorScheme.onSurfaceVariantActions),
            )
        }
    }
}
