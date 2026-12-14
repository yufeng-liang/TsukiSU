package com.sukisu.ultra.ai

import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.navigationevent.NavigationEventInfo
import androidx.activity.compose.BackHandler
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
// 说明：本文件是 Material3 主题分支，但顶栏/弹层的毛玻璃模糊直接复用了 miuix-kmp 的 blur 图元
// （rememberLayerBackdrop / layerBackdrop / progressiveTextureBlur / drawBackdrop 等）。
//
// 为什么复用：项目里 M3 与 Miuix 两套外壳共用同一套顶栏与弹层视觉，模糊效果需要两边一致；
// miuix-kmp 已经提供了「离屏录一层背景 → 渐变采样 → 纹理模糊」的完整实现，自己在 M3 侧重写
// 一遍既重复又容易和 Miuix 侧出现像素级色差。这里只借用模糊图元，不引入 Miuix 的布局控件。
//
// 代价：M3 分支因此对 miuix-kmp 的 blur 包产生了编译期依赖；图元行为（模糊半径、渐变 stops、
// 背景采样时机）跟随 miuix-kmp 版本升级，升级时要回归顶栏与弹层的透明度观感。模糊总开关关闭时
// 这些图元不挂接（见下方 blurEnabled 判断），不会白白付出离屏录制的开销。
//
// 若要改成纯 M3 实现：需要自写一个离屏渲染节点（把背景层画进 Picture/RenderNode），再用
// RenderEffect.createBlurEffect 做高斯模糊，叠加到前景下；同时自己维护渐变遮罩与背景采样失效
// 时机，工作量与一套小型玻璃容器相当，当前没有必要为此拆两套。
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import coil.compose.AsyncImage
import com.sukisu.ultra.R
import java.io.File

