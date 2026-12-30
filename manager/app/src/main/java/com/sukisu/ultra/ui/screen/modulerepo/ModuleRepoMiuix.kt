package com.sukisu.ultra.ui.screen.modulerepo

import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.local.ui.CoolapkCaptchaGate
import com.sukisu.ultra.data.model.RepoColumn
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.repository.RepoSource
import com.sukisu.ultra.ui.component.ProgressFillCapsule
import com.sukisu.ultra.ui.component.ScrollToTopOnChange
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.dialog.ConfirmDialogHandle
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.markdown.GithubMarkdown
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.GlassActionMenuOrFallback
import com.sukisu.ultra.ui.component.miuix.GlassPopupAnchorIcon
import com.sukisu.ultra.ui.component.miuix.LocalTopBarPopupAnchor
import com.sukisu.ultra.ui.component.miuix.GlassBarSurface
import com.sukisu.ultra.ui.component.miuix.isAppGlassEffectAvailable
import com.sukisu.ultra.ui.component.miuix.progressiveGlassTopBarEnabled
import com.sukisu.ultra.ui.component.miuix.rememberPageGlassBackdrop
import com.sukisu.ultra.ui.component.miuix.rememberBridgedTextFieldState
import com.sukisu.ultra.ui.component.miuix.SearchBarFake
import com.sukisu.ultra.ui.component.miuix.SearchBox
import com.sukisu.ultra.ui.component.miuix.SearchPager
import com.sukisu.ultra.ui.component.miuix.WarningCard
import com.sukisu.ultra.ui.component.miuix.deferredTopPadding
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.horizontalOnly
import com.sukisu.ultra.ui.util.verticalOnly
import com.sukisu.ultra.ui.util.CoolapkLinks
import com.sukisu.ultra.ui.util.formatEpochTime
import com.sukisu.ultra.ui.util.formatFileSize
import com.sukisu.ultra.ui.util.formatRepoTime
import com.sukisu.ultra.ui.util.isDownloadAvailable
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.expandTopBar
import com.sukisu.ultra.ui.util.rememberContentReady
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.upload.VerifiedAvatar
import com.sukisu.ultra.ui.util.ModuleComments.CommentItem
import com.sukisu.ultra.ui.util.ModuleComments
import com.sukisu.ultra.ui.viewmodel.ModuleCommentsViewModel
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import top.yukonga.miuix.kmp.basic.TextField
import androidx.compose.ui.text.input.ImeAction
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem as GlassDropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTitleDefaults
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop









