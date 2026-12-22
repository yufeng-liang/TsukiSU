package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.ModuleComments
import com.sukisu.ultra.ui.util.formatRepoTime
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.sukisu.ultra.ui.viewmodel.ModuleMyCommentsViewModel
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState as rememberMiuixPullToRefreshState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar


import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableNavigationBars

/**
 * 「我的评论」：我在模块商店发过的所有评论（含已删除占位），独立于上传记录。
 *
 * 两皮肤分发与上传屏一致；needVerify（无会话/过期）整页引导去上传页验证。
 */
@Composable
fun MyCommentsScreen(viewModel: ModuleMyCommentsViewModel = viewModel()) {
    val uiMode = LocalUiMode.current
    when (uiMode) {
        UiMode.Miuix -> MyCommentsScreenMiuix(viewModel)
        UiMode.Material -> MyCommentsScreenMaterial(viewModel)
    }
}

/** Material 皮肤：ExpressiveScaffold + 大标题顶栏。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyCommentsScreenMaterial(viewModel: ModuleMyCommentsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    LaunchedEffect(Unit) { viewModel.recheckSession() }

    // 删除走异步确认框：awaitConfirm 挂起等用户表态，确认后才真正调 VM；不伪造删除成功。
    var deleteTarget by remember { mutableStateOf<ModuleComments.MyCommentItem?>(null) }
    val confirmDialog = rememberConfirmDialog()
    val myCommentsPullState = rememberPullToRefreshState()
    LaunchedEffect(deleteTarget) {
        if (deleteTarget == null) return@LaunchedEffect
        val title = context.getString(R.string.module_my_comments_delete_confirm_title)
        val body = context.getString(R.string.module_my_comments_delete_confirm_body)
        when (confirmDialog.awaitConfirm(title, body, destructive = true)) {
            ConfirmResult.Confirmed -> deleteTarget?.let { viewModel.delete(it.id) }
            ConfirmResult.Canceled -> Unit
        }
        deleteTarget = null
    }

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { M3Text(stringResource(R.string.module_my_comments_title)) },
                navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        when {
            state.needVerify -> MyCommentsVerifyPaneMaterial(
                onGoVerify = { navigator.push(Route.ModuleUpload) },
                innerPadding = innerPadding,
            )
            else -> PullToRefreshBox(
                // padding(innerPadding) 与模块页/上传记录页同一个写法：不加这层，
                // 指示器会从屏幕顶端 0 点往下钻，压在状态栏/顶栏上。
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                // 首屏加载用页面正中的转圈表示，不叫顶部下拉指示器出来——两者同时出现就是两个 loading。
                // 已有评论后的刷新才让顶部指示器接管。
                isRefreshing = state.loading && state.comments.isNotEmpty(),
                onRefresh = viewModel::refresh,
                state = myCommentsPullState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        modifier = Modifier.align(Alignment.TopCenter),
                        isRefreshing = state.loading && state.comments.isNotEmpty(),
                        state = myCommentsPullState,
                    )
                },
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                // 顶栏/底栏安全区已由外层 padding(innerPadding) 吃掉，这里只留列表自己的间距。
                contentPadding = PaddingValues(
                    top = 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.deleteError.isNotEmpty()) {
                    item(key = "delete_error") {
                        M3Text(
                            text = stringResource(ModuleComments.submitFailureMessageRes(state.deleteError)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                when {
                    // 首次加载：整块内容区正中画一枚转圈（水平、垂直都居中），不写文字；
                    // 保留分支是为了拦住下面的空态卡，免得加载期间先闪一下「还没有评论」。
                    state.loading && state.comments.isEmpty() -> {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(strokeWidth = 3.dp)
                            }
                        }
                    }
                    // 首拉失败且一页都没有：给一次重试。
                    state.loadFailed && state.comments.isEmpty() -> {
                        item(key = "load_failed") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                M3Text(
                                    text = stringResource(R.string.module_my_comments_load_failed),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = viewModel::refresh) {
                                    M3Text(stringResource(R.string.network_retry))
                                }
                            }
                        }
                    }
                    // 空态：图标卡片，给一条去逛逛的出路。
                    state.comments.isEmpty() -> {
                        item(key = "empty") {
                            MyCommentsEmptyCardMaterial(onBrowse = { navigator.pop() })
                        }
                    }
                    else -> {
                        itemsIndexed(items = state.comments, key = { _, c -> c.id }) { _, comment ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                    MyCommentRowMaterial(
                                        comment = comment,
                                        deleting = state.deletingId == comment.id,
                                        onDelete = { deleteTarget = comment },
                                    )
                                }
                            }
                        }
                        if (state.nextCursor.isNotEmpty()) {
                            item(key = "load_more") {
                                TextButton(onClick = viewModel::loadMore, enabled = !state.paging) {
                                    M3Text(
                                        stringResource(
                                            if (state.paging) R.string.module_my_comments_loading
                                            else R.string.module_my_comments_load_more
                                        )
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

/** 空态卡（Material）：图标 + 主文案 + 副文案 + 去逛逛按钮。 */
@Composable
private fun MyCommentsEmptyCardMaterial(onBrowse: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(18.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Chat,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            M3Text(
                text = stringResource(R.string.module_my_comments_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            M3Text(
                text = stringResource(R.string.module_my_comments_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onBrowse) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    M3Text(stringResource(R.string.module_my_comments_browse))
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** 空态卡（Miuix）：AppCard + 图标 + 主副文案 + 去逛逛按钮，与 Material 侧同一条出路。 */
@Composable
private fun MyCommentsEmptyCardMiuix(onBrowse: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        color = colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(18.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Chat,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.module_my_comments_empty_title),
                fontSize = 17.sp,
                color = colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.module_my_comments_empty),
                fontSize = 14.sp,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            MiuixTextButton(
                text = stringResource(R.string.module_my_comments_browse),
                onClick = onBrowse,
            )
        }
    }
}

/** 一条「我的评论」（Material）：内容 + 时间 + 删除入口，已删除的换成灰色占位。 */
@Composable
private fun MyCommentRowMaterial(
    comment: ModuleComments.MyCommentItem,
    deleting: Boolean,
    onDelete: () -> Unit,
) {
    val deleteLabel = stringResource(R.string.module_my_comments_delete)
    val deleted = comment.deleted || comment.content.isEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                M3Text(
                    text = if (deleted) stringResource(R.string.module_my_comments_deleted) else comment.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (deleted) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
                M3Text(
                    text = formatRepoTime(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!deleted) {
                if (deleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    TextButton(onClick = onDelete) {
                        M3Text(
                            text = deleteLabel,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

/** 未登录占位（Material）：引导去上传页完成验证。 */
@Composable
private fun MyCommentsVerifyPaneMaterial(onGoVerify: () -> Unit, innerPadding: PaddingValues) {
    val layoutDirection = LocalLayoutDirection.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = innerPadding.calculateTopPadding() + 32.dp,
                start = innerPadding.calculateStartPadding(layoutDirection) + 24.dp,
                end = innerPadding.calculateEndPadding(layoutDirection) + 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        M3Text(
            text = stringResource(R.string.module_my_comments_need_verify),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onGoVerify) {
            M3Text(stringResource(R.string.module_my_comments_go_verify))
        }
    }
}

/** Miuix 皮肤：AppScaffold + BlurredBar 顶栏 + AppCard 列表。 */
@Composable
private fun MyCommentsScreenMiuix(viewModel: ModuleMyCommentsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val enableBlur = LocalEnableBlur.current
    val scrollBehavior = MiuixScrollBehavior()
    // 模糊可用时顶栏底色透明，让毛玻璃本身当底色；否则退回表面色（与上传记录页同一套）。
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface
    // 下拉指示器文案走本地化，不传会退回 Miuix 默认的英文 "Refreshing..."。
    val refreshTexts = listOf(
        stringResource(R.string.refresh_pulling),
        stringResource(R.string.refresh_release),
        stringResource(R.string.refresh_refresh),
        stringResource(R.string.refresh_complete),
    )

    LaunchedEffect(Unit) { viewModel.recheckSession() }

    // 删除走异步确认框：awaitConfirm 挂起等用户表态，确认后才真正调 VM；不伪造删除成功。
    var deleteTarget by remember { mutableStateOf<ModuleComments.MyCommentItem?>(null) }
    val confirmDialog = rememberConfirmDialog()
    val myCommentsPullState = rememberMiuixPullToRefreshState()
    LaunchedEffect(deleteTarget) {
        if (deleteTarget == null) return@LaunchedEffect
        val title = context.getString(R.string.module_my_comments_delete_confirm_title)
        val body = context.getString(R.string.module_my_comments_delete_confirm_body)
        when (confirmDialog.awaitConfirm(title, body, destructive = true)) {
            ConfirmResult.Confirmed -> deleteTarget?.let { viewModel.delete(it.id) }
            ConfirmResult.Canceled -> Unit
        }
        deleteTarget = null
    }

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.module_my_comments_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = stringResource(R.string.action_back),
                                // Miuix 的 IconButton 不提供 LocalContentColor，必须显式指定 tint，
                                // 否则暗色模式下箭头取到默认纯黑会看不见（与代理返回箭头同一根因）。
                                tint = colorScheme.onSurface,
                            )
                        }
                    },
                )
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 加载/失败/空态都在这棵子树里，统一挂一层，别让顶栏玻璃采样落空。
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            when {
                state.needVerify -> MyCommentsVerifyPaneMiuix(
                    onGoVerify = { navigator.push(Route.ModuleUpload) },
                    innerPadding = innerPadding,
                )
                else -> PullToRefresh(
                    // 首屏加载用页面正中的转圈表示，不叫顶部下拉指示器出来——两者同时出现就是两个 loading。
                    // 已有评论后的刷新才让顶部指示器接管。
                    isRefreshing = state.loading && state.comments.isNotEmpty(),
                    onRefresh = viewModel::refresh,
                    pullToRefreshState = myCommentsPullState,
                    refreshTexts = refreshTexts,
                    // 只留顶部：下拉指示器要落在顶栏下面，不能钻进状态栏/标题栏里。
                    contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .padding(horizontal = 12.dp),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        // 底边自己补导航栏：Scaffold 的 insets 只留了水平方向。
                        bottom = innerPadding.calculateBottomPadding() +
                            WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.deleteError.isNotEmpty()) {
                        item(key = "delete_error") {
                            Text(
                                text = stringResource(ModuleComments.submitFailureMessageRes(state.deleteError)),
                                fontSize = 13.sp,
                                color = colorScheme.error,
                            )
                        }
                    }
                    when {
                        // 首次加载：整块内容区正中画一枚转圈（水平、垂直都居中），不写文字；
                        // 保留分支是为了拦住下面的空态卡，免得加载期间先闪一下「还没有评论」。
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
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.module_my_comments_load_failed),
                                        fontSize = 14.sp,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                    MiuixTextButton(
                                        text = stringResource(R.string.network_retry),
                                        onClick = viewModel::refresh,
                                    )
                                }
                            }
                        }
                        state.comments.isEmpty() -> {
                            item(key = "empty") {
                                MyCommentsEmptyCardMiuix(onBrowse = { navigator.pop() })
                            }
                        }
                        else -> {
                            itemsIndexed(items = state.comments, key = { _, c -> c.id }) { _, comment ->
                                AppCard(modifier = Modifier.fillMaxWidth()) {
                                    MyCommentRowMiuix(
                                        comment = comment,
                                        deleting = state.deletingId == comment.id,
                                        onDelete = { deleteTarget = comment },
                                    )
                                }
                            }
                            if (state.nextCursor.isNotEmpty()) {
                                item(key = "load_more") {
                                    MiuixTextButton(
                                        text = stringResource(
                                            if (state.paging) R.string.module_my_comments_loading
                                            else R.string.module_my_comments_load_more
                                        ),
                                        onClick = viewModel::loadMore,
                                        enabled = !state.paging,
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

/** 一条「我的评论」（Miuix）：内容 + 时间 + 删除入口，已删除的换成灰色占位。 */
@Composable
private fun MyCommentRowMiuix(
    comment: ModuleComments.MyCommentItem,
    deleting: Boolean,
    onDelete: () -> Unit,
) {
    val deleteLabel = stringResource(R.string.module_my_comments_delete)
    val deleted = comment.deleted || comment.content.isEmpty()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (deleted) stringResource(R.string.module_my_comments_deleted) else comment.content,
                fontSize = 14.sp,
                color = if (deleted) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface,
            )
            Text(
                text = formatRepoTime(comment.createdAt),
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = comment.moduleId,
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (!deleted) {
            if (deleting) {
                InfiniteProgressIndicator(size = 18.dp)
            } else {
                MiuixTextButton(
                    text = deleteLabel,
                    onClick = onDelete,
                )
            }
        }
    }
}

/** 未登录占位（Miuix）：引导去上传页完成验证。 */
@Composable
private fun MyCommentsVerifyPaneMiuix(onGoVerify: () -> Unit, innerPadding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = innerPadding.calculateTopPadding() + 32.dp,
                start = 24.dp,
                end = 24.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.module_my_comments_need_verify),
            fontSize = 14.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
        MiuixTextButton(
            text = stringResource(R.string.module_my_comments_go_verify),
            onClick = onGoVerify,
        )
    }
}