@Composable
fun AiChatMaterial(
    state: AiChatUiState,
    actions: AiChatActions,
    imageInputSupport: AiImageInputSupport = AiImageInputSupport.Unknown,
    imageInputChecking: Boolean = false,
) {
    // 冷启动直接落在会话末尾：先组合顶部再 scrollToItem 会先渲染一屏旧消息，
    // 长会话进入时既闪一下又白做一次布局。这里按首帧的 item 结构算好末项下标。
    val timeline = remember(state.messages) { buildAiTimeline(state.messages) }
    val initialItemIndex = remember(
        state.activeSessionId,
        state.config.isConfigured,
        state.config.enabled,
        state.messages.isNotEmpty(),
        state.isSending,
        state.suggestions,
        state.suggestionsLoading,
    ) {
        if (state.messages.isEmpty()) {
            0
        } else {
            var count = timeline.size
            if (!state.config.isConfigured || !state.config.enabled) count += 1
            if (!state.isSending && (state.suggestions.isNotEmpty() || state.suggestionsLoading)) count += 1
            count += 1 // bottom spacer
            (count - 1).coerceAtLeast(0)
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialItemIndex)
    val haptics = rememberAiHaptics()
    var wasSending by remember { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    var plusPage by remember { mutableStateOf(AiPlusSheetPage.MAIN) }
    val enabledMcpIds = state.mcpServers.map { it.id }.toSet()
    val selectedMcpIds = effectiveSessionMcpIds(state.sessionMcpServerIds, enabledMcpIds)
    LaunchedEffect(state.isSending) {
        // 只在「正在生成 → 结束」时震一次；工具往返期间 isSending 不会变 false。
        if (wasSending && !state.isSending) haptics.select()
        wasSending = state.isSending
    }

    var showSessions by remember { mutableStateOf(false) }
    // 点删除图标先弹确认，确认后才真正删掉会话。
    var sessionToDelete by remember { mutableStateOf<AiSession?>(null) }
    // 抽屉内的标题搜索词（仅本地子串过滤，不建索引、不做全文搜索）。
    var sessionQuery by remember { mutableStateOf("") }
    /**
     * 关掉会话抽屉，并把过滤词一起清掉。
     *
     * 四条关闭路径（系统返回、点外部、切会话、新会话）必须走同一个出口：只清 showSessions
     * 的话，下一次打开时搜索框是收起的、列表却还被上次的词筛着，用户会以为会话丢了。
     */
    val closeSessions = {
        showSessions = false
        sessionQuery = ""
    }
    // 点重命名图标弹出输入框；null 表示弹窗关闭。
    var sessionToRename by remember { mutableStateOf<AiSession?>(null) }
    // 清空当前会话消息：先弹破坏性确认，确认后才走 onClearHistory。
    val clearHistoryDialog = rememberAiConfirmDialog(
        AiUiMode.Material,
        onConfirm = {
            actions.onClearHistory()
            closeSessions()
        },
    )
    // AI 页是独立路由，必须自己接 NavigationEvent；旧 activity BackHandler
    // 在当前壳层不会收到事件，页面级返回会整个失效。
    // 但根页面不能一直拦截：没有问答卡、没有 + 面板时关掉它，让宿主的
    // NavDisplay 接 predictive back，AOSP 转场才会跟着手势走。
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = state.pendingQuestion != null || showPlusSheet,
        onBackCompleted = {
            if (state.pendingQuestion != null) {
                actions.onAnswerQuestion(null)
            } else if (showPlusSheet) {
                plusPage.previousPage()?.let { plusPage = it } ?: run { showPlusSheet = false }
            } else {
                actions.onBack()
            }
        },
    )
    val keyboardController = LocalSoftwareKeyboardController.current
    val pageFocusManager = LocalFocusManager.current
    LaunchedEffect(state.pendingQuestion) {
        if (state.pendingQuestion != null) keyboardController?.hide()
    }
    // 「发送后滚动」两种模式共用一套滚动状态机（AiChatScrollAnchor.kt），Material 与 miuix 都只接这一份。
    // 切模式时重建实例：置顶留下的状态不会漏进「跟随回复」。
    val scrollAnchor = remember(state.config.chatScrollMode) {
        AiChatScrollAnchorState(
            followReply = state.config.chatScrollMode != AiChatScrollMode.PIN_MESSAGE,
        )
    }
    val scrollEntryKeys = remember(timeline) { timeline.map { it.key } }
    // setup 卡排在时间线之前，列表下标要整体后移一位。
    val setupItemCount = if (!state.config.isConfigured || !state.config.enabled) 1 else 0
    val lastUserKey = remember(state.messages) {
        state.messages.lastOrNull { it.role == AiMessageRole.USER }?.id
    }
    val anchorMinHeight = scrollAnchor.rememberAnchorMinHeight(
        listState = listState,
        entryKeys = scrollEntryKeys,
        listOffset = setupItemCount,
        bottomKey = "bottom",
        lastUserKey = lastUserKey,
        isSending = state.isSending,
    )
    // 刷入脚本卡在「等音量键」时是阻塞态：用户不按键就永远不往下走，所以要保证提示在眼前。
    // 但只在用户本来就在底部时跟过去：他正上滑读日志时把视图硬拽回末尾，比没提示更让人恼火。
    // 不在底部时靠卡片高亮、通知与「回到底部」按钮兜住。
    LaunchedEffect(state.flashState?.awaitingKey) {
        if (state.flashState?.awaitingKey == true && scrollAnchor.atBottom) scrollAnchor.resetToTail()
    }

    // 真的还能往下滚时才显示「回到底部」按钮。
    // canScrollForward 只在真实可滚动余量 > 0 时为 true，首屏放得下就为 false。
    val canScrollForward by remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }
    // 只有用户主动离开末尾且确实还能往下滚时才显示。
    // 键盘/输入区高度变化造成的瞬时 canScrollForward 不应让按钮冒出来。
    val showJumpDown = canScrollForward && !scrollAnchor.atBottom

    val fallbackTitle = remember(state.messages) {
        state.messages.firstOrNull { it.role == AiMessageRole.USER }
            ?.content?.trim()?.replace('\n', ' ')?.take(18).orEmpty()
    }
    // AI 生成的会话标题优先；为空时退回「首条用户消息前 18 字」。
    val sessionTitle = state.sessionTitle.trim().ifBlank { fallbackTitle }
    // 顶栏渐进模糊：列表内容从顶栏下方穿过，顶栏只对背后内容做渐变模糊，
    // 顶部保持可读、底部干净收尾。API 33 以下没有 RuntimeShader，退回纯色。
    val blurSupported = isRuntimeShaderSupported()
    // 模糊总开关关掉后连采样一起跳过：layerBackdrop 每帧都要重录整层内容，
    // 只在 API 33+ 时挂上还不够，用户关掉开关就该彻底不付这笔 GPU 成本。
    val blurEnabled = blurSupported && LocalAiEnableBlur.current
    val topBarSurface = MaterialTheme.colorScheme.surface
    val blurBackdrop = rememberLayerBackdrop(backgroundColor = topBarSurface)
    val topBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 顶栏不再显示模型名，标题最多两行，行高扩到 64dp。
    val topBarContentBottom = topBarInset + 64.dp
    // Material 档是固定不透明顶栏，不需要 Miuix 玻璃档的 12dp 渐隐尾巴；
    // 否则标题栏和消息之间会多出一条空白带。
    val topBarTotal = topBarContentBottom
    // 输入区高度：首帧 onSizeChanged 还没回调，先用估算值撑住底部留白；
    // 否则首帧 bottom padding 只有 8dp、第二帧才回填到真实高度，
    // 可滚动范围突然变大，滚动锚点会再贴一次底，整屏内容看起来跳了一下。
    // 首次实测值直接替换估算值（估算偏大时不留多余空白），之后只增不减。
    // 估算值要算上导航栏 inset：输入区自己挂了 navigationBarsPadding，键盘没弹起时这段高度确实占位。
    val composerEstimate = AiComposerEstimatedHeight +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var composerMeasuredPx by remember { mutableIntStateOf(0) }
    val composerHeightPx = composerMeasuredPx.takeIf { it > 0 }
        ?: with(LocalDensity.current) { composerEstimate.roundToPx() }
    val composerBottomPadding = with(LocalDensity.current) { composerHeightPx.toDp() } + 8.dp
    // 进会话贴底由 AiChatScrollAnchorState 负责，这里不再单独补滚。
    // 底部渐隐/模糊的起点比输入层顶部再低 4dp，避开正文最后一行。
    val bottomFadeStartPx = with(LocalDensity.current) { 4.dp.toPx() }
    AiExpressiveScaffold(
        containerColor = topBarSurface,
        topBar = {},
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurEnabled) Modifier.layerBackdrop(blurBackdrop) else Modifier),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(topBarSurface),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        val lastAssistantId = state.messages.lastOrNull {
                            it.role == AiMessageRole.ASSISTANT
                        }?.id
                        // 这两个查询本身是内存计算，但流式期间整页每 50ms 重组一次，
                        // 每次都会重新 buildList / firstOrNull；按配置缓存住，配置不变就不重算。
                        val activeModel = remember(state.config) { AiSettings.activeModel(state.config) }
                        val contextProvider = remember(state.config) { AiSettings.activeProvider(state.config) }
                        val providerId = contextProvider?.id.orEmpty()
                        val modelsDevProviderKey = contextProvider?.modelsDevProviderKey.orEmpty()
                        var contextWindow by remember(activeModel?.id, providerId, modelsDevProviderKey) {
                            mutableIntStateOf(activeModel?.contextWindow?.takeIf { it > 0 } ?: 0)
                        }
                        LaunchedEffect(activeModel?.id, providerId, modelsDevProviderKey) {
                            if (contextWindow <= 0 && activeModel != null) {
                                contextWindow = ModelCatalog.enrich(
                                    listOf(activeModel),
                                    providerId,
                                    modelsDevProviderKey,
                                )
                                    .firstOrNull()?.contextWindow ?: 0
                            }
                        }
                        LazyColumn(
                            state = listState,
                            // 固定顶栏不透明，列表视口整体下移，避免消息顶部被顶栏硬切。
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topBarTotal + 8.dp)
                                .clearFocusOnPress(pageFocusManager),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 0.dp,
                                // 底部留白按输入区高度预留，列表内容不会被输入区遮住。
                                bottom = composerBottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            // 欢迎页内容较短，禁止拖动避免列表被拉出回弹；有消息后才允许滚动。
                            userScrollEnabled = state.messages.isNotEmpty(),
                        ) {
                            if (!state.config.isConfigured || !state.config.enabled) {
                                item(key = "setup") {
                                    AiSetupCardMaterial(
                                        enabled = state.config.enabled,
                                        onOpenSettings = { actions.onOpenSettings(null) },
                                    )
                                }
                            }
                            if (state.messages.isEmpty()) {
                                // 问候 + 能力卡按自身内容高度排版，不再钉成整屏高度、也不再随视口居中。
                                // 之前用 fillParentMaxHeight 撑满可视区再居中并上移 10%：
                                // 视口高度要等测量完成才知道，首帧与稳态的偏移量不同，欢迎页会先出现再跳一下；
                                // 而且小屏 / 窄高比 / 大字号设备上内容会比可视区高，居中会把上下两端裁掉。
                                // 现在与 miuix 主题保持一致：内容多高就多高，列表自身滚动兜底。
                                item(key = "welcome") {
                                    AiWelcomeMaterial(
                                        suggestions = state.suggestions,
                                        onSuggestion = { text ->
                                            actions.onInputChange(text)
                                            // 发送前先收起键盘，保证滚动定位效果
                                            keyboardController?.hide()
                                            actions.onSend()
                                        },
                                        onRefresh = actions.onRefreshSuggestions,
                                    )
                                }
                            }
                            itemsIndexed(
                                timeline,
                                key = { _, entry -> entry.key },
                                contentType = { _, entry -> if (entry is AiTimelineEntry.Turn) "turn" else "single" },
                            ) { index, entry ->
                                // 置顶的用户消息要量自身高度；最后一条消息要能补足一屏空白，
                                // 空白放在消息自己的测量里，回复变短时列表才不会来回抖。
                                var itemModifier = Modifier.fillMaxWidth()
                                if (index == timeline.lastIndex) {
                                    itemModifier = itemModifier.aiChatAnchorMinHeight(anchorMinHeight)
                                }
                                if (entry.key == scrollAnchor.nodeKey) {
                                    itemModifier = itemModifier.aiChatAnchorMessage(scrollAnchor)
                                }
                                Column(modifier = itemModifier) {
                                    when (entry) {
                                    is AiTimelineEntry.Single -> {
                                        // 用户与错误消息仍是单个气泡，正文交给系统文本选择器。
                                        SelectionContainer(modifier = Modifier.fillMaxWidth()) {
                                            AiMessageBubbleMaterial(
                                                message = entry.message,
                                                config = state.config,
                                                rootGrantedForRequest = state.rootGrantedForRequest,
                                                onNavigate = actions.onNavigate,
                                                onCapabilityChange = actions.onSetCapability,
                                                onGrantRoot = actions.onGrantRoot,
                                                onRunCode = actions.onRunCode,
                                                onEditResend = actions.onEditResend,
                                                onDeleteMessage = actions.onDeleteMessage,
                                            )
                                        }
                                    }
                                    is AiTimelineEntry.Turn -> {
                                        val turn = remember(entry.messages) { buildAiTurnView(entry.messages) }
                                        AiTurnBlockMaterial(
                                            turn = turn,
                                            config = state.config,
                                            rootGrantedForRequest = state.rootGrantedForRequest,
                                            isLastAssistant = turn.finalAssistant?.id == lastAssistantId,
                                            contextWindow = contextWindow,
                                            // 等用户审批 / 回答提问时冻结思考与工具计时，几秒不动也不涨。
                                            paused = state.pendingApproval != null || state.pendingQuestion != null,
                                            onRegenerate = actions.onRegenerate,
                                            onShareMessage = actions.onShareMessage,
                                            onNavigate = actions.onNavigate,
                                            onCapabilityChange = actions.onSetCapability,
                                            onGrantRoot = actions.onGrantRoot,
                                            onRunCode = actions.onRunCode,
                                            // 只把与本轮 flashId 匹配的刷入状态传下去：否则任何一轮在刷模块，
                                            // 整个列表的每一轮都会拿到新对象、被判成参数变化而全部重绘。
                                            flashState = state.flashState?.takeIf { it.id == turn.flashId },
                                            flashSoftReboot = state.flashSoftReboot,
                                            flashCleanedIds = state.flashCleanedIds,
                                            onFlashAdopt = actions.onFlashAdopt,
                                            onFlashOpen = actions.onFlashOpen,
                                            onFlashReboot = actions.onFlashReboot,
                                            onFlashUninstall = actions.onFlashUninstall,
                                            onFlashAsk = actions.onFlashAsk,
                                            onFlashCancel = actions.onFlashCancel,
                                        )
                                    }
                                }
                                }
                            }
                            if (state.messages.isNotEmpty() && !state.isSending &&
                                (state.suggestions.isNotEmpty() || state.suggestionsLoading)
                            ) {
                                item(key = "followups") {
                                    AiFollowUpSuggestionsMaterial(
                                        suggestions = state.suggestions,
                                        loading = state.suggestionsLoading,
                                        onSuggestion = { text ->
                                            actions.onInputChange(text)
                                            // 发送前先收起键盘，保证滚动定位效果
                                            keyboardController?.hide()
                                            actions.onSend()
                                        },
                                        onRefresh = actions.onRefreshSuggestions,
                                    )
                                }
                            }
                            item(key = "bottom") {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }

            // 底部输入区：工具栏到输入框共享一层渐进模糊与连续渐变，输入框本体保持纯色悬浮材质。
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding(),
            ) {
                // 背景只随输入区本身伸缩；imePadding 留在外层，避免键盘弹起时把渐隐层一起拉高、导致快捷栏透出消息文字。
                Box(modifier = Modifier.fillMaxWidth()) {
                if (blurEnabled) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(top = 4.dp)
                            .progressiveTextureBlur(
                                backdrop = blurBackdrop,
                                shape = RoundedCornerShape(0.dp),
                                blurRadius = 22f,
                                gradient = ProgressiveBlur(
                                    angle = 270f,
                                    startFraction = 0f,
                                    endFraction = 1f,
                                    curve = 2.2f,
                                ),
                            ),
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.04f to topBarSurface.copy(alpha = 0.10f),
                                0.08f to topBarSurface.copy(alpha = 0.26f),
                                0.12f to topBarSurface.copy(alpha = 0.44f),
                                0.16f to topBarSurface.copy(alpha = 0.60f),
                                0.20f to topBarSurface.copy(alpha = 0.72f),
                                0.28f to topBarSurface.copy(alpha = 0.80f),
                                0.40f to topBarSurface.copy(alpha = 0.86f),
                                0.58f to topBarSurface.copy(alpha = 0.91f),
                                0.78f to topBarSurface.copy(alpha = 0.95f),
                                1.00f to topBarSurface.copy(alpha = 0.97f),
                                startY = bottomFadeStartPx,
                            ),
                        ),
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged {
                                // 键盘弹起时导航栏 inset 被 IME 顶掉，输入区实测高度会少 53px；
                                // 如果底部留白跟着缩小，列表会回缩，键盘收起后永久差一截贴不到底。
                                // 首次实测值替换估算值，之后留白只增不减，保证收起/展开键盘时列表可滚动范围稳定。
                                composerMeasuredPx = if (composerMeasuredPx == 0) {
                                    it.height
                                } else {
                                    maxOf(composerMeasuredPx, it.height)
                                }
                            },
                    ) {
                        AiComposerMaterial(
                            value = state.input,
                            isSending = state.isSending,
                            error = state.error,
                            onValueChange = actions.onInputChange,
                            onSend = actions.onSend,
                            onStop = actions.onStop,
                            pendingImages = state.pendingImages,
                            queuedMessages = state.queuedMessages,
                            queuePaused = state.queuePaused,
                            onAttachImage = actions.onAttachImage,
                            onRemoveImage = actions.onRemoveImage,
                            pendingFiles = state.pendingFiles,
                            onRemoveFile = actions.onRemoveFile,
                            onPlusClick = {
                                plusPage = AiPlusSheetPage.MAIN
                                showPlusSheet = true
                            },
                            onDismissError = actions.onDismissError,
                            onResumeQueue = actions.onResumeQueue,
                            onEditQueued = actions.onEditQueued,
                            onDeleteQueued = actions.onDeleteQueued,
                            config = state.config,
                            searchConfig = state.searchConfig,
                            onSelectModel = actions.onSelectModel,
                            onSetThinkingMode = actions.onSetThinkingMode,
                            onSetSearchEnabled = actions.onSetSearchEnabled,
                            onOpenSettings = actions.onOpenSettings,
                            question = state.pendingQuestion,
                            onAnswerQuestion = actions.onAnswerQuestion,
                        )
                    }
                }
                }
            }

            // 顶栏与助手设置页保持一致：Material 档固定使用紧凑 TopAppBar，不跟随玻璃档位与模糊开关。
            val titleText = if (sessionTitle.isEmpty()) {
                stringResource(R.string.ai_chat_title)
            } else {
                sessionTitle
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topBarTotal),
            ) {
                TopAppBar(
                    title = {
                        val titleSize = aiTopBarTitleSize(titleText)
                        // 标题首行固定在单行标题的垂直位置；换行时第二行紧贴其下，不再整体居中留白。
                        val titleLineHeight = with(LocalDensity.current) { (titleSize * 1.2f).toDp() }
                        val titleTopPadding = ((64.dp - titleLineHeight) / 2f).coerceAtLeast(0.dp)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 64.dp)
                                .padding(top = titleTopPadding),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = titleSize,
                                    lineHeight = titleSize * 1.2f,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = { AiTopBarBackButton(onClick = actions.onBack) },
                    actions = {
                        IconButton(onClick = {
                            haptics.tap()
                            showSessions = true
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = stringResource(R.string.ai_sessions),
                            )
                        }
                        IconButton(onClick = { actions.onOpenSettings(null) }) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.ai_settings),
                            )
                        }
                    },
                    colors = aiExpressiveTopAppBarColors(
                        containerColor = topBarSurface,
                        scrolledContainerColor = topBarSurface,
                    ),
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
            }

            if (showJumpDown && state.messages.isNotEmpty()) {
                // 玻璃质感：底色再压亮一点，边框用白→描边的斜向渐变做出高光，
                // 在浅色与深色主题下都能看清按钮轮廓。
                val jumpSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                val jumpBorder = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.90f),
                        Color.White.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.40f),
                    ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = composerBottomPadding + 12.dp)
                        .dropShadow(
                            shape = CircleShape,
                            shadow = Shadow(
                                radius = if (blurEnabled) 12.dp else 5.dp,
                                spread = 0.dp,
                                offset = DpOffset(0.dp, 6.dp),
                                color = Color.Black,
                                alpha = if (blurEnabled) 0.15f else 0.10f,
                            ),
                        )
                        .then(
                            if (blurEnabled) {
                                Modifier.drawBackdrop(
                                    backdrop = blurBackdrop,
                                    shape = { CircleShape },
                                    effects = { blur(4.dp.toPx(), 4.dp.toPx()) },
                                    onDrawSurface = { drawRect(jumpSurface) },
                                )
                            } else {
                                Modifier.clip(CircleShape).background(jumpSurface)
                            },
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.03f),
                                ),
                            ),
                        )
                        .clickable {
                            haptics.tap()
                            scrollAnchor.resetToTail(animate = true)
                        }
                        .border(1.dp, jumpBorder, CircleShape)
                        .size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.ai_jump_bottom),
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (showPlusSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                // 点击外部只关闭弹层；系统返回由内容层逐级处理。
                showPlusSheet = false
                plusPage = AiPlusSheetPage.MAIN
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
            // 对齐 app 设置页：弹层用 surfaceContainer，内部卡片用 surfaceBright 拉开层次。
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { AiCompactSheetDragHandle() },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).offset(y = (-4).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (plusPage != AiPlusSheetPage.MAIN) {
                    IconButton(onClick = {
                        val previous = plusPage.previousPage()
                        if (previous == null) {
                            showPlusSheet = false
                        } else {
                            plusPage = previous
                        }
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.ai_ic_plus_back),
                            contentDescription = stringResource(R.string.ai_plus_back),
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(plusPage.titleRes()),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.size(48.dp))
            }
            AiPlusSheetMaterialContent(
                page = plusPage,
                servers = state.mcpServers,
                selectedIds = selectedMcpIds,
                onPageChange = { plusPage = it },
                onPickImage = {
                    actions.onPickImage()
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
                onPickFile = {
                    actions.onPickFile()
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
                onToggleMcp = actions.onToggleSessionMcp,
                onAddMcp = actions.onAddMcpServer,
                onDismiss = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
                imageInputSupport = imageInputSupport,
                imageInputChecking = imageInputChecking,
                onOpenSettings = {
                    actions.onOpenSettings(AiSettingsTarget.Mcp)
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
            )
        }
    }

    if (showSessions) {
        ModalBottomSheet(
            onDismissRequest = closeSessions,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            dragHandle = { AiCompactSheetDragHandle() },
        ) {
            DialogBackDispatcher(onBack = closeSessions) {
            // 会话少的时候 sheet 也别缩成薄薄一条：内容列最低给到半屏
            val minSheetHeight = LocalConfiguration.current.screenHeightDp.dp / 2
            // 底部留出系统手势条与一点空隙，否则最后一行会贴着屏幕底。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minSheetHeight)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            ) {
                // 搜索默认收起：标题行左上角一枚图标按钮，点开才展开成输入框，
                // 平时不让一整行输入框白占高度。
                var searchExpanded by remember { mutableStateOf(false) }
                val searchFocus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                if (searchExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth().offset(y = (-4).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = sessionQuery,
                            onValueChange = { sessionQuery = it },
                            singleLine = true,
                            modifier = Modifier.weight(1f).focusRequester(searchFocus),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            placeholder = { Text(stringResource(R.string.ai_session_search_placeholder)) },
                            shape = MaterialTheme.shapes.large,
                        )
                        IconButton(
                            onClick = {
                                haptics.tap()
                                keyboard?.hide()
                                searchExpanded = false
                                // 收起时连过滤条件一起清掉，否则列表被筛着也看不出原因
                                sessionQuery = ""
                            },
                            modifier = Modifier.padding(start = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.ai_cancel),
                            )
                        }
                    }
                    // 展开即聚焦，省掉一次「再点一下输入框」
                    LaunchedEffect(Unit) { searchFocus.requestFocus() }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = (-4).dp),
                    ) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                searchExpanded = true
                            },
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.ai_session_search_placeholder),
                            )
                        }
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.ai_sessions),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (state.sessions.isNotEmpty()) {
                                Badge(
                                    modifier = Modifier.padding(start = 8.dp),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ) {
                                    Text(state.sessions.size.toString())
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.messages.isNotEmpty()) {
                                // onClick 不是 @Composable 作用域，文案必须先在这里取出
                                val clearTitle = stringResource(R.string.ai_clear_history_title)
                                val clearMessage = stringResource(R.string.ai_clear_history_message)
                                val clearConfirm = stringResource(R.string.ai_clear_history_confirm)
                                TextButton(
                                    onClick = {
                                        clearHistoryDialog.showConfirm(
                                            title = clearTitle,
                                            content = clearMessage,
                                            confirm = clearConfirm,
                                        )
                                    },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                ) { Text(stringResource(R.string.ai_clear_history_action)) }
                            }
                            TextButton(
                                onClick = {
                                    actions.onNewSession()
                                    closeSessions()
                                },
                            ) { Text(stringResource(R.string.ai_new_chat)) }
                        }
                    }
                }
                // 标题本地子串过滤：不建索引、不匹配正文，只在当前会话列表里筛标题。
                val query = sessionQuery.trim()
                val filteredSessions = state.sessions.filter {
                    query.isEmpty() || it.title.contains(query, ignoreCase = true)
                }
                if (filteredSessions.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.ai_session_search_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(filteredSessions, key = { it.id }) { session ->
                            NavigationDrawerItem(
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = session.title.ifBlank { stringResource(R.string.ai_new_chat) },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        // 重命名图标：点它只打开输入框，不会顺带切进这个会话。
                                        IconButton(onClick = {
                                            haptics.tap()
                                            sessionToRename = session
                                        }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.ai_session_rename_title),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        // 删除图标单独占一块，点它不会顺带切进这个会话。
                                        IconButton(onClick = {
                                            haptics.tap()
                                            sessionToDelete = session
                                        }) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.ai_session_delete_title),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                },
                                selected = session.id == state.activeSessionId,
                                onClick = {
                                    haptics.select()
                                    actions.onSwitchSession(session.id)
                                    closeSessions()
                                },
                            )
                        }
                    }
                }
            }

            }
        }
    }

    sessionToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text(stringResource(R.string.ai_session_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.ai_session_delete_message,
                        target.title.ifBlank { stringResource(R.string.ai_new_chat) },
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        actions.onDeleteSession(target.id)
                        sessionToDelete = null
                        closeSessions()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.ai_delete_message_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    sessionToDelete = null
                }) {
                    Text(stringResource(R.string.ai_cancel))
                }
            },
        )
    }

    sessionToRename?.let { target ->
        var renameDraft by remember(target.id) { mutableStateOf(target.title) }
        val renameTrimmed = renameDraft.trim()
        val renameBlank = renameTrimmed.isEmpty()
        val renameTooLong = renameTrimmed.length > AI_SESSION_TITLE_MAX_LENGTH
        AlertDialog(
            onDismissRequest = { sessionToRename = null },
            title = { Text(stringResource(R.string.ai_session_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.ai_session_rename_hint)) },
                    isError = renameBlank || renameTooLong,
                    supportingText = {
                        when {
                            renameBlank -> Text(stringResource(R.string.ai_session_name_empty))
                            renameTooLong -> Text(stringResource(R.string.ai_session_name_too_long))
                            else -> Unit
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !renameBlank && !renameTooLong,
                    onClick = {
                        haptics.tap()
                        actions.onRenameSession(target.id, renameTrimmed)
                        sessionToRename = null
                    },
                ) { Text(stringResource(R.string.ai_session_rename_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    sessionToRename = null
                }) { Text(stringResource(R.string.ai_cancel)) }
            },
        )
    }

    state.pendingApproval?.let { pending ->
        AiApprovalDialogMaterial(
            pending = pending,
            onAllow = actions.onApprove,
            onAllowAlways = actions.onApproveAlways,
            onDeny = actions.onDeny,
        )
    }
}

