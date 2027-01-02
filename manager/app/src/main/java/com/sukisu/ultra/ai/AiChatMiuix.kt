package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.asPaddingValues
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.zIndex
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix
import com.sukisu.ultra.ui.component.miuix.miuixReadableCheckboxColors
import com.sukisu.ultra.ui.screen.modulerepo.annotateDisclaimer
import com.sukisu.ultra.ui.theme.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface




import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.io.File
import com.sukisu.ultra.ui.util.stableStatusBars
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableStatusBarsPadding
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

import com.sukisu.ultra.ui.component.miuix.MiuixBackButton
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
/** 风险确认短语的最大长度限制，与原 phraseInput.take(32) 行为一致。 */
private val PhraseInputTransformation = InputTransformation.maxLengthTrim(32)

@Composable
private fun AiChatFixedTitleRow(
    titleText: String,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .stableStatusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigationIcon()
        val titleSize = aiTopBarTitleSize(titleText)
        // 标题首行固定在单行标题的垂直位置；换行时第二行紧贴其下，不再整体居中留白。
        val titleLineHeight = with(LocalDensity.current) { (titleSize * 1.2f).toDp() }
        val titleTopPadding = ((64.dp - titleLineHeight) / 2f).coerceAtLeast(0.dp)
        Text(
            text = titleText,
            modifier = Modifier
                .weight(1f)
                .align(Alignment.Top)
                .padding(start = 8.dp, end = 8.dp, top = titleTopPadding),
            style = MiuixTheme.textStyles.title4.copy(
                fontSize = titleSize,
                lineHeight = titleSize * 1.2f,
                fontWeight = FontWeight.Bold,
            ),
            color = colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/**
 * 助手聊天页玻璃顶栏按钮：底板透明度跟随 [visibility]，图标本身始终满不透明。
 *
 * 官方 [GlassIconButton] 只有在 [GlassTopAppBar] 的槽位上下文里才会自动按顶栏滚动进度淡入；
 * 聊天页顶栏是固定自绘 Row，按钮不在槽位上下文里，所以打开「按钮背景随滚动淡入」时把官方
 * 底板关掉，改在内容下方画一层同材质、透明度由滚动进度驱动的玻璃底板；关闭开关或没有进度
 * 时直接使用官方按钮。
 */
@Composable
private fun AiGlassIconButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    visibility: (() -> Float)?,
    content: @Composable () -> Unit,
) {
    if (visibility == null) {
        GlassIconButton(onClick = onClick, backdrop = backdrop, content = content)
        return
    }
    val isDark = colorScheme.background.luminance() < 0.5f
    val buttonShape = remember { GlassShape(GlassTopAppBarDefaults.ButtonSize / 2) }
    Box(
        modifier = Modifier.size(GlassTopAppBarDefaults.ButtonSize),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = visibility().coerceIn(0f, 1f) }
                .glassPanel(
                    backdrop = backdrop,
                    shape = buttonShape,
                    style = GlassDefaults.style(isDark),
                    material = GlassTopAppBarDefaults.buttonMaterial(),
                    stroke = GlassTopAppBarDefaults.buttonStroke(),
                    shading = false,
                    fallback = Modifier.clip(buttonShape).background(GlassTopAppBarDefaults.buttonFill()),
                ),
        )
        GlassIconButton(
            onClick = onClick,
            backdrop = backdrop,
            surfaceAlpha = 0f,
            content = content,
        )
    }
}

/**
 * Miuix 主题的 AI 聊天页。
 */
