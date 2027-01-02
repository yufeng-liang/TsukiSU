package com.sukisu.ultra.ai

import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed

import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.navigationevent.NavigationEventInfo
import androidx.activity.compose.BackHandler
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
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
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.zIndex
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
// 引擎入口已收敛到 AiBackdrop.kt，本文件不再直接 import miuix blur 包。
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.destructiveTextButtonColors
import com.sukisu.ultra.ui.screen.modulerepo.annotateDisclaimer
import com.sukisu.ultra.ui.theme.isInDarkTheme
import java.io.File
import com.sukisu.ultra.ui.util.stableStatusBars
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

/**
 * Material3 主题的 AI 聊天页。
 */
@Composable
fun AiChatMaterial(
    state: AiChatUiState,
    actions: AiChatActions,
    imageInputSupport: AiImageInputSupport = AiImageInputSupport.Unknown,
    imageInputChecking: Boolean = false,
) {
    // 冷启动直接落在会话末尾：先组合顶部再 scrollToItem 会先渲染一屏旧消息，
    // 长会话进入时既闪一下又白做一次布局。这里按首帧的 item 结构算好末项下标。
    val timeline = remember(state.messages, state.contextSummary, state.contextSummaryTurns) {
        buildAiChatTimeline(state.messages, state.contextSummary, state.contextSummaryTurns)
    }
    // 当前模型上下文窗口提前算在页面顶层：圆环、加号上下文页、自动压缩设置与 composer 都要用。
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
    LaunchedEffect(contextWindow) {
        actions.onUpdateContextWindow(contextWindow)
    }
    val contextCompressionSettings = remember(state.config) { state.config.contextCompressionSettings() }
    val totalTurns = remember(state.messages, state.contextSummaryTurns) {
        countPersistedTurns(state.messages)
    }
    val contextSheetState = AiContextSheetState(
        usage = state.contextUsage,
        contextWindow = contextWindow,
        totalTurns = totalTurns,
        summary = state.contextSummary,
        summaryTurns = state.contextSummaryTurns,
        autoCompressEnabled = contextCompressionSettings.enabled,
        autoCompressThreshold = contextCompressionSettings.threshold,
        isCompressing = state.isCompressing,
        isSending = state.isSending,
        historyEnabled = state.config.keepHistory,
    )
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
    // 按会话 key：切会话后上一个会话的「刚发过送」残留状态不能误触发新会话的结束触感。
    var wasSending by remember(state.activeSessionId) { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    var plusPage by remember { mutableStateOf(AiPlusSheetPage.MAIN) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showEditSummaryDialog by remember { mutableStateOf(false) }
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
    // 清空所有会话：入口在会话弹窗标题右侧的删除图标，先弹破坏性确认，确认后才走 onClearAllSessions。
    val clearAllSessionsDialog = rememberAiConfirmDialog(
        AiUiMode.Material,
        onConfirm = {
            actions.onClearAllSessions()
            closeSessions()
        },
    )
    val clearContextSummaryDialog = rememberAiConfirmDialog(
        AiUiMode.Material,
        onConfirm = { actions.onClearContextSummary() },
    )
    val clearContextTitle = stringResource(R.string.ai_context_clear_title)
    val clearContextMessage = stringResource(R.string.ai_context_clear_message)
    val clearContextConfirm = stringResource(R.string.ai_context_clear_confirm)
    val clearContextSummary = {
        clearContextSummaryDialog.showConfirm(
            title = clearContextTitle,
            content = clearContextMessage,
            confirm = clearContextConfirm,
        )
    }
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
    val pinTailOnStreamTick = remember(listState, scrollAnchor) {
        { scrollAnchor.pinTailNow(listState) }
    }
    // 只在消息结构变化（新增消息、工具出图/出卡等）时由页面层补贴一次贴底；
    // 正文（含流式代码块、表格等 Markdown 块）由渲染文档换新时同帧贴底，展开的思考过程由思考区自己贴底，
    // 不跟着 50ms 一次的消息内容刷新重复触发整表重测。
    val streamingLayoutKey = remember(state.messages) { state.messages.aiStreamingLayoutKey() }
    LaunchedEffect(streamingLayoutKey, state.isSending) {
        if (state.isSending) scrollAnchor.pinTailNow(listState)
    }
    // 刷入脚本卡在「等音量键」时是阻塞态：用户不按键就永远不往下走，所以要保证提示在眼前。
    // 但只在用户本来就在底部时跟过去：他正上滑读日志时把视图硬拽回末尾，比没提示更让人恼火。
    // 不在底部时靠卡片高亮、通知与「回到底部」按钮兜住。
    LaunchedEffect(state.flashState?.awaitingKey) {
        if (state.flashState?.awaitingKey == true && scrollAnchor.atBottom) scrollAnchor.resetToTail()
    }

    // 真的还能往下滚时才显示「回到底部」按钮。
    // canScrollForward 只在真实可滚动余量 > 0 时为 true，首屏放得下就为 false。
    // 显示判断（canScrollForward + atBottom）放到 AiJumpDownGate 自己的组合作用域里读：
    // 用户开始上滑、滑回底部都会翻转这两个状态，在页面顶层读会让整页（含 LazyColumn）跟着重组一次。
    val canScrollForward = remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }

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
    val blurBackdrop = aiRememberLayerBackdrop(backgroundColor = topBarSurface)
    val topBarInset = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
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
        WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding()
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
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurEnabled) Modifier.aiLayerBackdrop(blurBackdrop) else Modifier),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(topBarSurface),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        val lastAssistantId = remember(state.messages) {
                            state.messages.lastOrNull { it.role == AiMessageRole.ASSISTANT }?.id
                        }
                        // 重启后错误卡片不落盘，最后只剩一条没有回复的用户消息；
                        // 仅当真正空闲时给这一条加轻量提示，发送中/等待回复中不显示。
                        val lastUnansweredUserMessageId = remember(state.messages, state.isSending) {
                            if (state.isSending) {
                                null
                            } else {
                                state.messages.lastOrNull()
                                    ?.takeIf { it.role == AiMessageRole.USER }
                                    ?.id
                            }
                        }
                        CompositionLocalProvider(LocalAiChatTailPinner provides pinTailOnStreamTick) {
                        LazyColumn(
                            state = listState,
                            // 固定顶栏不透明，列表视口整体下移，避免消息顶部被顶栏硬切。
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topBarTotal + 8.dp)
                                // 让列表视口避开键盘；键盘高度变化由 ImeLazyListAutoScroller 按差值补滚，
                                // 末尾/置顶的回复才会露在输入区上方而不是被键盘盖住。
                                .imePadding()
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
                                        cards = state.starterCards,
                                        page = state.starterPage,
                                        loading = state.starterCardsLoading,
                                        onSuggestion = { text ->
                                            actions.onInputChange(text)
                                            // 发送前先收起键盘，保证滚动定位效果
                                            keyboardController?.hide()
                                            actions.onSend()
                                        },
                                        onRefresh = actions.onRefreshStarters,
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
                                    itemModifier = itemModifier.aiChatAnchorMinHeight(anchorMinHeight, scrollAnchor)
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
                                                showNoReplyHint = entry.message.id == lastUnansweredUserMessageId,
                                                onEditResend = actions.onEditResend,
                                                editingMessageId = state.editingMessageId,
                                                editingText = state.editingText,
                                                onStartEditMessage = actions.onStartEditMessage,
                                                onUpdateEditingText = actions.onUpdateEditingText,
                                                onCancelEditMessage = actions.onCancelEditMessage,
                                                onDeleteMessage = actions.onDeleteMessage,
                                                onRetryError = actions.onRetryError,
                                                onDismissErrorMessage = actions.onDismissErrorMessage,
                                                onErrorAction = actions.onErrorAction,
                                            )
                                        }
                                    }
                                    is AiTimelineEntry.Summary -> {
                                        AiContextSummaryCardMaterial(
                                            text = entry.text,
                                            coveredTurns = entry.coveredTurns,
                                            totalTurns = totalTurns,
                                            canRecompress = state.config.keepHistory &&
                                                totalTurns > entry.coveredTurns &&
                                                !state.isSending && !state.isCompressing,
                                            canMutate = !state.isSending && !state.isCompressing,
                                            onEdit = { showEditSummaryDialog = true },
                                            onRecompress = { showCompressDialog = true },
                                            onClear = clearContextSummary,
                                        )
                                    }
                                    is AiTimelineEntry.Turn -> {
                                        val turn = rememberAiTurnView(entry.messages)
                                        AiTurnBlockMaterial(
                                            turn = turn,
                                            config = state.config,
                                            rootGrantedForRequest = state.rootGrantedForRequest,
                                            isLastAssistant = turn.finalAssistant?.id == lastAssistantId,
                                            contextWindow = contextWindow,
                                            // 等用户审批 / 回答提问 / 打开权限卡片上的开关时冻结思考与工具计时，几秒不动也不涨。
                                            paused = state.pendingApproval != null ||
                                                state.pendingQuestion != null ||
                                                state.pendingCapability != null,
                                            onRegenerate = actions.onRegenerate,
                                            onShareMessage = actions.onShareMessage,
                                            onShareImages = actions.onShareImages,
                                            onNavigate = actions.onNavigate,
                                            onCapabilityChange = actions.onSetCapability,
                                            onGrantRoot = actions.onGrantRoot,
                                            onDeclineCapability = actions.onDeclineCapability,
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
            }

            // 底部输入区：工具栏到输入框共享一层渐进模糊与连续渐变，输入框本体保持纯色悬浮材质。
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    // 输入区始终压在「回到底部」按钮之上；即使键盘动画中位置短暂重合，也不会盖住发送键。
                    .zIndex(1f),
            ) {
                // 背景只随输入区本身伸缩；imePadding 留在外层，避免键盘弹起时把渐隐层一起拉高、导致快捷栏透出消息文字。
                Box(modifier = Modifier.fillMaxWidth()) {
                if (blurEnabled) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(top = 4.dp)
                            .aiProgressiveTextureBlur(
                                backdrop = blurBackdrop,
                                shape = RoundedCornerShape(0.dp),
                                blurRadius = 22f,
                                gradient = aiProgressiveBlur(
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
                            isCompressing = state.isCompressing,
                            contextUsage = state.contextUsage,
                            contextWindow = contextWindow,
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
                            onRetryError = actions.onRetryError,
                            onDismissErrorMessage = actions.onDismissErrorMessage,
                            onClearAllErrors = actions.onClearAllErrors,
                            onErrorAction = actions.onErrorAction,
                            errorMessageCount = state.messages.count { it.role == AiMessageRole.ERROR },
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
                            questionSubmitting = state.questionSubmitting,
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
                        if (hasRunningBackgroundTask(state.flashState)) {
                            IconButton(onClick = { actions.onOpenBackgroundTasks() }) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = stringResource(R.string.ai_background_tasks),
                                )
                            }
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
                    windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
            }

            AiJumpDownGate(
                enabled = state.messages.isNotEmpty(),
                canScrollForward = canScrollForward,
                scrollAnchor = scrollAnchor,
            ) {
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
                                Modifier.aiDrawBackdrop(
                                    backdrop = blurBackdrop,
                                    shape = { CircleShape },
                                    effects = { aiBlur(4.dp.toPx(), 4.dp.toPx()) },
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
                onPageChange = { next ->
                    plusPage = next
                    // 进入 MCP 页时刷新已启用服务器的工具清单，避免「已启用 N 个工具」读到空缓存。
                    if (next == AiPlusSheetPage.MCP) actions.onRefreshMcpServers()
                },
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
                modelSelected = activeModel != null,
                contextState = contextSheetState,
                onRequestCompress = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                    showCompressDialog = true
                },
                onCancelCompress = actions.onStop,
                onSetAutoCompress = actions.onSetAutoCompress,
                onEditSummary = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                    showEditSummaryDialog = true
                },
                onClearSummary = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                    clearContextSummary()
                },
            )
        }
    }

    if (showCompressDialog) {
        AiContextCompressDialogMaterial(
            state = contextSheetState,
            onDismiss = { showCompressDialog = false },
            onConfirm = { additionalPrompt, keepRecentTurns ->
                showCompressDialog = false
                actions.onCompressContext(additionalPrompt, keepRecentTurns)
            },
        )
    }
    if (showEditSummaryDialog) {
        AiContextEditSummaryDialogMaterial(
            initialText = state.contextSummary,
            onDismiss = { showEditSummaryDialog = false },
            onSave = { text ->
                showEditSummaryDialog = false
                actions.onUpdateContextSummary(text)
            },
        )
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
                    .stableNavigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            ) {
                // 搜索默认收起：标题行左上角一枚图标按钮，点开才展开成输入框，
                // 平时不让一整行输入框白占高度。
                // 折叠态（标题行）与展开态（搜索框）共用标题行的 48dp 高度，切换时只做淡入淡出，
                // 头部高度不变，下方会话列表不会跟着上下跳动；搜索框也按 48dp 定制成紧凑胶囊，
                // 不再用默认 56dp 的 OutlinedTextField。
                var searchExpanded by remember { mutableStateOf(false) }
                val searchFocus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                val headerHeight = 48.dp
                Box(modifier = Modifier.fillMaxWidth().height(headerHeight)) {
                RevealAnimatedVisibility(
                    visible = searchExpanded,
                    modifier = Modifier.align(Alignment.CenterStart),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(headerHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 与帮助搜索页保持同一套输入框样式：透明底 + 主色描边，不再用大块浅青填充。
                        Surface(
                            modifier = Modifier.weight(1f).height(headerHeight),
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (sessionQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.ai_session_search_placeholder),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = sessionQuery,
                                        onValueChange = { sessionQuery = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                                    )
                                }
                            }
                        }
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
                    }
                RevealAnimatedVisibility(
                    visible = !searchExpanded,
                    modifier = Modifier.align(Alignment.CenterStart),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(headerHeight),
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
                        // 清空所有会话的入口收在标题右侧（与搜索图标对称）；会话列表为空时不显示。
                        if (state.sessions.isNotEmpty()) {
                            val clearAllTitle = stringResource(R.string.ai_clear_all_sessions_title)
                            val clearAllMessage = stringResource(R.string.ai_clear_all_sessions_message)
                            val clearAllConfirm = stringResource(R.string.ai_clear_history_confirm)
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    clearAllSessionsDialog.showConfirm(
                                        title = clearAllTitle,
                                        content = clearAllMessage,
                                        confirm = clearAllConfirm,
                                    )
                                },
                                modifier = Modifier.align(Alignment.CenterEnd),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = stringResource(R.string.ai_clear_all_sessions_action),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
                // 头部固定 48dp 高，这里再留 12dp 呼吸间距；搜索展开/收起都不改变下方起始位置。
                Spacer(Modifier.height(12.dp))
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
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filteredSessions, key = { it.id }) { session ->
                            val active = session.id == state.activeSessionId
                            // 卡片底色对齐诊断与帮助页的白色卡片（surfaceBright），
                            // 图标用同款 secondaryContainer 圆角方块 + onSecondaryContainer 图标。
                            // 不用 NavigationDrawerItem：它的内容区自带 trailing 内边距，
                            // 会让行尾图标比头部「删除全部」图标更靠左。这里自己排布并把
                            // 行尾内边距设为 0，使编辑 / 删除图标与头部按钮右对齐。
                            Surface(
                                onClick = {
                                    haptics.select()
                                    actions.onSwitchSession(session.id)
                                    closeSessions()
                                },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceBright,
                                border = if (active) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 60.dp)
                                        .padding(start = 12.dp, end = 0.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = session.title.ifBlank { stringResource(R.string.ai_new_chat) },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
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
                            }
                        }
                    }
                }
                // 「新对话」独占整行、使用 primary 实心主按钮；清空入口已挪到标题右侧的删除图标。
                Button(
                    onClick = {
                        actions.onNewSession()
                        closeSessions()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ai_new_chat),
                        style = MaterialTheme.typography.labelLarge,
                    )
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
                    colors = destructiveTextButtonColors(),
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
                AppFloatingTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    // 原字段只有 placeholder，按统一规则转为浮动标签。
                    label = stringResource(R.string.ai_session_rename_hint),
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
    // 卡片用带色调的 surfaceContainerHigh 与页面底色拉开层次，避免提示条和背景融为一体。
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
            // 不覆盖颜色，沿用 TextButton 默认的 primary 主色样式。
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.height(36.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_open_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/**
 * 用户消息旁的轻量状态标记：上次请求失败/中断后重启，错误卡片不会落盘，
 * 用这枚不抢眼的小胶囊告诉用户「这条消息没有收到回复」。
 */
@Composable
private fun AiNoReplyHintMaterial(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f))
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        )
        Text(
            text = stringResource(R.string.ai_no_reply_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun AiMessageBubbleMaterial(
    message: AiChatMessage,
    showNoReplyHint: Boolean = false,
    onEditResend: (String, String) -> Unit = { _, _ -> },
    editingMessageId: String? = null,
    editingText: String = "",
    onStartEditMessage: (String, String) -> Unit = { _, _ -> },
    onUpdateEditingText: (String, String) -> Unit = { _, _ -> },
    onCancelEditMessage: () -> Unit = {},
    onDeleteMessage: (String) -> Unit = {},
    onRetryError: () -> Unit = {},
    onDismissErrorMessage: (String) -> Unit = {},
    onErrorAction: (AiErrorAction) -> Unit = {},
) {
    val copy = rememberAiCopyText()
    val haptics = rememberAiHaptics()
    val deleteDialog = rememberAiConfirmDialog(
        AiUiMode.Material,
        onConfirm = { onDeleteMessage(message.id) },
    )
    when (message.role) {
        AiMessageRole.USER -> {
            val editing = editingMessageId == message.id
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
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 附件排在消息文本上面：图片缩略图可点开大图，文件卡片点开走系统「打开方式」。
                        SentImagesRow(images = message.images)
                        SentFilesRow(files = message.files)
                        if (message.content.isNotBlank()) {
                            Text(
                                text = message.content,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showNoReplyHint) {
                        AiNoReplyHintMaterial(modifier = Modifier.padding(end = 6.dp))
                    }
                    IconButton(
                        onClick = {
                            haptics.tap()
                            onStartEditMessage(message.id, message.content)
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
                            contentDescription = deleteMessageTitle,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            if (editing) {
                AlertDialog(
                    onDismissRequest = { onCancelEditMessage() },
                    title = { Text(stringResource(R.string.ai_edit_message)) },
                    text = {
                        OutlinedTextField(
                            value = editingText,
                            onValueChange = { onUpdateEditingText(message.id, it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            haptics.tap()
                            if (editingText.isNotBlank()) {
                                onEditResend(message.id, editingText)
                            }
                        }) { Text(stringResource(R.string.ai_edit_send)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            haptics.tap()
                            onCancelEditMessage()
                        }) { Text(stringResource(R.string.ai_edit_cancel)) }
                    },
                )
            }
        }

        AiMessageRole.ERROR -> {
            AiInlineErrorCardMaterial(
                message = message.content,
                onCopy = { copy(message.content) },
                onRetry = if (message.retryable) {
                    { haptics.tap(); onRetryError() }
                } else {
                    null
                },
                onAction = { action -> haptics.tap(); onErrorAction(action) },
                onDismiss = { haptics.tap(); onDismissErrorMessage(message.id) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ASSISTANT / TOOL 走轮次块（AiTurnBlockMaterial），不会进这个气泡；
        // else 分支只是让 when 穷尽，避免将来时间线新增路由时静默丢消息。
        else -> Unit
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
    // 中转把整段内容攒批下发时，那段只有几十毫秒，ViewModel 会退回整轮耗时
    // （见 aiResolveRoundTiming），这里只管拿来算，不虚报。
    // 多轮工具调用时用整轮累计的「输出 ÷ 各轮吐字时长之和」，与卡里显示的「输出」对得上；
    // 旧历史没有 turnStreamMs，退回旧口径（最后一轮输出 ÷ 最后一轮生成耗时）。
    val hasTurnStream = message.turnStreamMs >= 0L
    val streamMs = if (hasTurnStream) {
        message.turnStreamMs
    } else {
        (message.generationMs - message.firstTokenMs).coerceAtLeast(0L)
    }
    val speedUsage = if (hasTurnStream) usage else (message.roundUsage ?: usage)
    val speed = aiDisplayTokenSpeed(
        outputTokens = speedUsage?.outputTokens ?: 0,
        streamMs = streamMs,
        fallbackMs = message.generationMs,
    )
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
                            aiContextPercent(contextTokens, contextWindow)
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
                        val partColors = AiUsageColors.Parts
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
                                cachedColor = AiUsageColors.Cached,
                                inputColor = AiUsageColors.UncachedInput,
                                outputColor = AiUsageColors.Output,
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
                                        AiUsageColors.Cached,
                                        stringResource(R.string.ai_usage_cached),
                                        usage.cachedTokens,
                                    )
                                }
                                if (uncachedInput > 0) {
                                    AiUsageLegendMaterial(
                                        AiUsageColors.UncachedInput,
                                        stringResource(R.string.ai_usage_input),
                                        uncachedInput,
                                    )
                                }
                                if (usage.outputTokens > 0) {
                                    AiUsageLegendMaterial(
                                        AiUsageColors.Output,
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
                            aiCacheHitPercent(usage.cachedTokens, usage.inputTokens)
                        } else {
                            0
                        }
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_cache_hit,
                            // 有些渠道（如经 MagPie 转发的 mclaw）的 usage 里完全没有缓存字段，
                            // 这时不是「命中率 0%」，而是根本没上报，单独显示避免误以为没命中。
                            if (usage.cacheHitKnown) {
                                stringResource(
                                    R.string.ai_usage_cache_hit_value,
                                    cachePercent,
                                    formatCompactTokens(usage.cachedTokens),
                                )
                            } else {
                                stringResource(R.string.ai_usage_unreported)
                            },
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_output,
                            formatCompactTokens(usage.outputTokens),
                        )
                        AiUsageDetailRowMaterial(
                            R.string.ai_usage_speed,
                            // 非流式响应没有「生成阶段」，速度为 0 时显示占位符，不写「0 tok/s」。
                            if (speed > 0) {
                                stringResource(R.string.ai_usage_tokens_per_sec, speed.toString())
                            } else {
                                "—"
                            },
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
    cards: List<AiStarterCard>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    page: Int = 0,
) {
    // 两列错落排列：左列「高+矮」，右列「矮+高」。
    // 滚动容器里高度无界，卡片用 weight 会塌成 0，所以用 heightIn(min) 给不同起跳高度，长文案再自己撑开。
    AnimatedContent(
        targetState = page to cards,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -it / 8 })
        },
        label = "capability-cards",
        modifier = modifier.fillMaxWidth(),
    ) { (shownPage, shown) ->
        val local = AiWelcomePrompts.pages[shownPage.mod(AiWelcomePrompts.pages.size)]
        val resolved = if (shown.isNotEmpty()) {
            shown
        } else {
            local.map {
                AiStarterCard(
                    title = stringResource(it.titleRes),
                    prompt = stringResource(it.promptRes),
                    emoji = it.icon.emoji,
                )
            }
        }
        if (resolved.size < 4) return@AnimatedContent
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiCapabilityCard(resolved[0], onSuggestion, Modifier.heightIn(min = 116.dp))
                AiCapabilityCard(resolved[2], onSuggestion, Modifier.heightIn(min = 92.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiCapabilityCard(resolved[1], onSuggestion, Modifier.heightIn(min = 96.dp))
                AiCapabilityCard(resolved[3], onSuggestion, Modifier.heightIn(min = 112.dp))
            }
        }
    }
}

@Composable
private fun AiCapabilityCard(
    card: AiStarterCard,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = { onSuggestion(card.prompt) },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = card.emoji, fontSize = 22.sp)
            Text(
                text = card.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = card.prompt,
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
    cards: List<AiStarterCard>,
    page: Int,
    loading: Boolean,
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 欢迎页头像与首页一致：动态背景 + Logo Blend 星星，进入页面播 5 秒；切后台或离开页面即复位。
    val ambientActive = rememberAmbientResumedActive()
    // 每点一次「换一批」page 自增，刷新图标顺势转一圈，让按钮本身有明确的点击反馈。
    val refreshRotation = remember { Animatable(0f) }
    LaunchedEffect(page) {
        if (page != 0) {
            refreshRotation.animateTo(
                targetValue = refreshRotation.value + 360f,
                animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
            )
        }
    }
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
            AiAvatarImage(size = 40.dp, ambient = true, ambientActive = ambientActive)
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
            cards = cards,
            onSuggestion = onSuggestion,
            modifier = Modifier.padding(horizontal = 8.dp),
            page = page,
        )
        // 胶囊按钮比裸 TextButton 更像一个可点的动作，也不再单独占很宽的空白。
        FilledTonalButton(
            onClick = onRefresh,
            enabled = !loading,
            modifier = Modifier.height(38.dp),
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.ai_suggestions_refresh),
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = refreshRotation.value },
                )
            }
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
    isCompressing: Boolean = false,
    contextUsage: AiContextUsage? = null,
    contextWindow: Int = 0,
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
    onRetryError: () -> Unit = {},
    onDismissErrorMessage: (String) -> Unit = {},
    onClearAllErrors: () -> Unit = {},
    onErrorAction: (AiErrorAction) -> Unit = {},
    errorMessageCount: Int = 0,
    question: AiUserQuestion?,
    questionSubmitting: Boolean = false,
    onAnswerQuestion: (AiQuestionAnswer?) -> Unit,
) {
    val copy = rememberAiCopyText()
    var showFullScreen by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // 生成中：停止键始终保留，不会被发送键顶替；输入框有内容时，停止（红）与发送（入队）并列。
    val hasInput = value.isNotBlank() || pendingImages.isNotEmpty() || pendingFiles.isNotEmpty()
    val showStop = isSending || isCompressing
    val showSend = !isSending || hasInput
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .stableNavigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 提问卡属于输入区的一部分：放在输入框正上方，由这一列排版撑开高度，
        // 既不会浮在列表顶部遮住正文，也不会和列表的滚动手势抢事件。
        question?.let {
            AiQuestionPanelMaterial(
                question = it,
                submitting = questionSubmitting,
                onSubmit = onAnswerQuestion,
            )
        }
        RevealAnimatedVisibility(visible = error != null) {
            error?.let { message ->
                AiErrorBannerMaterial(
                    message = message,
                    onCopy = { copy(message) },
                    onAction = { action ->
                        if (action.target == AiErrorRecoveryTarget.RETRY) onRetryError() else onErrorAction(action)
                    },
                    onDismiss = onDismissError,
                    onClearAll = if (errorMessageCount > 0) onClearAllErrors else null,
                )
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
        if (isCompressing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
                Text(
                    text = stringResource(R.string.ai_context_compressing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pendingImages.isNotEmpty() || pendingFiles.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = AiPendingAttachmentsMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PendingImagesRow(images = pendingImages, onRemove = onRemoveImage)
                PendingFilesRow(files = pendingFiles, onRemove = onRemoveFile)
            }
        }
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
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onPlusClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 加号用 headlineMedium(28sp) 撑起来：22sp 时在 48dp 按钮里显得又小又飘，
                        // 28sp 刚好填住按钮视觉重心，但没有大到抢输入框的注意力。
                        // 外圈常驻上下文用量圆环：按占用比例着色，无用量数据时显示灰色空环。
                        val plusPercent = if (contextUsage != null && contextWindow > 0) {
                            aiContextPercent(contextUsage.totalTokens, contextWindow)
                        } else {
                            null
                        }
                        val plusLevel = aiContextLevel(plusPercent)
                        val plusRingColor = aiContextLevelColorMaterial(plusLevel)
                        val plusFraction = if (plusPercent != null) {
                            (contextUsage!!.totalTokens.toFloat() / contextWindow).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val addAttachmentDescription = stringResource(R.string.ai_add_attachment)
                        val plusDescription = if (plusPercent != null) {
                            stringResource(R.string.ai_context_plus_desc, plusPercent)
                        } else {
                            addAttachmentDescription
                        }
                        // 圆环直径与输入框胶囊高度保持一致（44dp）；外层 48dp 仅作为触摸热区。
                        Box(
                            modifier = Modifier
                                .size(AiComposerFieldHeight)
                                .clearAndSetSemantics { contentDescription = plusDescription },
                            contentAlignment = Alignment.Center,
                        ) {
                            AiContextRing(
                                fraction = plusFraction,
                                color = if (plusPercent == null) {
                                    MaterialTheme.colorScheme.outlineVariant
                                } else {
                                    plusRingColor
                                },
                                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                                strokeWidth = 2.dp,
                                modifier = Modifier.matchParentSize(),
                            )
                            Icon(
                                painter = painterResource(R.drawable.ai_ic_plus_bold),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = AiComposerFieldHeight)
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
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val inputTextStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        // 单行形态右侧要给全屏图标让位（end 42dp），多行形态图标落在底部带（bottom 32dp）。
                        // 是否单行按“单行可用宽度”独立测量，不再用排版回调的 lineCount 反推内边距：
                        // 否则单词刚好卡在换行边界时，内边距与行数互相触发，整框逐帧闪烁。
                        val singleLineTextWidthPx = with(LocalDensity.current) {
                            (maxWidth - 16.dp - 42.dp).roundToPx().coerceAtLeast(0)
                        }
                        val fitsSingleLine = rememberAiInputFitsSingleLine(
                            text = value,
                            style = inputTextStyle,
                            singleLineTextWidthPx = singleLineTextWidthPx,
                        )
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused },
                            textStyle = inputTextStyle,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 5,
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 16.dp,
                                            // 单行时图标与正文同一行，右侧要给图标让位；多行时图标在底部带里，正文可用满宽。
                                            end = if (inputFocused && fitsSingleLine) 42.dp else 16.dp,
                                            top = 10.dp,
                                            // 多行时才在底部留出图标带；单行不需要额外高度。
                                            bottom = if (inputFocused && !fitsSingleLine) 32.dp else 10.dp,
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
                                        if (fitsSingleLine) Alignment.CenterEnd else Alignment.BottomEnd,
                                    )
                                    // 单行时图标视觉右边距要等于正文左边距：按钮内 6dp、图标路径再内缩 2.25dp，
                                    // 所以按钮外留 8dp（8 + 6 + 2.25 ≈ 16dp）；单行上下也不留额外间距。
                                    // 多行仍贴右下角，保留 4dp 底部间距。
                                    .padding(
                                        end = if (fitsSingleLine) 8.dp else 4.dp,
                                        bottom = if (fitsSingleLine) 0.dp else 4.dp,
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
                            // 与输入框高度一致，只保留左右间距，避免上下 padding 把整体撑高。
                            modifier = Modifier.padding(horizontal = 6.dp).size(AiComposerFieldHeight),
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
                            modifier = Modifier.padding(horizontal = 6.dp).size(AiComposerFieldHeight),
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
        DialogSystemBarAppearance(darkTheme = isInDarkTheme())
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(
                                value = alwaysAllow,
                                role = Role.Checkbox,
                                onValueChange = {
                                    haptics.tap()
                                    alwaysAllow = it
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = alwaysAllow,
                            onCheckedChange = null,
                        )
                        Text(
                            text = stringResource(R.string.ai_approval_always),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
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
    val scrollState = rememberScrollState()
    // 到底了才算读完；正文短到不需要滚动时 canScrollForward 一开始就是 false，视为已读完。
    val readToEnd by remember { derivedStateOf { !scrollState.canScrollForward } }
    val emphasis = SpanStyle(
        color = MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Bold,
    )
    AiExpressiveDialog(
        onDismissRequest = onExit,
        title = { Text(stringResource(R.string.ai_disclaimer_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 只有正文滚动；提示、勾选框与确认按钮固定在底部。
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(scrollState),
                    text = annotateDisclaimer(
                        stringResource(R.string.ai_disclaimer_body),
                        emphasis,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 这一行一直占位（读完时留空）：否则它消失的瞬间下面整块会往上跳一下。
                    Text(
                        text = if (readToEnd) "" else stringResource(R.string.module_repo_disclaimer_scroll_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    // 整行可点：勾选文字本身也是开关热区；滚到底之前禁用，避免没看完就打勾。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(
                                value = checked,
                                enabled = readToEnd,
                                role = Role.Checkbox,
                                onValueChange = {
                                    haptics.tap()
                                    checked = it
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            enabled = readToEnd,
                        )
                        Text(
                            text = stringResource(R.string.ai_disclaimer_check),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (readToEnd) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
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
                    AppFloatingTextField(
                        value = phraseInput,
                        onValueChange = { phraseInput = it.take(32) },
                        label = stringResource(R.string.ai_advanced_phrase),
                        singleLine = true,
                        supportingText = if (phraseInput.isEmpty()) {
                            { Text(stringResource(R.string.ai_advanced_phrase_hint)) }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = {
                                haptics.tap()
                                checked = it
                            },
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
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

/** 会话顶部的上下文检查点（早期对话摘要）：展示覆盖轮次/字数/估算 token，可展开、编辑、重新压缩、清除。 */
@Composable
private fun AiContextSummaryCardMaterial(
    text: String,
    coveredTurns: Int,
    totalTurns: Int,
    canRecompress: Boolean,
    canMutate: Boolean,
    onEdit: () -> Unit,
    onRecompress: () -> Unit,
    onClear: () -> Unit,
) {
    var expanded by remember(text) { mutableStateOf(false) }
    // 对齐同页「参考引用」卡片：surfaceBright 圆角卡片 + 右侧开合箭头 + 高度平滑过渡；
    // 列表本身已有左右 16dp 内容边距，这里不再叠加外层 padding。
    Card(
        onClick = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_context_summary_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.ai_context_summary_collapse
                        else R.string.ai_context_summary_expand,
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(
                    R.string.ai_context_checkpoint_meta,
                    coveredTurns,
                    totalTurns,
                    text.length,
                    formatCompactTokens(estimateTextTokens(text)),
                ),
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = text,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(
                    onClick = onEdit,
                    enabled = canMutate,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.ai_context_summary_edit),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onRecompress,
                    enabled = canRecompress,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.ai_context_summary_recompress),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onClear,
                    enabled = canMutate,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f),
                    colors = destructiveTextButtonColors(),
                ) {
                    Text(
                        text = stringResource(R.string.ai_context_summary_clear),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