@Composable
private fun AiFollowUpSuggestionsMaterial(
    suggestions: List<String>,
    loading: Boolean,
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ai_follow_up_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onRefresh,
                enabled = !loading,
                modifier = Modifier.size(32.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.ai_suggestions_refresh),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            suggestions.forEach { suggestion ->
                SuggestionChip(
                    onClick = { onSuggestion(suggestion) },
                    label = {
                        Text(
                            text = suggestion,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun AiSetupCardMaterial(
    enabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        // 单行紧凑卡片：提示文字占满剩余宽度，尾部跟「打开设置」，整体约 56dp 高。
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    if (enabled) R.string.ai_setup_required else R.string.ai_setup_disabled
                ),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.height(36.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
                // tertiaryContainer 上的 TextButton 默认用 primary，会变成浅色低对比；跟随容器内容色。
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
            ) {
                Text(
                    text = stringResource(R.string.ai_open_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun AiMessageBubbleMaterial(
    message: AiChatMessage,
    config: AiConfig,
    rootGrantedForRequest: Boolean,
    onNavigate: (AiNavigationTarget) -> Unit,
    onCapabilityChange: (AiCapability, Boolean) -> Unit,
    onGrantRoot: () -> Unit,
    onRunCode: (String) -> Unit,
    isLastAssistant: Boolean = false,
    isTurnFinal: Boolean = false,
    toolCount: Int = 0,
    contextWindow: Int = 0,
    onRegenerate: () -> Unit = {},
    onShareMessage: (String) -> Unit = {},
    onEditResend: (String, String) -> Unit = { _, _ -> },
    onDeleteMessage: (String) -> Unit = {},
) {
    val copy = rememberAiCopyText()
    val haptics = rememberAiHaptics()
    var pendingRiskCapability by remember { mutableStateOf<AiCapability?>(null) }
    var pendingRootGrant by remember { mutableStateOf(false) }
    val deleteDialog = rememberAiConfirmDialog(
        AiUiMode.Material,
        onConfirm = { onDeleteMessage(message.id) },
    )
    when (message.role) {
        AiMessageRole.USER -> {
            var editing by remember(message.id) { mutableStateOf(false) }
            // 气泡靠右，编辑/复制改成气泡下面一行的纯图标
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        if (message.content.isNotBlank()) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        SentImagesRow(images = message.images)
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            editing = true
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.ai_edit_message),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.tap()
                            copy(message.content)
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.ai_copy),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val deleteMessageTitle = stringResource(R.string.ai_delete_message_title)
                    val deleteMessageContent = stringResource(R.string.ai_delete_message_message)
                    val deleteMessageConfirm = stringResource(R.string.ai_delete_message_confirm)
                    IconButton(
                        onClick = {
                            haptics.tap()
                            deleteDialog.showConfirm(
                                title = deleteMessageTitle,
                                content = deleteMessageContent,
                                confirm = deleteMessageConfirm,
                            )
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.ai_delete_message_confirm),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (editing) {
                var draft by remember(message.id, editing) { mutableStateOf(message.content) }
                AlertDialog(
                    onDismissRequest = { editing = false },
                    title = { Text(stringResource(R.string.ai_edit_message)) },
                    text = {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            haptics.tap()
                            if (draft.isNotBlank()) {
                                editing = false
                                onEditResend(message.id, draft)
                            }
                        }) { Text(stringResource(R.string.ai_edit_send)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            haptics.tap()
                            editing = false
                        }) { Text(stringResource(R.string.ai_edit_cancel)) }
                    },
                )
            }
        }

        AiMessageRole.ASSISTANT -> {
            // 助手消息不使用气泡和头像：正文直接铺满可用宽度，把空间留给内容。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (message.reasoning.isNotBlank()) {
                    AiThinkingCardMaterial(
                        reasoning = message.reasoning,
                        reasoningMs = message.reasoningMs,
                        // 只有这条消息的思考还在生成时才滚动预览、显示转圈：
                        // message.streaming 是整条消息的流式状态，正文开始输出后思考已经结束。
                        streaming = message.streaming &&
                            message.startedAt > 0L &&
                            message.content.isBlank(),
                    )
                }
                if (message.content.isNotBlank()) {
                    AiMarkdownMaterial(
                        content = message.content,
                        allowCodeExecution = config.allowCodeExecution,
                        onRunCode = onRunCode,
                        streaming = message.streaming,
                    )
                }
                if (message.streaming && message.content.isBlank() && message.reasoning.isBlank()) {
                    AiSlowStatusTextMaterial()
                }
                if (message.stopped) {
                    Text(
                        text = stringResource(R.string.ai_generation_stopped),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // 操作图标与用量摘要共用一行：用量放在复制图标右侧，省掉单独一行。
                val showUsage = isTurnFinal && !message.streaming &&
                    (message.usage != null || message.stopped)
                if (!message.streaming && (message.content.isNotBlank() || showUsage)) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isLastAssistant && message.content.isNotBlank()) {
                            IconButton(
                                onClick = onRegenerate,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.ai_regenerate),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (message.content.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    copy(message.content)
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.ai_copy),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            // 只让回合最后一条可分享，避免分享中间态的半截回答。
                            if (isTurnFinal) {
                                IconButton(
                                    onClick = {
                                        haptics.tap()
                                        onShareMessage(message.id)
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = stringResource(R.string.ai_share),
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (showUsage) {
                            AiUsageLineMaterial(
                                message = message,
                                toolCount = toolCount,
                                contextWindow = contextWindow,
                                showContinue = message.stopped && isLastAssistant,
                                onContinue = onRegenerate,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        AiMessageRole.TOOL -> {
            // 生成中自动展开看执行过程，执行完自动折叠。
            var toolExpanded by remember(message.id) { mutableStateOf(message.streaming) }
            LaunchedEffect(message.streaming) {
                if (!message.streaming) toolExpanded = false
            }
            val bodyScroll = rememberScrollState()
            // 卡片圆角与点击态共用同一个 shape：水波纹会被裁到这个形状里，四角不会溢出卡片
            val cardShape = RoundedCornerShape(18.dp)
            Surface(
                shape = cardShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    // 上下 10dp、左右 14dp：配合表头最小高度，让卡片上下留白视觉一致
                    // animateContentSize：展开/收起时卡片高度平滑过渡，不靠插入空节点占位
                    // 整张卡片可点：点标题或卡片空白处都能展开/收起；clip 在 clickable 之前，水波纹按卡片圆角裁剪
                    modifier = Modifier
                        .animateContentSize(animationSpec = tween(durationMillis = 220))
                        .clip(cardShape)
                        .clickable {
                            haptics.tap()
                            toolExpanded = !toolExpanded
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        // 表头给个最小高度，纯图标按钮不会再把它顶开
                        modifier = Modifier.heightIn(min = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = message.toolName ?: stringResource(R.string.ai_tool),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        if (message.streaming) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                        }
                        Spacer(Modifier.weight(1f))
                        if (message.content.isNotBlank()) {
                            // 复制在左、展开/收在右：文字只留在 contentDescription 里
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    copy(message.content)
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.ai_copy),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            // 箭头用一个图标旋转 180° 表示展开/收起，切换时有旋转动画
                            val arrowRotation by animateFloatAsState(
                                targetValue = if (toolExpanded) 0f else 180f,
                                animationSpec = tween(durationMillis = 200),
                                label = "toolArrowRotation",
                            )
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    toolExpanded = !toolExpanded
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(
                                        if (toolExpanded) R.string.ai_tool_collapse else R.string.ai_tool_expand
                                    ),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(arrowRotation),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                    // 正文淡入：与 animateContentSize 的高度过渡同时进行，收起时直接消失由高度收缩承接
                    val contentAlpha by animateFloatAsState(
                        targetValue = if (toolExpanded) 1f else 0f,
                        animationSpec = tween(durationMillis = 200),
                        label = "toolContentAlpha",
                    )
                    if (toolExpanded) {
                        SelectionContainer {
                            Text(
                                text = linkifyAiText(message.content, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .alpha(contentAlpha)
                                    .padding(top = 2.dp)
                                    .heightIn(max = 260.dp)
                                    .consumeScrollAtEdge(bodyScroll)
                                    .verticalScroll(bodyScroll),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    val shotPaths = listOfNotNull(message.imagePath) + message.imagePaths
                    var previewIndex by remember(message.id) { mutableStateOf<Int?>(null) }
                    AiImageStrip(paths = shotPaths, onPreview = { previewIndex = it })
                    AiImagePreviewHost(paths = shotPaths, initialIndex = previewIndex, onDismiss = { previewIndex = null })
                    val navigation = message.navigation
                    if (navigation != null) {
                        Button(
                            onClick = {
                                navigation.settingsFocus?.let(AiSettingsFocus::request)
                                onNavigate(navigation)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    R.string.ai_go_to_page,
                                    message.navigationTitle.orEmpty(),
                                ),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    val capability = message.capability
                    if (capability != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.ai_capability_needed),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = stringResource(R.string.ai_capability_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(capability.labelRes()),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    AiExpressiveSwitch(
                                        checked = config.capabilityEnabled(capability),
                                        onCheckedChange = { enabled ->
                                            if (!enabled) {
                                                onCapabilityChange(capability, false)
                                            } else if (capability.riskKind() != null) {
                                                pendingRiskCapability = capability
                                            } else {
                                                onCapabilityChange(capability, true)
                                            }
                                        },
                                    )
                                }
                                if (capability == AiCapability.ROOT) {
                                    if (rootGrantedForRequest) {
                                        Text(
                                            text = stringResource(R.string.ai_root_granted_for_request),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    } else if (!config.allowRootAccess) {
                                        TextButton(onClick = { pendingRootGrant = true }) {
                                            Text(stringResource(R.string.ai_root_allow_once))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AiMessageRole.ERROR -> {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message.content,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    pendingRiskCapability?.let { capability ->
        val kind = capability.riskKind()
        if (kind != null) {
            AiRiskDialogMaterial(
                kind = kind,
                onConfirm = {
                    pendingRiskCapability = null
                    onCapabilityChange(capability, true)
                },
                onDismiss = { pendingRiskCapability = null },
            )
        }
    }

    if (pendingRootGrant) {
        AiRiskDialogMaterial(
            kind = AiRiskKind.ROOT,
            onConfirm = {
                pendingRootGrant = false
                onGrantRoot()
            },
            onDismiss = { pendingRootGrant = false },
        )
    }
}

/** 思考过程卡片：默认只占一行，生成中在标题行滚动最新内容，点击展开全文。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AiThinkingCardMaterial(
    reasoning: String,
    reasoningMs: Long,
    streaming: Boolean,
) {
    val haptics = rememberAiHaptics()
    var expanded by remember { mutableStateOf(false) }
    val preview = latestThoughtLine(reasoning)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.animateContentSize(animationSpec = tween(220))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.select()
                        expanded = !expanded
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (reasoningMs > 0) {
                        stringResource(R.string.ai_thought_for, formatDurationShort(reasoningMs))
                    } else {
                        stringResource(R.string.ai_thought_process)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!expanded && preview.isNotBlank()) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (streaming) {
                                    Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (streaming) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Text(
                    text = reasoning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                        // 思考过程只做「预览」，不抢正文空间；要看全可以点开滚动。
                        .heightIn(max = 96.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

/** 慢模型还没吐字时轮换的提示文案，避免界面看起来卡死。 */
@Composable
internal fun AiSlowStatusTextMaterial() {
    val statuses = listOf(
        R.string.ai_slow_status_1,
        R.string.ai_slow_status_2,
        R.string.ai_slow_status_3,
        R.string.ai_slow_status_4,
        R.string.ai_slow_status_5,
        R.string.ai_slow_status_6,
    )
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(2400)
            index = (index + 1) % statuses.size
        }
    }
    AnimatedContent(
        targetState = index,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "slowStatus",
    ) { current ->
        Text(
            text = stringResource(statuses[current]),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 气泡下方的用量摘要；点击弹出完整用量卡。 */
@Composable
internal fun AiUsageLineMaterial(
    message: AiChatMessage,
    toolCount: Int,
    contextWindow: Int,
    showContinue: Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usage = message.usage
    val haptics = rememberAiHaptics()
    var expanded by remember { mutableStateOf(false) }
    // 速度只算真正在吐字的那段：首字之前的排队、建环境不算进 tok/s。
    val streamMs = (message.generationMs - message.firstTokenMs).coerceAtLeast(0L)
    val speedUsage = message.roundUsage ?: usage
    val speed = if (speedUsage != null && streamMs > 0) {
        (speedUsage.outputTokens * 1000L / streamMs).toInt()
    } else {
        0
    }
    val summary = buildList {
        if (toolCount > 0) add("$toolCount ${stringResource(R.string.ai_usage_steps)}")
        if (usage != null) {
            add(stringResource(R.string.ai_usage_tokens, formatCompactTokens(usage.totalTokens)))
        }
        if (speed > 0) add(stringResource(R.string.ai_usage_tokens_per_sec, speed.toString()))
    }.joinToString(" · ")
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (summary.isNotBlank()) Box {
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        haptics.tap()
                        expanded = true
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(320.dp),
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 10.dp,
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.ai_usage_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (usage?.contextParts != null) {
                            Text(
                                text = stringResource(R.string.ai_usage_estimated),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (usage != null) {
                        val contextTokens = usage.contextInputTokens.takeIf { it > 0 }
                            ?: usage.inputTokens
                        val contextPercent = if (contextWindow > 0) {
                            (contextTokens * 100 / contextWindow).coerceIn(0, 999)
                        } else {
                            0
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.ai_usage_context),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (contextWindow > 0) {
                                    stringResource(
                                        R.string.ai_usage_context_percent,
                                        formatCompactTokens(contextTokens),
                                        formatCompactTokens(contextWindow),
                                        contextPercent,
                                    )
                                } else {
                                    stringResource(
                                        R.string.ai_usage_context_unknown,
                                        formatCompactTokens(contextTokens),
                                        stringResource(R.string.ai_usage_window_unknown),
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (contextPercent >= 90) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        val partColors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.secondary,
                            MaterialTheme.colorScheme.error,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        )
                        val parts = usage.contextParts?.takeIf { it.total > 0 }
                            ?.scaledTo(contextTokens)
                        if (parts != null) {
                            AiContextPartsBar(
                                parts = parts,
                                contextWindow = contextWindow,
                                colors = partColors,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            val legend = listOf(
                                Triple(parts.system, partColors[0], R.string.ai_usage_context_system),
                                Triple(parts.tools, partColors[1], R.string.ai_usage_context_tools),
                                Triple(parts.history, partColors[2], R.string.ai_usage_context_history),
                                Triple(parts.toolResults, partColors[3], R.string.ai_usage_context_tool_results),
                                Triple(parts.user, partColors[4], R.string.ai_usage_context_user),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                legend.forEach { (tokens, color, labelRes) ->
                                    if (tokens > 0) {
                                        AiUsageLegendMaterial(color, stringResource(labelRes), tokens)
                                    }
                                }
                            }
                        } else {
                            AiContextUsageBar(
                                inputTokens = usage.inputTokens,
                                cachedTokens = usage.cachedTokens,
                                outputTokens = usage.outputTokens,
                                contextWindow = contextWindow,
                                cachedColor = MaterialTheme.colorScheme.primary,
                                inputColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                outputColor = MaterialTheme.colorScheme.tertiary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            val uncachedInput =
                                (usage.inputTokens - usage.cachedTokens).coerceAtLeast(0)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                if (usage.cachedTokens > 0) {
                                    AiUsageLegendMaterial(
                                        MaterialTheme.colorScheme.primary,
                                        stringResource(R.string.ai_usage_cached),
                                        usage.cachedTokens,
                                    )
                                }
                                if (uncachedInput > 0) {
                                    AiUsageLegendMaterial(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        stringResource(R.string.ai_usage_input),
                                        uncachedInput,
                                    )
                                }
                                if (usage.outputTokens > 0) {
                                    AiUsageLegendMaterial(
                                        MaterialTheme.colorScheme.tertiary,
                                        stringResource(R.string.ai_usage_output),
                                        usage.outputTokens,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_steps,
                            toolCount.toString(),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_total_input,
                            formatCompactTokens(usage.inputTokens),
                        )
                        val cachePercent = if (usage.inputTokens > 0) {
                            (usage.cachedTokens * 100 / usage.inputTokens).coerceIn(0, 100)
                        } else {
                            0
                        }
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_cache_hit,
                            stringResource(
                                R.string.ai_usage_cache_hit_value,
                                cachePercent,
                                formatCompactTokens(usage.cachedTokens),
                            ),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_output,
                            formatCompactTokens(usage.outputTokens),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_speed,
                            stringResource(R.string.ai_usage_tokens_per_sec, speed.toString()),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_ttft,
                            if (message.firstTokenMs > 0) {
                                formatDurationShort(message.firstTokenMs)
                            } else {
                                "—"
                            },
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_generation,
                            if (streamMs > 0) {
                                formatDurationShort(streamMs)
                            } else {
                                "—"
                            },
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_duration,
                            if (message.generationMs > 0) {
                                formatDurationShort(message.generationMs)
                            } else {
                                "—"
                            },
                        )
                    }
                }
            }
        }
        if (showContinue) {
            TextButton(onClick = onContinue) {
                Text(stringResource(R.string.ai_continue_generation))
            }
        }
    }
}

@Composable
private fun AiUsageLegendMaterial(color: Color, label: String, tokens: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, CircleShape),
        )
        Text(
            text = stringResource(R.string.ai_usage_legend, label, formatCompactTokens(tokens)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AiUsageDetailRowMaterial(labelRes: Int, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AiCapabilityCards(
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    generation: Int = 0,
) {
    // 三套预置候选：即使没配模型，「换一批」也能真的换内容，不依赖网络。
    val pages = listOf(
        listOf(
            Triple(R.string.ai_home_card_device, R.string.ai_home_card_device_prompt, "\uD83D\uDCF1"),
            Triple(R.string.ai_home_card_troubleshoot, R.string.ai_home_card_troubleshoot_prompt, "\uD83D\uDD0D"),
            Triple(R.string.ai_home_card_module_pick, R.string.ai_home_card_module_pick_prompt, "\uD83E\uDDE9"),
            Triple(R.string.ai_home_card_cleanup, R.string.ai_home_card_cleanup_prompt, "\uD83D\uDCBE"),
        ),
        listOf(
            Triple(R.string.ai_cap_status, R.string.ai_suggestion_status2, "\uD83D\uDCCA"),
            Triple(R.string.ai_cap_troubleshoot, R.string.ai_suggestion_troubleshoot2, "\uD83E\uDDE9"),
            Triple(R.string.ai_cap_lkm, R.string.ai_suggestion_lkm, "\u2699\uFE0F"),
            Triple(R.string.ai_cap_modules2, R.string.ai_suggestion_modules2, "\uD83D\uDCE6"),
        ),
        listOf(
            Triple(R.string.ai_cap_clean, R.string.ai_suggestion_cleanup2, "\uD83E\uDDF9"),
            Triple(R.string.ai_cap_detect, R.string.ai_suggestion_detect, "\uD83D\uDEE1\uFE0F"),
            Triple(R.string.ai_cap_backup, R.string.ai_suggestion_backup, "\uD83D\uDCBE"),
            Triple(R.string.ai_cap_beginner, R.string.ai_suggestion_beginner, "\uD83C\uDF31"),
        ),
    )

    // 两列错落排列：左列「高+矮」，右列「矮+高」。
    // 滚动容器里高度无界，卡片用 weight 会塌成 0，所以用 heightIn(min) 给不同起跳高度，长文案再自己撑开。
    AnimatedContent(
        targetState = generation,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -it / 8 })
        },
        label = "capability-cards",
        modifier = modifier.fillMaxWidth(),
    ) { gen ->
        // 卡片必须跟着 AnimatedContent 的入参重算，否则两页内容一样、动画等于没做。
        val cards = pages[gen.mod(pages.size)].map { (title, prompt, emoji) ->
            Triple(stringResource(title), stringResource(prompt), emoji)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiCapabilityCard(cards[0], onSuggestion, Modifier.heightIn(min = 116.dp))
                AiCapabilityCard(cards[2], onSuggestion, Modifier.heightIn(min = 92.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiCapabilityCard(cards[1], onSuggestion, Modifier.heightIn(min = 96.dp))
                AiCapabilityCard(cards[3], onSuggestion, Modifier.heightIn(min = 112.dp))
            }
        }
    }
}

@Composable
private fun AiCapabilityCard(
    card: Triple<String, String, String>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, prompt, emoji) = card
    Card(
        onClick = { onSuggestion(prompt) },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = emoji, fontSize = 22.sp)
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = prompt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                // 不再截断：卡片高度由文案撑开，短文案也不会显得空。
            )
        }
    }
}

@Composable
private fun AiWelcomeMaterial(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 每次「换一批」都递增，即使模型不可用、候选集来自本地预置，也有轮换动画。
    var generation by remember { mutableIntStateOf(0) }
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        // 标题、说明、卡片、换一批按层级拉开间距，避免全部挤在一起。
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            // 标题+小字整体上移一点，视觉重心更靠上。
            modifier = Modifier.offset(y = (-6).dp),
        ) {
            AiAvatarImage(size = 40.dp)
            Text(
                text = stringResource(R.string.ai_welcome_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(
            text = stringResource(R.string.ai_welcome_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .offset(y = (-6).dp),
        )
        AiCapabilityCards(
            onSuggestion = onSuggestion,
            modifier = Modifier.padding(horizontal = 8.dp),
            generation = generation,
        )
        // 胶囊按钮比裸 TextButton 更像一个可点的动作，也不再单独占很宽的空白。
        FilledTonalButton(
            onClick = {
                generation++
                onRefresh()
            },
            modifier = Modifier.height(38.dp),
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.ai_suggestions_refresh),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun AiComposerMaterial(
    config: AiConfig,
    searchConfig: AiSearchConfig,
    onSelectModel: (String) -> Unit,
    onSetThinkingMode: (AiThinkingMode) -> Unit,
    onSetSearchEnabled: (Boolean) -> Unit,
    onOpenSettings: (AiSettingsTarget) -> Unit,
    value: String,
    isSending: Boolean,
    error: String?,
    pendingImages: List<AiImage>,
    pendingFiles: List<AiFileAttachment>,
    queuedMessages: List<AiQueuedMessage>,
    queuePaused: Boolean,
    onAttachImage: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onRemoveFile: (Int) -> Unit,
    onPlusClick: () -> Unit,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onResumeQueue: () -> Unit,
    onEditQueued: (String, String) -> Unit,
    onDeleteQueued: (String) -> Unit,
    onDismissError: () -> Unit,
    question: AiUserQuestion?,
    onAnswerQuestion: (String?) -> Unit,
) {
    var showFullScreen by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    // 记录正文实际行数：只有超过一行时才把全屏图标放右下角，单行仍在本行右对齐。
    var inputLineCount by remember { mutableStateOf(1) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // 生成中：停止键始终保留，不会被发送键顶替；输入框有内容时，停止（红）与发送（入队）并列。
    val hasInput = value.isNotBlank() || pendingImages.isNotEmpty() || pendingFiles.isNotEmpty()
    val showStop = isSending
    val showSend = !isSending || hasInput
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 提问卡属于输入区的一部分：放在输入框正上方，由这一列排版撑开高度，
        // 既不会浮在列表顶部遮住正文，也不会和列表的滚动手势抢事件。
        question?.let {
            AiQuestionPanelMaterial(question = it, onAnswer = onAnswerQuestion)
        }
        AnimatedVisibility(visible = error != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = error.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_close),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        if (queuedMessages.isNotEmpty()) {
            AiQueuedMessagesPanelMaterial(
                messages = queuedMessages,
                paused = queuePaused,
                onResume = onResumeQueue,
                onEdit = onEditQueued,
                onDelete = onDeleteQueued,
            )
        }
        PendingImagesRow(images = pendingImages, onRemove = onRemoveImage)
        PendingFilesRow(files = pendingFiles, onRemove = onRemoveFile)
        // 快捷条与输入框包成一组，间距只有 3dp：快捷条紧贴输入框，不再被 8dp 撑开。
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // 快捷控制条：当前模型、推理强度、联网搜索，都直接改配置不跳设置页。
            AiComposerQuickBarMaterial(
                config = config,
                search = searchConfig,
                onSelectModel = onSelectModel,
                onSetThinkingMode = onSetThinkingMode,
                onSetSearchEnabled = onSetSearchEnabled,
                onOpenSettings = onOpenSettings,
            )
            val inputShape = RoundedCornerShape(28.dp)
            // 输入框本体是纯色悬浮材质，只有背后的浮层做渐隐/模糊，材质本身不参与渐变。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .dropShadow(
                        shape = inputShape,
                        shadow = Shadow(
                            radius = 14.dp,
                            spread = 0.dp,
                            offset = DpOffset(0.dp, 7.dp),
                            color = Color.Black,
                            alpha = 0.16f,
                        ),
                    )
                    .clip(inputShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                    IconButton(
                        onClick = onPlusClick,
                    ) {
                        // 加号用 headlineMedium(28sp) 撑起来：22sp 时在 48dp 按钮里显得又小又飘，
                        // 28sp 刚好填住按钮视觉重心，但没有大到抢输入框的注意力。
                        val addAttachmentDescription = stringResource(R.string.ai_add_attachment)
                        Text(
                            text = "+",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics {
                                contentDescription = addAttachmentDescription
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                // 暗色主题下不能把底色向白色混太多，否则会变成浅灰底配白字，正文难读。
                                // 亮色保持原来的柔和白，暗色只用极轻的提亮，维持深色输入框。
                                lerp(
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                    Color.White,
                                    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.06f else 0.45f,
                                ),
                            )
                            .border(
                                width = if (inputFocused) 1.5.dp else 1.dp,
                                color = if (inputFocused) {
                                    lerp(MaterialTheme.colorScheme.primary, Color.White, 0.22f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.10f)
                                },
                                shape = RoundedCornerShape(22.dp),
                            ),
                    ) {
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            onTextLayout = { inputLineCount = it.lineCount },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 5,
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 16.dp,
                                            // 单行时图标与正文同一行，右侧要给图标让位；多行时图标在底部带里，正文可用满宽。
                                            end = if (inputFocused && inputLineCount <= 1) 42.dp else 16.dp,
                                            top = 10.dp,
                                            // 多行时才在底部留出图标带；单行不需要额外高度。
                                            bottom = if (inputFocused && inputLineCount > 1) 32.dp else 10.dp,
                                        ),
                                ) {
                                    if (value.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.ai_chat_input_hint),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                        )
                        if (inputFocused) {
                            // 单行时垂直居中在本行右侧；多行时才贴到最后一行右下角。
                            IconButton(
                                onClick = { showFullScreen = true },
                                modifier = Modifier
                                    .align(
                                        if (inputLineCount <= 1) Alignment.CenterEnd else Alignment.BottomEnd,
                                    )
                                    // 单行时图标视觉右边距要等于正文左边距：按钮内 6dp、图标路径再内缩 2.25dp，
                                    // 所以按钮外留 8dp（8 + 6 + 2.25 ≈ 16dp）；单行上下也不留额外间距。
                                    // 多行仍贴右下角，保留 4dp 底部间距。
                                    .padding(
                                        end = if (inputLineCount <= 1) 8.dp else 4.dp,
                                        bottom = if (inputLineCount <= 1) 0.dp else 4.dp,
                                    )
                                    .size(30.dp),
                            ) {
                                AiExpandInputIcon(
                                    contentDescription = stringResource(R.string.ai_input_fullscreen),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (showStop) {
                        FilledIconButton(
                            onClick = onStop,
                            modifier = Modifier.padding(6.dp).size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.ai_stop),
                            )
                        }
                    }
                    if (showSend) {
                        FilledIconButton(
                            onClick = {
                                // 发送前先收起键盘，避免输入法遮住刚置顶的用户消息
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                onSend()
                            },
                            enabled = hasInput,
                            modifier = Modifier.padding(6.dp).size(48.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.ai_send),
                            )
                        }
                    }
                }
        }
    }
    if (showFullScreen) {
        AiFullScreenInputDialogMaterial(
            value = value,
            onValueChange = onValueChange,
            onDismiss = { showFullScreen = false },
        )
    }
}

@Composable
private fun AiFullScreenInputDialogMaterial(
    value: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f)
                    .imePadding(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.ai_input_fullscreen_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.ai_done))
                        }
                    }
                    OutlinedTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .focusRequester(focusRequester),
                        placeholder = { Text(stringResource(R.string.ai_chat_input_hint)) },
                        shape = RoundedCornerShape(20.dp),
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

@Composable
private fun AiApprovalDialogMaterial(
    pending: AiPendingApproval,
    onAllow: () -> Unit,
    onAllowAlways: () -> Unit,
    onDeny: () -> Unit,
) {
    // run_shell 这类 allowRemember=false 的请求必须每一发都真人确认：
    // 「本次请求始终允许」对它们不展示，也不生效。
    val canRemember = pending.request.allowRemember
    var alwaysAllow by remember(pending.request) { mutableStateOf(false) }
    val haptics = rememberAiHaptics()
    AiExpressiveDialog(
        onDismissRequest = onDeny,
        title = { Text(stringResource(R.string.ai_approval_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(pending.request.title, style = MaterialTheme.typography.bodyLarge)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                ) {
                    SelectionContainer {
                        Text(
                            text = pending.request.detail,
                            modifier = Modifier
                                .padding(12.dp)
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                if (canRemember) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = alwaysAllow,
                            onCheckedChange = {
                                haptics.tap()
                                alwaysAllow = it
                            },
                        )
                        Text(
                            text = stringResource(R.string.ai_approval_always),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (canRemember && alwaysAllow) onAllowAlways() else onAllow() },
            ) {
                Text(stringResource(R.string.ai_approval_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDeny) { Text(stringResource(R.string.ai_approval_deny)) }
        },
    )
}

@Composable
internal fun AiDisclaimerDialogMaterial(
    onAccept: () -> Unit,
    onExit: () -> Unit,
) {
    var checked by remember { mutableStateOf(false) }
    val haptics = rememberAiHaptics()
    AiExpressiveDialog(
        onDismissRequest = onExit,
        title = { Text(stringResource(R.string.ai_disclaimer_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.ai_disclaimer_body),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            haptics.tap()
                            checked = it
                        },
                    )
                    Text(
                        text = stringResource(R.string.ai_disclaimer_check),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                haptics.tap()
                onAccept()
            }, enabled = checked) {
                Text(stringResource(R.string.ai_disclaimer_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                haptics.tap()
                onExit()
            }) {
                Text(stringResource(R.string.ai_disclaimer_exit))
            }
        },
    )
}

@Composable
internal fun AiRiskDialogMaterial(
    kind: AiRiskKind,
    phrase: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var checked by remember(kind, phrase) { mutableStateOf(false) }
    var phraseInput by remember(kind, phrase) { mutableStateOf("") }
    val haptics = rememberAiHaptics()
    val phraseMatches = phrase == null || phraseInput.trim().equals(phrase, ignoreCase = true)
    AiExpressiveDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_risk_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(kind.bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                )
                if (phrase != null) {
                    OutlinedTextField(
                        value = phraseInput,
                        onValueChange = { phraseInput = it.take(32) },
                        label = { Text(stringResource(R.string.ai_advanced_phrase)) },
                        placeholder = { Text(stringResource(R.string.ai_advanced_phrase_hint)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            haptics.tap()
                            checked = it
                        },
                    )
                    Text(
                        text = stringResource(R.string.ai_risk_check),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                haptics.tap()
                onConfirm()
            }, enabled = checked && phraseMatches) {
                Text(stringResource(R.string.ai_risk_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                haptics.tap()
                onDismiss()
            }) {
                Text(stringResource(R.string.ai_risk_cancel))
            }
        },
    )
}
