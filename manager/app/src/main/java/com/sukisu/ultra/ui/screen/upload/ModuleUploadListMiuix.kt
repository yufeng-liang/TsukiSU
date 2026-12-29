package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.TopBarVeil
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.sukisu.ultra.ui.component.ScrollToTopOnChange
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.miuix.SearchBarFake
import com.sukisu.ultra.ui.component.miuix.SearchBox
import com.sukisu.ultra.ui.component.miuix.SearchPager
import com.sukisu.ultra.ui.component.miuix.GlassActionMenuOrFallback
import com.sukisu.ultra.ui.component.miuix.GlassPopupAnchorIcon
import com.sukisu.ultra.ui.component.miuix.GlassTopBarUnscaledContent
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.UpdateEligibility
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.expandTopBar
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.sukisu.ultra.ui.component.miuix.appCardGlassRim
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem as GlassDropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton










import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

/**
 * Miuix 风格的上传列表。
 *
 * 这一屏是**状态板**：只回答「这一版收录了吗」，不做提交。真正的提交从挑 zip 开始，
 * 挑中的包会直接进表单（[ModuleUploadFormMiuix]）。
 *
 * 状态与 Material 那套共用 [ModuleUploadListState]；这里只负责把它画出来。
 */
@Composable
fun ModuleUploadListMiuix(
    state: ModuleUploadListState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onFilter: (ModuleUploadRules.Filter) -> Unit,
    onSearchStatusChange: (SearchStatus) -> Unit,
    onToggleRow: (String) -> Unit,
    onPickForRow: (UploadRow) -> Unit,
    onUseArchived: (UploadRow) -> Unit,
    /** 打开「为什么只能传原始 zip」的说明。 */
    onOpenInfo: () -> Unit,
    onPickZip: () -> Unit,
    /** 打开「从 GitHub 仓库获取」弹窗（计划 §8.1）。 */
    onOpenRepoImport: () -> Unit,
    onOpenArchiveSettings: () -> Unit,
    /** 上传记录（`GET /mine`）：只用来算每行的「上传更新」标签，列表本身不再展开它。 */
    mine: MineState,
    /** 酷安头像地址：核验过就有，没有时顶栏退回历史图标。 */
    avatarUrl: String = "",
    /** 顶栏头像右下角勾是否播放描边动画；从记录页返回时不再重播。 */
    animateAvatarMark: Boolean = true,
    onAvatarMarkAnimationStarted: () -> Unit = {},
    /** 打开上传记录页。 */
    onOpenHistory: () -> Unit,
    /** 打开模块商店，并直接把筛选落到酷安社区模块。 */
    onOpenStore: () -> Unit,
    /** 打开「我的评论」列表。 */
    onOpenMyComments: () -> Unit = {},
) {
    val searchStatus = state.searchStatus.copy(label = stringResource(R.string.module_upload_search_hint))
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface
    // 只在「行集 / 筛选 / 搜索」真的变了才重算。`visibleRows` 是属性 getter，
    // 每次访问都要 associateBy + 排序 + Collator；直接读它会让勾选、展开、挑包、
    // 加载态这些与列表内容无关的状态变化也触发一次全量重排（查重按 8 条一批回写，
    // 350 行时进页面头一秒能连排几十遍）。remember 把键收紧到真正的影响项。
    val visible = remember(state.rows, state.filter, state.query) { state.visibleRows }
    // 筛选/搜索一变就把列表拉回顶部：结果变短后 LazyColumn 会把滚动位置夹到末尾。
    val listState = rememberLazyListState()
    val latestVisible = rememberUpdatedState(visible)
    ScrollToTopOnChange(
        listState,
        state.filter,
        state.query,
        onBeforeJump = { scrollBehavior.expandTopBar() },
    ) { latestVisible.value }
    val checked = state.rows.count { it.status != null }
    // 每个模块投过的最新版本号；「上传更新」标签的判据之一（另一个是这一行的版本号）。
    val uploadedMax = remember(mine.modules) { ModuleUploadRules.uploadedMaxVersions(mine.modules) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    // 顶栏收起时假搜索条跟着沉下去：与模块页/仓库页同一公式，展开搜索后由 SearchPager 接管。
    val dynamicTopPadding by remember(scrollBehavior) {
        derivedStateOf { 12.dp * (1f - scrollBehavior.state.collapsedFraction) }
    }
    // 本页 ViewModel 不管理 resultStatus（与 SulogMiuix 同一处境），在屏内按搜索词派生：
    // 有词 SHOW（画搜索结果），无词 DEFAULT。所有状态回写都走这一个出口。
    val handleSearchStatusChange: (SearchStatus) -> Unit = { next ->
        onSearchStatusChange(
            next.copy(
                resultStatus = if (next.searchText.isBlank()) {
                    SearchStatus.ResultStatus.DEFAULT
                } else {
                    SearchStatus.ResultStatus.SHOW
                },
            )
        )
    }

    Scaffold(
        topBar = {
            // 悬浮/自定义背景下顶栏自身没有底色，必须套一层与 AppScaffold 相同的 veil；
            // 否则列表会从透明顶栏底下穿出来（标准样式看不出来，悬浮样式一眼穿帮）。
            TopBarVeil(colorScheme.surface) {
                BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                searchStatus.TopAppBarAnim(backgroundColor = barColor) {
                    TopAppBar(
                        color = barColor,
                        title = stringResource(R.string.module_upload_title),
                        scrollBehavior = scrollBehavior,
                        navigationIcon = {
                            MiuixBackButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onBack()
                                },
                                tint = colorScheme.onSurface,
                            )
                        },
                        // 顶栏只留两颗：头像/记录（我是谁 + 我投过什么）与「更多」菜单。
                        // 悬浮顶栏样式会把 actions 整块塞进 48dp 高的圆胶囊，每多一颗图标就
                        // 多吃掉约 50dp 标题宽度，其余入口一律收进菜单。
                        // 刷新是「等一下再说」的那类操作，已经挪到列表下拉（见 content 里的 PullToRefresh）。
                        actions = {
                            // 上传记录：回答「我以前投过什么」，与「这一版收录了没有」是两件事。
                            // 有头像就画头像：这颗按钮同时回答「我是谁」，图标答不了。
                            TopBarIconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onOpenHistory()
                                },
                            ) {
                                if (avatarUrl.isEmpty()) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Recent),
                                        contentDescription = stringResource(R.string.module_upload_history_open),
                                        tint = colorScheme.onSurface,
                                    )
                                } else {
                                    // 头像本身已是 28dp，反向抵消玻璃顶栏图标的 28/24 放大，保持真实尺寸。
                                    GlassTopBarUnscaledContent {
                                        // 描一圈 1dp 环：头像直接落在胶囊底色上会跟胶囊糊成一块。
                                        VerifiedAvatar(
                                            avatarUrl = avatarUrl,
                                            tint = colorScheme.primary,
                                            placeholder = colorScheme.surfaceContainer,
                                            modifier = Modifier
                                                .border(
                                                    width = 1.dp,
                                                    color = colorScheme.onSurface.copy(alpha = 0.12f),
                                                    shape = CircleShape,
                                                )
                                                .padding(1.dp),
                                            avatarSize = 28.dp,
                                            markSize = 12.dp,
                                            animateMark = animateAvatarMark,
                                            onMarkAnimationStarted = onAvatarMarkAnimationStarted,
                                        )
                                    }
                                }
                            }
                            // 其余入口都收在这颗「更多」背后。载入完成前先禁掉：菜单里的开关
                            // 初值来自 settings，而列表状态里的 keepZip 默认是 true —— 这一小段
                            // 窗口里打开菜单会显示一个用户其实已经关掉的开关，点一下反而写成 true。
                            var showMenu by remember { mutableStateOf(false) }
                            GlassActionMenuOrFallback(
                                show = showMenu,
                                onDismissRequest = { showMenu = false },
                                anchorContent = {
                                    TopBarIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMenu = true
                                        },
                                        holdDownState = showMenu,
                                        enabled = !state.loading && !state.refreshing,
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                            contentDescription = stringResource(R.string.module_upload_more),
                                            tint = colorScheme.onSurface,
                                        )
                                    }
                                },
                                glassAnchorIcon = {
                                    GlassPopupAnchorIcon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                        contentDescription = stringResource(R.string.module_upload_more),
                                        tint = colorScheme.onSurface,
                                    )
                                },
                                backdrop = backdrop,
                            glassEntries = listOf(
                                    DropdownEntry(
                                        items = listOf(
                                            GlassDropdownItem(
                                                text = stringResource(R.string.module_upload_info_open),
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    showMenu = false
                                                    onOpenInfo()
                                                },
                                            ),
                                            GlassDropdownItem(
                                                text = stringResource(R.string.module_upload_store_open),
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    showMenu = false
                                                    onOpenStore()
                                                },
                                            ),
                                            GlassDropdownItem(
                                                text = stringResource(R.string.module_my_comments_open),
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    showMenu = false
                                                    onOpenMyComments()
                                                },
                                            ),
                                            GlassDropdownItem(
                                                text = stringResource(R.string.module_upload_archive_title),
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    showMenu = false
                                                    onOpenArchiveSettings()
                                                },
                                            ),
                                        ),
                                    ),
                                ),
                                fallbackColumn = {
                                    BasicComponent(
                                        startAction = {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Info),
                                                contentDescription = null,
                                                tint = colorScheme.onSurface,
                                                modifier = Modifier.padding(end = 12.dp),
                                            )
                                        },
                                        title = stringResource(R.string.module_upload_info_open),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMenu = false
                                            onOpenInfo()
                                        },
                                    )
                                    BasicComponent(
                                        startAction = {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Store),
                                                contentDescription = null,
                                                tint = colorScheme.onSurface,
                                                modifier = Modifier.padding(end = 12.dp),
                                            )
                                        },
                                        title = stringResource(R.string.module_upload_store_open),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMenu = false
                                            onOpenStore()
                                        },
                                    )
                                    BasicComponent(
                                        startAction = {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Email),
                                                contentDescription = null,
                                                tint = colorScheme.onSurface,
                                                modifier = Modifier.padding(end = 12.dp),
                                            )
                                        },
                                        title = stringResource(R.string.module_my_comments_open),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMenu = false
                                            onOpenMyComments()
                                        },
                                    )
                                    // 分隔线：miuix 的列表弹层没有分组间隙，
                                    // 「维护」与上面三项分开才不会读成同一类动作。
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 16.dp)
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(colorScheme.onSurface.copy(alpha = 0.12f)),
                                    )
                                    BasicComponent(
                                        startAction = {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.File),
                                                contentDescription = null,
                                                tint = colorScheme.onSurface,
                                                modifier = Modifier.padding(end = 12.dp),
                                            )
                                        },
                                        title = stringResource(R.string.module_upload_archive_title),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            showMenu = false
                                            onOpenArchiveSettings()
                                        },
                                    )
                                },
                            )
                        },
                        // 假搜索条三件套照仓库页抄：收起时可见可点（点它展开真搜索条），
                        // 展开时整体隐藏，并把自身位置写回 offsetY 供 SearchPager 定位。
                        bottomContent = {
                            // 假搜索条 + 刷新进度条：后者是顶栏最底边那一条，
                            // 槽位常驻 3dp、只在忙时画条，所以进度条出现/消失
                            // 不会让整块顶栏改变高度（下面的列表也就不跟着跳）。
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .alpha(if (searchStatus.isCollapsed()) 1f else 0f)
                                        .onGloballyPositioned { coordinates ->
                                            with(density) {
                                                val newOffsetY = coordinates.positionInWindow().y.toDp()
                                                if (searchStatus.offsetY != newOffsetY) {
                                                    handleSearchStatusChange(
                                                        searchStatus.copy(offsetY = newOffsetY)
                                                    )
                                                }
                                            }
                                        }
                                        .then(
                                            if (searchStatus.isCollapsed()) {
                                                Modifier.pointerInput(Unit) {
                                                    detectTapGestures {
                                                        handleSearchStatusChange(
                                                            searchStatus.copy(current = SearchStatus.Status.EXPANDING)
                                                        )
                                                    }
                                                }
                                            } else Modifier,
                                        ),
                                ) {
                                    SearchBarFake(searchStatus.label, dynamicTopPadding, backdrop)
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp),
                                ) {
                                    // 刷新中不画：那一刻下拉指示器正悬在列表顶上转，
                                    // 两条进度说同一件事，一条就够 —— 这条留给它管不到的
                                    // 「首次载入」和「查重」。
                                    // 短于 300ms 的忙碌不露头：重新进入页面时本地扫描一闪而过，
                                    // 直接画进度条反而像页面卡了一下。
                                    if (rememberDelayedBusy(state.busy && !state.refreshing)) {
                                        LinearProgressIndicator(
                                            progress = null,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                }
            }
        },
        // 搜索展开后盖住整页的结果层：SearchPager 自带背景动画、取消按钮与返回手势。
        popupHost = {
            val searchResultListState = rememberLazyListState()
            searchStatus.SearchPager(
                onSearchStatusChange = handleSearchStatusChange,
                resultListState = searchResultListState,
                defaultResult = {},
                searchBarTopPadding = dynamicTopPadding,
            ) {
                // 搜索结果复用主列表的行渲染与筛选逻辑：搜的就是同一份 visibleRows。
                LazyColumn(
                    state = searchResultListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical(),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    overscrollEffect = null,
                ) {
                    // 首帧还在读包就报「本机没有已安装模块」是假话：扫描没结束前不下结论。
                    if (visible.isEmpty() && !state.loading) {
                        // 搜空了复用主列表的空态：同一份文案与「清掉筛选」出口，不另造字符串。
                        item(key = "search_empty") {
                            EmptyStateMiuix(
                                filtered = state.rows.isNotEmpty(),
                                // 同 Material 侧：扫描失败与「筛选后为空」说不同的话。
                                failed = state.scanFailed,
                                onReset = {
                                    onFilter(ModuleUploadRules.Filter.ALL)
                                    handleSearchStatusChange(searchStatus.copy(searchText = ""))
                                },
                            )
                        }
                    } else {
                        itemsIndexed(visible, key = { _, row -> row.id }) { index, row ->
                            UploadRowCardMiuix(
                                row = row,
                                expanded = state.expandedId == row.id,
                                onToggle = { onToggleRow(row.id) },
                                onPick = { onPickForRow(row) },
                                onUseArchived = { onUseArchived(row) },
                                uploadUpdate = ModuleUploadRules.showsUploadUpdate(
                                    row.versionCode,
                                    row.status,
                                    uploadedMax[row.id],
                                ),
                                // 闸门在 ViewModel 里是全局的，搜索结果里的挑包按钮同样照办。
                                picking = state.pickingFor != null,
                                pickingThis = state.pickingFor == row.id,
                                topGap = if (index == 0) 8.dp else 12.dp,
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        searchStatus.SearchBox {
            // 下拉刷新：与模块页/仓库页同一个手势、同一组提示语。
            // 刷新那颗键原来占着顶栏，要「先找到、再按下」；这一屏的操作重心就在列表上。
            val refreshTexts = listOf(
                stringResource(R.string.refresh_pulling),
                stringResource(R.string.refresh_release),
                stringResource(R.string.refresh_refresh),
                stringResource(R.string.refresh_complete),
            )
            Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            PullToRefresh(
                // 只跟刷新走，不跟 busy：busy 里还含「查重」和首次载入，
                // 那两件事由顶栏底边那条细进度条负责。
                isRefreshing = state.refreshing,
                onRefresh = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onRefresh()
                },
                refreshTexts = refreshTexts,
                // 只留顶部：下拉指示器要落在顶栏下面，不能钻进标题栏里。
                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
            ) {
                Box {
                    LazyColumn(
                        modifier = Modifier
                            // 空列表时按内容收缩会让录制层变窄，顶栏玻璃采样越界出现黑块。
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .scrollEndHaptic()
                            .nestedScroll(scrollBehavior.nestedScrollConnection)
                            .padding(horizontal = 12.dp),
                        state = listState,
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding(),
                            // 底边自己补导航栏：Scaffold 的 insets 只留了水平方向。
                            bottom = innerPadding.calculateBottomPadding() +
                                WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding(),
                        ),
                        overscrollEffect = null,
                    ) {
                        item {
                            FilterRow(
                                selected = state.filter,
                                onFilter = onFilter,
                            )
                        }

                        item {
                            Card(
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .fillMaxWidth()
                                    .appCardGlassRim(),
                            ) {
                                ArrowPreference(
                                    title = stringResource(R.string.module_upload_pick_zip),
                                    summary = stringResource(R.string.module_upload_pick_zip_summary),
                                    startAction = {
                                        Icon(
                                            rememberSymbolPainter(MiuixIcons.Symbol.UploadCloud),
                                            modifier = Modifier.padding(end = 6.dp),
                                            // 这一行的标题就是「选择 zip 上传」，图标再报一遍会被 TalkBack 念两次。
                                            contentDescription = null,
                                            tint = colorScheme.onBackground,
                                        )
                                    },
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        onPickZip()
                                    },
                                )
                            }
                        }

                        // 仓库导入：由 GitHub Actions 取 Release 资产并解析 module.prop，
                        // 不读本机文件；与本地 ZIP 入口并列成第二种来源。
                        item {
                            Card(
                                modifier = Modifier
                                    .padding(top = 12.dp)
                                    .fillMaxWidth()
                                    .appCardGlassRim(),
                            ) {
                                ArrowPreference(
                                    title = stringResource(R.string.module_upload_repo_import),
                                    summary = stringResource(R.string.module_upload_repo_import_summary),
                                    startAction = {
                                        Icon(
                                            rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                            modifier = Modifier.padding(end = 6.dp),
                                            contentDescription = null,
                                            tint = colorScheme.onBackground,
                                        )
                                    },
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        onOpenRepoImport()
                                    },
                                )
                            }
                        }

                        // 「上传记录」不占这一页：它挪到了顶栏图标背后（见 onOpenHistory）。

                        // 已装模块这一组也给标题：上面两组都有名有姓，这一组裸着会读成「还没结束的上一组」。
                        // 查重计数和「已装在本机」组标题同一行、靠右：它说明的就是这一组查了多少。
                        // 原先单独占一行放在挑包卡上方，对不上任何一组，和这里一行的标题错开看很散。
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 20.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SmallTitle(
                                    text = stringResource(R.string.module_upload_section_installed),
                                    modifier = Modifier.weight(1f),
                                    // 纵向内边距收成 0：组与组之间的 20dp、标题与内容的 8dp 由这里和卡片自己给，
                                    // 否则默认内边距会把间距叠成两倍。横向缩进交给外面的 Row，计数和标题才同一条线。
                                    insideMargin = PaddingValues(
                                        start = 0.dp,
                                        top = 0.dp,
                                        end = 0.dp,
                                        bottom = 0.dp,
                                    ),
                                )
                                // 查询由 ViewModel 分批续查跑完；一次没查过、也不在查时这一格不占位。
                                if (state.checking || checked > 0) {
                                    CheckProgressMiuix(
                                        checked = checked,
                                        total = state.rows.size,
                                        checking = state.checking,
                                        fromCache = state.fromCache,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        }

                        // 加载中不画空态：首帧 rows 一定是空的，先报「没有已安装的模块」，
                        // 等扫描回来又变成有，用户看到的是系统在说假话。
                        if (visible.isEmpty() && !state.loading) {
                            // 空态：图标 + 主文案 + 副说明；筛选筛空时再给一枚「清掉筛选」的动作。
                            // 组标题仍然保留，否则「已装在本机」下面突然空一块说不清是哪一组空了。
                            item(key = "empty_state") {
                                EmptyStateMiuix(
                                    filtered = state.rows.isNotEmpty(),
                                    failed = state.scanFailed,
                                    onReset = {
                                        onFilter(ModuleUploadRules.Filter.ALL)
                                        handleSearchStatusChange(searchStatus.copy(searchText = ""))
                                    },
                                )
                            }
                        } else {
                            itemsIndexed(visible, key = { _, row -> row.id }) { index, row ->
                                UploadRowCardMiuix(
                                    row = row,
                                    expanded = state.expandedId == row.id,
                                    onToggle = { onToggleRow(row.id) },
                                    onPick = { onPickForRow(row) },
                                    onUseArchived = { onUseArchived(row) },
                                    uploadUpdate = ModuleUploadRules.showsUploadUpdate(
                                        row.versionCode,
                                        row.status,
                                        uploadedMax[row.id],
                                    ),
                                    // 闸门在 ViewModel 里是全局的（pickingFor != null 就拒绝一切挑包），
                                    // 界面照这个来：任一行为 true 时所有挑包按钮都禁用，只有那一行转圈。
                                    picking = state.pickingFor != null,
                                    pickingThis = state.pickingFor == row.id,
                                    // 组内第一张卡紧跟标题：8dp；其余卡片之间 12dp。
                                    topGap = if (index == 0) 8.dp else 12.dp,
                                )
                            }
                        }

                        item {
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun FilterRow(
    selected: ModuleUploadRules.Filter,
    onFilter: (ModuleUploadRules.Filter) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val labels = listOf(
        ModuleUploadRules.Filter.ALL to R.string.module_upload_filter_all,
        ModuleUploadRules.Filter.NOT_RECORDED to R.string.module_upload_filter_not_recorded,
        ModuleUploadRules.Filter.RECORDED to R.string.module_upload_filter_recorded,
        ModuleUploadRules.Filter.UNKNOWN to R.string.module_upload_filter_unknown,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 与查重进度、组标题的 12dp 间距同一个节奏；10dp 是历史口径。
            .padding(top = 12.dp)
            // 四个 chip 原来塞在一个固定 Row 里，360dp 窄屏会把最后两个裁掉一半；
            // 横滑之后 chip 再多也不挤，间距与选中态照旧。
            // 横滑位置用 rememberSaveable 记住：这一条在 LazyColumn 的 item 里，
            // 滚出屏幕再滚回来 item 会被重建，普通 remember 会把位置丢回最左。
            .horizontalScroll(rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) })
            // 四个 chip 是同一组互斥选项，不标成一组的话 TalkBack 会逐个念成独立可选元素，
            // 听不出「这是筛选、当前选中第几个」。
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEach { (filter, label) ->
            val active = filter == selected
            // 触摸区 48dp、视觉高度仍是 28dp：chip 自身不该长胖，但手指要够得着。
            // 点击态的交互指示必须挂在真正有圆角背景的内层 Box 上，并先 clip 再 indication，
            // 否则水波纹会按外层 48dp 的矩形铺开，冒出 chip 上下（见今天修的「已收录」chip）。
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = active,
                        interactionSource = interactionSource,
                        indication = null,
                        // 四个 chip 是互斥的筛选条件，不是四个页面：RadioButton 才念得出「单选、已选」。
                        role = Role.RadioButton,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onFilter(filter)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) colorScheme.primary else colorScheme.surfaceContainer)
                        .indication(interactionSource, LocalIndication.current)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(label),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) colorScheme.onPrimary else colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 查重进度：**只有一句计数**，跟在「已装在本机」标题右侧。
 *
 * 这里**不画进度条**——顶栏底边那条已经在表达「正在忙」，同一屏两条进度条纯属重复。
 *
 * 那块「继续查」按钮和它下面那句说明删了，随它一起出现的 `remaining` 字段也删了：查询现在由
 * ViewModel 分批续查一直跑到没有候选，用户不需要点任何东西，「还剩多少条没查」也就没有存在
 * 的理由。恒定高度这一点留着——同一句话、同一个字号，查到哪儿都不换行；旧写法里「查完」那
 * 一刻这一行会从两行缩成一行，下面的挑包卡和模块卡整体上移一截，像内容跳了一下。没查完这件事
 * 仍然看得出来——计数本身就是「已查询 200 / 350」。
 *
 * [fromCache] 为真时那句话后面挂一句「缓存」：这批读数一条请求都没发（见
 * [ModuleUploadCheckCache]），得让人知道它最多是半小时前的，而不是刚才那一刻的。
 */
@Composable
private fun CheckProgressMiuix(
    checked: Int,
    total: Int,
    checking: Boolean,
    fromCache: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        modifier = modifier,
        text = when {
            checking -> stringResource(R.string.module_upload_checking)
            fromCache -> stringResource(
                R.string.module_upload_progress_checked_cached,
                checked,
                total,
            )

            else -> stringResource(R.string.module_upload_progress_checked, checked, total)
        },
        style = MiuixTheme.textStyles.footnote1,
        color = colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
    )
}

/**
 * 空列表：图标 + 主文案 + 副说明。
 *
 * 分两种：真的一条都没有（去刷新 / 直接从上面挑包），和筛出来是空的（换个条件）。
 * 后者额外给一枚「清掉筛选」的动作 —— 只说「没有匹配」而不给出口，用户只能自己猜怎么退回来。
 */
@Composable
private fun EmptyStateMiuix(
    /** true 表示列表本身有数据，只是当前筛选/搜索把它们全滤掉了。 */
    filtered: Boolean,
    /** true 表示上一次扫描已安装模块失败——不能把它说成「一个都没装」。 */
    failed: Boolean,
    onReset: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = rememberSymbolPainter(if (filtered) MiuixIcons.Symbol.Filter else MiuixIcons.Symbol.Layers),
            // 下面两行字已经把话说完了，图标不再重复念一遍。
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f),
        )
        Text(
            modifier = Modifier.padding(top = 10.dp),
            text = stringResource(
                when {
                    filtered -> R.string.module_upload_empty_filtered
                    failed -> R.string.module_upload_scan_failed
                    else -> R.string.module_upload_empty
                },
            ),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = stringResource(
                when {
                    filtered -> R.string.module_upload_empty_filtered_summary
                    failed -> R.string.module_upload_scan_failed_summary
                    else -> R.string.module_upload_empty_summary
                },
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        if (filtered) {
            TextButton(
                modifier = Modifier.padding(top = 8.dp),
                text = stringResource(R.string.module_upload_empty_filtered_action),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onReset()
                },
            )
        }
    }
}

@Composable
private fun UploadRowCardMiuix(
    row: UploadRow,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: () -> Unit,
    onUseArchived: () -> Unit,
    /** 这个模块投过、而本地装着更新的版本：右侧显示「上传更新」。 */
    uploadUpdate: Boolean = false,
    /** 有任意一行正在挑包（全局闸门生效中）。 */
    picking: Boolean = false,
    /** 正在挑的就是这一行。 */
    pickingThis: Boolean = false,
    /** 与上一块的间距：组内第一张紧跟组标题用 8dp，其余卡片之间 12dp。 */
    topGap: Dp = 12.dp,
) {
    val haptic = LocalHapticFeedback.current
    // 归属牌 / 功能标签 / 展开区统一缩进到名字左缘（图标块 36dp + 间距 12dp）：
    // 一眼能看出这几段说的都是同一个模块，而不是各说各的。
    val nameIndent = 48.dp
    // 元信息用 `·` 分隔；作者为空时只留版本号，不要留一个孤零零的分隔符。
    val meta = if (row.author.isBlank()) row.version else "${row.version} · ${row.author}"
    val hasTags = !row.enabled || row.remove || row.metamodule
    // 展开/收起是这张卡唯一的动作，但 TalkBack 从 onClick 只读得出「可点」，
    // 读不出点下去是展开还是收起，也读不出此刻是什么状态。
    val rowStateText = stringResource(
        if (expanded) {
            R.string.module_upload_row_expanded
        } else {
            R.string.module_upload_row_collapsed
        },
    )
    Card(
        modifier = Modifier
            .padding(top = topGap)
            .fillMaxWidth()
            .appCardGlassRim()
            // 展开区不是瞬移出来的：高度变化交给 animateContentSize 缓过去，
            // 与上游仓库页同一套节奏（tween 300）。
            .animateContentSize(animationSpec = tween(durationMillis = 300))
            .semantics { stateDescription = rowStateText },
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onToggle()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 第一行：图标块 + 名字/元信息 + 状态 pill。状态与名字同一行才对得上
            // 「这个名字是什么状态」，而不是浮在另一行末尾。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RowIconTileMiuix()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.name,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        // 两行：大字体下模块名（动辄带日期和作者后缀）一行只剩两三个字。
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        modifier = Modifier.padding(top = 2.dp),
                        text = meta,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 右侧两个标签：「上传更新」（你手里这版比投过的新）与收录状态
                // （索引里有没有这一版）回答的是两件事，可以同时为真，所以并排而不是互相顶掉。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (uploadUpdate) {
                        TagMiuix(
                            stringResource(R.string.module_upload_tag_upload_update),
                            background = colorScheme.primaryContainer,
                            content = colorScheme.onPrimaryContainer,
                        )
                    }
                    StatusPill(row.status, row.checking)
                }
            }
            // 归属单独一行：它回答「这一版我还能不能发」，比版本号重要，
            // 不该再挤在元信息行末尾。
            // UNKNOWN 是「没问出来」（没核实 UID、服务端没开归属判定、网络不通），
            // 画个牌子等于把一次没问到的事变成用户要自己判断的事，所以不画。
            if (row.eligibility != UpdateEligibility.UNKNOWN) {
                Row(modifier = Modifier.padding(start = nameIndent)) {
                    when (row.eligibility) {
                        UpdateEligibility.MINE -> TagMiuix(
                            stringResource(R.string.module_upload_ownership_mine),
                            background = colorScheme.primaryContainer,
                            content = colorScheme.onPrimaryContainer,
                        )

                        UpdateEligibility.NOT_MINE -> TagMiuix(
                            stringResource(R.string.module_upload_ownership_not_mine),
                            background = colorScheme.errorContainer,
                            content = colorScheme.onErrorContainer,
                        )

                        UpdateEligibility.UNKNOWN -> Unit
                    }
                }
            }
            // 三个功能标签只在至少有一个为真时占位：三无模块不该多出一条空白行。
            if (hasTags) {
                Row(
                    modifier = Modifier.padding(start = nameIndent),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!row.enabled) TagMiuix(stringResource(R.string.module_upload_tag_disabled))
                    if (row.remove) TagMiuix(stringResource(R.string.module_upload_tag_remove))
                    if (row.metamodule) TagMiuix(stringResource(R.string.module_upload_tag_metamodule))
                }
            }

            if (expanded) {
                // 展开区整体缩进到名字左缘：与头部视觉上是一条线下来的，
                // 而不是另起一块「不属于这张卡」的文字墙。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = nameIndent),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // 这里不再复述收录状态：右侧标签已经把结论说完了，
                    // 展开区只留标签装不下的东西（归属解释、描述、能点的动作）。
                    // 归属那一格单独补一句解释：牌子只写「你的模块 / 别人的模块」，
                    // 展开的人想知道的是「所以这一版我还能不能发」。UNKNOWN 不说话。
                    val ownershipSummary = when (row.eligibility) {
                        UpdateEligibility.MINE -> R.string.module_upload_ownership_mine_summary
                        UpdateEligibility.NOT_MINE -> R.string.module_upload_ownership_not_mine_summary
                        UpdateEligibility.UNKNOWN -> null
                    }
                    if (ownershipSummary != null) {
                        // 多留 4dp 与上一句分段：归属说明是另一件事，不是状态那句话的续写。
                        Text(
                            modifier = Modifier.padding(top = 4.dp),
                            text = stringResource(ownershipSummary),
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (row.eligibility == UpdateEligibility.NOT_MINE) {
                                colorScheme.error
                            } else {
                                colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                    if (row.description.isNotBlank()) {
                        Text(
                            modifier = Modifier.padding(top = 4.dp),
                            text = row.description,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // 安装时留存了原始包就直接给一条捷径：绝大多数用户根本不知道自己的 zip 放哪。
                    // 说明是按钮的解释，紧贴在按钮下面，不要隔开。
                    if (row.archived) {
                        TextButton(
                            text = stringResource(R.string.module_upload_use_archived_zip),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onUseArchived()
                            },
                            enabled = !picking,
                        )
                        Text(
                            text = stringResource(R.string.module_upload_use_archived_zip_summary),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    // 挑包要弹系统选择器，回来之前这一行没有任何反馈，用户会以为没点上而反复点。
                    // 正在挑的那行转圈并把按钮禁掉，其余行一起禁用（闸门本来就是全局的）。
                    if (pickingThis) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(progress = null, size = 16.dp, strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.module_upload_picking),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        TextButton(
                            text = stringResource(R.string.module_upload_pick_original_zip),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onPick()
                            },
                            enabled = !picking,
                        )
                        Text(
                            text = stringResource(
                                R.string.module_upload_pick_original_zip_summary,
                                row.id,
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 行首那枚 36dp 的圆角图标块。
 *
 * 尺寸与圆角跟 Material 侧的 `IconTile` 取同一个值（36dp / 12dp），两套主题的行高
 * 与视觉重量才对得上；Miuix 没有现成的 IconTile，这里用 Box 拼一个。
 */
@Composable
internal fun RowIconTileMiuix() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .squircleClip(12.dp)
            .background(colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Layers),
            // 名字就在右边，图标再报一遍是噪音。
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun StatusPill(status: CheckStatus?, checking: Boolean) {
    val (background, content) = when {
        // 列表卡片底色是 surfaceContainer，中性签再用同色底就只剩文字没有签形了。
        checking -> colorScheme.surfaceContainerHighest to colorScheme.onSurfaceVariantSummary
        status == CheckStatus.RECORDED -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
        status == CheckStatus.NEW || status == CheckStatus.VERSION_UPDATE ->
            colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer

        else -> colorScheme.surfaceContainerHighest to colorScheme.onSurfaceVariantSummary
    }
    val label = when {
        checking -> stringResource(R.string.module_upload_checking)
        else -> stringResource(ModuleUploadRules.statusCopy(status).title)
    }
    Text(
        modifier = Modifier
            .squircleClip(8.dp)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        text = label,
        style = MiuixTheme.textStyles.footnote2,
        color = content,
    )
}

@Composable
internal fun TagMiuix(
    text: String,
    /** 底色为 null 时用表面色：多数标签是中性信息，只有归属这类要分对错的才给彩色。 */
    background: Color? = null,
    content: Color? = null,
) {
    Text(
        modifier = Modifier
            .squircleClip(6.dp)
            .background(background ?: colorScheme.surfaceContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        text = text,
        style = MiuixTheme.textStyles.footnote2,
        color = content ?: colorScheme.onSurfaceVariantSummary,
    )
}