@Composable
fun AiChatMiuix(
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
    // 完成触感标志按会话 key：上一会话停在发送态切到新会话时，残留的 true 不会在首帧误触一次。
    var wasSending by remember(state.activeSessionId) { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    var plusPage by remember { mutableStateOf(AiPlusSheetPage.MAIN) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showEditSummaryDialog by remember { mutableStateOf(false) }
    val enabledMcpIds = state.mcpServers.map { it.id }.toSet()
    val selectedMcpIds = effectiveSessionMcpIds(state.sessionMcpServerIds, enabledMcpIds)
    LaunchedEffect(state.isSending) {
        if (wasSending && !state.isSending) haptics.select()
        wasSending = state.isSending
    }
    // 同 Material 分支：AI 路由单独接 NavigationEvent，负责 sheet 逐级回退与页面关闭。
    // 注意根页面（没有问答卡、没有 + 面板）必须让处理器失效，否则它会先吞掉系统返回，
    // 宿主的 NavDisplay 收不到 predictive back，AOSP 的缩放/揭示动画就没了。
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
        AiUiMode.Miuix,
        onConfirm = {
            actions.onClearAllSessions()
            closeSessions()
        },
    )
    val clearContextSummaryDialog = rememberAiConfirmDialog(
        AiUiMode.Miuix,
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
    // 输入区高度：列表尾部留白与回到底部按钮位置按它动态计算。
    // 首帧 onSizeChanged 还没回调，先用估算值撑住留白；否则留白从 8dp 回填到真实高度时，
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

    // 真的还能往下滚时才显示「回到底部」按钮。
    // 旧判据「最后可见项 index < 总项数-1」会被列表末尾那个永远滚不进可视区的
    // bottom Spacer 骗到：欢迎页内容占满一屏时首屏就常驻一个点不动的下滑按钮。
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
    // 模糊总开关关掉、设备不支持 RenderEffect/RuntimeShader 时连采样一起跳过：
    // layerBackdrop 每帧都要重录整层内容，用户关掉开关就该彻底不付这笔 GPU 成本。
    val blurEnabled = isAiGlassEffectAvailable()
    val topBarSurface = colorScheme.surface
    val blurBackdrop = rememberLayerBackdrop(backgroundColor = topBarSurface)
    // 把聊天页自己的采样源登记给 ai 弹窗（会话历史、更多等），不然弹窗只能退回实底。
    AiPageBackdropRegistration(if (blurEnabled) blurBackdrop else null)
    val topBarInset = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    // 顶栏不再显示模型名，标题最多两行，行高扩到 64dp。
    val topBarContentBottom = topBarInset + 64.dp
    // 渐隐尾巴再收 3dp，尽量不压到正文首行。
    val topBarFadeTail = 12.dp
    val topBarTotal = topBarContentBottom + topBarFadeTail
    // 顶栏档位不同，实际高度也不同（官方玻璃栏、悬浮大标题栏都高于 64dp）。
    // 记录实测高度，列表顶部内边距按它和估算值取大，避免首条消息钻到标题下面。
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val measuredTopBarHeight = with(LocalDensity.current) { measuredTopBarHeightPx.toDp() }
    val listTopPadding = maxOf(topBarTotal, measuredTopBarHeight) + 8.dp
    // 顶栏档位与开关的分发和助手设置页保持一致：
    // 悬浮玻璃档用官方玻璃栏做背景，悬浮档只借用 app 注入的模糊背景带；
    // 标题统一由下面的 AiChatFixedTitleRow 自绘，才能复刻 e393dfa 的固定两行布局。
    val barBlurEnabled = blurEnabled
    val glassTopBar = LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass &&
        barBlurEnabled &&
        LocalAiProgressiveBlur.current
    // 和助手设置页一致：模糊总开关关掉后不再用胶囊悬浮栏，退回不透明标准栏；
    // 悬浮/悬浮玻璃档在模糊打开时仍走胶囊栏，渐进模糊关掉时同样退回胶囊栏。
    val floatingBarBackground = LocalAiFloatingBarBackground.current
    val floatingBarActive = barBlurEnabled && floatingBarBackground != null && (
        LocalAiTopBarMode.current == AiTopBarMode.Floating ||
            (LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass && !glassTopBar)
        )
    // 走标准实底栏时列表要整体下移，避免消息被顶栏硬切。
    val standardTopBar = !glassTopBar && !floatingBarActive
    AiAppScaffold(
        // The assistant is a full-screen tool page: never let the global
        // custom background show through here.
        containerColor = colorScheme.surface,
        topBar = {},
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurEnabled) Modifier.layerBackdrop(blurBackdrop) else Modifier),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface),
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
            // 发送后继续跟随到底：以前这里会把本轮提问强行顶到屏幕上方并关掉跟随，
            // 导致回复越长越看不见、右下角「回到底部」常驻。现在只在用户自己拖动时暂停跟随。

            CompositionLocalProvider(LocalAiChatTailPinner provides pinTailOnStreamTick) {
            LazyColumn(
                state = listState,
                // 与 Material 侧对齐：欢迎空态禁止拖动，避免空列表被拉出回弹；有消息后才允许滚动。
                userScrollEnabled = state.messages.isNotEmpty(),
                modifier = Modifier
                    .fillMaxSize()
                    // 与 Material 侧对齐：列表视口避开键盘，配合 ImeLazyListAutoScroller 按键盘差值补滚，
                    // 末尾内容和置顶回复不会被键盘盖住。
                    .imePadding()
                    .overScrollVertical()
                    .scrollEndHaptic()
                    .clearFocusOnPress(pageFocusManager)
                    // 标准档是不透明大标题栏，列表视口整体下移，避免消息从标题底下穿出被硬切；
                    // 玻璃/悬浮档仍是叠层顶栏，内容从栏下穿过才有模糊采样效果。
                    .then(
                        if (standardTopBar) {
                            Modifier.padding(top = listTopPadding)
                        } else {
                            Modifier
                        },
                    ),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = if (standardTopBar) 0.dp else listTopPadding,
                    bottom = composerBottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                overscrollEffect = null,
            ) {
                if (!state.config.isConfigured || !state.config.enabled) {
                    item(key = "setup") {
                        AiSetupCardMiuix(
                            enabled = state.config.enabled,
                            onOpenSettings = { actions.onOpenSettings(null) },
                        )
                    }
                }
                if (state.messages.isEmpty()) {
                    item(key = "welcome") {
                        AiWelcomeMiuix(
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
                                AiMessageBubbleMiuix(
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
                            AiContextSummaryCardMiuix(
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
                            AiTurnBlockMiuix(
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
                        AiFollowUpSuggestionsMiuix(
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
                item(key = "bottom") { Spacer(Modifier.height(4.dp)) }
            }
            }
        }
        }
        }

        // 底部输入区：工具栏到输入框共享一层渐进模糊与连续渐变，保证快捷栏文字可读；
        // 输入框自身保留半透明悬浮外观，不再单独 drawBackdrop，避免两层模糊叠在一起。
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
                            // 底部留白只增不减，避免键盘收起后列表永久差一截贴不到底。
                            // 首次实测值替换估算值，之后取最大值。
                            composerMeasuredPx = if (composerMeasuredPx == 0) {
                                it.height
                            } else {
                                maxOf(composerMeasuredPx, it.height)
                            }
                        },
                ) {
                    AiComposerMiuix(
                        value = state.input,
                        isSending = state.isSending,
                        isCompressing = state.isCompressing,
                        contextUsage = state.contextUsage,
                        contextWindow = contextWindow,
                        error = state.error,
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
                        onValueChange = actions.onInputChange,
                        onSend = actions.onSend,
                        onStop = actions.onStop,
                        onResumeQueue = actions.onResumeQueue,
                        onEditQueued = actions.onEditQueued,
                        onDeleteQueued = actions.onDeleteQueued,
                        onDismissError = actions.onDismissError,
                        onRetryError = actions.onRetryError,
                        onDismissErrorMessage = actions.onDismissErrorMessage,
                        onClearAllErrors = actions.onClearAllErrors,
                        onErrorAction = actions.onErrorAction,
                        errorMessageCount = state.messages.count { it.role == AiMessageRole.ERROR },
                        config = state.config,
                        searchConfig = state.searchConfig,
                        onSelectModel = actions.onSelectModel,
                        onSetThinkingMode = actions.onSetThinkingMode,
                        onSetSearchEnabled = actions.onSetSearchEnabled,
                        onOpenSettings = actions.onOpenSettings,
                        question = state.pendingQuestion,
                        questionSubmitting = state.questionSubmitting,
                        onAnswerQuestion = actions.onAnswerQuestion,
                        backdrop = if (blurEnabled) blurBackdrop else null,
                    )
                }
            }
            }
        }

        // 顶栏档位与开关的分发和助手设置页保持一致：
        // 玻璃档用官方玻璃栏做背景，悬浮档用 app 注入的模糊背景带，其余档实底；
        // 标题统一由 AiChatFixedTitleRow 自绘，保证位置固定、字号自适应且最多两行。
        val titleText = if (sessionTitle.isEmpty()) {
            stringResource(R.string.ai_chat_title)
        } else {
            sessionTitle
        }
        val glassPill = LocalAiFloatingPill.current
        // 聊天页顶栏是固定小标题，没有大标题折叠进度；用列表相对顶部的滚动距离驱动
        // 按钮底板淡入：静止在顶部时隐藏，滚动约 24dp 后底板完全显现，图标始终可见。
        val pillFadeEnabled = LocalAiTopBarPillFade.current
        val pillFadeRangePx = with(LocalDensity.current) { 24.dp.toPx() }
        val pillVisibility: (() -> Float)? = remember(listState, pillFadeEnabled, pillFadeRangePx) {
            if (!pillFadeEnabled) {
                null
            } else {
                {
                    if (listState.firstVisibleItemIndex > 0) {
                        1f
                    } else {
                        (listState.firstVisibleItemScrollOffset / pillFadeRangePx).coerceIn(0f, 1f)
                    }
                }
            }
        }
        val backButton: @Composable () -> Unit = {
            MiuixBackButton(
                onClick = {
                    haptics.tap()
                    actions.onBack()
                },
                tint = colorScheme.onBackground,
            )
        }
        val actionButtons: @Composable () -> Unit = {
            IconButton(onClick = {
                haptics.tap()
                showSessions = true
            }) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ListView),
                    contentDescription = stringResource(R.string.ai_sessions),
                    tint = colorScheme.onBackground,
                )
            }
            if (hasRunningBackgroundTask(state.flashState)) {
                IconButton(onClick = { actions.onOpenBackgroundTasks() }) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                        contentDescription = stringResource(R.string.ai_background_tasks),
                        tint = colorScheme.onBackground,
                    )
                }
            }
            IconButton(onClick = { actions.onOpenSettings(null) }) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                    contentDescription = stringResource(R.string.ai_settings),
                    tint = colorScheme.onBackground,
                )
            }
        }
        if (glassTopBar) {
            val glassBack: @Composable () -> Unit = {
                AiGlassIconButton(
                    onClick = {
                        haptics.tap()
                        actions.onBack()
                    },
                    backdrop = blurBackdrop,
                    visibility = pillVisibility,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronBackward, defaultSize = 28.dp),
                        contentDescription = stringResource(R.string.action_back),
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            // 官方 demo 的玻璃顶栏操作区：每颗操作一颗独立的 44dp 官方 GlassIconButton，
            // 图标 28dp、按钮间距 8dp，不再把多个普通 IconButton 塞进同一个玻璃胶囊。
            val glassActions: @Composable () -> Unit = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AiGlassIconButton(
                        onClick = {
                            haptics.tap()
                            showSessions = true
                        },
                        backdrop = blurBackdrop,
                        visibility = pillVisibility,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ListView, defaultSize = 28.dp),
                            contentDescription = stringResource(R.string.ai_sessions),
                            tint = colorScheme.onBackground,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    if (hasRunningBackgroundTask(state.flashState)) {
                        AiGlassIconButton(
                            onClick = { actions.onOpenBackgroundTasks() },
                            backdrop = blurBackdrop,
                            visibility = pillVisibility,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok, defaultSize = 28.dp),
                                contentDescription = stringResource(R.string.ai_background_tasks),
                                tint = colorScheme.onBackground,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    AiGlassIconButton(
                        onClick = { actions.onOpenSettings(null) },
                        backdrop = blurBackdrop,
                        visibility = pillVisibility,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune, defaultSize = 28.dp),
                            contentDescription = stringResource(R.string.ai_settings),
                            tint = colorScheme.onBackground,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            ) {
                // 官方玻璃栏只负责背景与渐进模糊；标题交给固定 Row，复刻 e393dfa 的两行布局。
                GlassTopAppBar(
                    title = titleText,
                    modifier = Modifier.fillMaxWidth(),
                    expandable = false,
                    progressiveBlur = true,
                    backdrop = blurBackdrop,
                    scrollBehavior = null,
                    titleAlpha = { 0f },
                )
                AiChatFixedTitleRow(
                    titleText = titleText,
                    navigationIcon = { glassBack() },
                    actions = { glassActions() },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        } else if (floatingBarActive) {
            val floatingBack: @Composable () -> Unit = {
                if (glassPill != null) glassPill(pillVisibility) { backButton() } else backButton()
            }
            val floatingActions: @Composable () -> Unit = {
                if (glassPill != null) {
                    glassPill(pillVisibility) {
                        Row(verticalAlignment = Alignment.CenterVertically) { actionButtons() }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) { actionButtons() }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            ) {
                floatingBarBackground?.invoke(blurBackdrop)
                AiChatFixedTitleRow(
                    titleText = titleText,
                    navigationIcon = { floatingBack() },
                    actions = { floatingActions() },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    // 标准档是不透明顶栏：显式铺底色，避免标题区透出下方滚动内容。
                    .background(topBarSurface)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            ) {
                AiChatFixedTitleRow(
                    titleText = titleText,
                    navigationIcon = { backButton() },
                    actions = { actionButtons() },
                )
            }
        }
        AiJumpDownGate(
            enabled = state.messages.isNotEmpty(),
            canScrollForward = canScrollForward,
            scrollAnchor = scrollAnchor,
        ) {
            if (LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass) {
                // 悬浮玻璃档：回到底部按钮交给官方玻璃 FAB，和页面里其它玻璃控件同一套材质。
                val glassDark = colorScheme.background.luminance() < 0.5f
                GlassFloatingActionButton(
                    onClick = {
                        haptics.tap()
                        scrollAnchor.resetToTail(animate = true)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = composerBottomPadding + 12.dp),
                    backdrop = if (blurEnabled) blurBackdrop else null,
                    size = 48.dp,
                    material = GlassMaterials.puredThinGlass(glassDark),
                    stroke = GlassEdgeStrokes.forTheme(glassDark),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.ai_jump_bottom),
                        modifier = Modifier.size(28.dp),
                        tint = colorScheme.onSurface,
                    )
                }
            } else {
            // 玻璃质感：底色再压亮一点，边框用白→描边的斜向渐变做出高光，
            // 在浅色与深色主题下都能看清按钮轮廓。
            val jumpSurface = colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            val jumpBorder = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.22f),
                    colorScheme.outline.copy(alpha = 0.40f),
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
                                effects = {
                                    blur(4.dp.toPx(), 4.dp.toPx())
                                },
                                onDrawSurface = {
                                    drawRect(jumpSurface)
                                },
                            )
                        } else {
                            Modifier
                                .clip(CircleShape)
                                .background(jumpSurface)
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
                    tint = colorScheme.onSurface,
                )
            }
            }
        }
        GlassBottomSheet(
            show = showPlusSheet,
            onDismissRequest = {
                // 外部点击/下拉直接关闭；系统返回由内容层 DialogBackDispatcher 按页逐级处理。
                showPlusSheet = false
                plusPage = AiPlusSheetPage.MAIN
            },
            // 只有「悬浮玻璃」档才给采样源；其它档位传 null，官方底部弹窗用不透明兜底。
            backdrop = if (blurEnabled && LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass) blurBackdrop else null,
            title = stringResource(plusPage.titleRes()),
            startAction = if (plusPage != AiPlusSheetPage.MAIN) {
                {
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
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else null,
        ) {
            AiPlusSheetMiuixContent(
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
                onDismiss = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
            )
        }
        }
    }

    // 两个弹窗常驻组合树，用 visible 驱动 show，关闭时才能播完 MIUIX 玻璃弹窗退场动画。
    AiContextCompressDialogMiuix(
        visible = showCompressDialog,
        state = contextSheetState,
        onDismiss = { showCompressDialog = false },
        onConfirm = { additionalPrompt, keepRecentTurns ->
            showCompressDialog = false
            actions.onCompressContext(additionalPrompt, keepRecentTurns)
        },
    )
    AiContextEditSummaryDialogMiuix(
        visible = showEditSummaryDialog,
        initialText = state.contextSummary,
        onDismiss = { showEditSummaryDialog = false },
        onSave = { text ->
            showEditSummaryDialog = false
            actions.onUpdateContextSummary(text)
        },
    )

    run {
        // 会话少的时候 sheet 也别缩成薄薄一条：内容列最低给到半屏
        // （OverlayDialog 的 modifier 作用在内容列上，撑高后整块表面跟着变高）
        val minSheetHeight = LocalConfiguration.current.screenHeightDp.dp / 2
        MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            modifier = Modifier.heightIn(min = minSheetHeight),
            show = showSessions,
            onDismissRequest = closeSessions,
            content = { closeSessions, dismissAfter ->
                // 搜索默认收起：标题行左上角一枚图标按钮，点开才展开成玻璃搜索框，
                // 平时不让一整行输入框白占高度。
                // 折叠态（标题行）与展开态（搜索框）共用标题行的 48dp 高度，切换时只做淡入淡出，
                // 头部高度不变，下方会话列表不会跟着上下跳动；搜索框用缩小内边距的紧凑样式
                // （默认 16dp 上下内边距会撑到约 56dp），刚好装进 48dp。
                var searchExpanded by remember { mutableStateOf(false) }
                val searchFocus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                val headerHeight = 48.dp
                // OverlayDialog 的 title 只接受字符串，无法内嵌徽章；这里自绘同等样式的
                // 居中标题行，并在标题右侧用 Badge 显示会话数量。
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
                        AiGlassTextFieldOrFallback(
                            value = sessionQuery,
                            onValueChange = { sessionQuery = it },
                            glass = true,
                            singleLine = true,
                            modifier = Modifier.weight(1f).focusRequester(searchFocus),
                            label = stringResource(R.string.ai_session_search_placeholder),
                            useLabelAsPlaceholder = true,
                            insideMargin = DpSize(16.dp, 10.dp),
                            leadingIcon = {
                                // miuix 的 leadingIcon 槽位本身不带内边距（图标直接贴在框线左端），
                                // 按官方 SearchBar 的常量自己补：起点 16dp、图标与文字之间 8dp
                                // （SearchBar.kt 的 LeadingIconStartPadding / LeadingIconEndPadding）。
                                // 尺寸显式钉住 20dp：与官方 SearchBar 默认前置图标（defaultSize = 20.dp）
                                // 以及本页折叠态的 20dp 搜索图标同口径；rememberSymbolPainter 默认按
                                // 24dp 画，不写会把图标撑大一圈。
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .padding(start = 16.dp, end = 8.dp)
                                        .size(20.dp),
                                )
                            },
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
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close),
                                contentDescription = stringResource(R.string.ai_cancel),
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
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
                    Box(modifier = Modifier.fillMaxWidth().height(headerHeight)) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                searchExpanded = true
                            },
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                contentDescription = stringResource(R.string.ai_session_search_placeholder),
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        val clearAllTitle = stringResource(R.string.ai_clear_all_sessions_title)
                        val clearAllMessage = stringResource(R.string.ai_clear_all_sessions_message)
                        val clearAllConfirm = stringResource(R.string.ai_clear_history_confirm)
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.ai_sessions),
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onBackground,
                            )
                            if (state.sessions.isNotEmpty()) {
                                Badge(
                                    modifier = Modifier.padding(start = 8.dp),
                                    containerColor = colorScheme.secondaryContainer,
                                    contentColor = colorScheme.onSecondaryContainer,
                                ) {
                                    Text(
                                        text = state.sessions.size.toString(),
                                        style = MiuixTheme.textStyles.footnote2,
                                    )
                                }
                            }
                        }
                        // 清空所有会话的入口收在标题右侧，与左侧搜索图标对称；
                        // 会话列表为空时不显示，避免对空表做无意义操作。
                        if (state.sessions.isNotEmpty()) {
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
                                    tint = colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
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
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    ) {
                        items(filteredSessions, key = { it.id }) { session ->
                            val active = session.id == state.activeSessionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .squircleSurface(
                                        color = if (active) colorScheme.secondaryContainer else Color.Transparent,
                                        cornerRadius = 12.dp,
                                    )
                                    .clickable {
                                        haptics.select()
                                        actions.onSwitchSession(session.id)
                                        closeSessions()
                                    }
                                    // 右侧不留行内边距：让编辑 / 删除图标与弹窗顶部右侧的
                                    // 「删除全部」图标共享同一条右对齐基线。
                                    .padding(start = 12.dp, top = 12.dp, end = 0.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = session.title.ifBlank { stringResource(R.string.ai_new_chat) },
                                    style = MiuixTheme.textStyles.body1,
                                    color = if (active) colorScheme.primary else colorScheme.onSurface,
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
                                        tint = colorScheme.onSurfaceVariantSummary,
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
                                        tint = colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                // 「新对话」独占整行；清空入口已挪到标题右侧的删除图标。
                TextButton(
                    text = stringResource(R.string.ai_new_chat),
                    onClick = {
                        actions.onNewSession()
                        closeSessions()
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
        )
    }

    var lastSessionToDelete by remember { mutableStateOf(sessionToDelete) }
    if (sessionToDelete != null) lastSessionToDelete = sessionToDelete
    lastSessionToDelete?.let { target ->
        MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = sessionToDelete != null,
            title = stringResource(R.string.ai_session_delete_title),
            onDismissRequest = { sessionToDelete = null },
            content = { dismiss, dismissAfter ->
                Text(
                    text = stringResource(
                        R.string.ai_session_delete_message,
                        target.title.ifBlank { stringResource(R.string.ai_new_chat) },
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.ai_cancel),
                        onClick = {
                            haptics.tap()
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_delete_message_confirm),
                        onClick = {
                            dismissAfter {
                                actions.onDeleteSession(target.id)
                                sessionToDelete = null
                                closeSessions()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = destructiveTextButtonColorsMiuix(),
                    )
                }
            },
        )
    }

    var lastSessionToRename by remember { mutableStateOf(sessionToRename) }
    if (sessionToRename != null) lastSessionToRename = sessionToRename
    lastSessionToRename?.let { target ->
        var renameDraft by remember(target.id) { mutableStateOf(target.title) }
        LaunchedEffect(sessionToRename, target.id) {
            if (sessionToRename != null) renameDraft = target.title
        }
        val renameTrimmed = renameDraft.trim()
        val renameBlank = renameTrimmed.isEmpty()
        val renameTooLong = renameTrimmed.length > AI_SESSION_TITLE_MAX_LENGTH
        MiuixAnimatedOverlayDialog(
            surface = aiGlassDialogSurface(),
            motion = aiGlassDialogMotion(),
            show = sessionToRename != null,
            title = stringResource(R.string.ai_session_rename_title),
            onDismissRequest = { sessionToRename = null },
            content = { dismiss, dismissAfter ->
                AiGlassTextFieldOrFallback(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.ai_session_rename_hint),
                    useLabelAsPlaceholder = true,
                )
                val renameError = when {
                    renameBlank -> stringResource(R.string.ai_session_name_empty)
                    renameTooLong -> stringResource(R.string.ai_session_name_too_long)
                    else -> null
                }
                if (renameError != null) {
                    Text(
                        text = renameError,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AiGlassDialogButtonOrFallback(
                        text = stringResource(R.string.ai_cancel),
                        onClick = {
                            haptics.tap()
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    )
                    AiGlassDialogButtonOrFallback(
                        text = stringResource(R.string.ai_session_rename_confirm),
                        enabled = !renameBlank && !renameTooLong,
                        onClick = {
                            haptics.tap()
                            actions.onRenameSession(target.id, renameTrimmed)
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    )
                }
            },
        )
    }

    var lastPendingApproval by remember { mutableStateOf(state.pendingApproval) }
    if (state.pendingApproval != null) lastPendingApproval = state.pendingApproval
    lastPendingApproval?.let { pending ->
        // run_shell 这类 allowRemember=false 的请求必须每一发都真人确认：
        // 「本次请求始终允许」对它们不展示，也不生效。
        val canRemember = pending.request.allowRemember
        var alwaysAllow by remember(pending.request) { mutableStateOf(false) }
        MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = state.pendingApproval != null,
            title = stringResource(R.string.ai_approval_title),
            onDismissRequest = actions.onDeny,
            content = { dismiss, dismissAfter ->
                Text(
                    text = pending.request.title,
                    style = MiuixTheme.textStyles.body1,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .squircleSurface(color = colorScheme.surfaceContainerHighest, cornerRadius = 12.dp)
                        .padding(12.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = pending.request.detail,
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MiuixTheme.textStyles.body2,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurface,
                        )
                    }
                }
                if (canRemember) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(cornerRadius = 10.dp)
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
                            colors = miuixReadableCheckboxColors(),
                        )
                        Text(
                            text = stringResource(R.string.ai_approval_always),
                            style = MiuixTheme.textStyles.body1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.ai_approval_deny),
                        onClick = dismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_approval_allow),
                        onClick = {
                            dismissAfter {
                                if (canRemember && alwaysAllow) actions.onApproveAlways else actions.onApprove()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            },
        )
    }
}

@Composable
private fun AiFollowUpSuggestionsMiuix(
    suggestions: List<String>,
    loading: Boolean,
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.ai_follow_up_title),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.size(32.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        size = 18.dp,
                        colors = ProgressIndicatorDefaults.progressIndicatorColors(
                            foregroundColor = colorScheme.onSurfaceVariantActions,
                            backgroundColor = Color.Transparent,
                        ),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.ai_suggestions_refresh),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariantActions,
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            suggestions.forEach { suggestion ->
                MiuixSuggestionChip(
                    text = suggestion,
                    onClick = { onSuggestion(suggestion) },
                )
            }
        }
    }
}

