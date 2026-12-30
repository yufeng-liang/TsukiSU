package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.ui.component.material.TopBarActionIcon
import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.widget.Toast
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.rounded.ArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.local.ui.CoolapkCaptchaGate
import com.sukisu.ultra.data.model.RepoColumn
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.repository.RepoSource
import com.sukisu.ultra.ui.component.ProgressFillCapsule
import com.sukisu.ultra.ui.component.ScrollToTopOnChange
import com.sukisu.ultra.ui.component.dialog.ConfirmDialogHandle
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.markdown.GithubMarkdown
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.ExpressiveTabRow
import com.sukisu.ultra.ui.component.material.SearchAppBar
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedItemContainer
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.statustag.StatusTag
import com.sukisu.ultra.ui.util.CoolapkLinks
import com.sukisu.ultra.ui.util.formatEpochTime
import com.sukisu.ultra.ui.util.formatFileSize
import com.sukisu.ultra.ui.util.formatRepoTime
import com.sukisu.ultra.ui.util.isDownloadAvailable
import com.sukisu.ultra.ui.util.rememberContentReady
import com.sukisu.ultra.ui.theme.isInDarkTheme
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.ui.screen.upload.VerifiedAvatar
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.ModuleComments.CommentItem
import com.sukisu.ultra.ui.util.ModuleComments
import com.sukisu.ultra.ui.viewmodel.ModuleCommentsViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun ModuleRepoScreenMaterial(
    state: ModuleRepoUiState,
    actions: ModuleRepoActions,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    // 列表图标加载器：全屏共用一份内存缓存与在途请求表，Material 两套列表（搜索/主列表）共用。
    val iconLoader = rememberRepoIconLoader()
    val refreshTick = remember { mutableIntStateOf(0) }
    val pullToRefreshState = rememberPullToRefreshState()
    var showSourcesDialog by remember { mutableStateOf(false) }
    // 免责说明：没勾过"承诺"就每次进入本页都弹一次。取值只看进入时的这一份状态，
    // 关掉之后由本地的 showDisclaimer 管着，不再跟着 state 的后续变化走。
    var showDisclaimer by remember { mutableStateOf(!state.disclaimerAccepted) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val snackbarHostState = remember { SnackbarHostState() }

    ExpressiveScaffold(
        topBar = {
            SearchAppBar(
                snackbarHostState = snackbarHostState,
                title = { Text(text = customText(CustomTextKey.PAGE_MODULE_REPO)) },
                searchText = state.searchStatus.searchText,
                searchHint = stringResource(R.string.module_repo_search_hint),
                onSearchTextChange = actions.onSearchTextChange,
                onClearClick = actions.onClearSearch,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    TopBarBackButton(onClick = actions.onBack)
                },
                actions = {
                    var showSortMenu by remember { mutableStateOf(false) }

                    IconButton(
                        onClick = { showSourcesDialog = true }
                    ) {
                        TopBarActionIcon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.module_repo_manage_sources)
                        )
                    }

                    IconButton(
                        onClick = { showSortMenu = true }
                    ) {
                        TopBarActionIcon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = stringResource(R.string.menu_sort)
                        )

                        DropdownMenuPopup(expanded = showSortMenu, onDismissRequest = {
                            showSortMenu = false
                        }) {
                            val sortOptions = listOf(
                                RepoSort.UPDATED to R.string.module_repos_sort_updated,
                                RepoSort.CREATED to R.string.module_repos_sort_created,
                                RepoSort.NAME to R.string.module_repos_sort_name,
                                RepoSort.STARS to R.string.module_repos_sort_stars,
                            )
                            DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                                sortOptions.forEachIndexed { index, (order, resId) ->
                                    SelectableDropdownMenuItem(
                                        text = { Text(stringResource(resId)) },
                                        selected = state.sortOrder == order,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            actions.onSetSortOrder(order)
                                            showSortMenu = false
                                        },
                                        shapes = MenuDefaults.itemShape(
                                            index = index,
                                            count = sortOptions.size
                                        ),
                                        selectedLeadingIcon = {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                searchContent = { _, closeSearch ->
                    val latestSearchResults = rememberUpdatedState(state.searchResults)
                    ScrollToTopOnChange(
                        searchListState,
                        state.searchStatus.searchText,
                    ) { latestSearchResults.value }
                    RepoModuleList(
                        modules = state.searchResults,
                        listState = searchListState,
                        modifier = Modifier.fillMaxSize(),
                        iconLoader = iconLoader,
                        likeOverrides = state.likeOverrides,
                        likedModuleIds = state.likedModuleIds,
                        installedModules = state.installedModules,
                        unsupportedLikeIds = state.unsupportedLikeIds,
                        onToggleLike = actions.onToggleLike,
                        onModuleClick = {
                            closeSearch()
                            actions.onOpenRepoDetail(it)
                        },
                        loadFailed = state.error != null && state.modules.isEmpty(),
                        searchQuery = state.searchStatus.searchText,
                        onClearSearch = actions.onClearSearch,
                        indexEmpty = state.modules.isEmpty(),
                        onRetry = actions.onRefresh,
                    )
                }
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        // An empty list means "loading" only until the first fetch settles; after that it
        // means every source failed and the error banner below is the thing to show.
        val isLoading = !state.hasLoadedOnce
        val hadDataOnEntry = remember { state.modules.isNotEmpty() }
        val contentReady = hadDataOnEntry || rememberContentReady()
        // 重新进商店时 hasLoadedOnce 可能已经是 true，但列表还在刷新、modules 还是空的。
        // 只看 hasLoadedOnce 会直接进列表分支，出现「先空白再突然出列表」。
        val showInitialLoading = !contentReady || isLoading ||
            (state.isRefreshing && state.modules.isEmpty())

        if (showInitialLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                if (state.offline || state.error != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                if (state.offline) R.string.network_offline
                                else R.string.module_repo_unavailable
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = actions.onRefresh,
                        ) {
                            Text(stringResource(R.string.network_retry))
                        }
                    }
                } else if (state.sources.isEmpty()) {
                    // Nothing is configured out of the box, so this is the first thing a new user
                    // sees; it has to lead somewhere instead of just stating the fact.
                    RepoEmptyPrompt(
                        hint = stringResource(R.string.module_repo_sources_empty),
                        actionLabel = stringResource(R.string.module_repo_add_repo),
                        onAction = { showSourcesDialog = true },
                    )
                } else {
                    // 初次加载、还没有任何数据：卡片骨架占位，而不是只有一个居中转圈。
                    RepoSkeletonListMaterial()
                }
            }
        }
        if (!showInitialLoading) {
            val latestModules = rememberUpdatedState(state.modules)
            val latestRefreshing = rememberUpdatedState(state.isRefreshing)
            // 切换来源筛选也算换了一批要看的模块，跟着回到顶部，而不是留在原来的滚动位置。
            ScrollToTopOnChange(
                listState,
                state.sortOrder,
                state.selectedSourceId,
                refreshTick.intValue,
                isBusy = { latestRefreshing.value },
            ) { latestModules.value }

            val filterOptions = rememberRepoSourceFilters(
                modules = state.modules,
                sources = state.sources,
                sourceErrors = state.sourceErrors,
            )
            val coolapkSource = coolapkCommunitySource(state.sources)
            // 入口卡没了（源被删掉）又没有第二个筛选项时，这个头就没有内容可放。
            val showHeader = coolapkSource != null || filterOptions.size > 1 ||
                state.columns.isNotEmpty() || state.columnsFailed
            val filteredModules = rememberSourceFilteredModules(state.modules, state.selectedSourceId)
            // 筛选把列表筛空，跟「一个源都没配」是两回事：前者换个筛选就有内容，后者要去加源。
            val filteredEmpty = state.selectedSourceId != null && filteredModules.isEmpty()

            PullToRefreshBox(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                isRefreshing = state.isRefreshing,
                onRefresh = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    actions.onRefresh()
                    refreshTick.intValue++
                },
                state = pullToRefreshState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        modifier = Modifier.align(Alignment.TopCenter),
                        isRefreshing = state.isRefreshing,
                        state = pullToRefreshState,
                    )
                },
            ) {
                RepoModuleList(
                    modules = filteredModules,
                    listState = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    iconLoader = iconLoader,
                    sourceErrors = state.sourceErrors,
                    sources = state.sources,
                    dismissedErrors = state.dismissedSourceErrors,
                    emptyHint = if (filteredEmpty) {
                        stringResource(R.string.module_repo_filter_source_empty)
                    } else {
                        repoEmptyHint(repoEmptyReason(state.sources))
                    },
                    emptyActionLabel = if (filteredEmpty) {
                        stringResource(R.string.module_repo_filter_all)
                    } else {
                        repoEmptyAction(repoEmptyReason(state.sources))
                    },
                    onEmptyAction = {
                        if (filteredEmpty) actions.onSelectSource(null) else showSourcesDialog = true
                    },
                    onDismissSourceError = actions.onDismissSourceError,
                    indexCached = state.indexCached,
                    indexCachedAt = state.indexCachedAt,
                    loadFailed = state.error != null && state.modules.isEmpty(),
                    indexEmpty = state.modules.isEmpty() && state.error == null,
                    onRetry = actions.onRefresh,
                    header = if (showHeader) {
                        {
                            RepoStoreHeader(
                                coolapkSource = coolapkSource,
                                filterOptions = filterOptions,
                                selectedSourceId = state.selectedSourceId,
                                columns = state.columns,
                                columnsFailed = state.columnsFailed,
                                onRetryColumns = actions.onRefresh,
                                onOpenColumn = actions.onOpenColumn,
                                onSetSourceEnabled = actions.onSetSourceEnabled,
                                onSelectSource = actions.onSelectSource,
                            )
                        }
                    } else null,
                    likeOverrides = state.likeOverrides,
                    likedModuleIds = state.likedModuleIds,
                    installedModules = state.installedModules,
                    unsupportedLikeIds = state.unsupportedLikeIds,
                    onToggleLike = actions.onToggleLike,
                    onModuleClick = actions.onOpenRepoDetail
                )
            }
        }
    }

    ManageSourcesDialogMaterial(
        show = showSourcesDialog,
        onDismissRequest = { showSourcesDialog = false },
        state = state,
        actions = actions,
    )

    RepoDisclaimerDialogMaterial(
        show = showDisclaimer,
        onDismiss = { committed ->
            showDisclaimer = false
            if (committed) {
                // 勾了"承诺"才落盘；落盘后不再弹。
                actions.onDisclaimerAccepted()
            } else {
                // 没勾就关闭（点外面/按返回）＝不接受：直接退回上一页，本页不再展示。
                actions.onBack()
            }
        },
    )
}