import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun ModuleRepoScreenMiuix(
    state: ModuleRepoUiState,
    actions: ModuleRepoActions,
) {
    val searchStatus = state.searchStatus.copy(label = stringResource(R.string.module_repo_search_hint))
    val density = LocalDensity.current
    val metaBg = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val metaTint = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
    val sourceBg = colorScheme.secondaryContainer.copy(alpha = 0.6f)
    val sourceTint = colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
    val showSourcesDialog = remember { mutableStateOf(false) }
    // 免责说明：没勾过"承诺"就每次进入本页都弹一次。取值只看进入时的这一份状态，
    // 关掉之后由本地的 showDisclaimer 管着，不再跟着 state 的后续变化走。
    val showDisclaimer = remember { mutableStateOf(!state.disclaimerAccepted) }
    // 列表图标加载器：搜索结果与主列表共用一份内存缓存与在途请求表（屏级生命周期）。
    val iconLoader = rememberRepoIconLoader()

    // 搜索框每次输入都会通过 onSearchStatusChange 送进 ViewModel（见 SearchBar），这里原先再回写
    // 一遍是第二条通路，除了让状态多抖一次没有作用，删掉。

    val scrollBehavior = MiuixScrollBehavior()
    val dynamicTopPadding by remember {
        derivedStateOf { 12.dp * (1f - scrollBehavior.state.collapsedFraction) }
    }

    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    // 玻璃菜单必须挂在页面根 BoxScope 下；放在顶栏 actions 的窄 Box 里会被裁成按钮大小，
    // 表现为点击排序后锚点消失但菜单完全不出现。这里把状态和锚点提到页面作用域。
    val filterMenuAnchor = rememberGlassPopupAnchor()
    val showSortPopup = remember { mutableStateOf(false) }
    val appGlassBackdrop = rememberPageGlassBackdrop(backdrop)
    // 与顶栏本身的选择保持一致：渐进式模糊关闭时顶栏会退回普通/悬浮栏，
    // 此时也不能走直接挂在页面根上的玻璃菜单分支。
    val useGlassSortMenu = progressiveGlassTopBarEnabled() &&
        isAppGlassEffectAvailable(appGlassBackdrop)
    val sortOptions = listOf(
        RepoSort.UPDATED to R.string.module_repos_sort_updated,
        RepoSort.CREATED to R.string.module_repos_sort_created,
        RepoSort.NAME to R.string.module_repos_sort_name,
        RepoSort.STARS to R.string.module_repos_sort_stars,
    )
    val sortGlassEntries = listOf(
        DropdownEntry(
            items = sortOptions.map { (order, resId) ->
                GlassDropdownItem(
                    text = stringResource(resId),
                    selected = state.sortOrder == order,
                    onClick = {
                        actions.onSetSortOrder(order)
                        showSortPopup.value = false
                    },
                )
            },
        ),
    )

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                searchStatus.TopAppBarAnim(backgroundColor = barColor) {
                    TopAppBar(
                        color = barColor,
                        title = customText(CustomTextKey.PAGE_MODULE_REPO),
                        actions = {
                            TopBarIconButton(
                                onClick = { showSourcesDialog.value = true }
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                                    tint = colorScheme.onSurface,
                                    contentDescription = stringResource(R.string.module_repo_manage_sources),
                                )
                            }
                            if (useGlassSortMenu) {
                                // 通过 CompositionLocal 把锚点交给 TopBarIconButton，由它挂到
                                // 官方 GlassIconButton 自身和图标内容标记上（与官方 demo 一致）。
                                CompositionLocalProvider(LocalTopBarPopupAnchor provides filterMenuAnchor) {
                                    TopBarIconButton(
                                        onClick = { showSortPopup.value = true },
                                        holdDownState = showSortPopup.value,
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                            tint = colorScheme.onSurface,
                                            contentDescription = stringResource(R.string.menu_sort),
                                        )
                                    }
                                }
                            } else {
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
                                                contentDescription = stringResource(R.string.menu_sort),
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
                                    glassEntries = sortGlassEntries,
                                    fallbackColumn = {
                                        sortOptions.forEachIndexed { index, (order, resId) ->
                                            DropdownImpl(
                                                text = stringResource(resId),
                                                optionSize = sortOptions.size,
                                                isSelected = state.sortOrder == order,
                                                onSelectedIndexChange = {
                                                    actions.onSetSortOrder(order)
                                                    showSortPopup.value = false
                                                },
                                                index = index,
                                            )
                                        }
                                    },
                                    backdrop = backdrop,
                                )
                            }
                        },
                        navigationIcon = {
                            MiuixBackButton(
                                onClick = actions.onBack,
                                tint = colorScheme.onSurface,
                            )
                        },
                        scrollBehavior = scrollBehavior, bottomContent = {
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
            Box(Modifier.fillMaxSize()) {
            val searchResultListState = rememberLazyListState()
            searchStatus.SearchPager(
                onSearchStatusChange = actions.onSearchStatusChange,
                resultListState = searchResultListState,
                defaultResult = {},
                searchBarTopPadding = dynamicTopPadding,
            ) {
                // 空态文案在组合顶部无条件取好，LazyColumn 的 scope 不是 @Composable，只能在这里取。
                val failedHint = stringResource(R.string.module_repo_index_load_failed)
                val retryLabel = stringResource(R.string.network_retry)
                val noMatchHint = stringResource(R.string.module_repo_search_no_match, state.searchStatus.searchText)
                val clearLabel = stringResource(R.string.module_repo_search_clear)
                val indexEmptyHint = stringResource(R.string.module_repo_index_empty)
                LazyColumn(
                    state = searchResultListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(),
                    overscrollEffect = null,
                ) {
                    if (state.searchResults.isEmpty()) {
                        item(key = "search_empty") {
                            when {
                                state.error != null && state.modules.isEmpty() -> RepoEmptyPrompt(
                                    hint = failedHint,
                                    actionLabel = retryLabel,
                                    onAction = actions.onRefresh,
                                )
                                state.searchStatus.searchText.isNotEmpty() -> RepoEmptyPrompt(
                                    hint = noMatchHint,
                                    actionLabel = clearLabel,
                                    onAction = actions.onClearSearch,
                                )
                                else -> RepoEmptyPrompt(hint = indexEmptyHint)
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                    }
                    items(state.searchResults, key = { "${it.sourceId}|${it.moduleId}" }, contentType = { "module" }) { module ->
                        // 源码状态只有一枚，判据与 Material 侧共用同一个函数。
                        val sourceBadge = repoSourceBadge(module)
                        // 自动检查只展示受信源数据；风险枚举与详情页共用映射。
                        val autoCheck = module.autoCheckArg()
                        // 点赞数优先用本次会话的覆盖值，否则用索引快照。
                        val likes = state.likeOverrides[module.moduleId] ?: module.likes
                        val liked = module.moduleId in state.likedModuleIds
                        // 本机安装/更新状态：已装绿标，可更新高亮；未装不画。
                        val installState = repoInstallState(module, state.installedModules)
                        // 点赞接口 404 的模块（未收录或端点未部署）：网页端也不显示点赞，这里整块收起（A8）。
                        val likeUnsupported = module.moduleId in state.unsupportedLikeIds
                        val likeDescription = stringResource(
                            if (liked) R.string.module_comments_unlike else R.string.module_comments_like
                        )
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                            showIndication = true,
                            pressFeedbackType = PressFeedbackType.Sink,
                            onClick = {
                                actions.onOpenRepoDetail(module)
                            }
                        ) {
                            Column {
                                // 星赞不依赖名字：名字为空时统计行也要显示，
                                // 所以条件只包名字与徽标，Spacer/星/赞恒在行内。
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // 图标位：索引没给图标时整块不渲染；有图标时先占 20dp 槽位，
                                    // 解码完成后填入，名字与星赞不会被迟到图标挤得横跳。
                                    RepoModuleIcon(
                                        loader = iconLoader,
                                        url = module.iconUrl,
                                        modifier = Modifier.padding(end = 6.dp),
                                        size = 20.dp,
                                    )
                                    if (module.moduleName.isNotEmpty()) {
                                        Text(
                                            text = module.moduleName,
                                            style = MiuixTheme.textStyles.main,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (module.stargazerCount > 0) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Starred),
                                                contentDescription = stringResource(R.string.module_repo_stars_cd),
                                                tint = colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = module.stargazerCount.toString(),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.padding(start = 4.dp)
                                            )
                                        }
                                    }
                                    if (!likeUnsupported) {
                                        // 点赞数放卡片底栏，0 也画：位置固定，用户才知道这里能点。
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable(enabled = module.moduleId.isNotEmpty()) {
                                                    actions.onToggleLike(module)
                                                },
                                        ) {
                                            Text(
                                                text = if (liked) "♥" else "♡",
                                                modifier = Modifier.semantics { contentDescription = likeDescription },
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (liked) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                                            )
                                            Text(
                                                text = likes.toString(),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (liked) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.padding(start = 2.dp)
                                            )
                                        }
                                    }
                                }
                                // 徽标独立一行并按 FlowRow 折行：与 Material 卡片对齐，避免名字和徽标挤在
                                // 同一行时，后面的标签被挤出屏幕或被裁掉。
                                if (module.metamodule || module.zygisk || module.sourceName.isNotEmpty() ||
                                    sourceBadge != null || autoCheck != null || installState != RepoInstallState.NotInstalled
                                ) {
                                    FlowRow(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (module.metamodule) {
                                            Text(
                                                text = stringResource(R.string.module_card_tag_meta),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = metaTint,
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(metaBg)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (module.zygisk) {
                                            Text(
                                                text = stringResource(R.string.module_card_tag_zygisk),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = metaTint,
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(metaBg)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (module.sourceName.isNotEmpty()) {
                                            Text(
                                                // 酷安社区源落盘名是中文，显示层换成本地化名。
                                                text = sourceDisplayName(module.sourceId, module.sourceName),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = sourceTint,
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(sourceBg)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (sourceBadge != null) {
                                            Text(
                                                // 统一显示「开源」文案，不再在文案前加勾；通过校验的两态仍用强调底色。
                                                text = stringResource(repoSourceBadgeLabel(sourceBadge)),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (sourceBadge.isVerified) {
                                                    colorScheme.onPrimary
                                                } else {
                                                    colorScheme.onSurfaceVariantSummary
                                                },
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(
                                                        if (sourceBadge.isVerified) {
                                                            colorScheme.primary
                                                        } else {
                                                            colorScheme.surfaceContainer
                                                        }
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (autoCheck != null) {
                                            val riskColor = autoCheckRiskColor(autoCheck.risk)
                                            Text(
                                                text = stringResource(autoCheckRiskLabel(autoCheck.risk)),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = riskColor,
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(riskColor.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (installState != RepoInstallState.NotInstalled) {
                                            Text(
                                                text = stringResource(
                                                    if (installState == RepoInstallState.UpdateAvailable) {
                                                        R.string.module_repo_update_available
                                                    } else {
                                                        R.string.module_repo_installed
                                                    }
                                                ),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = if (installState == RepoInstallState.UpdateAvailable) {
                                                    colorScheme.onPrimary
                                                } else {
                                                    colorScheme.onSurfaceVariantSummary
                                                },
                                                modifier = Modifier
                                                    .squircleClip(6.dp)
                                                    .background(
                                                        if (installState == RepoInstallState.UpdateAvailable) {
                                                            colorScheme.primary
                                                        } else {
                                                            colorScheme.surfaceContainer
                                                        }
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                if (module.moduleId.isNotEmpty()) {
                                    Text(
                                        text = stringResource(R.string.module_repo_id_prefix, module.moduleId),
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Text(
                                    text = "${stringResource(id = R.string.module_author)}: ${module.authors}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier.padding(bottom = 1.dp),
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                                if (module.summary.isNotEmpty()) {
                                    Text(
                                        text = module.summary,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(top = 2.dp),
                                        overflow = TextOverflow.Ellipsis,
                                        maxLines = 4,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (useGlassSortMenu) {
                GlassIconDropdownMenu(
                    show = showSortPopup.value,
                    onDismissRequest = { showSortPopup.value = false },
                    anchor = filterMenuAnchor,
                    anchorContent = {
                        GlassPopupAnchorIcon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                            contentDescription = stringResource(R.string.menu_sort),
                            tint = colorScheme.onSurface,
                        )
                    },
                    entries = sortGlassEntries,
                    backdrop = appGlassBackdrop,
                    horizontalAlignment = Alignment.End,
                )
            }
            }
        },
    ) { innerPadding ->
        val verticalPadding = innerPadding.verticalOnly()
        // An empty list means "loading" only until the first fetch settles; after that it
        // means every source failed and the error banner below is the thing to show.
        val isLoading = !state.hasLoadedOnce
        val hadDataOnEntry = remember { state.modules.isNotEmpty() }
        val contentReady = hadDataOnEntry || rememberContentReady()
        // 重新进商店时 hasLoadedOnce 可能已经是 true，但列表还在刷新、modules 还是空的。
        // 只看 hasLoadedOnce 会直接进列表分支，出现「先空白再突然出列表」。
        val showInitialLoading = !contentReady || isLoading ||
            (state.isRefreshing && state.modules.isEmpty())
        val offline = state.offline

        searchStatus.SearchBox {
            val pullToRefreshState = rememberPullToRefreshState()
            val lazyListState = rememberLazyListState()
            val refreshTick = remember { mutableIntStateOf(0) }
            val latestModules = rememberUpdatedState(state.modules)
            val latestRefreshing = rememberUpdatedState(state.isRefreshing)
            // 切换来源筛选也算换了一批要看的模块，跟着回到顶部，而不是留在原来的滚动位置。
            ScrollToTopOnChange(
                lazyListState,
                state.sortOrder,
                state.selectedSourceId,
                refreshTick.intValue,
                isBusy = { latestRefreshing.value },
                onBeforeJump = { scrollBehavior.expandTopBar() },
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
            // 空态文案在组合顶部无条件取好，条件分支里只挑字符串，不把 stringResource 放进 if/when。
            val failedHint = stringResource(R.string.module_repo_index_load_failed)
            val retryLabel = stringResource(R.string.network_retry)
            val indexEmptyHint = stringResource(R.string.module_repo_index_empty)
            val filterSourceEmptyHint = stringResource(R.string.module_repo_filter_source_empty)
            val filterAllLabel = stringResource(R.string.module_repo_filter_all)
            val refreshTexts = listOf(
                stringResource(R.string.refresh_pulling),
                stringResource(R.string.refresh_release),
                stringResource(R.string.refresh_refresh),
                stringResource(R.string.refresh_complete),
            )
            Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            PullToRefresh(
                modifier = Modifier.padding(innerPadding.horizontalOnly()),
                // 骨架屏期间不要把下拉菊花的「刷新中」状态点亮：PullToRefresh 的菊花是排在
                // 内容上方的普通子项（不是浮层），它一出现就把骨架整体往下顶几十 dp，
                // 加载完成菊花一收又弹回去——看起来就是「搜索框和骨架之间空了一段」。
                // 首屏加载本身已经有骨架在表达「正在加载」，这里不再叠一层指示器。
                isRefreshing = state.isRefreshing && !showInitialLoading,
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
                if (showInitialLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // 页面采样层已由外层 PullToRefresh 外的 layerBackdrop 整块录制；
                            // 这里不能再对同一个 backdrop 挂第二层，录制中再录制会直接崩溃
                            // （IllegalStateException: Recording currently in progress）。
                            .padding(
                                top = verticalPadding.calculateTopPadding(),
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (offline || state.error != null) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(
                                        if (offline) R.string.network_offline
                                        else R.string.module_repo_unavailable
                                    ),
                                    color = colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body1,
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .fillMaxWidth(),
                                    text = stringResource(R.string.network_retry),
                                    onClick = actions.onRefresh,
                                )
                            }
                        } else if (state.sources.isEmpty()) {
                            // Nothing is configured out of the box, so this is the first thing a
                            // new user sees; it has to lead somewhere instead of just stating it.
                            RepoEmptyPrompt(
                                hint = stringResource(R.string.module_repo_sources_empty),
                                actionLabel = stringResource(R.string.module_repo_add_repo),
                                onAction = { showSourcesDialog.value = true },
                            )
                        } else {
                            // 初次加载、还没有任何数据：卡片骨架占位，而不是只有一个居中转圈。
                            RepoSkeletonListMiuix()
                        }
                    }
                } else {
                    Box {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier
                                // 空列表/加载骨架时按内容收缩会把录制层变窄，顶栏玻璃就采到黑块。
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .scrollEndHaptic()
                                .nestedScroll(scrollBehavior.nestedScrollConnection),
                            contentPadding = PaddingValues(
                                top = verticalPadding.calculateTopPadding() + 6.dp
                            ),
                            overscrollEffect = null,
                        ) {
                            if (showHeader) {
                                // 数据源入口与筛选排在所有内容之前，但仍然是列表的一部分：滚动时一起走。
                                item(key = "source_filter_header") {
                                    MiuixStoreHeader(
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
                            }
                            if (state.sourceErrors.isNotEmpty()) {
                                item(key = "source_errors_banner") {
                                    // 关掉的通知只针对这一次抓取结果，下一次结果落地时会清空。
                                    val visibleErrors = remember(state.sourceErrors, state.dismissedSourceErrors) {
                                        state.sourceErrors.filterValues { message ->
                                            message !in state.dismissedSourceErrors
                                        }
                                    }
                                    val groups = remember(visibleErrors) { groupSourceErrors(visibleErrors) }
                                    Column(
                                        modifier = Modifier.padding(bottom = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        groups.forEach { group ->
                                            WarningCard(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp),
                                                title = sourceErrorTitle(group.keys, state.sources),
                                                message = stringResource(
                                                    R.string.module_repo_fetch_failed,
                                                    group.message,
                                                ),
                                                icon = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                                                action = {
                                                    IconButton(onClick = { actions.onDismissSourceError(group.message) }) {
                                                        Icon(
                                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                                            contentDescription = stringResource(R.string.close),
                                                            tint = colorScheme.onSurfaceVariantSummary,
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            if (state.indexCached && state.modules.isNotEmpty()) {
                                item(key = "repo_cached_banner") {
                                    RepoCachedBannerMiuix(state.indexCachedAt)
                                }
                            }
                            if (filteredModules.isEmpty()) {
                                item(key = "repo_empty_prompt") {
                                    when {
                                        state.error != null && state.modules.isEmpty() -> RepoEmptyPrompt(
                                            hint = failedHint,
                                            actionLabel = retryLabel,
                                            onAction = actions.onRefresh,
                                        )
                                        filteredEmpty -> RepoEmptyPrompt(
                                            hint = filterSourceEmptyHint,
                                            actionLabel = filterAllLabel,
                                            onAction = { actions.onSelectSource(null) },
                                        )
                                        state.modules.isEmpty() -> RepoEmptyPrompt(
                                            hint = indexEmptyHint,
                                        )
                                        else -> RepoEmptyPrompt(
                                            hint = repoEmptyHint(repoEmptyReason(state.sources)),
                                            actionLabel = repoEmptyAction(repoEmptyReason(state.sources)),
                                            onAction = { showSourcesDialog.value = true },
                                        )
                                    }
                                }
                            }
                            items(items = filteredModules, key = { "${it.sourceId}|${it.moduleId}" }, contentType = { "module" }) { module ->
                                val moduleAuthor = stringResource(id = R.string.module_author)
                                val sourceBadge = repoSourceBadge(module)
                                val latestReleaseTime = remember(module.latestReleaseTime) {
                                    formatRepoTime(module.latestReleaseTime)
                                }
                                // 点赞数优先用本次会话的覆盖值，否则用索引快照。
                                val likes = state.likeOverrides[module.moduleId] ?: module.likes
                                val liked = module.moduleId in state.likedModuleIds
                                // 点赞接口 404 的模块：底栏整块收起，别让用户点一个必然失败的按钮（A8）。
                                val likeUnsupported = module.moduleId in state.unsupportedLikeIds
                                val likeDescription = stringResource(
                                    if (liked) R.string.module_comments_unlike else R.string.module_comments_like
                                )

                                AppCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp)
                                        .padding(bottom = 12.dp),
                                    insideMargin = PaddingValues(16.dp),
                                    showIndication = true,
                                    onClick = { actions.onOpenRepoDetail(module) }) {
                                    Column {
                                        // 星赞不依赖名字：名字为空时也要显示统计行，所以
                                        // 名字行和统计行拆开条件，别把 Row 塞进名字判断里。
                                        if (module.moduleName.isNotEmpty()) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                // 图标位：索引没给图标时整块不渲染（名字行保持原样）。
                                                RepoModuleIcon(
                                                    loader = iconLoader,
                                                    url = module.iconUrl,
                                                    modifier = Modifier.padding(end = 6.dp),
                                                    size = 20.dp,
                                                )
                                                Text(
                                                    text = module.moduleName,
                                                    style = MiuixTheme.textStyles.main,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colorScheme.onSurface,
                                                    // 占满徽标之外的剩余宽度，超长省略，避免把徽标挤出卡片。
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (module.metamodule) {
                                                    Text(
                                                        text = stringResource(R.string.module_card_tag_meta),
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = metaTint,
                                                        modifier = Modifier
                                                            .padding(start = 6.dp)
                                                            .squircleClip(6.dp)
                                                            .background(metaBg)
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                                if (module.zygisk) {
                                                    Text(
                                                        text = stringResource(R.string.module_card_tag_zygisk),
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = metaTint,
                                                        modifier = Modifier
                                                            .padding(start = 6.dp)
                                                            .squircleClip(6.dp)
                                                            .background(metaBg)
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                               if (module.sourceName.isNotEmpty()) {
                                                   Text(
                                                        // 酷安社区源落盘名是中文，显示层换成本地化名。
                                                        text = sourceDisplayName(module.sourceId, module.sourceName),
                                                       style = MiuixTheme.textStyles.footnote1,
                                                       color = sourceTint,
                                                        modifier = Modifier
                                                            .padding(start = 6.dp)
                                                            .squircleClip(6.dp)
                                                            .background(sourceBg)
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                                if (sourceBadge != null) {
                                                    Text(
                                                        // 统一显示「开源」文案，不再在文案前加勾；通过校验的两态仍用强调底色。
                                                        text = stringResource(repoSourceBadgeLabel(sourceBadge)),
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = if (sourceBadge.isVerified) {
                                                            colorScheme.onPrimary
                                                        } else {
                                                            colorScheme.onSurfaceVariantSummary
                                                        },
                                                        modifier = Modifier
                                                            .padding(start = 6.dp)
                                                            .squircleClip(6.dp)
                                                            .background(
                                                                if (sourceBadge.isVerified) {
                                                                    colorScheme.primary
                                                                } else {
                                                                    colorScheme.surfaceContainer
                                                                }
                                                            )
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                        if (module.moduleId.isNotEmpty()) {
                                            Text(
                                                text = stringResource(R.string.module_repo_id_prefix, module.moduleId),
                                                style = MiuixTheme.textStyles.footnote1,
                                                fontWeight = FontWeight.Medium,
                                                color = colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                        Text(
                                            text = "$moduleAuthor: ${module.authors}",
                                            style = MiuixTheme.textStyles.footnote1,
                                            modifier = Modifier.padding(bottom = 1.dp),
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurfaceVariantSummary,
                                        )
                                        if (module.summary.isNotEmpty()) {
                                            Text(
                                                text = module.summary,
                                                style = MiuixTheme.textStyles.body2,
                                                color = colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.padding(top = 2.dp),
                                                overflow = TextOverflow.Ellipsis,
                                                maxLines = 4,
                                            )
                                        }
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            thickness = 0.5.dp,
                                            color = colorScheme.outline.copy(alpha = 0.5f)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (!likeUnsupported) {
                                                // 点赞固定在最左，左沿与上方模块名同一条基准线。
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable(enabled = module.moduleId.isNotEmpty()) {
                                                            actions.onToggleLike(module)
                                                        },
                                                ) {
                                                    Text(
                                                        text = if (liked) "♥" else "♡",
                                                        modifier = Modifier.semantics { contentDescription = likeDescription },
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = if (liked) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                                                    )
                                                    Text(
                                                        text = likes.toString(),
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = if (liked) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                                                        modifier = Modifier.padding(start = 2.dp)
                                                    )
                                                }
                                            }
                                            if (module.stargazerCount > 0) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Starred),
                                                        contentDescription = stringResource(R.string.module_repo_stars_cd),
                                                        tint = colorScheme.onSurfaceVariantSummary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = module.stargazerCount.toString(),
                                                        style = MiuixTheme.textStyles.footnote1,
                                                        color = colorScheme.onSurfaceVariantSummary,
                                                        modifier = Modifier.padding(start = 4.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.weight(1f))
                                            if (latestReleaseTime.isNotEmpty()) {
                                                Text(
                                                    text = latestReleaseTime,
                                                    style = MiuixTheme.textStyles.footnote1,
                                                    color = colorScheme.onSurfaceVariantSummary,
                                                    textAlign = TextAlign.End
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Spacer(Modifier.height(WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()))
                            }
                        }
                    }
                }
            }
            }
        }
    }

    ManageSourcesDialogMiuix(
        show = showSourcesDialog.value,
        onDismissRequest = { showSourcesDialog.value = false },
        state = state,
        actions = actions,
    )

    RepoDisclaimerDialogMiuix(
        show = showDisclaimer.value,
        onDismiss = { committed ->
            showDisclaimer.value = false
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

/**
 * 商店页顶部的「酷安社区模块」入口：未开启时是一张带两段式确认的说明卡，开启后降级成一行状态条。
 *
 * 这个源默认关闭，而且只会在首次读列表时种一次，用户从来源管理里删掉之后不会再回来，所以
 * [source] 为 null 就整块不渲染——否则「开启」会是个永远按不动的死控件。
 */
@Composable
private fun MiuixCoolapkCommunityCard(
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

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        // 一行放完：渠道徽章 + 标题/说明 + 开启按钮；按钮不再独占一行，跟下面模块卡的密度对齐。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoolapkBadge()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.module_repo_coolapk_title),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.module_repo_coolapk_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MiuixButton(
                onClick = {
                    if (awaitingConfirm) {
                        awaitingConfirm = false
                        onSetSourceEnabled(source.id, true)
                    } else {
                        awaitingConfirm = true
                    }
                },
                // 高度不能再压到 34dp：miuix Button 的内边距算下来更高，固定 34dp 会把「开启」上下裁掉。
                modifier = Modifier.heightIn(min = 40.dp),
                cornerRadius = 20.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                colors = MiuixButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = stringResource(
                        if (awaitingConfirm) R.string.module_repo_coolapk_confirm
                        else R.string.module_repo_coolapk_enable
                    ),
                    style = MiuixTheme.textStyles.body2,
                    lineHeight = 18.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 来源筛选胶囊：「全部」加每个已开启的源，横向滚动一行。
 *
 * Miuix 没有现成的 FilterChip，这里用圆角胶囊自己搭，配色跟主题走。只有一个「全部」的时候
 * 没有筛选的意义，整行不显示。
 */
@Composable
private fun MiuixSourceFilterRow(
    options: List<RepoSourceFilterOption>,
    selectedSourceId: String?,
    onSelectSource: (String?) -> Unit,
) {
    if (options.size <= 1) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val selected = option.sourceId == selectedSourceId
            val containerColor = if (selected) colorScheme.primary else colorScheme.surfaceContainerHigh
            val contentColor = if (selected) colorScheme.onPrimary else colorScheme.onSurfaceContainerHigh
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(containerColor)
                    .clickable { onSelectSource(option.sourceId) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = option.chipText(),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 列表头：入口卡 + 筛选胶囊，作为一个 item 跟着列表滚。 */
@Composable
private fun MiuixStoreHeader(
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MiuixCoolapkCommunityCard(
            source = coolapkSource,
            onSetSourceEnabled = onSetSourceEnabled,
        )
        // 专栏横滑区用 Miuix 自己的一套卡片与按钮，避免 Material 组件在 Miuix 主题下回落成紫色。
        ModuleColumnStripMiuix(
            columns = columns,
            onOpenColumn = onOpenColumn,
            failed = columnsFailed,
            onRetry = onRetryColumns,
        )
        MiuixSourceFilterRow(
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
            Text(
                text = hint,
                color = colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body1,
            )
            Spacer(Modifier.height(12.dp))
        }
        // actionLabel 为空就是不提供出口（搜索无结果、该模块没有可安装产物）。
        if (actionLabel != null) {
            TextButton(
                modifier = Modifier.padding(horizontal = 24.dp),
                text = actionLabel,
                onClick = onAction,
                colors = MiuixButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

/** 酷安社区条目的「自述」页（Miuix）：WebView 渲染抓来的帖子正文，底部挂「在酷安查看原帖」。 */
@Composable
private fun CoolapkPostPageMiuix(
    moduleId: String,
    sourceUrl: String,
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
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
    CoolapkCaptchaGate(miuix = true, visible = isCurrentPage)

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        val fragment = state.fragment
        when {
            fragment != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (backdrop != null && isCurrentPage) {
                                Modifier.layerBackdrop(backdrop)
                            } else {
                                Modifier
                            }
                        ),
                ) {
                    CoolapkPostContent(
                        fragment = fragment,
                        darkTheme = darkTheme,
                        onExternalLink = openExternal,
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollEndHaptic()
                            .overScrollVertical()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                            end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                            // 底部操作栏悬浮在正文上方：正文底部留出栏高（46dp 按钮 + 上下 10dp + 12dp 呼吸），
                            // 这样最后一段能完整滚出来，同时栏后面确实压着正文供 GlassBarSurface 采样。
                            bottom = innerPadding.calculateBottomPadding() + 78.dp,
                        ),
                        header = if (state.error != null) {
                            {
                                CoolapkPostStaleBannerMiuix(
                                    savedAt = state.savedAt,
                                    refreshing = state.refreshing,
                                    onRetry = handle.onRetry,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                // 底部操作栏走玻璃底板，和评论区发布条同一套吸底样式；
                // 按钮高度/字号对齐其他底栏主操作（46dp 胶囊 + 16sp Medium）。
                GlassBarSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    backdrop = backdrop,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .stableNavigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        MiuixButton(
                            onClick = { onOpenPost(sourceUrl) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            cornerRadius = 23.dp,
                            colors = MiuixButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = stringResource(R.string.module_coolapk_post_open),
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
                CoolapkPostErrorCardMiuix(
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
                InfiniteProgressIndicator()
            }
        }
    }
}
@Composable
private fun CoolapkPostStaleBannerMiuix(savedAt: Long, refreshing: Boolean, onRetry: () -> Unit) {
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
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            text = stringResource(R.string.network_retry),
            onClick = onRetry,
            enabled = !refreshing,
        )
    }
}

@Composable
private fun CoolapkPostErrorCardMiuix(
    error: CoolapkPostError?,
    verifying: Boolean,
    onRetry: () -> Unit,
    onVerifyCaptcha: () -> Unit,
    onOpenPost: () -> Unit,
) {
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                contentDescription = stringResource(R.string.module_coolapk_post_error_icon),
                modifier = Modifier.size(40.dp),
                tint = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = coolapkPostErrorText(error),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
            // 主按钮独占一行，避免窄屏下三个按钮挤在一起溢出。
            if (error == CoolapkPostError.CAPTCHA) {
                MiuixButton(
                    onClick = onVerifyCaptcha,
                    enabled = !verifying,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = stringResource(R.string.module_coolapk_post_verify_captcha))
                }
            } else {
                MiuixButton(
                    onClick = onRetry,
                    enabled = !verifying,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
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
                    TextButton(
                        text = stringResource(R.string.network_retry),
                        onClick = onRetry,
                        enabled = !verifying,
                    )
                }
                TextButton(
                    text = stringResource(R.string.module_coolapk_post_open),
                    onClick = onOpenPost,
                )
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
    innerPadding: PaddingValues, scrollBehavior: ScrollBehavior, backdrop: LayerBackdrop?,
    isCurrentPage: Boolean,
    onRetry: () -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val isReady = rememberContentReady()
    Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null && isCurrentPage) Modifier.layerBackdrop(backdrop) else Modifier)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            ),
            overscrollEffect = null,
        ) {
            item {
                when {
                    // 失败与「没有 README」分开画：失败给错误卡 + 重试，不能兜底成空态文案。
                    failed -> Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CommentsStateCardMiuix(
                            icon = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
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
                            label = "MiuixReadmeAlpha",
                        )
                        val placeholderAlpha by animateFloatAsState(
                            targetValue = if (loaded) 0f else 1f,
                            animationSpec = tween(durationMillis = 150),
                            label = "MiuixReadmePlaceholderAlpha",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                // README 也是正文：跟详情页其他 tab 的 16dp 内容边距一致，
                                // 否则标题和正文会贴着屏幕边缘。
                                // 顶部再留 12dp：tab 栏下面直接贴一行大标题会显得被裁掉。
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        ) {
                            if (isReady) {
                                Box(modifier = Modifier.graphicsLayer { this.alpha = alpha }) {
                                    Column {
                                        GithubMarkdown(
                                            content = readmeHtml,
                                            isMarkdown = isMarkdown,
                                            restrictedBaseUrl = baseUrl,
                                            onLoadingChange = { loaded = !it },
                                        )
                                    }
                                }
                            }
                            if (placeholderAlpha > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxSize()
                                        .graphicsLayer { this.alpha = placeholderAlpha },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    InfiniteProgressIndicator()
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
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            InfiniteProgressIndicator()
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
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
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    isCurrentPage: Boolean,
    actionIconTint: Color,
    secondaryContainer: Color,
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
    Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null && isCurrentPage) Modifier.layerBackdrop(backdrop) else Modifier)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            ),
            overscrollEffect = null,
        ) {
            // 抓取失败：错误卡 + 重试，不说「没有可安装压缩包」这种空态话。
            if (failed) {
                item(key = "releases_failed") {
                    CommentsStateCardMiuix(
                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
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
                item {
                    Spacer(Modifier.height(6.dp))
                }
                detailReleases.forEachIndexed { relIndex, rel ->
                    // 同一版本的标题、更新日志与所有下载资产合并进一张卡片；
                    // 资产之间用卡片内分隔线区分，不再各自另起一张卡片。
                    item(key = "release_$relIndex") {
                        ReleaseCardMiuix(
                            rel = rel,
                            installed = rel.matchesInstalledVersion(installedVersionCode, installedVersion),
                            baseUrl = baseUrl,
                            confirmTitle = confirmTitle,
                            confirmDialog = confirmDialog,
                            scope = scope,
                            context = context,
                            cachedSnapshot = cachedSnapshot,
                            onInstallModule = onInstallModule,
                            setPendingDownload = setPendingDownload,
                            downloads = downloads,
                            actionIconTint = actionIconTint,
                            secondaryContainer = secondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

/** 单个版本的完整卡片（Miuix）：版本头、更新日志与资产行都放在同一张卡片内。 */
@Composable
private fun ReleaseCardMiuix(
    rel: ReleaseArg,
    installed: Boolean,
    baseUrl: String?,
    confirmTitle: String,
    confirmDialog: ConfirmDialogHandle,
    scope: CoroutineScope,
    context: Context,
    onInstallModule: (Uri) -> Unit,
    setPendingDownload: ((() -> Unit)) -> Unit,
    downloads: AssetDownloads,
    actionIconTint: Color,
    secondaryContainer: Color,
    cachedSnapshot: Boolean = false,
) {
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
    ) {
        Column {
            ReleaseHeadContentMiuix(
                rel = rel,
                installed = installed,
                baseUrl = baseUrl,
            )
            rel.assets.forEach { asset ->
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = colorScheme.outline.copy(alpha = 0.5f),
                )
                ReleaseAssetRowMiuix(
                    asset = asset,
                    confirmTitle = confirmTitle,
                    confirmDialog = confirmDialog,
                    scope = scope,
                    context = context,
                    cachedSnapshot = cachedSnapshot,
                    onInstallModule = onInstallModule,
                    setPendingDownload = setPendingDownload,
                    downloads = downloads,
                    actionIconTint = actionIconTint,
                    secondaryContainer = secondaryContainer,
                )
            }
        }
    }
}

/** 版本头（Miuix）：标题、tag、发布时间与可选的更新日志正文。 */
@Composable
private fun ReleaseHeadContentMiuix(
    rel: ReleaseArg,
    installed: Boolean,
    baseUrl: String?,
) {
    val title = remember(rel.name, rel.tagName) { rel.name.ifBlank { rel.tagName } }
    Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (rel.descriptionHTML.isEmpty()) 12.dp else 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                        .weight(1f)
                ) {
                    Text(
                        // 卡片标题档 18sp：原来是 main(17)+Medium，和下面的资产名只差一档，层级看不出来。
                        text = title, style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = rel.tagName,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        if (rel.prerelease) {
                            Text(
                                text = stringResource(R.string.module_repo_prerelease),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .squircleClip(6.dp)
                                    .background(colorScheme.secondaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        if (installed) {
                            Text(
                                text = stringResource(R.string.module_repo_installed),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onPrimary,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .squircleClip(6.dp)
                                    .background(colorScheme.primary)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Text(
                    text = rel.publishedAt,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                        .align(Alignment.Top)
                )
            }
            if (rel.descriptionHTML.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                    thickness = 0.5.dp,
                    color = colorScheme.outline.copy(alpha = 0.5f)
                )
                val descReady = rememberContentReady()
                var descLoaded by remember(rel.descriptionHTML) { mutableStateOf(false) }
                val descAlpha by animateFloatAsState(
                    targetValue = if (descLoaded) 1f else 0f,
                    animationSpec = tween(durationMillis = 300),
                    label = "MiuixReleaseDescAlpha",
                )
                val descPlaceholderAlpha by animateFloatAsState(
                    targetValue = if (descLoaded) 0f else 1f,
                    animationSpec = tween(durationMillis = 150),
                    label = "MiuixDescPlaceholderAlpha",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 更新日志是卡片内正文：和标题、附件行一样留 16dp，
                        // 不能贴着卡片左右边缘。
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
                            InfiniteProgressIndicator()
                        }
                    }
                }
            }
        }
}

/** 单个资产文件行（Miuix）：只有 .zip 挂下载/安装；非安装包只摆成文件行。 */
@Composable
private fun ReleaseAssetRowMiuix(
    asset: ReleaseAssetArg,
    confirmTitle: String,
    confirmDialog: ConfirmDialogHandle,
    scope: CoroutineScope,
    context: Context,
    onInstallModule: (Uri) -> Unit,
    setPendingDownload: ((() -> Unit)) -> Unit,
    downloads: AssetDownloads,
    actionIconTint: Color,
    secondaryContainer: Color,
    /** 条目来自磁盘快照（旧缓存、未复核）：安装前需明示并二次确认。 */
    cachedSnapshot: Boolean = false,
) {
    val fileName = asset.name
    val sizeText = remember(asset.size) { formatFileSize(asset.size) }
    // KSU 数组源没有文件体积（size<=0），下载量也常缺：
    // 缺哪段就藏哪段，别给用户看「0 B · 0 downloads」。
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
    val isDownloading = download.isDownloading
    val progress = download.progress
    val downloadedUri = download.uri
    val onClickDownload = {
        val startText = context.getString(R.string.module_start_downloading, fileName)
        setPendingDownload { downloads.start(asset) }
        confirmDialog.showConfirm(title = confirmTitle, content = startText)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
            Column(
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)
                    .weight(1f)
            ) {
                Text(
                    // 文件名是这一行的主信息，用 16sp（body1）；14sp 会和下面的体积/下载量挤成同一层。
                    text = fileName, style = MiuixTheme.textStyles.body1, color = colorScheme.onSurface
                )
                if (sizeAndDownloads.isNotEmpty()) {
                    Text(
                        text = sizeAndDownloads,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (installable && !integrityChecked) {
                    Text(
                        text = stringResource(R.string.mo_dt_integrity_unchecked),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (installable && cachedSnapshot) {
                    Text(
                        text = stringResource(R.string.mo_dt_install_cached_warning),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            if (!installable) return@Row
            val installConfirmTitle = stringResource(
                if (!integrityChecked) R.string.mo_dt_install_unverified_title
                else R.string.mo_dt_install_cached_title
            )
            val installConfirmContent = stringResource(
                if (!integrityChecked) R.string.mo_dt_install_unverified_content
                else R.string.mo_dt_install_cached_warning
            )
            val installConfirmLabel = stringResource(R.string.install)
            if (downloadedUri != null) {
                IconButton(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                    backgroundColor = secondaryContainer,
                    minHeight = 35.dp,
                    minWidth = 35.dp,
                    onClick = {
                        scope.launch {
                            if (!isDownloadAvailable(downloadedUri)) {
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
                            onInstallModule(downloadedUri)
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                            tint = actionIconTint,
                            contentDescription = stringResource(R.string.install)
                        )
                        Text(
                            modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                            text = stringResource(R.string.install),
                            color = actionIconTint,
                            fontWeight = FontWeight.Medium,
                            style = MiuixTheme.textStyles.body1,
                        )
                    }
                }
            } else {
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
                    IconButton(
                        modifier = Modifier.alpha(if (isDownloading) 0f else 1f),
                        backgroundColor = secondaryContainer,
                        minHeight = 35.dp,
                        minWidth = 35.dp,
                        enabled = !isDownloading,
                        onClick = onClickDownload,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                modifier = Modifier.size(20.dp),
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                tint = actionIconTint,
                                contentDescription = stringResource(R.string.download)
                            )
                            Text(
                                modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                                text = stringResource(R.string.download),
                                color = actionIconTint,
                                fontWeight = FontWeight.Medium,
                                style = MiuixTheme.textStyles.body1,
                            )
                        }
                    }
                    if (isDownloading) {
                        // 进度胶囊按内容自适应大小，只显示下载图标和进度百分比；填充色更明显。
                        ProgressFillCapsule(
                            progress = progress / 100f,
                            trackColor = secondaryContainer,
                            fillColor = actionIconTint,
                            contentColor = actionIconTint,
                            stableContent = { pillContentColor ->
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        modifier = Modifier.size(20.dp),
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                        tint = pillContentColor,
                                        contentDescription = null,
                                    )
                                    Text(
                                        modifier = Modifier.padding(start = 6.dp),
                                        text = stringResource(R.string.module_update_progress_percent, 100),
                                        color = pillContentColor,
                                        fontWeight = FontWeight.Medium,
                                        style = MiuixTheme.textStyles.body1,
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
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                    tint = pillContentColor,
                                    contentDescription = null,
                                )
                                Text(
                                    modifier = Modifier.padding(start = 6.dp),
                                    text = stringResource(R.string.module_update_progress_percent, progress),
                                    color = pillContentColor,
                                    fontWeight = FontWeight.Medium,
                                    style = MiuixTheme.textStyles.body1,
                                )
                            }
                        }
                    }
                }
            }
    }
}

@Composable
fun InfoPage(
    module: RepoModuleArg,
    summary: String,
    showSummary: Boolean,
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    isCurrentPage: Boolean,
    actionIconTint: Color,
    secondaryContainer: Color,
    uriHandler: UriHandler,
    sourceUrl: String,
) {
    val layoutDirection = LocalLayoutDirection.current
    val metaBg = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val metaTint = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
    Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null && isCurrentPage) Modifier.layerBackdrop(backdrop) else Modifier)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            ),
            overscrollEffect = null,
        ) {
            // 简介兜底：README 没抓到时把索引里的 summary 摆出来，与酷安信息页同一套规则。
            if (showSummary) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_summary),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            // 卡片之间统一 12dp：这几张卡原来只有左右边距，纵向会粘成一张。
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Text(
                            text = summary.ifBlank {
                                stringResource(R.string.module_repo_no_description)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }
            // 元模块 / Zygisk 徽标与星标：列表卡片上的同一组信息，详情信息页也补齐。
            if (module.metamodule || module.zygisk || module.stargazerCount > 0) {
                item {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (module.metamodule) {
                                Text(
                                    text = stringResource(R.string.module_card_tag_meta),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = metaTint,
                                    modifier = Modifier
                                        .squircleClip(6.dp)
                                        .background(metaBg)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            if (module.zygisk) {
                                Text(
                                    text = stringResource(R.string.module_card_tag_zygisk),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = metaTint,
                                    modifier = Modifier
                                        .squircleClip(6.dp)
                                        .background(metaBg)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            if (module.stargazerCount > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Starred),
                                        contentDescription = stringResource(R.string.module_repo_stars_cd),
                                        tint = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = module.stargazerCount.toString(),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (module.sourceName.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_source_label),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                       Text(
                            text = sourceDisplayName(module.sourceId, module.sourceName),
                           // 「值」这类主信息统一 16sp（body1），和作者名、源码地址同一档。
                           style = MiuixTheme.textStyles.body1,
                           color = colorScheme.onSurface
                        )
                    }
                }
            }
            if (module.alternateSourceNames.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_source_also_in),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            module.alternateSourceNames.forEach { name ->
                                Text(
                                    text = name,
                                    style = MiuixTheme.textStyles.body1,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            if (module.authorsList.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_author), modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        // 和其它信息卡一样四边 16dp：原来纵向只有 8dp，比旁边几张卡明显更挤。
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Column {
                            module.authorsList.forEachIndexed { index, author ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = author.name, style = MiuixTheme.textStyles.body1, color = colorScheme.onSurface, modifier = Modifier.weight(1f)
                                    )
                                    val clickable = isSafeRepoUri(author.link)
                                    val tint = if (clickable) actionIconTint else actionIconTint.copy(alpha = 0.35f)
                                    IconButton(
                                        backgroundColor = secondaryContainer,
                                        minHeight = 35.dp,
                                        minWidth = 35.dp,
                                        enabled = clickable,
                                        onClick = {
                                            if (clickable) {
                                                uriHandler.safeOpenUri(author.link)
                                            }
                                        },
                                    ) {
                                        Icon(
                                            modifier = Modifier.size(20.dp),
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                            tint = tint,
                                            contentDescription = null
                                        )
                                    }
                                }
                                if (index != module.authorsList.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        thickness = 0.5.dp,
                                        color = colorScheme.outline.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (sourceUrl.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repos_source_code), modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = sourceUrl,
                                style = MiuixTheme.textStyles.body1,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                backgroundColor = secondaryContainer,
                                minHeight = 35.dp,
                                minWidth = 35.dp,
                                onClick = {
                                    uriHandler.safeOpenUri(sourceUrl)
                                },
                            ) {
                                Icon(
                                    modifier = Modifier.size(20.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                    tint = actionIconTint,
                                    contentDescription = null
                                )
                            }
                        }
                    }
                }
            }
            // 源码仓库证据；仓库地址与上面的「源码」重复时不再画一遍。
            sourceEvidenceItemsMiuix(
                evidence = module.repoEvidence,
                includeRepoUrl = module.repoEvidence.repoUrl != sourceUrl,
                hasPublicSource = module.repoEvidence.repoUrl.isNotEmpty() || sourceUrl.isNotEmpty(),
                onOpenUrl = { uriHandler.safeOpenUri(it) },
            )
            if (module.autoCheck != null) autoCheckItemsMiuix(module.autoCheck)
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

/** 详情页的一页（Miuix 版）。酷安条目没有 README 页，页数与顺序都跟着来源变。 */
private enum class RepoDetailPageKindMiuix { README, POST, RELEASES, INFO, COMMENTS }

/**
 * 酷安条目的「信息」页：出处（帖子链接）、上传者（昵称，有 UID 时挂主页入口）、提交时间，
 * 以及源码仓库的校验证据。
 *
 * 没有 GitHub 仓库、星标、README——索引里没有的东西整块不画，而不是画一行空占位。
 * 有仓库证据但没有酷安元数据时也走这一页，所以 [meta] 可空。
 */
@Composable
private fun CoolapkInfoPageMiuix(
    meta: CoolapkModuleMeta?,
    summary: String,
    showSummary: Boolean,
    evidence: RepoEvidenceArg,
    autoCheck: AutoCheckArg?,
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    isCurrentPage: Boolean,
    actionIconTint: Color,
    secondaryContainer: Color,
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
    Box(modifier = if (backdrop != null && isCurrentPage) Modifier.layerBackdrop(backdrop) else Modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            ),
            overscrollEffect = null,
        ) {
            if (showSummary) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_summary),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            // 卡片之间统一 12dp：这几张卡原来只有左右边距，纵向会粘成一张。
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Text(
                            text = summary.ifBlank {
                                stringResource(R.string.module_repo_no_description)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }
            if (postUrl != null) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_coolapk_post),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = postUrl,
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                backgroundColor = secondaryContainer,
                                minHeight = 35.dp,
                                minWidth = 35.dp,
                                onClick = { onOpenPost(postUrl) },
                            ) {
                                Icon(
                                    modifier = Modifier.size(20.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                    tint = actionIconTint,
                                    contentDescription = null
                                )
                            }
                        }
                    }
                }
            }
            if (hasAuthor) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_author),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                // 名字那行始终在：没有链接也要让人知道作者是谁，而不是整块消失。
                                Text(
                                    text = authorName ?: stringResource(R.string.module_repo_author_unknown),
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.module_repo_author_unverified),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colorScheme.onSurfaceVariantSummary
                                )
                            }
                            if (authorCoolapkUrl != null || authorGithubUrl != null) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    authorCoolapkUrl?.let { url ->
                                        PlatformLinkBadgeMiuix(
                                            label = stringResource(R.string.module_repo_platform_coolapk),
                                            actionIconTint = actionIconTint,
                                            secondaryContainer = secondaryContainer,
                                            onClick = { onOpenUrl(url) },
                                        )
                                    }
                                    authorGithubUrl?.let { url ->
                                        PlatformLinkBadgeMiuix(
                                            label = stringResource(R.string.module_repo_platform_github),
                                            actionIconTint = actionIconTint,
                                            secondaryContainer = secondaryContainer,
                                            onClick = { onOpenUrl(url) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (uploaderName != null) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_coolapk_uploader),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uploaderName,
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            uploaderProfileUrl?.let { profile ->
                                IconButton(
                                    backgroundColor = secondaryContainer,
                                    minHeight = 35.dp,
                                    minWidth = 35.dp,
                                    onClick = {
                                        val uid = uploaderUid
                                        if (uid != null) onOpenUser(uid) else onOpenUrl(profile)
                                    },
                                ) {
                                    Icon(
                                        modifier = Modifier.size(20.dp),
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                        tint = actionIconTint,
                                        contentDescription = null
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (submittedAt != null) {
                item {
                    SmallTitle(
                        text = stringResource(R.string.module_repo_coolapk_submitted_at),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        // 索引给的是 ISO 时间字符串；若数据侧换成时间戳，这里改走 formatEpochTime。
                        Text(
                            text = formatRepoTime(submittedAt),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }
            // 出处信息之后接源码仓库的校验证据。
            sourceEvidenceItemsMiuix(evidence = evidence, onOpenUrl = onOpenUrl)
            if (autoCheck != null) autoCheckItemsMiuix(autoCheck)
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

/** 信息页里的平台入口胶囊：左边平台名，右边链接图标。 */
@Composable
private fun PlatformLinkBadgeMiuix(
    label: String,
    actionIconTint: Color,
    secondaryContainer: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(secondaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurface
        )
        Icon(
            modifier = Modifier.size(14.dp),
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
            tint = actionIconTint,
            contentDescription = null
        )
    }
}

@SuppressLint("StringFormatInvalid", "DefaultLocale")
@Composable
fun ModuleRepoDetailScreenMiuix(
    state: ModuleRepoDetailUiState,
    actions: ModuleRepoDetailActions,
) {
    val context = LocalContext.current
    val enableBlur = LocalEnableBlur.current
    val actionIconTint = colorScheme.onSurface.copy(alpha = if (isInDarkTheme()) 0.7f else 0.9f)
    val secondaryContainer = colorScheme.secondaryContainer.copy(alpha = 0.8f)
    val module = state.module
    // 酷安社区的条目没有 README，也没有 GitHub 仓库/星标：详情页留「版本」与「信息」，
    // 「信息」换成出处（帖子链接）、上传者、提交时间这组酷安字段；来源是酷安帖子的
    // 无仓库条目再多一页「自述」，用 WebView 显示帖子正文。
    val isCoolapkModule = module.isCoolapkCommunityModule()
    val coolapkMeta = module.coolapkMeta()
    val coolapkOpenFailed = stringResource(R.string.module_repo_coolapk_open_failed)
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

    val scrollBehavior = MiuixScrollBehavior()

    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val detailBarColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    // 顶栏和 tab 玻璃都在页面录制子树之外：自定义背景/动态壁纸下页面层未绘制处是透明的，
    // 必须叠加应用背景层再交给玻璃组件采样，否则「自述」等不占满区域的 tab 会让玻璃发透。
    // 模糊关闭时 backdrop 为 null，这里保持 null 让 GlassTabRow 走实色回退。
    val pageGlassBackdrop = rememberPageGlassBackdrop(backdrop).takeIf { backdrop != null }

    val tabReadme = stringResource(R.string.tab_readme)
    val tabPost = stringResource(R.string.module_coolapk_post_tab)
    val tabReleases = stringResource(R.string.tab_releases)
    val tabInfo = stringResource(R.string.tab_info)
    val hasRepo = module.repoEvidence.repoUrl.isNotBlank()
    val postSourceUrl = module.coolapkPostSourceUrl()
    // 有仓库就摆「自述」；没有仓库的酷安条目若来源是能解析出帖子 id 的酷安链接，
    // 就在最前面摆「自述」显示帖子内容，其余保持「信息 → 版本 → 评论」的相对顺序。
    // 出处信息与仓库证据都没有时才不摆「信息」页。
    val pages = when {
        isCoolapkModule && hasRepo -> listOf(
            RepoDetailPageKindMiuix.README,
            RepoDetailPageKindMiuix.RELEASES,
            RepoDetailPageKindMiuix.INFO,
            RepoDetailPageKindMiuix.COMMENTS,
        )

        isCoolapkModule && postSourceUrl != null -> listOf(
            RepoDetailPageKindMiuix.POST,
            RepoDetailPageKindMiuix.INFO,
            RepoDetailPageKindMiuix.RELEASES,
            RepoDetailPageKindMiuix.COMMENTS,
        )

        isCoolapkModule -> listOf(
            RepoDetailPageKindMiuix.INFO,
            RepoDetailPageKindMiuix.RELEASES,
            RepoDetailPageKindMiuix.COMMENTS,
        )
        else -> listOf(
            RepoDetailPageKindMiuix.README,
            RepoDetailPageKindMiuix.RELEASES,
            RepoDetailPageKindMiuix.INFO,
            RepoDetailPageKindMiuix.COMMENTS,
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
            RepoDetailPageKindMiuix.README -> tabReadme
            RepoDetailPageKindMiuix.POST -> tabPost
            RepoDetailPageKindMiuix.RELEASES -> tabReleases
            RepoDetailPageKindMiuix.INFO -> tabInfo
            RepoDetailPageKindMiuix.COMMENTS ->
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
    val tabRowHeight = 40.dp
    // 详情页所有 tab 共用同一个 scrollBehavior，但每个 tab 的 LazyColumn 各自保活、各自记滚动位置。
    // 切 tab 时如果不把顶栏的折叠/内容滚动状态也按页保存和恢复，就会拿上一个 tab 的状态去渲染
    // 当前 tab：例如自述页早就滑到底部，从信息页切回来时顶栏仍按「展开且没滚动」画成透明，
    // 正文就会从顶栏后面直接透出来。这里按页快照 heightOffset/contentOffset，切页时互换。
    val pageTopBarStates = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var topBarStatePage by remember { mutableIntStateOf(pagerState.currentPage) }
    // 页数收缩时清理已不存在页的顶栏快照，避免以后 tab 动态增删后恢复旧状态。
    LaunchedEffect(tabs.size) {
        val validPages = 0 until tabs.size
        pageTopBarStates.keys.removeAll { it !in validPages }
    }
    // 点击 tab 时在切换前先记下当前页、恢复目标页，避免等 LaunchedEffect 晚一帧导致
    // 目标页第一帧还拿着上一个页的顶栏状态（闪一下透明/展开态）。
    val syncTopBarStateForPage: (Int) -> Unit = { targetPage ->
        val previousPage = topBarStatePage
        if (targetPage != previousPage) {
            val appBarState = scrollBehavior.state
            pageTopBarStates[previousPage] = appBarState.heightOffset to appBarState.contentOffset
            val restored = pageTopBarStates[targetPage]
            appBarState.overscrollOffset = 0f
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
    val dynamicTopPadding = remember(scrollBehavior) {
        { 12.dp * (1f - scrollBehavior.state.collapsedFraction) }
    }
    val coroutineScope = rememberCoroutineScope()

    val detailInstallState = when {
        module.installedVersionCode < 0L -> RepoInstallState.NotInstalled
        module.latestVersionCode > module.installedVersionCode -> RepoInstallState.UpdateAvailable
        else -> RepoInstallState.Installed
    }
    val detailInstallSubtitle = when (detailInstallState) {
        RepoInstallState.UpdateAvailable -> stringResource(R.string.module_repo_update_available)
        RepoInstallState.Installed -> stringResource(R.string.module_repo_installed)
        RepoInstallState.NotInstalled -> ""
    }
    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(color = detailBarColor, title = module.moduleName, subtitle = detailInstallSubtitle, scrollBehavior = scrollBehavior, navigationIcon = {
                    MiuixBackButton(
                        onClick = actions.onBack,
                        tint = colorScheme.onSurface,
                    )
                }, actions = {
                    // 酷安条目的 webUrl 是从下载地址反推的，打开只是个 zip，不如不摆；
                    // 出处链接在「信息」页里，按帖子给。
                    if (!isCoolapkModule && state.webUrl.isNotEmpty()) {
                        TopBarIconButton(
                            onClick = actions.onOpenWebUrl
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Forward), contentDescription = stringResource(R.string.open), tint = colorScheme.onBackground
                            )
                        }
                    }
                }, bottomContent = {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 6.dp)
                            .deferredTopPadding(dynamicTopPadding)
                    ) {
                        // 官方玻璃选项卡：采样「页面层 + 应用背景」合成源，替代原实底 TabRow
                        GlassTabRow(
                            tabs = tabs,
                            selectedIndex = pagerState.settledPage,
                            onSelect = { index ->
                                syncTopBarStateForPage(index)
                                coroutineScope.launch { pagerState.scrollToPage(index) }
                            },
                            backdrop = pageGlassBackdrop,
                            height = tabRowHeight,
                        )
                    }
                })
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize(),
            // 详情页最多四个 tab：全部保活，切回来时直接复用已渲染的 README WebView，
            // 不再重新加载一遍（否则每次切回都闪一次加载转圈）。
            beyondViewportPageCount = pages.size,
            overscrollEffect = null,
            userScrollEnabled = false,
        ) { page ->
            // 每个 tab 挂一份带门禁的 ScrollBehavior：共用同一个顶栏 state，
            // 但只有当前页的滚动/惯性会更新顶栏，避免保活页面的残留 fling 串改当前页。
            val pageScrollBehavior = remember(scrollBehavior) {
                PageScopedMiuixScrollBehavior(scrollBehavior) { pagerState.currentPage == page }
            }
            val innerPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding() + WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()
            )

            when (pages[page]) {
                RepoDetailPageKindMiuix.README -> ReadmePage(
                    readmeHtml = state.readmeHtml,
                    readmeLoaded = state.readmeLoaded,
                    failed = state.failed,
                    baseUrl = state.readmeBaseUrl,
                    isMarkdown = module.isMmrl,
                    innerPadding = innerPadding,
                    scrollBehavior = pageScrollBehavior,
                    backdrop = backdrop,
                    isCurrentPage = pagerState.currentPage == page,
                    onRetry = actions.onRetry,
                )

                RepoDetailPageKindMiuix.POST -> CoolapkPostPageMiuix(
                    moduleId = module.moduleId,
                    sourceUrl = postSourceUrl.orEmpty(),
                    innerPadding = innerPadding,
                    scrollBehavior = pageScrollBehavior,
                    backdrop = backdrop,
                    isCurrentPage = pagerState.currentPage == page,
                    onOpenPost = { url ->
                        // 装了酷安就进帖子，没装回落网页；两条都不通才提示。
                        if (!CoolapkLinks.openPost(context, url)) {
                            Toast.makeText(context, coolapkOpenFailed, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onOpenUrl = actions.onOpenUrl,
                )

                RepoDetailPageKindMiuix.RELEASES -> ReleasesPage(
                    detailReleases = state.detailReleases,
                    showNoArchiveHint = state.showNoArchiveHint(),
                    failed = state.failed,
                    baseUrl = state.readmeBaseUrl,
                    innerPadding = innerPadding,
                    scrollBehavior = pageScrollBehavior,
                    backdrop = backdrop,
                    isCurrentPage = pagerState.currentPage == page,
                    actionIconTint = actionIconTint,
                    secondaryContainer = secondaryContainer,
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

                RepoDetailPageKindMiuix.INFO -> if (isCoolapkModule) {
                    CoolapkInfoPageMiuix(
                        meta = coolapkMeta,
                        summary = module.summary,
                        showSummary = showSummary,
                        evidence = module.repoEvidence,
                        autoCheck = module.autoCheck,
                        innerPadding = innerPadding,
                        scrollBehavior = pageScrollBehavior,
                        backdrop = backdrop,
                        isCurrentPage = pagerState.currentPage == page,
                        actionIconTint = actionIconTint,
                        secondaryContainer = secondaryContainer,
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
                    val uriHandler = remember(actions) {
                        object : UriHandler {
                            override fun openUri(uri: String) = actions.onOpenUrl(uri)
                        }
                    }
                    InfoPage(
                        module = module,
                        summary = module.summary,
                        showSummary = showSummary,
                        innerPadding = innerPadding,
                        scrollBehavior = pageScrollBehavior,
                        backdrop = backdrop,
                        isCurrentPage = pagerState.currentPage == page,
                        actionIconTint = actionIconTint,
                        secondaryContainer = secondaryContainer,
                        uriHandler = uriHandler,
                        sourceUrl = state.sourceUrl,
                    )
                }

                RepoDetailPageKindMiuix.COMMENTS -> CommentsPageMiuix(
                    moduleId = module.moduleId,
                    initialLikeCount = module.likes,
                    draftVersion = module.latestRelease,
                    innerPadding = innerPadding,
                    scrollBehavior = pageScrollBehavior,
                    backdrop = backdrop,
                    isCurrentPage = pagerState.currentPage == page,
                    actionIconTint = actionIconTint,
                    secondaryContainer = secondaryContainer,
                    onCommentCountChange = { commentCount = it },
                )
            }
        }
    }
}

/**
 * 「信息」页的源码校验证据块（Miuix 版）：仓库、LICENSE、命中的 Release tag、摘要、
 * 最近校验时间与复验结论收在一张卡里，免得六段标题把页面拉长。
 *
 * 没有仓库时只留一句灰字——空壳比没有更让人困惑；字段缺哪个就跳过哪一行，
 * 免得把「索引没给」画成「作者没填」。
 */
private fun LazyListScope.sourceEvidenceItemsMiuix(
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
                    // 与 SmallTitle（「介绍」「作者」等）使用同一组内边距，灰字不能比标题更靠左。
                    modifier = Modifier.padding(SmallTitleDefaults.InsideMargin),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        return
    }
    item {
        SmallTitle(
            text = stringResource(R.string.module_repo_repo_evidence_title),
            modifier = Modifier.padding(top = 6.dp)
        )
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            insideMargin = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (includeRepoUrl) {
                    EvidenceLineMiuix(
                        label = R.string.module_repo_repo_url,
                        value = evidence.repoUrl,
                        action = {
                            IconButton(
                                minHeight = 35.dp,
                                minWidth = 35.dp,
                                onClick = { onOpenUrl(evidence.repoUrl) },
                            ) {
                                Icon(
                                    modifier = Modifier.size(20.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                    contentDescription = null
                                )
                            }
                        }
                    )
                }
                if (evidence.repoLicense.isNotEmpty()) {
                    EvidenceLineMiuix(R.string.module_repo_license, evidence.repoLicense)
                }
                if (evidence.matchedTag.isNotEmpty()) {
                    EvidenceLineMiuix(R.string.module_repo_repo_tag, evidence.matchedTag)
                }
                if (evidence.digest.isNotEmpty()) {
                    EvidenceLineMiuix(R.string.module_repo_repo_digest, shortRepoDigest(evidence.digest))
                }
                // 第三方自定义源的 repoVerified 只当索引自报：不升绿标，统一落到灰色未复核态。
                val verified = evidence.repoVerified && isTrustedRepoSource(evidence.sourceId)
                val statusText = stringResource(
                    if (verified) R.string.module_repo_repo_valid else R.string.module_repo_repo_stale
                )
                val statusColor = if (verified) miuixSuccessColor() else colorScheme.onSurfaceVariantSummary
                if (evidence.repoCheckedAt > 0L) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.module_repo_repo_checked_at),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatEpochTime(LocalContext.current, evidence.repoCheckedAt),
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = statusText,
                                style = MiuixTheme.textStyles.footnote1,
                                color = statusColor
                            )
                        }
                    }
                } else {
                    Text(
                        text = statusText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = statusColor
                    )
                }
            }
        }
    }
}

/**
 * 信息页的「自动检查」区块（Miuix 版）：风险等级 + 扫出的能力标签 + 检查时间。
 * 与 Material 版共用文案映射，末尾写明「只标特征，不代表恶意」。
 */
private fun LazyListScope.autoCheckItemsMiuix(ac: AutoCheckArg) {
    if (ac.isEmpty) return
    item {
        SmallTitle(
            text = stringResource(R.string.module_auto_check_title),
            modifier = Modifier.padding(top = 6.dp)
        )
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            insideMargin = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val riskColor = autoCheckRiskColor(ac.risk)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(autoCheckRiskLabel(ac.risk)),
                        style = MiuixTheme.textStyles.body1,
                        color = riskColor,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(autoCheckRiskHint(ac.risk)),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary
                    )
                }
                for (key in ac.knownFeatures()) {
                    val labelRes = autoCheckFeatureLabel(key) ?: continue
                    val descRes = autoCheckFeatureDescription(key) ?: continue
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(labelRes),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(descRes),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.module_auto_check_disclaimer),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = stringResource(
                            R.string.module_auto_check_checked_at,
                            formatEpochTime(LocalContext.current, ac.checkedAt)
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
    }
}

/** 证据卡的一行：小号标题 + 值，右侧可选一个打开链接的按钮。 */
@Composable
private fun EvidenceLineMiuix(
    @StringRes label: Int,
    value: String,
    action: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(label),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = value,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            action?.invoke()
        }
    }
}

/**
 * 详情页的评论区（Miuix 皮肤）：结构同 Material 版的 CommentsPage，只是组件换成 Miuix。
 *
 * 列表走 LazyColumn + AppCard；发布条钉底部（GlassBarSurface + imePadding）。
 * 未登录/401 时整页换引导卡，验证完点「重试」回来。
 */
@Composable
private fun CommentsPageMiuix(
    moduleId: String,
    /** 索引带来的初始点赞数；进页面后以 VM 的状态为准。 */
    initialLikeCount: Int,
    /** 草稿键的版本部分（模块最新 release 标签）；空串表示不记草稿。 */
    draftVersion: String = "",
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    isCurrentPage: Boolean,
    actionIconTint: Color,
    secondaryContainer: Color,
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
    val layoutDirection = LocalLayoutDirection.current
    val navigator = LocalNavigator.current
    // 下拉指示器文案走本地化，不传会退回 Miuix 默认的英文 "Refreshing..."。
    val refreshTexts = listOf(
        stringResource(R.string.refresh_pulling),
        stringResource(R.string.refresh_release),
        stringResource(R.string.refresh_refresh),
        stringResource(R.string.refresh_complete),
    )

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

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        // 下拉刷新：刷新时保留旧评论不闪空；失败沿用 loadFailed / pagingError 既有展示路径。
        Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null && isCurrentPage) Modifier.layerBackdrop(backdrop) else Modifier)) {
        PullToRefresh(
            // 首屏加载用页面正中的转圈表示，不叫顶部下拉指示器出来——两者同时出现就是两个 loading。
            // 已有评论后的刷新才让顶部指示器接管。
            isRefreshing = state.loading && state.comments.isNotEmpty(),
            onRefresh = viewModel::refresh,
            refreshTexts = refreshTexts,
            // 只留顶部：下拉指示器要落在顶栏和 tab 行下面，不能钻进状态栏/标题栏里。
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        start = innerPadding.calculateStartPadding(layoutDirection) + 12.dp,
                        end = innerPadding.calculateEndPadding(layoutDirection) + 12.dp,
                        // 底部多留出发送条的高度：最后一条评论不能被输入框压住。
                        bottom = innerPadding.calculateBottomPadding() + 120.dp,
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
                                InfiniteProgressIndicator(size = 28.dp)
                            }
                        }
                    }

                    state.loadFailed && state.comments.isEmpty() -> {
                        item(key = "load_failed") {
                            CommentsStateCardMiuix(
                                icon = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                                message = stringResource(R.string.module_comments_load_failed),
                                actionText = stringResource(R.string.network_retry),
                                onAction = viewModel::refresh,
                            )
                        }
                    }

                    // 404（模块未收录或评论端点还没部署）：别显示「抢沙发」空态，直接说明这里不支持评论（A8）。
                    state.commentsUnsupported -> {
                        item(key = "comments_unsupported") {
                            CommentsStateCardMiuix(
                                icon = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                                message = stringResource(R.string.module_comments_unsupported),
                            )
                        }
                    }

                    else -> {
                        if (state.comments.isEmpty()) {
                            item(key = "empty") {
                                // 评论为空时页面只剩这一块内容：占满可视区并垂直居中，
                                // 不再顶在 tab 下面；同时去掉卡片边框融进背景。
                                Box(
                                    modifier = Modifier.fillParentMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CommentsStateCardMiuix(
                                        icon = rememberSymbolPainter(MiuixIcons.Symbol.Messages),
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
                            // 楼中楼用左侧引导线挂在同一张卡里，缩进关系一眼可见。
                            AppCard(
                                modifier = Modifier.fillMaxWidth(),
                                // Card 默认 insideMargin 太小、正文几乎贴着卡片边框，这里与 Material 版的 12/10 对齐。
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                CommentRowMiuix(
                                    comment = comment,
                                    isReply = false,
                                    isMine = comment.uid.isNotEmpty() && comment.uid == state.myUid,
                                    onReply = { target -> replyTarget = target },
                                    onDelete = { deleteTarget = it },
                                )
                                if (comment.replies.isNotEmpty()) {
                                    Row(modifier = Modifier.padding(top = 10.dp).height(IntrinsicSize.Min)) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.dp)
                                                .fillMaxHeight()
                                                .squircleBackground(colorScheme.outline.copy(alpha = 0.5f), 1.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            comment.replies.forEach { reply ->
                                                CommentRowMiuix(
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
                        if (state.comments.isNotEmpty() && state.nextCursor.isNotEmpty()) {
                            item(key = "load_more") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (state.paging) {
                                        CircularProgressIndicator(progress = null, size = 22.dp, strokeWidth = 2.dp)
                                    } else {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            // 翻页失败不再静默：保留已加载评论，就地提示原因，按钮本身即重试入口。
                                            if (state.pagingError.isNotEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.module_comments_load_failed),
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = colorScheme.error,
                                                )
                                                Text(
                                                    text = state.pagingError,
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = colorScheme.onSurfaceVariantSummary,
                                                )
                                            }
                                            // 与 Material 版一致用文本按钮，不用 miuix 的大胶囊，避免两皮肤视觉重量差太多。
                                            Text(
                                                text = stringResource(R.string.module_comments_load_more),
                                                style = MiuixTheme.textStyles.body2,
                                                color = colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.clickable { viewModel.loadMore() },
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
        }

        // 发布条：钉在底部，回复目标变化时占位文案跟着换。
        // 评论端点未部署/模块未收录时连输入条一起收起：留着它只会让用户白写一遍（A8）。
        if (!state.commentsUnsupported) {
            CommentsComposerMiuix(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                backdrop = backdrop,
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
 * 一条评论（或楼中楼里的一条回复），Miuix 版。
 *
 * 已删除的顶级评论（服务端给 deleted:true、content 为空串）：正文换成「已删除」占位，回复保留。
 */
@Composable
private fun CommentRowMiuix(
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
                tint = colorScheme.onSurface,
                placeholder = colorScheme.secondaryContainer,
                avatarSize = if (isReply) 22.dp else 32.dp,
                showMark = false,
            )
            Column(modifier = Modifier.weight(1f)) {
                // 昵称次级色、时间更弱，把视觉重量留给正文。
                Text(
                    // 已删除评论服务端只给空昵称；不能回退到 uid，否则界面上是一串数字。
                    text = if (deleted) stringResource(R.string.module_comments_deleted_user) else comment.nickname.ifBlank { comment.uid },
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatRepoTime(comment.createdAt),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.outline,
                )
            }
            if (!deleted) {
                CommentActionTextMiuix(
                    text = stringResource(R.string.module_comments_reply),
                    color = colorScheme.primary,
                    onClick = { onReply(comment) },
                )
            }
            if (isMine && !deleted) {
                CommentActionTextMiuix(
                    text = stringResource(R.string.module_comments_delete),
                    color = colorScheme.error,
                    onClick = { onDelete(comment) },
                )
            }
        }
        if (deleted) {
            Text(
                text = stringResource(R.string.module_comments_deleted),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            val replyPrefix = if (isReply && comment.replyToNickname.isNotBlank()) {
                "@" + comment.replyToNickname + " "
            } else ""
            Text(
                text = replyPrefix + comment.content,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
            )
        }
    }
}

/** 底部发布条（Miuix）：胶囊输入框 + 主色圆形发送钮 + 右下角字数；未登录时整条换成引导行。 */
@Composable
private fun CommentsComposerMiuix(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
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
    // 全 Miuix 组件与配色：MD3 兜底主题会带出默认紫描边，这里一根都不用。
    GlassBarSurface(modifier = modifier, backdrop = backdrop) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .stableNavigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!canInteract) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.module_comments_login_required),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.module_comments_go_verify),
                        onClick = onGoVerify,
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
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
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CommentActionTextMiuix(
                        text = stringResource(R.string.cancel),
                        color = colorScheme.onSurfaceVariantSummary,
                        onClick = onCancelReply,
                    )
                }
            }
            // 输入框和发送钮按垂直中线对齐，避免底对齐时按钮看起来偏下。
            val draftState = rememberBridgedTextFieldState(draft, onDraftChange)
            val charLimitTransformation = remember(charLimit) {
                InputTransformation {
                    if (ModuleComments.codePointLength(asCharSequence().toString()) > charLimit) {
                        revertAllChanges()
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    state = draftState,
                    modifier = Modifier.weight(1f),
                    // 回复目标只放在上方横幅：miuix 的 label 是纯文本，长昵称会换行，
                    // 横幅已经单行省略，输入框保持固定提示即可。
                    label = stringResource(R.string.module_comments_hint),
                    useLabelAsPlaceholder = true,
                    // 多行输入：至少两行列高，最多五行，超出后滚动；长评论不再被压成一行。
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
                    inputTransformation = charLimitTransformation,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    // 键盘 Send 与右侧发送按钮同一条守卫：空草稿或提交中都不触发。
                    onKeyboardAction = { if (draft.isNotBlank() && !submitting) onSend() },
                )
                val canSend = draft.isNotBlank() && !submitting
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (canSend) colorScheme.primary else colorScheme.surfaceContainerHigh)
                        .clickable(enabled = canSend) { onSend() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (submitting) {
                        CircularProgressIndicator(progress = null, size = 18.dp, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Send),
                            contentDescription = stringResource(R.string.module_comments_send),
                            tint = if (canSend) colorScheme.onPrimary else colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (submitError.isNotBlank()) {
                    Text(
                        // submitError 是服务端 code（或空串），展示前先映射成本地化文案。
                        text = stringResource(ModuleComments.submitFailureMessageRes(submitError)),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.error,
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
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = stringResource(
                            R.string.module_comments_chars_left,
                            (charLimit - usedCount).coerceAtLeast(0),
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/** 状态卡（Miuix）：大图标 + 文案 + 可选文字按钮，默认摆在一张 AppCard 里。 */
@Composable
private fun CommentsStateCardMiuix(
    icon: Painter,
    message: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    filledAction: Boolean = false,
    plain: Boolean = false,
) {
    if (plain) {
        // 空态直接融进页面背景，不加卡片边框。
        CommentsStateContentMiuix(icon, message, actionText, onAction, filledAction)
    } else {
        AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            CommentsStateContentMiuix(icon, message, actionText, onAction, filledAction)
        }
    }
}

@Composable
private fun CommentsStateContentMiuix(
    icon: Painter,
    message: String,
    actionText: String?,
    onAction: (() -> Unit)?,
    filledAction: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = message,
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        if (actionText != null && onAction != null) {
            if (filledAction) {
                MiuixButton(
                    onClick = onAction,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(actionText)
                }
            } else {
                TextButton(
                    text = actionText,
                    onClick = onAction,
                )
            }
        }
    }
}

/** 紧凑文字操作（Miuix）：替代 TextButton，去掉最小高度让评论卡更紧。 */
@Composable
private fun CommentActionTextMiuix(
    text: String,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .squircleClip(8.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = color,
        )
    }
}

/**
 * 商店首屏骨架占位（Miuix）：初次加载、还没有任何数据时摆若干条卡片形状的灰块。
 * 静态占位，不引第三方动画库；已有数据后的刷新仍走顶部下拉指示器。
 */
@Composable
private fun RepoSkeletonListMiuix() {
    val placeholder = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.12f)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        items(count = 6) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp),
                showIndication = false,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .height(18.dp)
                            .fillMaxWidth(0.55f)
                            .squircleClip(6.dp)
                            .background(placeholder),
                    )
                    Box(
                        modifier = Modifier
                            .height(12.dp)
                            .fillMaxWidth()
                            .squircleClip(6.dp)
                            .background(placeholder),
                    )
                    Box(
                        modifier = Modifier
                            .height(12.dp)
                            .fillMaxWidth(0.72f)
                            .squircleClip(6.dp)
                            .background(placeholder),
                    )
                }
            }
        }
    }
}

/** 磁盘快照垫底时的顶部提示（Miuix）：标明这是离线缓存以及快照保存时间。 */
@Composable
private fun RepoCachedBannerMiuix(cachedAt: Long) {
    val context = LocalContext.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        showIndication = false,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                contentDescription = null,
                tint = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.module_repo_index_cached, formatEpochTime(context, cachedAt)),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