@Composable
private fun MiuixSuggestionChip(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .squircleSurface(color = colorScheme.secondaryContainer, cornerRadius = 18.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSecondaryContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AiSetupCardMiuix(
    enabled: Boolean,
    onOpenSettings: () -> Unit,
) {
    AiAppCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = colorScheme.tertiaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(
                    if (enabled) R.string.ai_setup_required else R.string.ai_setup_disabled
                ),
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onTertiaryContainer,
            )
            Button(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth(),
                // 主色按钮：横幅里唯一的动作，用 primary 才够显眼。
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(stringResource(R.string.ai_open_settings))
            }
        }
    }
}

/**
 * 用户消息旁的轻量状态标记：上次请求失败/中断后重启，错误卡片不会落盘，
 * 用这枚不抢眼的小胶囊告诉用户「这条消息没有收到回复」。
 */
@Composable
private fun AiNoReplyHintMiuix(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.82f))
            .border(0.5.dp, colorScheme.outline.copy(alpha = 0.18f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.78f),
        )
        Text(
            text = stringResource(R.string.ai_no_reply_hint),
            style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@Composable
private fun AiMessageBubbleMiuix(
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
        AiUiMode.Miuix,
        onConfirm = { onDeleteMessage(message.id) },
    )
    when (message.role) {
        AiMessageRole.USER -> {
            val editing = editingMessageId == message.id
            // 用户气泡：气泡在上，编辑/复制图标放在气泡下面一行（纯图标，无文字按钮）
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                Box(
                    modifier = Modifier
                        .squircleSurface(
                            color = colorScheme.primary,
                            topStart = 22.dp,
                            topEnd = 22.dp,
                            bottomStart = 22.dp,
                            bottomEnd = 8.dp,
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // 附件排在消息文本上面：图片缩略图可点开大图，文件卡片点开走系统「打开方式」。
                        SentImagesRowMiuix(images = message.images)
                        SentFilesRowMiuix(files = message.files)
                        if (message.content.isNotBlank()) {
                            Text(
                                text = message.content,
                                style = MiuixTheme.textStyles.body1,
                                color = colorScheme.onPrimary,
                            )
                        }
                    }
                }
                // 气泡下方一行操作：编辑、复制
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showNoReplyHint) {
                        AiNoReplyHintMiuix(modifier = Modifier.padding(end = 6.dp))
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
                            tint = colorScheme.onSurfaceVariantSummary,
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
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                            contentDescription = stringResource(R.string.ai_copy),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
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
                            tint = colorScheme.error,
                        )
                    }
                }
            }
            var hasShownEditing by remember(message.id) { mutableStateOf(false) }
            if (editing) hasShownEditing = true
            if (hasShownEditing) {
                val draftState = key(message.id, editing) { rememberTextFieldState(editingText) }
                LaunchedEffect(draftState.text) {
                    val current = draftState.text.toString()
                    if (current != editingText) onUpdateEditingText(message.id, current)
                }
                MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
                motion = aiGlassDialogMotion(),
                    show = editing,
                    title = stringResource(R.string.ai_edit_message),
                    onDismissRequest = { onCancelEditMessage() },
                    content = { onCancelEditMessage, dismissAfter ->
                        AiGlassTextFieldOrFallback(
                            glass = true,
                            state = draftState,
                            useLabelAsPlaceholder = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.ai_edit_cancel),
                                onClick = {
                                    haptics.tap()
                                    onCancelEditMessage()
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.ai_edit_send),
                                onClick = {
                                    haptics.tap()
                                    if (draftState.text.isNotBlank()) {
                                        dismissAfter { onEditResend(message.id, draftState.text.toString()) }
                                    }
                                },
                                enabled = draftState.text.isNotBlank(),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    },
                )
            }
        }

        AiMessageRole.ERROR -> {
            AiInlineErrorCardMiuix(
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

        // ASSISTANT / TOOL 走轮次块（AiTurnBlockMiuix），不会进这个气泡；
        // else 分支只是让 when 穷尽，避免将来时间线新增路由时静默丢消息。
        else -> Unit
    }
}