@Composable
private fun RepoModuleList(
    modules: List<RepoModule>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding(),
    /** 图标加载器（屏级共享）：每行把 `module.iconUrl` 交给它加载并缓存。 */
    iconLoader: RepoIconLoader,
    sourceErrors: Map<String, String> = emptyMap(),
    sources: List<RepoSource> = emptyList(),
    dismissedErrors: Set<String> = emptySet(),
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: () -> Unit = {},
    onDismissSourceError: (String) -> Unit = {},
    // 商店页顶部的入口卡与来源筛选，跟着列表一起滚；搜索列表不传，搜的就是全部结果。
    header: (@Composable () -> Unit)? = null,
    /** 点赞数覆盖与「我点过」集合：卡片底栏按 moduleId 取，见 ModuleRepoUiState。 */
    likeOverrides: Map<String, Int> = emptyMap(),
    likedModuleIds: Set<String> = emptySet(),
    /** 本机已装模块：id → versionCode；卡片据此回显已安装/可更新角标。 */
    installedModules: Map<String, Long> = emptyMap(),
    /** 点赞接口 404 的模块：底栏把点赞控件整块收起，不摆一个必然失败的按钮。 */
    unsupportedLikeIds: Set<String> = emptySet(),
    onToggleLike: (RepoModule) -> Unit = {},
    onModuleClick: (RepoModule) -> Unit,
    /** 当前列表来自磁盘快照（[RepoIndexCache]）：列表顶部挂一条「离线缓存 · 更新于」提示。 */
    indexCached: Boolean = false,
    indexCachedAt: Long = 0L,
    /** 本次加载失败且本地无数据：空态走重试卡片，而不是「列表为空」文案。 */
    loadFailed: Boolean = false,
    /** 搜索关键字（回显用）；非空且无命中时显示搜索无结果态。 */
    searchQuery: String = "",
    /** 搜索无结果态的「清除搜索」动作；主列表不传。 */
    onClearSearch: (() -> Unit)? = null,
    /** 索引本身为空（无关键字、无命中）：与搜索无结果区分开。 */
    indexEmpty: Boolean = false,
    onRetry: () -> Unit = {},
) {
    // 空态文案在组合顶部无条件取好，条件分支里只挑字符串，不把 stringResource 放进 if/when。
    val failedHint = stringResource(R.string.module_repo_index_load_failed)
    val retryLabel = stringResource(R.string.network_retry)
    val noMatchHint = stringResource(R.string.module_repo_search_no_match, searchQuery)
    val clearLabel = stringResource(R.string.module_repo_search_clear)
    val indexEmptyHint = stringResource(R.string.module_repo_index_empty)
    LazyColumn(
        modifier = modifier,
        state = listState,
        verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = 16.dp + bottomPadding
        ),
    ) {
        if (header != null) {
            // 数据源入口与筛选排在所有内容之前，但仍然是列表的一部分：滚动时一起走，不占死高度。
            item(key = "source_filter_header") { header() }
        }
        if (sourceErrors.isNotEmpty()) {
            item(key = "source_errors_banner") {
                // 关掉的通知只针对这一次抓取结果，下一次结果落地时会清空（见 ModuleRepoViewModel）。
                val visibleErrors = remember(sourceErrors, dismissedErrors) {
                    sourceErrors.filterValues { message -> message !in dismissedErrors }
                }
                val groups = remember(visibleErrors) { groupSourceErrors(visibleErrors) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        SourceErrorBanner(
                            keys = group.keys,
                            sources = sources,
                            message = group.message,
                            onDismiss = { onDismissSourceError(group.message) },
                        )
                    }
                }
            }
        }
        if (indexCached && modules.isNotEmpty()) {
            item(key = "repo_cached_banner") {
                RepoCachedBannerMaterial(indexCachedAt)
            }
        }
        if (modules.isEmpty()) {
            item(key = "repo_empty_prompt") {
                when {
                    loadFailed -> RepoEmptyPrompt(
                        hint = failedHint,
                        actionLabel = retryLabel,
                        onAction = onRetry,
                    )
                    searchQuery.isNotEmpty() -> RepoEmptyPrompt(
                        hint = noMatchHint,
                        actionLabel = clearLabel,
                        onAction = { onClearSearch?.invoke() },
                    )
                    indexEmpty -> RepoEmptyPrompt(hint = indexEmptyHint)
                    else -> RepoEmptyPrompt(hint = emptyHint, actionLabel = emptyActionLabel, onAction = onEmptyAction)
                }
            }
        }
        items(modules, key = { "${it.sourceId}|${it.moduleId}" }, contentType = { "module" }) { module ->
            val latestReleaseTime = remember(module.latestReleaseTime) { formatRepoTime(module.latestReleaseTime) }
            // 源码状态只有一枚：单状态由 repoSourceBadge 收口，界面这里只负责翻文案与配色。
            val sourceBadge = remember(
                module.repoUrl,
                module.repoVerified,
                module.repoCoversLatest,
                module.repoLicense,
            ) { repoSourceBadge(module) }
            // 自动检查只展示受信源的数据；风险标签与详情页用同一套映射。
            val autoCheck = remember(module.sourceId, module.autoCheck) { module.autoCheckArg() }
            // 点赞数优先用本次会话的覆盖值（点赞后立即更新），否则用索引快照。
            val likes = likeOverrides[module.moduleId] ?: module.likes
            val liked = module.moduleId in likedModuleIds
            val installState = repoInstallState(module, installedModules)
            // 点赞接口 404 的模块（未收录或端点未部署）：网页端也不显示点赞，这里整块收起（A8）。
            val likeUnsupported = module.moduleId in unsupportedLikeIds

            TonalCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onModuleClick(module) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp, 14.dp, 16.dp, 6.dp)
                ) {
                    if (module.moduleName.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // 图标位：索引没给图标时整块不渲染，名字行与原来一致。
                            RepoModuleIcon(
                                loader = iconLoader,
                                url = module.iconUrl,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            Text(
                                text = module.moduleName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = MaterialTheme.typography.bodySmall.lineHeight,
                            )
                        }
                    }
                    // 紧凑一行：moduleId 与作者合并，monospace 小字（沿用上游 Material 重设计）
                    if (module.moduleId.isNotEmpty() || module.authors.isNotEmpty()) {
                        Text(
                            text = listOf(module.moduleId, module.authors)
                                .filter { it.isNotEmpty() }
                                .joinToString(", "),
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (module.summary.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = module.summary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 4,
                        )
                    }

                    if (module.metamodule || module.zygisk || module.sourceName.isNotEmpty() || sourceBadge != null ||
                        autoCheck != null || installState != RepoInstallState.NotInstalled
                    ) {
                        // FlowRow 而非 Row：徽标多了能折行，避免把卡片撑出横向溢出。
                        FlowRow(
                            modifier = Modifier.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (module.metamodule) {
                                StatusTag(
                                    stringResource(R.string.module_card_tag_meta),
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    backgroundColor = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (module.zygisk) {
                                StatusTag(
                                    stringResource(R.string.module_card_tag_zygisk),
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    backgroundColor = MaterialTheme.colorScheme.tertiaryContainer
                                )
                            }
                           if (module.sourceName.isNotEmpty()) {
                               StatusTag(
                                    // 酷安社区源落盘名是中文，显示层换成本地化名。
                                    sourceDisplayName(module.sourceId, module.sourceName),
                                   contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                   backgroundColor = MaterialTheme.colorScheme.secondaryContainer
                               )
                           }
                            if (sourceBadge != null) {
                                StatusTag(
                                    // 统一显示「开源」文案，不再在文案前加勾；通过校验的两态仍用强调底色。
                                    label = stringResource(repoSourceBadgeLabel(sourceBadge)),
                                    contentColor = if (sourceBadge.isVerified) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    backgroundColor = if (sourceBadge.isVerified) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                )
                            }
                            if (autoCheck != null) {
                                val riskColor = autoCheckRiskColor(autoCheck.risk)
                                StatusTag(
                                    label = stringResource(autoCheckRiskLabel(autoCheck.risk)),
                                    contentColor = riskColor,
                                    backgroundColor = riskColor.copy(alpha = 0.14f),
                                )
                            }
                            if (installState != RepoInstallState.NotInstalled) {
                                StatusTag(
                                    label = stringResource(
                                        if (installState == RepoInstallState.UpdateAvailable) {
                                            R.string.module_repo_update_available
                                        } else {
                                            R.string.module_repo_installed
                                        }
                                    ),
                                    contentColor = if (installState == RepoInstallState.UpdateAvailable) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    backgroundColor = if (installState == RepoInstallState.UpdateAvailable) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = Dp.Hairline)
                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!likeUnsupported) {
                            // 点赞固定在最左，左沿与上方模块名同一条基准线；0 也画，
                            // 位置固定用户才知道这里能点，空心/实心区分已赞。
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = module.moduleId.isNotEmpty()) { onToggleLike(module) }
                                    .padding(vertical = 1.dp),
                            ) {
                                Icon(
                                    imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = stringResource(
                                        if (liked) R.string.module_comments_unlike else R.string.module_comments_like
                                    ),
                                    tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = likes.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                        }
                        if (module.stargazerCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = stringResource(R.string.module_repo_stars_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = module.stargazerCount.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (latestReleaseTime.isNotEmpty()) {
                            Text(
                                text = latestReleaseTime,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/**
 * 商店页顶部的「酷安社区模块」入口：未开启时是一张带两段式确认的说明卡，开启后降级成一行状态条。
 *
 * 这个源默认关闭，而且只会在首次读列表时种一次，用户从来源管理里删掉之后不会再回来，所以
 * [source] 为 null 就整块不渲染——否则「开启」会是个永远按不动的死控件。
 */
@Composable
private fun CoolapkCommunityEntryCard(
    source: RepoSource?,
    onSetSourceEnabled: (String, Boolean) -> Unit,
) {
    if (source == null) return

    // 已开启就什么都不显示：来源开关在筛选胶囊下方「来源管理」里也有入口，
    // 商店页不需要常驻一行「已开启 / 关闭」提醒用户自己刚才点过什么。
    if (source.enabled) return

    // 两段式确认：第一次点只是把按钮文案换成「我已了解，确认开启」，第二次点才真的开启，
    // 不额外弹窗。用 enabled 当 key，启用状态一变（不管是在这里还是来源管理里改的）就复位。
    var awaitingConfirm by remember(source.enabled) { mutableStateOf(false) }

    TonalCard(modifier = Modifier.fillMaxWidth()) {
        // 一行放完：渠道徽章 + 标题/说明 + 开启按钮；按钮不再独占一行，跟下面模块卡的密度对齐。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoolapkBadge()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.module_repo_coolapk_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.module_repo_coolapk_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = {
                    if (awaitingConfirm) {
                        awaitingConfirm = false
                        onSetSourceEnabled(source.id, true)
                    } else {
                        awaitingConfirm = true
                    }
                },
                // 高度给足：M3 按钮的文本行高比 34dp / 38dp 都大，压到那个高度就会把「开启」上下裁掉。
                // 用默认最小高度 40dp + 上下 10dp 内边距，靠 contentPadding 托住文本行高。
                modifier = Modifier.heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                // 按钮宽度会被左边说明挤压，这里禁止换行：文案已经压到「开启 / 确认开启」，
                // 单行放得下，不要让它折成两行顶高整张卡。
                Text(
                    text = stringResource(
                        if (awaitingConfirm) R.string.module_repo_coolapk_confirm
                        else R.string.module_repo_coolapk_enable
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * 来源筛选胶囊：「全部」加每个已开启的源，横向滚动一行。
 *
 * [options] 里的数字已经按「这次是否抓取成功」算好，这里只管选中态与点击。只有一个「全部」
 * 的时候没有筛选的意义，整行不显示。
 */
@Composable
private fun RepoSourceFilterRow(
    options: List<RepoSourceFilterOption>,
    selectedSourceId: String?,
    onSelectSource: (String?) -> Unit,
) {
    if (options.size <= 1) return
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option.sourceId == selectedSourceId,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onSelectSource(option.sourceId)
                },
                label = {
                    Text(
                        text = option.chipText(),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                shape = CircleShape,
                // 选中的胶囊走强调色，而不是反色块：模块源是筛选状态，
                // 不是页面里的正文强调块，黑色块会把它读成选中的内容。
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

/** 列表头：入口卡 + 筛选胶囊，作为一个 item 跟着列表滚。 */
@Composable
private fun RepoStoreHeader(
    coolapkSource: RepoSource?,
    filterOptions: List<RepoSourceFilterOption>,
    selectedSourceId: String?,
    columns: List<RepoColumn>,
    columnsFailed: Boolean,
    onRetryColumns: () -> Unit,
    onOpenColumn: (RepoColumn) -> Unit,
    onSetSourceEnabled: (String, Boolean) -> Unit,
    onSelectSource: (String?) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CoolapkCommunityEntryCard(source = coolapkSource, onSetSourceEnabled = onSetSourceEnabled)
        // 专栏排在筛选胶囊之前：它是内容入口，筛选是列表工具，工具不该挡在内容前面。
        ModuleColumnStrip(
            columns = columns,
            onOpenColumn = onOpenColumn,
            failed = columnsFailed,
            onRetry = onRetryColumns,
        )
        RepoSourceFilterRow(
            options = filterOptions,
            selectedSourceId = selectedSourceId,
            onSelectSource = onSelectSource,
        )
    }
}

/**
 * Shown whenever there is nothing to list: no source is configured yet, or every configured source
 * failed. Adding a repository is the way out of both, so the prompt leads straight to the dialog
 * instead of only stating that the list is empty.
 */
@Composable
private fun RepoEmptyPrompt(hint: String?, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hint != null) {
            Text(text = hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
        }
        // actionLabel 为空就是不提供出口（搜索无结果）；有出口时空态才知道该把人送去哪里。
        if (actionLabel != null) {
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/**
 * A source that could not be fetched is reported as an error notice rather than in a module-shaped
 * card, which would read as a module whose content failed to load. Sources that failed the same way
 * share one notice — the title names them, the message is stated once.
 */
@Composable
private fun SourceErrorBanner(
    keys: List<String>,
    sources: List<RepoSource>,
    message: String,
    onDismiss: () -> Unit,
) {
    val contentColor = MaterialTheme.colorScheme.error
    TonalCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = sourceErrorTitle(keys, sources),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.module_repo_fetch_failed, message),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@SuppressLint("StringFormatInvalid", "DefaultLocale")
@Composable
fun ModuleRepoDetailScreenMaterial(
    state: ModuleRepoDetailUiState,
    actions: ModuleRepoDetailActions,
) {
    val module = state.module
    // 酷安社区的条目没有 README，也没有 GitHub 仓库/星标：详情页留「版本」与「信息」，
    // 「信息」换成出处（帖子链接）、上传者、提交时间这组酷安字段；来源是酷安帖子的
    // 无仓库条目再多一页「自述」，用 WebView 显示帖子正文。
    val isCoolapkModule = module.isCoolapkCommunityModule()
    val coolapkMeta = module.coolapkMeta()
    val coolapkOpenFailed = stringResource(R.string.module_repo_coolapk_open_failed)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val confirmTitle = stringResource(R.string.module_install)
    var pendingDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    val confirmDialog = rememberConfirmDialog(onConfirm = { pendingDownload?.invoke() })

    // 下载状态挂在页面上（见 AssetDownloads）：版本列表的列表项滚出屏幕就被回收，状态放在项里
    // 会跟着一起消失。
    //
    // 下载完就接着装：那个确认框问的本来就是"要不要装这个模块"，下载只是它的第一步，再让用户
    // 点一次「安装」等于把同一个决定问第二遍。装到设备上是唯一不可逆的一步，仍然由确认框守着。
    //
    // 用页面的 scope 发起跳转：下载完成的回调不属于任何一次组合，列表项被回收、甚至用户已经
    // 退回上一页之后它照样会到。这个 scope 随页面一起取消，于是"用户已经走开"本身就是一道闸门，
    // 不会把人从别处拽进刷入页。
    val downloads = rememberAssetDownloads(
        onCompleted = { uri ->
            scope.launch {
                // 下载目录里的文件可能已经不在了，和手动点「安装」时一样先确认还能读。
                if (isDownloadAvailable(uri)) actions.onInstallModule(uri)
            }
        }
    )

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    ExpressiveScaffold(
        topBar = {
            val detailInstallState = when {
                module.installedVersionCode < 0L -> RepoInstallState.NotInstalled
                module.latestVersionCode > module.installedVersionCode -> RepoInstallState.UpdateAvailable
                else -> RepoInstallState.Installed
            }
            LargeFlexibleTopAppBar(
                title = {
                    Column {
                        Text(text = module.moduleName)
                        if (detailInstallState != RepoInstallState.NotInstalled) {
                            StatusTag(
                                label = stringResource(
                                    if (detailInstallState == RepoInstallState.UpdateAvailable) {
                                        R.string.module_repo_update_available
                                    } else {
                                        R.string.module_repo_installed
                                    }
                                ),
                                contentColor = if (detailInstallState == RepoInstallState.UpdateAvailable) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                backgroundColor = if (detailInstallState == RepoInstallState.UpdateAvailable) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            )
                        }
                    }
                },
                navigationIcon = {
                    TopBarBackButton(onClick = actions.onBack)
                },
                actions = {
                    // 酷安条目的 webUrl 是从下载地址反推的，打开只是个 zip，不如不摆；
                    // 出处链接在「信息」页里，按帖子给。
                    if (!isCoolapkModule && state.webUrl.isNotEmpty()) {
                        IconButton(onClick = actions.onOpenWebUrl) {
                            // 与 Miuix 的 Forward 对齐：Material 里语义最近的是自动镜像的箭头
                            // （RTL 下会自己翻转），比原来那个「阅读模式」图标更像「去网页看」。
                            TopBarActionIcon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowRight,
                                contentDescription = null,
                            )
                        }
                    }
                },
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val tabReadme = stringResource(R.string.tab_readme)
        val tabPost = stringResource(R.string.module_coolapk_post_tab)
        val tabReleases = stringResource(R.string.tab_releases)
        val tabInfo = stringResource(R.string.tab_info)
        val hasRepo = module.repoEvidence.repoUrl.isNotBlank()
        val postSourceUrl = module.coolapkPostSourceUrl()
        // 有仓库就摆「自述」（README）；没有仓库的酷安条目若来源是能解析出帖子 id 的酷安链接，
        // 就在最前面摆「自述」显示帖子内容，其余保持「信息 → 版本 → 评论」的相对顺序。
        // 「信息」在没有出处又没有仓库证据时才不摆，免得留一张空页。
        val pages = when {
            isCoolapkModule && hasRepo -> listOf(
                RepoDetailPageKind.README,
                RepoDetailPageKind.RELEASES,
                RepoDetailPageKind.INFO,
                RepoDetailPageKind.COMMENTS,
            )

            isCoolapkModule && postSourceUrl != null -> listOf(
                RepoDetailPageKind.POST,
                RepoDetailPageKind.INFO,
                RepoDetailPageKind.RELEASES,
                RepoDetailPageKind.COMMENTS,
            )

            isCoolapkModule -> listOf(
                RepoDetailPageKind.INFO,
                RepoDetailPageKind.RELEASES,
                RepoDetailPageKind.COMMENTS,
            )
            else -> listOf(
                RepoDetailPageKind.README,
                RepoDetailPageKind.RELEASES,
                RepoDetailPageKind.INFO,
                RepoDetailPageKind.COMMENTS,
            )
        }
        // 有仓库时信息页不抢 README 的内容：只有 README 真的没抓到才用索引简介兜底。
        val showSummary = !hasRepo || (state.readmeLoaded && state.readmeHtml.isNullOrBlank())
        val tabComments = stringResource(R.string.module_comments_tab)
        val tabCommentsCount = stringResource(R.string.module_comments_tab_count)
        // 评论数由评论区页上报（首拉完成后才有值，-1 表示还没加载）。
        var commentCount by remember { mutableIntStateOf(-1) }
        val tabs = pages.map { kind ->
            when (kind) {
                RepoDetailPageKind.README -> tabReadme
                RepoDetailPageKind.POST -> tabPost
                RepoDetailPageKind.RELEASES -> tabReleases
                RepoDetailPageKind.INFO -> tabInfo
                RepoDetailPageKind.COMMENTS ->
                    if (commentCount >= 0) tabCommentsCount.format(tabComments, commentCount) else tabComments
            }
        }
        val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })
        // 页数收缩（如评论数归零、帖子被删）时夹紧当前页，避免 pagerState 停在已不存在的页上。
        LaunchedEffect(tabs.size) {
            if (tabs.isNotEmpty() && pagerState.currentPage >= tabs.size) {
                pagerState.scrollToPage((tabs.size - 1).coerceAtLeast(0))
            }
        }
        // 与 Miuix 详情页同一根因：所有 tab 共用一个 TopAppBarScrollBehavior，但每个 tab 的
        // LazyColumn 各自保活、各自记滚动位置。切 tab 时按页保存/恢复顶栏的折叠与内容滚动
        // 状态，避免拿上一个 tab 的状态渲染当前 tab（例如自述页已滑到底部时顶栏却是展开态）。
        val pageTopBarStates = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
        var topBarStatePage by remember { mutableIntStateOf(pagerState.currentPage) }
        // 页数收缩时清理已不存在页的顶栏快照，避免以后 tab 动态增删后恢复旧状态。
        LaunchedEffect(tabs.size) {
            val validPages = 0 until tabs.size
            pageTopBarStates.keys.removeAll { it !in validPages }
        }
        // 点击 tab 时先切换顶栏快照再驱动 pager，目标页第一帧就是正确的折叠状态，不会闪一帧旧值。
        val syncTopBarStateForPage: (Int) -> Unit = { targetPage ->
            val previousPage = topBarStatePage
            if (targetPage != previousPage) {
                val appBarState = scrollBehavior.state
                pageTopBarStates[previousPage] = appBarState.heightOffset to appBarState.contentOffset
                val restored = pageTopBarStates[targetPage]
                if (restored != null) {
                    appBarState.heightOffset = restored.first
                    appBarState.contentOffset = restored.second
                } else {
                    appBarState.heightOffset = 0f
                    appBarState.contentOffset = 0f
                }
                topBarStatePage = targetPage
            }
        }
        LaunchedEffect(pagerState.currentPage) {
            syncTopBarStateForPage(pagerState.currentPage)
        }
        val layoutDirection = LocalLayoutDirection.current
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                // 详情页最多四个 tab：全部保活，切回来时直接复用已渲染的 README WebView，
                // 不再重新加载一遍（否则每次切回都闪一次加载转圈）。
                beyondViewportPageCount = tabs.size,
                overscrollEffect = null,
                userScrollEnabled = false,
            ) { page ->
                // 与 Miuix 详情页同款门禁：所有 tab 共用顶栏 state，但只有当前页的滚动/惯性
                // 能更新它，防止保活页面的残留 fling 把刚切过来的页面顶栏状态带走。
                val pageScrollBehavior = remember(scrollBehavior) {
                    PageScopedTopAppBarScrollBehavior(scrollBehavior) {
                        pagerState.currentPage == page
                    }
                }
                val paddedInnerPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 56.dp + 8.dp,
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    bottom = innerPadding.calculateBottomPadding()
                            + WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding() + 16.dp
                )
                when (pages[page]) {
                    RepoDetailPageKind.README -> ReadmePage(
                        readmeHtml = state.readmeHtml,
                        readmeLoaded = state.readmeLoaded,
                        failed = state.failed,
                        baseUrl = state.readmeBaseUrl,
                        isMarkdown = module.isMmrl,
                        innerPadding = paddedInnerPadding,
                        scrollBehavior = pageScrollBehavior,
                        onRetry = actions.onRetry,
                    )

                    RepoDetailPageKind.POST -> CoolapkPostPageMaterial(
                        moduleId = module.moduleId,
                        sourceUrl = postSourceUrl.orEmpty(),
                        innerPadding = paddedInnerPadding,
                        scrollBehavior = pageScrollBehavior,
                        isCurrentPage = pagerState.currentPage == page,
                        onOpenPost = { url ->
                            // 装了酷安就进帖子，没装回落网页；两条都不通才提示。
                            if (!CoolapkLinks.openPost(context, url)) {
                                Toast.makeText(context, coolapkOpenFailed, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onOpenUrl = actions.onOpenUrl,
                    )

                    RepoDetailPageKind.RELEASES -> ReleasesPage(
                        detailReleases = state.detailReleases,
                        showNoArchiveHint = state.showNoArchiveHint(),
                        failed = state.failed,
                        baseUrl = state.readmeBaseUrl,
                        innerPadding = paddedInnerPadding,
                        scrollBehavior = pageScrollBehavior,
                        confirmTitle = confirmTitle,
                        confirmDialog = confirmDialog,
                        scope = scope,
                        onInstallModule = actions.onInstallModule,
                        context = context,
                        setPendingDownload = { pendingDownload = it },
                        downloads = downloads,
                        onRetry = actions.onRetry,
                        cachedSnapshot = module.cachedSnapshot,
                        installedVersionCode = module.installedVersionCode,
                        installedVersion = module.installedVersion,
                    )

                    RepoDetailPageKind.INFO -> if (isCoolapkModule) {
                        // 有仓库证据但没有酷安元数据时也走这一页：meta 收窄为可空，
                        // 页里按「有就画、没有就跳过」处理。
                        CoolapkInfoPage(
                            meta = coolapkMeta,
                            summary = module.summary,
                            showSummary = showSummary,
                            evidence = module.repoEvidence,
                            autoCheck = module.autoCheck,
                            innerPadding = paddedInnerPadding,
                            scrollBehavior = pageScrollBehavior,
                            onOpenPost = { url ->
                                // 装了酷安就进帖子，没装回落网页；两条都不通才提示。
                                if (!CoolapkLinks.openPost(context, url)) {
                                    Toast.makeText(context, coolapkOpenFailed, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenUser = { uid ->
                                if (!CoolapkLinks.openUser(context, uid)) {
                                    Toast.makeText(context, coolapkOpenFailed, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenUrl = actions.onOpenUrl,
                        )
                    } else {
                        InfoPage(
                            module = module,
                            summary = module.summary,
                            showSummary = showSummary,
                            innerPadding = paddedInnerPadding,
                            scrollBehavior = pageScrollBehavior,
                            uriHandler = object : UriHandler {
                                override fun openUri(uri: String) = actions.onOpenUrl(uri)
                            },
                            sourceUrl = state.sourceUrl
                        )
                    }

                    RepoDetailPageKind.COMMENTS -> CommentsPage(
                        moduleId = module.moduleId,
                        initialLikeCount = module.likes,
                        draftVersion = module.latestRelease,
                        innerPadding = paddedInnerPadding,
                        scrollBehavior = pageScrollBehavior,
                        onCommentCountChange = { commentCount = it },
                    )
                }
            }
            ExpressiveTabRow(
                selectedTabIndex = pagerState.settledPage,
                tabs = tabs,
                onTabClick = { index ->
                    syncTopBarStateForPage(index)
                    scope.launch { pagerState.scrollToPage(index) }
                },
                modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
            )
        }
    }
}

/** 详情页的一页。酷安条目没有 README 页，页数与顺序都跟着来源变。 */
private enum class RepoDetailPageKind { README, POST, RELEASES, INFO, COMMENTS }

/**
 * 酷安条目的「信息」页：介绍、出处（帖子链接）、作者（未验证）、上传者、提交时间，
 * 以及源码仓库的校验证据。
 *
 * 介绍只在没有 README 可看时出现：有仓库且 README 抓到了，正文已经在「自述」页，
 * 信息页再抄一遍只会让人以为有两份不同的说明。没有仓库的酷安条目则始终保留这一块，
 * 索引没给介绍就显示「暂无介绍」，不留空壳。
 */
@Composable
private fun CoolapkInfoPage(
    meta: CoolapkModuleMeta?,
    summary: String,
    showSummary: Boolean,
    evidence: RepoEvidenceArg,
    autoCheck: AutoCheckArg?,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    onOpenPost: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val postUrl = meta?.postUrl?.takeIf { it.isNotBlank() }
    val uploaderName = meta?.uploaderName?.takeIf { it.isNotBlank() }
    val uploaderUid = meta?.coolapkUid?.takeIf { it.isNotBlank() }
    val uploaderProfileUrl = meta?.uploaderProfileUrl?.takeIf { it.isNotBlank() }
    val submittedAt = meta?.submittedAt?.takeIf { it.isNotBlank() }
    // 作者与上传者是两个人：作者是写包的人，上传者是把它贴到酷安的人。作者主页由上传者
    // 填写，服务端没有核验过，所以这一块必须把「未验证」写在链接旁边。
    val authorName = meta?.authorName?.takeIf { it.isNotBlank() }
    val authorCoolapkUrl = meta?.authorCoolapkUrl?.takeIf { it.isNotBlank() }
    val authorGithubUrl = meta?.authorGithubUrl?.takeIf { it.isNotBlank() }
    val hasAuthor = authorName != null || authorCoolapkUrl != null || authorGithubUrl != null
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            bottom = innerPadding.calculateBottomPadding(),
        ),
    ) {
        if (showSummary) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_summary),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = {
                                    Text(
                                        text = summary.ifBlank {
                                            stringResource(R.string.module_repo_no_description)
                                        },
                                    )
                                },
                            )
                        }
                    ),
                )
            }
        }
        if (postUrl != null) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_coolapk_post),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = { Text(text = postUrl) },
                                trailingContent = {
                                    DetailLinkButton(onClick = { onOpenPost(postUrl) })
                                },
                            )
                        }
                    ),
                )
            }
        }
        if (hasAuthor) {
            item {
                // 名字固定一行；两个平台各给一个「平台名 + 🔗」入口，省得读者猜哪一行是哪个站。
                val authorActions: (@Composable () -> Unit)? =
                    if (authorCoolapkUrl != null || authorGithubUrl != null) {
                        {
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                authorCoolapkUrl?.let { url ->
                                    PlatformLinkButton(
                                        label = stringResource(R.string.module_repo_platform_coolapk),
                                        onClick = { onOpenUrl(url) },
                                    )
                                }
                                authorGithubUrl?.let { url ->
                                    PlatformLinkButton(
                                        label = stringResource(R.string.module_repo_platform_github),
                                        onClick = { onOpenUrl(url) },
                                    )
                                }
                            }
                        }
                    } else null
                SegmentedColumn(
                    title = stringResource(R.string.module_author),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = {
                                    Text(
                                        text = authorName
                                            ?: stringResource(R.string.module_repo_author_unknown),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                supportingContent = {
                                    Text(stringResource(R.string.module_repo_author_unverified))
                                },
                                trailingContent = authorActions,
                            )
                        }
                    ),
                )
            }
        }
        if (uploaderName != null) {
            // 上传者没有单独的「主页」输入框；有 UID 才由索引拼得出主页，没有就不摆入口。
            val uploaderAction: (@Composable () -> Unit)? = uploaderProfileUrl?.let { profile ->
                {
                    DetailLinkButton(onClick = {
                        val uid = uploaderUid
                        if (uid != null) onOpenUser(uid) else onOpenUrl(profile)
                    })
                }
            }
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_coolapk_uploader),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = { Text(text = uploaderName) },
                                trailingContent = uploaderAction,
                            )
                        }
                    ),
                )
            }
        }
        if (submittedAt != null) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_coolapk_submitted_at),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    content = listOf(
                        {
                            // 索引给的是 ISO 时间字符串；若数据侧换成时间戳，这里改走 formatEpochTime。
                            SegmentedListItem(headlineContent = { Text(text = formatRepoTime(submittedAt)) })
                        }
                    ),
                )
            }
        }
        // 出处信息之后接源码仓库的校验证据：仓库、LICENSE、命中的 Release 与摘要。
        sourceEvidenceItems(evidence = evidence, onOpenUrl = onOpenUrl)
        if (autoCheck != null) autoCheckItemsMaterial(autoCheck)
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/** 信息页里的「打开链接」按钮，样式与作者、源码那几行保持一致。 */
@Composable
private fun DetailLinkButton(onClick: () -> Unit) {
    FilledTonalButton(
        modifier = Modifier.defaultMinSize(52.dp, 32.dp),
        onClick = onClick,
        contentPadding = ButtonDefaults.TextButtonContentPadding,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = Icons.Outlined.Link,
            contentDescription = null,
        )
    }
}