@Composable
private fun AiCapabilityCardsMiuix(
    cards: List<AiStarterCard>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    page: Int = 0,
) {
    AnimatedContent(
        targetState = page to cards,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -it / 8 })
        },
        label = "capability-cards-miuix",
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
        if (resolved.isEmpty()) return@AnimatedContent
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 2,
        ) {
            resolved.forEach { card ->
                AiAppCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onSuggestion(card.prompt) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = card.emoji, style = MiuixTheme.textStyles.title3)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = card.title,
                                style = MiuixTheme.textStyles.body1,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                // 说明文案不再限行：卡片高度由文字撑开，宁可多一点纵向空间也不留省略号。
                                text = card.prompt,
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiWelcomeMiuix(
    cards: List<AiStarterCard>,
    page: Int,
    loading: Boolean,
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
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
        // 欢迎页要在一屏内放下（含未配置横幅），因此纵向留白与间距都收紧。
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AiAvatarImage(size = 48.dp, ambient = true, ambientActive = ambientActive)
        Text(
            text = stringResource(R.string.ai_welcome_title),
            style = MiuixTheme.textStyles.title2,
            textAlign = TextAlign.Center,
            // 标题+小字整体上移一点，视觉重心更靠上。
            modifier = Modifier.offset(y = (-6).dp),
        )
        Text(
            text = stringResource(R.string.ai_welcome_body),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .offset(y = (-6).dp),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        // 建议 chip 与能力卡重复（卡上已有同样的问题入口），只留能力卡 + 换一批。
        AiCapabilityCardsMiuix(
            cards = cards,
            onSuggestion = onSuggestion,
            modifier = Modifier.padding(horizontal = 16.dp),
            page = page,
        )
        Button(
            onClick = onRefresh,
            enabled = !loading,
            colors = ButtonDefaults.buttonColors(),
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    size = 16.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = colorScheme.onSecondaryVariant,
                        backgroundColor = Color.Transparent,
                    ),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.ai_suggestions_refresh),
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = refreshRotation.value },
                    tint = colorScheme.onSecondaryVariant,
                )
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.ai_suggestions_refresh),
                style = MiuixTheme.textStyles.button,
            )
        }
    }
}