/** 作者页里的平台入口：平台名与链接图标并排，一个平台一行。 */
@Composable
private fun PlatformLinkButton(
    label: String,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        modifier = Modifier.defaultMinSize(52.dp, 32.dp),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            imageVector = Icons.Outlined.Link,
            contentDescription = null,
        )
        Spacer(Modifier.size(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * 信息页的「源码校验」证据块：仓库、LICENSE、命中的 Release tag、摘要前 12 位、
 * 最近校验时间与复验结论。
 *
 * 没有仓库的条目只留一句灰字——空壳比没有更让人困惑。字段缺哪个就跳过哪一行，
 * 免得把「索引没给」画成「作者没填」。
 */
private fun LazyListScope.sourceEvidenceItems(
    evidence: RepoEvidenceArg,
    includeRepoUrl: Boolean = true,
    // 详情页的 sourceUrl 与索引里的 repoEvidence.repoUrl 不是同一字段：前者由详情页
    // 服务端给出，可能已经有仓库地址而索引没记证据。此时不能再写「作者未提供公开源码」。
    hasPublicSource: Boolean = evidence.repoUrl.isNotEmpty(),
    onOpenUrl: (String) -> Unit,
) {
    if (evidence.repoUrl.isEmpty()) {
        if (!hasPublicSource) {
            item {
                Text(
                    text = stringResource(R.string.module_repo_no_public_source),
                    // SegmentedColumn 的标题自带 16dp start，外层分组再有 16dp：
                    // 这行灰字也要 32dp 才能和上面的「介绍」对齐。
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    if (includeRepoUrl) {
        item {
            EvidenceRow(
                title = R.string.module_repo_repo_url,
                value = evidence.repoUrl,
                onOpenUrl = onOpenUrl,
            )
        }
    }
    if (evidence.repoLicense.isNotEmpty()) {
        item { EvidenceRow(title = R.string.module_repo_license, value = evidence.repoLicense) }
    }
    if (evidence.matchedTag.isNotEmpty()) {
        item { EvidenceRow(title = R.string.module_repo_repo_tag, value = evidence.matchedTag) }
    }
    if (evidence.digest.isNotEmpty()) {
        item {
            EvidenceRow(
                title = R.string.module_repo_repo_digest,
                value = shortRepoDigest(evidence.digest),
            )
        }
    }
    // 第三方自定义源的 repoVerified 只当索引自报：不升绿标，统一落到灰色未复核态。
    val verified = evidence.repoVerified && isTrustedRepoSource(evidence.sourceId)
    if (evidence.repoCheckedAt > 0L) {
        item {
            val statusText = stringResource(
                if (verified) R.string.module_repo_repo_valid else R.string.module_repo_repo_stale
            )
            val statusColor = if (verified) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            SegmentedColumn(
                title = stringResource(R.string.module_repo_repo_checked_at),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                content = listOf(
                    {
                        SegmentedListItem(
                            headlineContent = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = formatEpochTime(LocalContext.current, evidence.repoCheckedAt),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColor,
                                    )
                                }
                            },
                        )
                    }
                ),
            )
        }
    } else {
        item {
            val statusText = stringResource(
                if (verified) R.string.module_repo_repo_valid else R.string.module_repo_repo_stale
            )
            val statusColor = if (verified) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = statusText,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
            )
        }
    }
}

/**
 * 信息页的「自动检查」区块（Material 版）：风险等级 + 扫出的能力标签 + 检查时间，
 * 文案与 Miuix 版共用同一份映射，末尾明确写出「只标特征，不代表恶意」。
 */
private fun LazyListScope.autoCheckItemsMaterial(ac: AutoCheckArg) {
    if (ac.isEmpty) return
    item {
        val riskColor = autoCheckRiskColor(ac.risk)
        SegmentedColumn(
            title = stringResource(R.string.module_auto_check_title),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            content = buildList<@Composable () -> Unit> {
                add {
                    SegmentedListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(autoCheckRiskLabel(ac.risk)),
                                color = riskColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        supportingContent = {
                            Text(text = stringResource(autoCheckRiskHint(ac.risk)))
                        },
                    )
                }
                for (key in ac.knownFeatures()) {
                    val labelRes = autoCheckFeatureLabel(key) ?: continue
                    val descRes = autoCheckFeatureDescription(key) ?: continue
                    add {
                        SegmentedListItem(
                            headlineContent = { Text(text = stringResource(labelRes)) },
                            supportingContent = { Text(text = stringResource(descRes)) },
                        )
                    }
                }
                add {
                    SegmentedListItem(
                        headlineContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.module_auto_check_disclaimer),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.module_auto_check_checked_at,
                                        formatEpochTime(LocalContext.current, ac.checkedAt),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
            },
        )
    }
}

/** 证据块的一行：标题在上、值在下，右侧可选一个打开链接的按钮。 */
@Composable
private fun EvidenceRow(
    @StringRes title: Int,
    value: String,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val action: (@Composable () -> Unit)? = onOpenUrl?.let { open ->
        { DetailLinkButton(onClick = { open(value) }) }
    }
    SegmentedColumn(
        title = stringResource(title),
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp),
        content = listOf(
            {
                SegmentedListItem(
                    headlineContent = { Text(text = value) },
                    trailingContent = action,
                )
            }
        ),
    )
}

/** 酷安社区条目的「自述」页（Material）：WebView 渲染抓来的帖子正文，底部挂「在酷安查看原帖」。 */
@Composable
private fun CoolapkPostPageMaterial(
    moduleId: String,
    sourceUrl: String,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    isCurrentPage: Boolean,
    onOpenPost: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val handle = rememberCoolapkPostHandle(moduleId, sourceUrl)
    val state = handle.state
    val darkTheme = isInDarkTheme()
    val openExternal = rememberCoolapkExternalLinkOpener(onOpenUrl)
    val appContext = LocalContext.current
    // 验证失败反馈：弹一次短 Toast，并通知 handle 清掉失败标记，避免切页回来重复提示。
    LaunchedEffect(state.verifyFailure) {
        if (state.verifyFailure != null) {
            Toast.makeText(
                appContext,
                appContext.getString(R.string.module_coolapk_post_verify_failed),
                Toast.LENGTH_SHORT,
            ).show()
            handle.onVerifyFailureShown()
        }
    }
    // 挂载后会接管共享客户端的易盾验证码弹窗：自动挑战或点击错误卡上的「过验证码」都能弹验证页。
    // 仅当前可见页才接管，避免 pager 保活的隐藏页也弹窗。
    CoolapkCaptchaGate(miuix = false, visible = isCurrentPage)

    Box(modifier = Modifier.fillMaxSize()) {
        val fragment = state.fragment
        when {
            fragment != null -> {
                CoolapkPostContent(
                    fragment = fragment,
                    darkTheme = darkTheme,
                    onExternalLink = openExternal,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                        end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                        // 底部操作栏覆盖在正文上方，正文底部留出操作栏高度，避免最后一段被挡住。
                        bottom = innerPadding.calculateBottomPadding() + 78.dp,
                    ),
                    header = if (state.error != null) {
                        {
                            CoolapkPostStaleBannerMaterial(
                                savedAt = state.savedAt,
                                refreshing = state.refreshing,
                                onRetry = handle.onRetry,
                            )
                        }
                    } else {
                        null
                    },
                )
                // 与 WizardBottomBar / CommentsComposerMaterial 同一套吸底样式：
                // 底部操作栏自绘导航栏内边距，主按钮 46dp 胶囊 + 16sp 文案。
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .stableNavigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Button(
                            onClick = { onOpenPost(sourceUrl) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.module_coolapk_post_open),
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            state.error != null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                        bottom = innerPadding.calculateBottomPadding(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CoolapkPostErrorCardMaterial(
                    error = state.error,
                    verifying = state.verifying,
                    onRetry = handle.onRetry,
                    onVerifyCaptcha = handle.onVerifyCaptcha,
                    onOpenPost = { onOpenPost(sourceUrl) },
                )
            }

            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                        bottom = innerPadding.calculateBottomPadding(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator()
            }
        }
    }
}

@Composable
private fun CoolapkPostStaleBannerMaterial(savedAt: Long, refreshing: Boolean, onRetry: () -> Unit) {
    val hours = remember(savedAt) {
        ((System.currentTimeMillis() - savedAt).coerceAtLeast(0L) / 3_600_000L).coerceAtLeast(1L)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 8.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (refreshing) {
                stringResource(R.string.module_coolapk_post_refreshing)
            } else {
                stringResource(R.string.module_coolapk_post_cached_ago, hours)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry, enabled = !refreshing) {
            Text(text = stringResource(R.string.network_retry))
        }
    }
}

@Composable
private fun CoolapkPostErrorCardMaterial(
    error: CoolapkPostError?,
    verifying: Boolean,
    onRetry: () -> Unit,
    onVerifyCaptcha: () -> Unit,
    onOpenPost: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = stringResource(R.string.module_coolapk_post_error_icon),
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = coolapkPostErrorText(error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            // 主按钮独占一行，避免窄屏下三个按钮挤在一起溢出。
            if (error == CoolapkPostError.CAPTCHA) {
                FilledTonalButton(
                    onClick = onVerifyCaptcha,
                    enabled = !verifying,
                ) {
                    Text(text = stringResource(R.string.module_coolapk_post_verify_captcha))
                }
            } else {
                FilledTonalButton(
                    onClick = onRetry,
                    enabled = !verifying,
                ) {
                    Text(text = stringResource(R.string.network_retry))
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // CAPTCHA 场景额外给一个普通重试；其它错误只保留「在酷安查看原帖」。
                if (error == CoolapkPostError.CAPTCHA) {
                    TextButton(onClick = onRetry, enabled = !verifying) {
                        Text(text = stringResource(R.string.network_retry))
                    }
                }
                TextButton(onClick = onOpenPost) {
                    Text(text = stringResource(R.string.module_coolapk_post_open))
                }
            }
        }
    }
}

@Composable
private fun ReadmePage(
    readmeHtml: String?,
    readmeLoaded: Boolean,
    failed: Boolean,
    baseUrl: String?,
    isMarkdown: Boolean,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    onRetry: () -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val isReady = rememberContentReady()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            bottom = innerPadding.calculateBottomPadding(),
        ),
    ) {
        item {
            when {
                // 失败与「没有 README」分开画：失败给错误卡 + 重试，不能兜底成空态文案。
                failed -> Box(
                    modifier = Modifier.fillParentMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CommentsStateCardMaterial(
                        icon = Icons.Rounded.ErrorOutline,
                        message = stringResource(R.string.module_repo_readme_failed),
                        actionText = stringResource(R.string.network_retry),
                        onAction = onRetry,
                    )
                }

                // 空串 README 也算有内容可画（只是画占位文案），别落进「还在加载」分支。
                readmeLoaded && !readmeHtml.isNullOrEmpty() -> {
                    var loaded by remember(readmeHtml) { mutableStateOf(false) }
                    val alpha by animateFloatAsState(
                        targetValue = if (loaded) 1f else 0f,
                        animationSpec = tween(durationMillis = 300),
                        label = "ReadmeAlpha",
                    )
                    Box {
                        if (isReady) {
                            Box(modifier = Modifier.graphicsLayer { this.alpha = alpha }) {
                                GithubMarkdown(
                                    content = readmeHtml,
                                    isMarkdown = isMarkdown,
                                    restrictedBaseUrl = baseUrl,
                                    onLoadingChange = { loaded = !it },
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    // 顶部留 12dp：不然 tab 栏和 README 首个大标题会贴在一起。
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                                )
                            }
                        }
                        RevealAnimatedVisibility(
                            visible = !loaded,
                            enter = EnterTransition.None,
                            exit = fadeOut(animationSpec = tween(durationMillis = 150)),
                        ) {
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator()
                            }
                        }
                    }
                }

                else -> Box(
                    modifier = Modifier.fillParentMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (readmeLoaded) {
                        // 加载完成但没有 README 内容：给一句占位说明而不是无限转圈。
                        Text(
                            text = stringResource(R.string.module_repo_readme_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        LoadingIndicator()
                    }
                }
            }
        }
    }
}

@SuppressLint("DefaultLocale")
@Composable
fun ReleasesPage(
    detailReleases: List<ReleaseArg>,
    showNoArchiveHint: Boolean,
    failed: Boolean,
    baseUrl: String?,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    confirmTitle: String,
    confirmDialog: ConfirmDialogHandle,
    scope: CoroutineScope,
    onInstallModule: (Uri) -> Unit,
    context: Context,
    setPendingDownload: ((() -> Unit)) -> Unit,
    downloads: AssetDownloads,
    onRetry: () -> Unit,
    /** 条目来自磁盘快照（旧缓存、未复核）：安装前需明示并二次确认。 */
    cachedSnapshot: Boolean = false,
    installedVersionCode: Long = -1L,
    installedVersion: String = "",
) {
    val layoutDirection = LocalLayoutDirection.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
            bottom = innerPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        // 抓取失败：错误卡 + 重试，不说「没有可安装压缩包」这种空态话。
        if (failed) {
            item(key = "releases_failed") {
                CommentsStateCardMaterial(
                    icon = Icons.Rounded.ErrorOutline,
                    message = stringResource(R.string.mo_dt_releases_failed),
                    actionText = stringResource(R.string.network_retry),
                    onAction = onRetry,
                )
            }
            return@LazyColumn
        }
        // 索引里根本没有可安装产物时，页面上原来只有一个空列表：没有安装入口，也没有一句解释。
        if (showNoArchiveHint) {
            item(key = "no_installable_archive") {
                RepoEmptyPrompt(hint = stringResource(R.string.module_repo_no_installable_archive))
            }
        }
        if (detailReleases.isNotEmpty()) {
            detailReleases.forEachIndexed { relIndex, rel ->
                // 同一版本的标题、更新日志与所有下载资产合并进同一个分段卡片；
                // 资产仍是独立分段项，但不再另起一个 item / 卡片。
                item(key = "release_$relIndex") {
                    val title = remember(rel.name, rel.tagName) { rel.name.ifBlank { rel.tagName } }
                    val installed = rel.matchesInstalledVersion(installedVersionCode, installedVersion)
                    val installedLabel = stringResource(R.string.module_repo_installed)
                    val tag = rel.tagName.takeIf { it.isNotBlank() && it != title }
                    val prereleaseLabel = stringResource(R.string.module_repo_prerelease)
                    SegmentedColumn(
                        modifier = Modifier.fillMaxWidth(),
                        content = buildList<@Composable () -> Unit> {
                            add {
                                SegmentedListItem(
                                    headlineContent = { Text(text = title) },
                                    supportingContent = if (tag != null || installed || rel.prerelease) {
                                        {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (tag != null) Text(text = tag)
                                                if (rel.prerelease) {
                                                    StatusTag(
                                                        label = prereleaseLabel,
                                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                        backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    )
                                                }
                                                if (installed) {
                                                    StatusTag(
                                                        label = installedLabel,
                                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                                        backgroundColor = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    trailingContent = rel.publishedAt
                                        .takeIf { it.isNotBlank() }
                                        ?.let { date ->
                                            { Text(text = date, style = MaterialTheme.typography.bodyMedium) }
                                        },
                                )
                            }
                            if (rel.descriptionHTML.isNotEmpty()) {
                                add {
                                    SegmentedItemContainer {
                                        val descReady = rememberContentReady()
                                        var descLoaded by remember(rel.descriptionHTML) { mutableStateOf(false) }
                                        val descAlpha by animateFloatAsState(
                                            targetValue = if (descLoaded) 1f else 0f,
                                            animationSpec = tween(durationMillis = 300),
                                            label = "ReleaseDescAlpha",
                                        )
                                        val descPlaceholderAlpha by animateFloatAsState(
                                            targetValue = if (descLoaded) 0f else 1f,
                                            animationSpec = tween(durationMillis = 150),
                                            label = "ReleaseDescPlaceholderAlpha",
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                                .animateContentSize(animationSpec = tween(durationMillis = 300)),
                                        ) {
                                            if (descReady) {
                                                Box(modifier = Modifier.graphicsLayer { this.alpha = descAlpha }) {
                                                    GithubMarkdown(
                                                        content = rel.descriptionHTML,
                                                        isMarkdown = rel.changelogUrl != null,
                                                        restrictedBaseUrl = baseUrl,
                                                        onLoadingChange = { descLoaded = !it },
                                                    )
                                                }
                                            }
                                            if (descPlaceholderAlpha > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(72.dp)
                                                        .graphicsLayer { this.alpha = descPlaceholderAlpha },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    LoadingIndicator()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            rel.assets.forEach { asset ->
                                add {
                                    SegmentedItemContainer {
                                        ReleaseAssetSegmentedItem(
                                            asset = asset,
                                            confirmTitle = confirmTitle,
                                            confirmDialog = confirmDialog,
                                            scope = scope,
                                            context = context,
                                            onInstallModule = onInstallModule,
                                            setPendingDownload = setPendingDownload,
                                            downloads = downloads,
                                            cachedSnapshot = cachedSnapshot,
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@SuppressLint("DefaultLocale")
@Composable
private fun ReleaseAssetSegmentedItem(
    asset: ReleaseAssetArg,
    confirmTitle: String,
    confirmDialog: ConfirmDialogHandle,
    scope: CoroutineScope,
    context: Context,
    onInstallModule: (Uri) -> Unit,
    setPendingDownload: ((() -> Unit)) -> Unit,
    downloads: AssetDownloads,
    /** 条目来自磁盘快照（旧缓存、未复核）：安装前需明示并二次确认。 */
    cachedSnapshot: Boolean = false,
) {
   val fileName = asset.name
   val sizeText = remember(asset.size) { formatFileSize(asset.size) }
    // KSU 数组源没有文件体积（size<=0），下载量也常缺：
    // 缺哪段就藏哪段，别给用户看「0 B · 0 downloads」。与 Miuix 侧同一条规则。
    // stringResource 是 @Composable 调用，必须在 remember 外取好再进纯计算。
    val downloadsText = if (asset.downloadCount > 0) {
        stringResource(R.string.module_repo_asset_downloads, asset.downloadCount)
    } else {
        ""
    }
    val sizeAndDownloads = remember(sizeText, downloadsText) {
        listOf(sizeText.takeIf { it.isNotEmpty() && asset.size > 0 },
            downloadsText.takeIf { it.isNotEmpty() })
            .filterNotNull()
            .joinToString(" · ")
    }
    // 只有 .zip 是可安装包；源码包、文档、图标、checksums 等只摆成文件行，不挂下载/安装入口。
    val installable = asset.isInstallableZip
    // 完整性校验只在「索引给了可信 size+sha256」时才做：白名单 GitHub 地址流式校验，
    // 其它 https 主机落盘后补算哈希；任一条件不满足即未校验，文件行上明说并拦安装前确认。
    val integrityChecked = ExpectedFile.parse(asset.size, asset.sha256) != null
    val download = downloads.of(asset.downloadUrl)
    val onClickDownload = {
        val startText = context.getString(R.string.module_start_downloading, fileName)
        setPendingDownload { downloads.start(asset) }
        confirmDialog.showConfirm(title = confirmTitle, content = startText)
    }

    SegmentedListItem(
        headlineContent = { Text(text = fileName) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (sizeAndDownloads.isNotEmpty()) {
                    Text(text = sizeAndDownloads)
                }
                if (installable && !integrityChecked) {
                    Text(
                        text = stringResource(R.string.mo_dt_integrity_unchecked),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (installable && cachedSnapshot) {
                    Text(
                        text = stringResource(R.string.mo_dt_install_cached_warning),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = {
            if (!installable) return@SegmentedListItem
            val installConfirmTitle = stringResource(
                if (!integrityChecked) R.string.mo_dt_install_unverified_title
                else R.string.mo_dt_install_cached_title
            )
            val installConfirmContent = stringResource(
                if (!integrityChecked) R.string.mo_dt_install_unverified_content
                else R.string.mo_dt_install_cached_warning
            )
            val installConfirmLabel = stringResource(R.string.install)
            val uri = download.uri
            if (uri != null) {
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            if (!isDownloadAvailable(uri)) {
                                // 文件可能已被系统清理：提示后回到下载态，
                                // 别让一个永远点不动的「安装」留在页面上。
                                Toast.makeText(
                                    context,
                                    R.string.module_repo_download_missing,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                downloads.forget(asset.downloadUrl)
                                return@launch
                            }
                            // 未提供校验值 / 来自旧缓存：安装前必须二次确认，避免把未复核包静默装上。
                            if (!integrityChecked || cachedSnapshot) {
                                val result = confirmDialog.awaitConfirm(
                                    title = installConfirmTitle,
                                    content = installConfirmContent,
                                    confirm = installConfirmLabel,
                                    destructive = true,
                                )
                                if (result != ConfirmResult.Confirmed) return@launch
                            }
                            onInstallModule(uri)
                        }
                    },
                    contentPadding = ButtonDefaults.TextButtonContentPadding
                ) {
                    Icon(
                        modifier = Modifier.size(20.dp),
                        imageVector = Icons.Outlined.InstallMobile,
                        contentDescription = stringResource(R.string.install)
                    )
                    Text(
                        modifier = Modifier.padding(start = 7.dp),
                        text = stringResource(R.string.install),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else {
                Box {
                    FilledTonalButton(
                        modifier = Modifier.alpha(if (download.isDownloading) 0f else 1f),
                        onClick = onClickDownload,
                        enabled = !download.isDownloading,
                        contentPadding = ButtonDefaults.TextButtonContentPadding
                    ) {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = Icons.Outlined.Download,
                            contentDescription = stringResource(R.string.download)
                        )
                        Text(
                            modifier = Modifier.padding(start = 7.dp),
                            text = stringResource(R.string.download),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    if (download.isDownloading) {
                        // 进度胶囊按内容自适应大小，只显示下载图标和进度百分比；填充色更明显。
                        ProgressFillCapsule(
                            progress = download.progress / 100f,
                            trackColor = MaterialTheme.colorScheme.secondaryContainer,
                            fillColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            stableContent = { pillContentColor ->
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        modifier = Modifier.size(20.dp),
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = null,
                                        tint = pillContentColor,
                                    )
                                    Text(
                                        modifier = Modifier.padding(start = 6.dp),
                                        text = stringResource(R.string.module_update_progress_percent, 100),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = pillContentColor,
                                    )
                                }
                            },
                        ) { pillContentColor ->
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    modifier = Modifier.size(20.dp),
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = pillContentColor,
                                )
                                Text(
                                    modifier = Modifier.padding(start = 6.dp),
                                    text = stringResource(R.string.module_update_progress_percent, download.progress),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pillContentColor,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun InfoPage(
    module: RepoModuleArg,
    summary: String,
    showSummary: Boolean,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    uriHandler: UriHandler,
    sourceUrl: String,
) {
    val layoutDirection = LocalLayoutDirection.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            start = innerPadding.calculateStartPadding(layoutDirection),
            end = innerPadding.calculateEndPadding(layoutDirection),
            bottom = innerPadding.calculateBottomPadding(),
        ),
    ) {
        // 简介兜底：README 没抓到时把索引里的 summary 摆出来，与酷安信息页同一套规则。
        if (showSummary) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_summary),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = {
                                    Text(
                                        text = summary.ifBlank {
                                            stringResource(R.string.module_repo_no_description)
                                        },
                                    )
                                },
                            )
                        }
                    ),
                )
            }
        }
        // 元模块 / Zygisk 徽标与星标：列表卡片上的同一组信息，详情信息页也补齐。
        if (module.metamodule || module.zygisk || module.stargazerCount > 0) {
            item {
                SegmentedColumn(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = buildList<@Composable () -> Unit> {
                        if (module.metamodule) {
                            add {
                                SegmentedListItem(
                                    headlineContent = {
                                        StatusTag(
                                            stringResource(R.string.module_card_tag_meta),
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                )
                            }
                        }
                        if (module.zygisk) {
                            add {
                                SegmentedListItem(
                                    headlineContent = {
                                        StatusTag(
                                            stringResource(R.string.module_card_tag_zygisk),
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                            backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        )
                                    },
                                )
                            }
                        }
                        if (module.stargazerCount > 0) {
                            add {
                                SegmentedListItem(
                                    headlineContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = stringResource(R.string.module_repo_stars_cd),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = module.stargazerCount.toString(),
                                                modifier = Modifier.padding(start = 8.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    },
                )
            }
        }
        if (module.sourceName.isNotEmpty()) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_source_label),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = listOf(
                        {
                           SegmentedListItem(
                                headlineContent = { Text(text = sourceDisplayName(module.sourceId, module.sourceName)) },
                           )
                        }
                    )
                )
            }
        }
        if (module.alternateSourceNames.isNotEmpty()) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repo_source_also_in),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = module.alternateSourceNames.map { name ->
                        { SegmentedListItem(headlineContent = { Text(text = name) }) }
                    }
                )
            }
        }
        if (module.authorsList.isNotEmpty()) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_author),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    content = module.authorsList.map { author ->
                        {
                            SegmentedListItem(
                                headlineContent = {
                                    Text(
                                        text = author.name,
                                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight,
                                        fontFamily = MaterialTheme.typography.bodyMedium.fontFamily
                                    )
                                },
                                trailingContent = {
                                    // 空链接或不安全 scheme 置灰禁点，与 Miuix 侧行为一致。
                                    val clickable = isSafeRepoUri(author.link)
                                    FilledTonalButton(
                                        modifier = Modifier.defaultMinSize(52.dp, 32.dp),
                                        enabled = clickable,
                                        onClick = { if (clickable) uriHandler.safeOpenUri(author.link) },
                                        contentPadding = ButtonDefaults.TextButtonContentPadding
                                    ) {
                                        Icon(
                                            modifier = Modifier.size(20.dp),
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null
                                        )
                                    }
                                }
                            )
                        }
                    }
                )
            }
        }
        if (sourceUrl.isNotEmpty()) {
            item {
                SegmentedColumn(
                    title = stringResource(R.string.module_repos_source_code),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    content = listOf(
                        {
                            SegmentedListItem(
                                headlineContent = {
                                    Text(
                                        text = sourceUrl,
                                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight,
                                        fontFamily = MaterialTheme.typography.bodyMedium.fontFamily
                                    )
                                },
                                trailingContent = {
                                    FilledTonalButton(
                                        modifier = Modifier.defaultMinSize(52.dp, 32.dp),
                                        onClick = { uriHandler.safeOpenUri(sourceUrl) },
                                        contentPadding = ButtonDefaults.TextButtonContentPadding
                                    ) {
                                        Icon(
                                            modifier = Modifier.size(20.dp),
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null
                                        )
                                    }
                                }
                            )
                        }
                    )
                )
            }
        }
        // 源码仓库证据；仓库地址与上面的「源码」重复时不再画一遍。
        sourceEvidenceItems(
            evidence = module.repoEvidence,
            includeRepoUrl = module.repoEvidence.repoUrl != sourceUrl,
            hasPublicSource = module.repoEvidence.repoUrl.isNotEmpty() || sourceUrl.isNotEmpty(),
            onOpenUrl = { uriHandler.safeOpenUri(it) },
        )
        if (module.autoCheck != null) autoCheckItemsMaterial(module.autoCheck)
    }
}

/**
 * 详情页的评论区（Material 皮肤）：列表 + 发布框，一页一个 [ModuleCommentsViewModel]。
 *
 * 数据面：顶级评论 newest first，翻页用游标；楼中楼直接挂在顶级项下面（B 站模式，
 * 回复不再有回复，只有「@谁」）。回复目标只改占位文案，发送内容不带「@」——
 * 服务端按 parent_id / reply_to_uid 归位。
 *
 * 未登录（没有有效会话）输入区换成引导卡：去上传页验证后回来才能发言与点赞。
 * 401 同样落在这张卡上，验证完点「重试」即可，不用退出详情页。
 */
@Composable
internal fun CommentsPage(
    moduleId: String,
    /** 索引带来的初始点赞数；进页面后以 VM 的状态为准。 */
    initialLikeCount: Int,
    /** 草稿键的版本部分（模块最新 release 标签）；空串表示不记草稿。 */
    draftVersion: String = "",
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    /** 已加载评论数变化时上报给详情页（tab 标题「评论 (N)」用）。 */
    onCommentCountChange: (Int) -> Unit = {},
) {
    val viewModel: ModuleCommentsViewModel = viewModel(
        key = moduleId,
        initializer = {
            ModuleCommentsViewModel(
                moduleId,
                initialLikeCount,
                requestLikes = false,
                draftKey = CommentDraftStore.draftKey(moduleId, draftVersion),
            )
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current

    // 从评论区验证页 pop 回来时 NavDisplay 重组本页：重读会话，令牌到手就清
    // 「去验证」卡并刷新列表；init 那次 readSession 比较不出变化，这里补上。
    LaunchedEffect(Unit) { viewModel.recheckSession() }

    // 服务端给了 total 就用真实总数：首屏只拉第一页，直接显示已加载条数会偏少（A5）。
    val commentTotal = if (state.totalComments >= 0) state.totalComments else state.comments.size
    // 总数变化（首拉/翻页/删除）就报给外层，tab 标题跟着变。
    LaunchedEffect(commentTotal) { onCommentCountChange(commentTotal) }

    // 草稿以 VM / 落盘为准（CommentDraftStore）：离开页面、进程重建后回来还在；
    // 提交成功由 VM 清掉该键，这里不再各自记一份。
    var replyTarget by remember { mutableStateOf<CommentItem?>(null) }
    var deleteTarget by remember { mutableStateOf<CommentItem?>(null) }
    val confirmTitle = stringResource(R.string.module_comments_delete_confirm_title)
    val confirmBody = stringResource(R.string.module_comments_delete_confirm_body)
    val confirmDialog = rememberConfirmDialog()

    // 删除走异步确认框：awaitConfirm 挂起等用户表态，确认后才真正调 VM。
    LaunchedEffect(deleteTarget) {
        if (deleteTarget != null) {
            when (confirmDialog.awaitConfirm(confirmTitle, confirmBody, destructive = true)) {
                ConfirmResult.Confirmed -> deleteTarget?.let { viewModel.delete(it.id) }
                ConfirmResult.Canceled -> Unit
            }
            deleteTarget = null
        }
    }

    val commentsPullState = rememberPullToRefreshState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        // 下拉刷新：刷新时保留旧评论不闪空；失败沿用 loadFailed / pagingError 既有展示路径。
        PullToRefreshBox(
            // padding(innerPadding) 与仓库首页/模块页同一个写法：不加这层，
            // 指示器会从屏幕顶端 0 点往下钻，压在状态栏/顶栏和 tab 行上。
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            // 首屏加载用页面正中的转圈表示，不叫顶部下拉指示器出来——两者同时出现就是两个 loading。
            // 已有评论后的刷新才让顶部指示器接管。
            isRefreshing = state.loading && state.comments.isNotEmpty(),
            onRefresh = viewModel::refresh,
            state = commentsPullState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    modifier = Modifier.align(Alignment.TopCenter),
                    isRefreshing = state.loading && state.comments.isNotEmpty(),
                    state = commentsPullState,
                )
            },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // 顶栏/tab 行/底栏安全区已由外层 padding(innerPadding) 吃掉，这里只留列表自己的间距。
                contentPadding = PaddingValues(
                    top = 8.dp,
                    start = 12.dp,
                    end = 12.dp,
                    // 底部多留出发送条的高度：最后一条评论不能被输入框压住。
                    bottom = 120.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            when {
                // 首次加载：整块评论区正中央画一枚转圈（水平、垂直都居中），不写文字；
                // 保留分支是为了拦住下面的空态卡，免得加载期间先闪一下「抢沙发」。
                state.loading && state.comments.isEmpty() -> {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier.fillParentMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                }

                state.loadFailed && state.comments.isEmpty() -> {
                    item(key = "load_failed") {
                        CommentsStateCardMaterial(
                            icon = Icons.Rounded.ErrorOutline,
                            message = stringResource(R.string.module_comments_load_failed),
                            actionText = stringResource(R.string.network_retry),
                            onAction = viewModel::refresh,
                        )
                    }
                }

                // 404（模块未收录或评论端点还没部署）：别显示「抢沙发」空态，直接说明这里不支持评论（A8）。
                state.commentsUnsupported -> {
                    item(key = "comments_unsupported") {
                        CommentsStateCardMaterial(
                            icon = Icons.Rounded.Info,
                            message = stringResource(R.string.module_comments_unsupported),
                        )
                    }
                }

                else -> {
                    if (state.comments.isEmpty()) {
                        item(key = "empty") {
                            // 评论为空时页面只剩这一块内容：占满可视区并垂直居中，
                            // 不再顶在 tab 下面；同时去掉卡片背景融进页面。
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CommentsStateCardMaterial(
                                    icon = Icons.AutoMirrored.Outlined.Chat,
                                    // 需要验证只影响发言，不把列表替换成验证卡；空列表时给对应说明。
                                    message = stringResource(
                                        if (state.needVerify) {
                                            R.string.module_comments_login_required
                                        } else {
                                            R.string.module_comments_empty
                                        },
                                    ),
                                    plain = true,
                                )
                            }
                        }
                    }
                    itemsIndexed(
                        items = state.comments,
                        key = { _, c -> "comment_" + c.id },
                        contentType = { _, _ -> "comment" },
                    ) { _, comment ->
                        // 每条主评论收进一张圆角卡；楼中楼用左侧引导线挂在同一张卡里。
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                CommentRowMaterial(
                                    comment = comment,
                                    isReply = false,
                                    isMine = comment.uid.isNotEmpty() && comment.uid == state.myUid,
                                    onReply = { target -> replyTarget = target },
                                    onDelete = { deleteTarget = it },
                                )
                                if (comment.replies.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.padding(top = 10.dp).height(IntrinsicSize.Min),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.dp)
                                                .fillMaxHeight()
                                                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(1.dp)),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            comment.replies.forEach { reply ->
                                                CommentRowMaterial(
                                                    comment = reply,
                                                    isReply = true,
                                                    isMine = reply.uid.isNotEmpty() && reply.uid == state.myUid,
                                                    onReply = { target -> replyTarget = target },
                                                    onDelete = { deleteTarget = it },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.comments.isNotEmpty() && state.nextCursor.isNotEmpty()) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.paging) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        // 翻页失败不再静默：保留已加载评论，就地提示原因，按钮本身即重试入口。
                                        if (state.pagingError.isNotEmpty()) {
                                            Text(
                                                stringResource(R.string.module_comments_load_failed),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                            Text(
                                                state.pagingError,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        TextButton(onClick = viewModel::loadMore) {
                                            Text(
                                                stringResource(R.string.module_comments_load_more),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        }
        // 评论端点未部署/模块未收录时连输入条一起收起：留着它只会让用户白写一遍（A8）。
        if (!state.commentsUnsupported) {

            // 发布条：钉在底部，回复目标变化时占位文案跟着换。
            CommentsComposerMaterial(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                draft = state.draft,
                onDraftChange = viewModel::updateDraft,
                replyTarget = replyTarget,
                onCancelReply = { replyTarget = null },
                charLimit = ModuleComments.MAX_COMMENT_LENGTH,
                submitting = state.submitting,
                submitError = state.submitError,
                canInteract = state.canInteract,
                onSend = {
                    val target = replyTarget
                    viewModel.submit(
                        content = state.draft,
                        // 回复顶级评论：parent_id = 顶级 id；回复楼中楼：parent_id = 所属顶级 id（B 站模式）。
                        parentId = target?.let { t ->
                            state.comments.firstOrNull { it.id == t.id }?.id
                                ?: state.comments.firstOrNull { top -> top.replies.any { it.id == t.id } }?.id
                        },
                        replyToUid = target?.uid,
                    ) { ok ->
                        if (ok) {
                            replyTarget = null
                        }
                    }
                },
                onGoVerify = { navigator.push(Route.CommentVerify) },
            )
        }
    }
}

/**
 * 一条评论（或楼中楼里的一条回复）。
 *
 * 已删除的顶级评论（content 为空串）：正文换成「已删除」占位，回复保留——
 * 服务端删顶级留回复的约定画在这里。
 */
@Composable
private fun CommentRowMaterial(
    comment: CommentItem,
    isReply: Boolean,
    isMine: Boolean,
    onReply: (CommentItem) -> Unit,
    onDelete: (CommentItem) -> Unit,
) {
    val deleted = comment.deleted || comment.content.isEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VerifiedAvatar(
                avatarUrl = comment.avatar,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                placeholder = MaterialTheme.colorScheme.surfaceContainerHighest,
                avatarSize = if (isReply) 22.dp else 32.dp,
                showMark = false,
            )
            Column(modifier = Modifier.weight(1f)) {
                // 昵称次级色、时间更弱，把视觉重量留给正文。
                Text(
                    // 已删除评论服务端只给空昵称；不能回退到 uid，否则界面上是一串数字。
                    text = if (deleted) stringResource(R.string.module_comments_deleted_user) else comment.nickname.ifBlank { comment.uid },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatRepoTime(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            if (!deleted) {
                CommentActionTextMaterial(
                    text = stringResource(R.string.module_comments_reply),
                    color = MaterialTheme.colorScheme.primary,
                    onClick = { onReply(comment) },
                )
            }
            if (isMine && !deleted) {
                CommentActionTextMaterial(
                    text = stringResource(R.string.module_comments_delete),
                    color = MaterialTheme.colorScheme.error,
                    onClick = { onDelete(comment) },
                )
            }
        }
        if (deleted) {
            Text(
                text = stringResource(R.string.module_comments_deleted),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val replyPrefix = if (isReply && comment.replyToNickname.isNotBlank()) {
                "@" + comment.replyToNickname + " "
            } else ""
            Text(
                text = replyPrefix + comment.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 底部发布条（Material）：胶囊输入框 + 主色圆形发送钮 + 右下角字数；未登录时整条换成引导行。 */
@Composable
private fun CommentsComposerMaterial(
    modifier: Modifier = Modifier,
    draft: String,
    onDraftChange: (String) -> Unit,
    replyTarget: CommentItem?,
    onCancelReply: () -> Unit,
    charLimit: Int,
    submitting: Boolean,
    submitError: String,
    canInteract: Boolean,
    onSend: () -> Unit,
    onGoVerify: () -> Unit,
) {
    // 与 IdentityBar / SubmitBar / WizardBottomBar 同一套吸底填充色。
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .stableNavigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!canInteract) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.module_comments_login_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onGoVerify) {
                        Text(stringResource(R.string.module_comments_go_verify))
                    }
                }
                return@Column
            }
            replyTarget?.let { target ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            R.string.module_comments_reply_hint,
                            target.nickname.ifBlank { target.uid },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CommentActionTextMaterial(
                        text = stringResource(R.string.cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onCancelReply,
                    )
                }
            }
            // 输入框和发送钮按垂直中线对齐，避免底对齐时按钮看起来偏下。
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // 胶囊输入框：填充容器 + 主题色描边（聚焦时变主色），不再出现默认裸描边。
                OutlinedTextField(
                    value = draft,
                    onValueChange = { value -> if (ModuleComments.codePointLength(value) <= charLimit) onDraftChange(value) },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            // 回复目标只放在上方横幅：长昵称塞进占位会被撑成多行，
                            // 横幅本身已经单行省略，输入框保持固定提示即可。
                            text = stringResource(R.string.module_comments_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    shape = RoundedCornerShape(24.dp),
                    // 多行输入：至少两行列高，最多五行，超出后滚动；长评论不再被压成一行。
                    singleLine = false,
                    minLines = 2,
                    maxLines = 5,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (draft.isNotBlank() && !submitting) onSend() }),
                )
                // 主色填充圆形发送钮：发送中换成小圈。
                FilledIconButton(
                    onClick = onSend,
                    enabled = draft.isNotBlank() && !submitting,
                    modifier = Modifier.size(46.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    if (submitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = stringResource(R.string.module_comments_send),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (submitError.isNotBlank()) {
                    Text(
                        // submitError 是服务端 code（或空串），展示前先映射成本地化文案。
                        text = stringResource(ModuleComments.submitFailureMessageRes(submitError)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val usedCount = ModuleComments.codePointLength(draft)
                    Text(
                        text = stringResource(R.string.module_comments_char_count, usedCount, charLimit),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            R.string.module_comments_chars_left,
                            (charLimit - usedCount).coerceAtLeast(0),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 状态卡（Material）：大图标 + 文案 + 可选操作按钮，默认摆在一张圆角卡里。 */
@Composable
private fun CommentsStateCardMaterial(
    icon: ImageVector,
    message: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    filledAction: Boolean = false,
    plain: Boolean = false,
) {
    // 与 Miuix 空态卡对齐：卡片撑满列表宽度、上下留 20dp，不额外加垂直外边距。
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        val content: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (actionText != null && onAction != null) {
                    if (filledAction) {
                        Button(onClick = onAction) {
                            Text(actionText)
                        }
                    } else {
                        FilledTonalButton(onClick = onAction) {
                            Text(actionText)
                        }
                    }
                }
            }
        }
        if (plain) {
            // 空态直接融进页面背景，不加卡片边框。
            content()
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                content()
            }
        }
    }
}

/** 紧凑文字操作（Material）：替代 TextButton，去掉最小高度让评论卡更紧。 */
@Composable
private fun CommentActionTextMaterial(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

/**
 * 商店首屏骨架占位（Material）：初次加载、还没有任何数据时摆若干条卡片形状的灰块。
 * 静态占位，不引第三方动画库；已有数据后的刷新仍走顶部下拉指示器。
 */
@Composable
private fun RepoSkeletonListMaterial() {
    val placeholder = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(13.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        items(count = 6) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .height(18.dp)
                            .fillMaxWidth(0.55f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholder),
                    )
                    Box(
                        modifier = Modifier
                            .height(12.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholder),
                    )
                    Box(
                        modifier = Modifier
                            .height(12.dp)
                            .fillMaxWidth(0.72f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholder),
                    )
                }
            }
        }
    }
}

/** 磁盘快照垫底时的顶部提示（Material）：标明这是离线缓存以及快照保存时间。 */
@Composable
private fun RepoCachedBannerMaterial(cachedAt: Long) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.module_repo_index_cached, formatEpochTime(context, cachedAt)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