/** 慢模型还没吐字时轮换的提示文案。 */
@Composable
internal fun AiSlowStatusTextMiuix() {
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
        label = "slowStatusMiuix",
    ) { current ->
        Text(
            text = stringResource(statuses[current]),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 气泡下方的用量摘要；点击弹出完整用量卡。 */
@Composable
internal fun AiUsageLineMiuix(
    message: AiChatMessage,
    toolCount: Int,
    contextWindow: Int,
    showContinue: Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usage = message.usage
    val haptics = rememberAiHaptics()
    var showUsage by remember { mutableStateOf(false) }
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
        if (summary.isNotBlank()) Text(
            text = summary,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier
                .squircleClip(cornerRadius = 6.dp)
                .clickable {
                    haptics.tap()
                    showUsage = true
                }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (showContinue) {
            TextButton(
                text = stringResource(R.string.ai_continue_generation),
                onClick = onContinue,
            )
        }
    }
    run {
        MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = showUsage,
            title = null,
            onDismissRequest = { showUsage = false },
            content = { dismiss, dismissAfter ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.ai_usage_title),
                            style = MiuixTheme.textStyles.title4,
                            modifier = Modifier.weight(1f),
                        )
                        if (usage?.contextParts != null) {
                            Text(
                                text = stringResource(R.string.ai_usage_estimated),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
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
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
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
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (contextPercent >= 90) colorScheme.error
                                else colorScheme.onSurfaceVariantSummary,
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
                                trackColor = colorScheme.surfaceContainerHighest,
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
                                        AiUsageLegendMiuix(color, stringResource(labelRes), tokens)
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
                                trackColor = colorScheme.surfaceContainerHighest,
                            )
                            val uncachedInput =
                                (usage.inputTokens - usage.cachedTokens).coerceAtLeast(0)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                if (usage.cachedTokens > 0) {
                                    AiUsageLegendMiuix(
                                        AiUsageColors.Cached,
                                        stringResource(R.string.ai_usage_cached),
                                        usage.cachedTokens,
                                    )
                                }
                                if (uncachedInput > 0) {
                                    AiUsageLegendMiuix(
                                        AiUsageColors.UncachedInput,
                                        stringResource(R.string.ai_usage_input),
                                        uncachedInput,
                                    )
                                }
                                if (usage.outputTokens > 0) {
                                    AiUsageLegendMiuix(
                                        AiUsageColors.Output,
                                        stringResource(R.string.ai_usage_output),
                                        usage.outputTokens,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_steps,
                            toolCount.toString(),
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_total_input,
                            formatCompactTokens(usage.inputTokens),
                        )
                        val cachePercent = if (usage.inputTokens > 0) {
                            aiCacheHitPercent(usage.cachedTokens, usage.inputTokens)
                        } else {
                            0
                        }
                        AiUsageDetailRowMiuix(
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
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_output,
                            formatCompactTokens(usage.outputTokens),
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_speed,
                            // 非流式响应没有「生成阶段」，速度为 0 时显示占位符，不写「0 tok/s」。
                            if (speed > 0) {
                                stringResource(R.string.ai_usage_tokens_per_sec, speed.toString())
                            } else {
                                "—"
                            },
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_ttft,
                            if (message.firstTokenMs > 0) {
                                formatDurationShort(message.firstTokenMs)
                            } else {
                                "—"
                            },
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_generation,
                            if (streamMs > 0) {
                                formatDurationShort(streamMs)
                            } else {
                                "—"
                            },
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_duration,
                            if (message.generationMs > 0) {
                                formatDurationShort(message.generationMs)
                            } else {
                                "—"
                            },
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun AiUsageLegendMiuix(color: Color, label: String, tokens: Int) {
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
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun AiUsageDetailRowMiuix(labelRes: Int, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        Text(text = value, style = MiuixTheme.textStyles.body2)
    }
}

@Composable
private fun AiComposerMiuix(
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
    backdrop: Backdrop? = null,
) {
    val copy = rememberAiCopyText()
    var showFullScreen by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    val haptics = rememberAiHaptics()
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
        // 提问卡并入输入区排版：紧贴输入框上方，列表高度随之收缩。
        question?.let {
            AiQuestionPanelMiuix(
                question = it,
                submitting = questionSubmitting,
                onSubmit = onAnswerQuestion,
            )
        }
        RevealAnimatedVisibility(visible = error != null) {
            error?.let { message ->
                AiErrorBannerMiuix(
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
            AiQueuedMessagesPanelMiuix(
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
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    size = 14.dp,
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = colorScheme.onSurfaceVariantSummary,
                        backgroundColor = Color.Transparent,
                    ),
                    strokeWidth = 2.dp,
                )
                Text(
                    text = stringResource(R.string.ai_context_compressing),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (pendingImages.isNotEmpty() || pendingFiles.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 与下方输入框胶囊的 3dp 内缩对齐，待发附件和输入框左右边缘保持同一条线。
                    .padding(horizontal = 3.dp)
                    .heightIn(max = AiPendingAttachmentsMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PendingImagesRowMiuix(images = pendingImages, onRemove = onRemoveImage)
                PendingFilesRowMiuix(files = pendingFiles, onRemove = onRemoveFile)
            }
        }
        // 快捷控制条与输入框放进同一个窄间距 Column，让这一行明显贴近输入框
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // 快捷控制条：当前模型、推理强度、联网搜索，都直接改配置不跳设置页。
            AiComposerQuickBarMiuix(
                config = config,
                search = searchConfig,
                onSelectModel = onSelectModel,
                onSetThinkingMode = onSetThinkingMode,
                onSetSearchEnabled = onSetSearchEnabled,
                onOpenSettings = onOpenSettings,
            )
            val inputShape = RoundedCornerShape(28.dp)
            // 外层只负责悬浮承托：材质本身是纯色，不参与背后的渐隐过渡。
            val inputSurface = if (backdrop != null) {
                colorScheme.surfaceContainer
            } else {
                colorScheme.surfaceContainerHigh
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 3.dp)
                    .dropShadow(
                        shape = inputShape,
                        shadow = Shadow(
                            radius = if (backdrop != null) 14.dp else 0.dp,
                            spread = 0.dp,
                            offset = DpOffset(0.dp, 7.dp),
                            color = Color.Black,
                            alpha = 0.16f,
                        ),
                    )
                    .squircleSurface(color = inputSurface, cornerRadius = 28.dp)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onPlusClick) {
                    val plusPercent = if (contextUsage != null && contextWindow > 0) {
                        aiContextPercent(contextUsage.totalTokens, contextWindow)
                    } else {
                        null
                    }
                    val plusRingColor = aiContextLevelColorMiuix(
                        level = aiContextLevel(plusPercent),
                        primary = colorScheme.primary,
                        error = colorScheme.error,
                        track = colorScheme.onSurfaceVariantSummary,
                    )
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
                    Box(
                        modifier = Modifier
                            // 圆环直径与输入框胶囊高度保持一致（44dp）。
                            .size(AiComposerFieldHeight)
                            .clearAndSetSemantics { contentDescription = plusDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        AiContextRing(
                            fraction = plusFraction,
                            color = if (plusPercent == null) {
                                colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f)
                            } else {
                                plusRingColor
                            },
                            trackColor = colorScheme.onSurface.copy(alpha = 0.10f),
                            strokeWidth = 2.dp,
                            modifier = Modifier.matchParentSize(),
                        )
                        Icon(
                            // Miuix 符号图标是可变字重：wght 轴在默认字重基础上 +20%，笔画略微加粗。
                            painter = rememberSymbolPainter(
                                MiuixIcons.Symbol.Add,
                                weight = MiuixIcons.Symbol.Add.defaultWeight * 1.2f,
                            ),
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = AiComposerFieldHeight)
                        .squircleSurface(
                            color = lerp(
                                colorScheme.surfaceContainerHigh,
                                Color.White,
                                if (colorScheme.surface.luminance() < 0.5f) 0.06f else 0.45f,
                            ),
                            cornerRadius = 22.dp,
                        )
                        .squircleBorder(
                            width = if (inputFocused) 1.5.dp else 1.dp,
                            color = if (inputFocused) {
                                lerp(colorScheme.primary, Color.White, 0.22f)
                            } else {
                                colorScheme.outline.copy(alpha = 0.10f)
                            },
                            cornerRadius = 22.dp,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    ) {
                        val inputTextStyle = MiuixTheme.textStyles.body1.copy(
                            color = colorScheme.onSurface,
                        )
                        // 单行形态右侧要给全屏图标让位（end 30dp），多行形态图标落在底部带（bottom 30dp）。
                        // 是否单行按“单行可用宽度”独立测量，不再用排版回调的 lineCount 反推内边距：
                        // 否则单词刚好卡在换行边界时，内边距与行数互相触发，整框逐帧闪烁。
                        val singleLineTextWidthPx = with(LocalDensity.current) {
                            (maxWidth - 12.dp - 30.dp).roundToPx().coerceAtLeast(0)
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
                            cursorBrush = SolidColor(colorScheme.primary),
                            maxLines = 5,
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 12.dp,
                                            // 单行时图标与正文同一行，右侧要给图标让位；多行时图标在底部带里，正文可用满宽。
                                            end = if (inputFocused && fitsSingleLine) 30.dp else 4.dp,
                                            top = 10.dp,
                                            // 多行时才在底部留出图标带；单行不需要额外高度。
                                            bottom = if (inputFocused && !fitsSingleLine) 30.dp else 10.dp,
                                        ),
                                ) {
                                    if (value.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.ai_chat_input_hint),
                                            style = MiuixTheme.textStyles.body1,
                                            color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.30f),
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                        )
                        if (inputFocused) {
                            // 单行时垂直居中在本行右侧；多行时才贴到最后一行右下角。
                            Box(
                                modifier = Modifier
                                    .align(
                                        if (fitsSingleLine) {
                                            Alignment.CenterEnd
                                        } else {
                                            Alignment.BottomEnd
                                        },
                                    )
                                    // 单行时上下都不留额外间距，保证图标上下距离相等；
                                    // 多行时保留 6dp 底部间距，贴住最后一行右下角。
                                    .padding(
                                        end = if (fitsSingleLine) 0.dp else 4.dp,
                                        bottom = if (fitsSingleLine) 0.dp else 6.dp,
                                    )
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        haptics.tap()
                                        showFullScreen = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                AiExpandInputIcon(
                                    contentDescription = stringResource(R.string.ai_input_fullscreen),
                                    modifier = Modifier.size(16.dp),
                                    tint = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
                if (showStop) {
                    IconButton(onClick = onStop) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.ai_stop),
                            tint = colorScheme.error,
                        )
                    }
                }
                if (showSend) {
                    IconButton(
                        onClick = {
                            // 发送前先收起键盘并清掉焦点：否则输入框会保持高亮边框和光标，
                            // 看起来像仍处于编辑状态。焦点复位后边框恢复默认样式。
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onSend()
                        },
                        enabled = hasInput,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.ai_send),
                            // 明确绘制禁用色：Miuix IconButton 不会自动给自定义 tint 变灰。
                            tint = if (hasInput) {
                                colorScheme.primary
                            } else {
                                colorScheme.onSurfaceVariantSummary.copy(alpha = 0.38f)
                            },
                        )
                    }
                }
            }
        }
    }
    if (showFullScreen) {
        AiFullScreenInputDialogMiuix(
            value = value,
            onValueChange = onValueChange,
            onDismiss = { showFullScreen = false },
        )
    }
}

@Composable
private fun AiFullScreenInputDialogMiuix(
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
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.9f)
                    .imePadding()
                    .squircleSurface(
                        color = colorScheme.surface,
                        topStart = 24.dp,
                        topEnd = 24.dp,
                        bottomStart = 0.dp,
                        bottomEnd = 0.dp,
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ai_input_fullscreen_title),
                        style = MiuixTheme.textStyles.title3,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        text = stringResource(R.string.ai_done),
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .squircleSurface(color = colorScheme.surfaceContainerHigh, cornerRadius = 20.dp)
                        .squircleBorder(
                            width = 1.dp,
                            color = colorScheme.outline.copy(alpha = 0.18f),
                            cornerRadius = 20.dp,
                        )
                        .padding(14.dp),
                    textStyle = MiuixTheme.textStyles.body1.copy(color = colorScheme.onSurface),
                    cursorBrush = SolidColor(colorScheme.primary),
                    maxLines = Int.MAX_VALUE,
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (value.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.ai_chat_input_hint),
                                    style = MiuixTheme.textStyles.body1,
                                    color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

@Composable
internal fun AiDisclaimerDialogMiuix(
    show: Boolean = true,
    onAccept: () -> Unit,
    onExit: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    var checked by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    // 到底了才算读完；正文短到不需要滚动时 canScrollForward 一开始就是 false，视为已读完。
    val readToEnd by remember { derivedStateOf { !scrollState.canScrollForward } }
    val emphasis = SpanStyle(
        color = colorScheme.error,
        fontWeight = FontWeight.Bold,
    )
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_disclaimer_title),
        onDismissRequest = onExit,
        content = { onExit, dismissAfter ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 只有正文滚动；提示、勾选框与按钮固定在底部。
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(scrollState),
                    text = annotateDisclaimer(
                        stringResource(R.string.ai_disclaimer_body),
                        emphasis,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 这一行一直占位（读完时留空）：否则它消失的瞬间下面整块会往上跳一下。
                    Text(
                        text = if (readToEnd) "" else stringResource(R.string.module_repo_disclaimer_scroll_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                    )
                    // 整行可点：勾选文字本身也是开关热区；滚到底之前禁用，避免没看完就打勾。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(cornerRadius = 10.dp)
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
                            colors = miuixReadableCheckboxColors(),
                        )
                        Text(
                            text = stringResource(R.string.ai_disclaimer_check),
                            style = MiuixTheme.textStyles.body2,
                            color = if (readToEnd) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            text = stringResource(R.string.ai_disclaimer_exit),
                            onClick = {
                                haptics.tap()
                                onExit()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.ai_disclaimer_accept),
                            onClick = {
                                haptics.tap()
                                dismissAfter { onAccept() }
                            },
                            enabled = checked,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun AiRiskDialogMiuix(
    show: Boolean = true,
    kind: AiRiskKind,
    phrase: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    var checked by remember(kind, phrase) { mutableStateOf(false) }
    val phraseState = key(kind, phrase) { rememberTextFieldState("") }
    LaunchedEffect(show) {
        if (show) {
            checked = false
            phraseState.setTextAndPlaceCursorAtEnd("")
        }
    }
    val phraseMatches = phrase == null ||
        phraseState.text.toString().trim().equals(phrase, ignoreCase = true)
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_risk_title),
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            Text(
                text = stringResource(kind.bodyRes),
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            )
            if (phrase != null) {
                AiGlassTextFieldOrFallback(
                    glass = true,
                    state = phraseState,
                    label = stringResource(R.string.ai_advanced_phrase),
                    useLabelAsPlaceholder = true,
                    inputTransformation = PhraseInputTransformation,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .squircleClip(cornerRadius = 10.dp)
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
                    colors = miuixReadableCheckboxColors(),
                )
                Text(
                    text = stringResource(R.string.ai_risk_check),
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.ai_risk_cancel),
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.ai_risk_confirm),
                    onClick = {
                        haptics.tap()
                        dismissAfter { onConfirm() }
                    },
                    enabled = checked && phraseMatches,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}

/** 会话顶部的早期对话摘要卡片：默认折叠 4 行，点击展开/收起；摘要只读，不进入消息列表。 */
@Composable
private fun AiContextSummaryCardMiuix(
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
    // 复用项目统一卡片封装：自带玻璃描边、动态背景适配与 MIUIX 官方按压反馈；
    // 列表本身已有左右 16dp 内容边距，这里不再叠加外层 padding。
    AiAppCard(
        onClick = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ai_context_summary_title),
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                painter = rememberSymbolPainter(
                    if (expanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                ),
                contentDescription = stringResource(
                    if (expanded) R.string.ai_context_summary_collapse
                    else R.string.ai_context_summary_expand,
                ),
                modifier = Modifier.size(20.dp),
                tint = colorScheme.onSurfaceVariantSummary,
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
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = text,
            modifier = Modifier.padding(top = 4.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(
                text = stringResource(R.string.ai_context_summary_edit),
                onClick = onEdit,
                enabled = canMutate,
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            )
            TextButton(
                text = stringResource(R.string.ai_context_summary_recompress),
                onClick = onRecompress,
                enabled = canRecompress,
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = stringResource(R.string.ai_context_summary_clear),
                onClick = onClear,
                enabled = canMutate,
                modifier = Modifier.weight(1f),
                insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix(),
            )
        }
    }
}
