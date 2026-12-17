package com.sukisu.ultra.ai

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.animation.AnimatedContent
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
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
import androidx.compose.foundation.layout.union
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import coil.compose.AsyncImage
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix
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
            .statusBarsPadding()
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

@Composable
fun AiChatMiuix(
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
    // 清空当前会话消息：先弹破坏性确认，确认后才走 onClearHistory。
    val clearHistoryDialog = rememberAiConfirmDialog(
        AiUiMode.Miuix,
        onConfirm = {
            actions.onClearHistory()
            closeSessions()
        },
    )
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
    // 输入区高度：列表尾部留白与回到底部按钮位置按它动态计算。
    // 首帧 onSizeChanged 还没回调，先用估算值撑住留白；否则留白从 8dp 回填到真实高度时，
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

    // 真的还能往下滚时才显示「回到底部」按钮。
    // 旧判据「最后可见项 index < 总项数-1」会被列表末尾那个永远滚不进可视区的
    // bottom Spacer 骗到：欢迎页内容占满一屏时首屏就常驻一个点不动的下滑按钮。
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
    // 模糊总开关关掉、设备不支持 RenderEffect/RuntimeShader 时连采样一起跳过：
    // layerBackdrop 每帧都要重录整层内容，用户关掉开关就该彻底不付这笔 GPU 成本。
    val blurEnabled = isAiGlassEffectAvailable()
    val topBarSurface = colorScheme.surface
    val blurBackdrop = rememberLayerBackdrop(backgroundColor = topBarSurface)
    // 把聊天页自己的采样源登记给 ai 弹窗（会话历史、更多等），不然弹窗只能退回实底。
    AiPageBackdropRegistration(if (blurEnabled) blurBackdrop else null)
    val topBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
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
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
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
            // 发送后继续跟随到底：以前这里会把本轮提问强行顶到屏幕上方并关掉跟随，
            // 导致回复越长越看不见、右下角「回到底部」常驻。现在只在用户自己拖动时暂停跟随。

            LazyColumn(
                state = listState,
                // 与 Material 侧对齐：欢迎空态禁止拖动，避免空列表被拉出回弹；有消息后才允许滚动。
                userScrollEnabled = state.messages.isNotEmpty(),
                modifier = Modifier
                    .fillMaxSize()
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
                                AiMessageBubbleMiuix(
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
                            AiTurnBlockMiuix(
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

        // 底部输入区：工具栏到输入框共享一层渐进模糊与连续渐变，保证快捷栏文字可读；
        // 输入框自身保留半透明悬浮外观，不再单独 drawBackdrop，避免两层模糊叠在一起。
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
                        config = state.config,
                        searchConfig = state.searchConfig,
                        onSelectModel = actions.onSelectModel,
                        onSetThinkingMode = actions.onSetThinkingMode,
                        onSetSearchEnabled = actions.onSetSearchEnabled,
                        onOpenSettings = actions.onOpenSettings,
                        question = state.pendingQuestion,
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
        val backButton: @Composable () -> Unit = {
            IconButton(onClick = {
                haptics.tap()
                actions.onBack()
            }) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                    contentDescription = null,
                    tint = colorScheme.onBackground,
                )
            }
        }
        val actionButtons: @Composable () -> Unit = {
            IconButton(onClick = {
                haptics.tap()
                showSessions = true
            }) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = stringResource(R.string.ai_sessions),
                    tint = colorScheme.onBackground,
                )
            }
            IconButton(onClick = { actions.onOpenSettings(null) }) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.ai_settings),
                    tint = colorScheme.onBackground,
                )
            }
        }
        if (glassTopBar) {
            val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
            val glassBack: @Composable () -> Unit = {
                GlassIconButton(
                    style = GlassDefaults.style(isDark),
                    onClick = {
                        haptics.tap()
                        actions.onBack()
                    },
                    backdrop = blurBackdrop,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                        contentDescription = null,
                        tint = colorScheme.onBackground,
                    )
                }
            }
            val glassActions: @Composable () -> Unit = {
                Row(
                    modifier = Modifier
                        .height(GlassTopAppBarDefaults.ButtonSize)
                        .glassPanel(
                            backdrop = blurBackdrop,
                            shape = GlassShape(GlassTopAppBarDefaults.ButtonSize / 2),
                            style = GlassDefaults.style(isDark),
                            material = GlassMaterials.puredThinGlass(isDark),
                            stroke = GlassTopAppBarDefaults.buttonStroke(),
                            fallback = Modifier.background(GlassTopAppBarDefaults.buttonFill()),
                        ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            showSessions = true
                        },
                        minWidth = GlassTopAppBarDefaults.ButtonSize,
                        minHeight = GlassTopAppBarDefaults.ButtonSize,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.ai_sessions),
                            tint = colorScheme.onBackground,
                        )
                    }
                    IconButton(
                        onClick = { actions.onOpenSettings(null) },
                        minWidth = GlassTopAppBarDefaults.ButtonSize,
                        minHeight = GlassTopAppBarDefaults.ButtonSize,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.ai_settings),
                            tint = colorScheme.onBackground,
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
                if (glassPill != null) glassPill { backButton() } else backButton()
            }
            val floatingActions: @Composable () -> Unit = {
                if (glassPill != null) {
                    glassPill {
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
        if (showJumpDown && state.messages.isNotEmpty()) {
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
                android.util.Log.d("AiNavBack", "miuix sheet onDismissRequest page=$plusPage")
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
                imageInputSupport = imageInputSupport,
                imageInputChecking = imageInputChecking,
                onOpenSettings = {
                    actions.onOpenSettings(AiSettingsTarget.Mcp)
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
                onDismiss = {
                    showPlusSheet = false
                    plusPage = AiPlusSheetPage.MAIN
                },
            )
        }
        }
    }

    if (showSessions) {
        // 会话少的时候 sheet 也别缩成薄薄一条：内容列最低给到半屏
        // （OverlayDialog 的 modifier 作用在内容列上，撑高后整块表面跟着变高）
        val minSheetHeight = LocalConfiguration.current.screenHeightDp.dp / 2
        OverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            modifier = Modifier.heightIn(min = minSheetHeight),
            show = true,
            onDismissRequest = closeSessions,
            content = {
                // 搜索默认收起：标题行左上角一枚图标按钮，点开才展开成玻璃搜索框，
                // 平时不让一整行输入框白占高度。
                var searchExpanded by remember { mutableStateOf(false) }
                val searchFocus = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                // OverlayDialog 的 title 只接受字符串，无法内嵌徽章；这里自绘同等样式的
                // 居中标题行，并在标题右侧用 Badge 显示会话数量。
                if (searchExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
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
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                contentDescription = stringResource(R.string.ai_cancel),
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    // 展开即聚焦，省掉一次「再点一下输入框」
                    LaunchedEffect(Unit) { searchFocus.requestFocus() }
                } else {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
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
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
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
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.messages.isNotEmpty()) {
                        // onClick 不是 @Composable 作用域，文案必须先在这里取出
                        val clearTitle = stringResource(R.string.ai_clear_history_title)
                        val clearMessage = stringResource(R.string.ai_clear_history_message)
                        val clearConfirm = stringResource(R.string.ai_clear_history_confirm)
                        TextButton(
                            text = stringResource(R.string.ai_clear_history_action),
                            onClick = {
                                clearHistoryDialog.showConfirm(
                                    title = clearTitle,
                                    content = clearMessage,
                                    confirm = clearConfirm,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            colors = destructiveTextButtonColorsMiuix(),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.ai_new_chat),
                        onClick = {
                            actions.onNewSession()
                            closeSessions()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            },
        )
    }

    sessionToDelete?.let { target ->
        OverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = true,
            title = stringResource(R.string.ai_session_delete_title),
            onDismissRequest = { sessionToDelete = null },
            content = {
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
                            sessionToDelete = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_delete_message_confirm),
                        onClick = {
                            actions.onDeleteSession(target.id)
                            sessionToDelete = null
                            closeSessions()
                        },
                        modifier = Modifier.weight(1f),
                        colors = destructiveTextButtonColorsMiuix(),
                    )
                }
            },
        )
    }

    sessionToRename?.let { target ->
        var renameDraft by remember(target.id) { mutableStateOf(target.title) }
        val renameTrimmed = renameDraft.trim()
        val renameBlank = renameTrimmed.isEmpty()
        val renameTooLong = renameTrimmed.length > AI_SESSION_TITLE_MAX_LENGTH
        OverlayDialog(
            surface = aiGlassDialogSurface(),
            motion = aiGlassDialogMotion(),
            show = true,
            title = stringResource(R.string.ai_session_rename_title),
            onDismissRequest = { sessionToRename = null },
            content = {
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
                            sessionToRename = null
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
                            sessionToRename = null
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    )
                }
            },
        )
    }

    state.pendingApproval?.let { pending ->
        // run_shell 这类 allowRemember=false 的请求必须每一发都真人确认：
        // 「本次请求始终允许」对它们不展示，也不生效。
        val canRemember = pending.request.allowRemember
        var alwaysAllow by remember(pending.request) { mutableStateOf(false) }
        OverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = true,
            title = stringResource(R.string.ai_approval_title),
            onDismissRequest = actions.onDeny,
            content = {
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
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            state = ToggleableState(alwaysAllow),
                            onClick = { alwaysAllow = !alwaysAllow },
                        )
                        Text(
                            text = stringResource(R.string.ai_approval_always),
                            style = MiuixTheme.textStyles.body1,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.ai_approval_deny),
                        onClick = actions.onDeny,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_approval_allow),
                        onClick = {
                            if (canRemember && alwaysAllow) actions.onApproveAlways else actions.onApprove()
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

@Composable
private fun AiMessageBubbleMiuix(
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
        AiUiMode.Miuix,
        onConfirm = { onDeleteMessage(message.id) },
    )
    when (message.role) {
        AiMessageRole.USER -> {
            var editing by remember(message.id) { mutableStateOf(false) }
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
                            contentDescription = stringResource(R.string.ai_delete_message_confirm),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.error,
                        )
                    }
                }
            }
            if (editing) {
                val draftState = key(message.id) { rememberTextFieldState(message.content) }
                OverlayDialog(surface = aiGlassDialogSurface(), 
                motion = aiGlassDialogMotion(),
                    show = true,
                    title = stringResource(R.string.ai_edit_message),
                    onDismissRequest = { editing = false },
                    content = {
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
                                    editing = false
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.ai_edit_send),
                                onClick = {
                                    haptics.tap()
                                    if (draftState.text.isNotBlank()) {
                                        editing = false
                                        onEditResend(message.id, draftState.text.toString())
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

        AiMessageRole.ASSISTANT -> {
            // 助手消息不再使用气泡和头像，正文占满可用宽度。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (message.reasoning.isNotBlank()) {
                    AiThinkingCardMiuix(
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
                    AiMarkdownMiuix(
                        content = message.content,
                        allowCodeExecution = config.allowCodeExecution,
                        onRunCode = onRunCode,
                        streaming = message.streaming,
                    )
                }
                if (message.streaming && message.content.isBlank() && message.reasoning.isBlank()) {
                    AiSlowStatusTextMiuix()
                }
                if (message.stopped) {
                    Text(
                        text = stringResource(R.string.ai_generation_stopped),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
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
                                    tint = colorScheme.onSurfaceVariantSummary,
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
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                                    contentDescription = stringResource(R.string.ai_copy),
                                    modifier = Modifier.size(18.dp),
                                    tint = colorScheme.onSurfaceVariantSummary,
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
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Share),
                                        contentDescription = stringResource(R.string.ai_share),
                                        modifier = Modifier.size(18.dp),
                                        tint = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                        if (showUsage) {
                            AiUsageLineMiuix(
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
            // 卡片圆角与点击态共用同一个值：水波纹会被裁到这个形状里，四角不会溢出卡片
            val cardCorner = 16.dp
            AiAppCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cardCorner,
                // 卡片自带内边距归零，改由内部 Column 控制，点击态才能铺满整张卡片
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(color = colorScheme.secondaryContainer),
            ) {
                Column(
                    // 执行卡片上下内边距统一为 10.dp
                    // animateContentSize：展开/收起时卡片高度平滑过渡，不靠插入空节点占位。
                    // 流式输出时内容每 50ms 长高一次，高度动画会一直重启，因此 streaming 期间关掉。
                    // 整张卡片可点：点标题或卡片空白处都能展开/收起；clip 在 clickable 之前，水波纹按卡片圆角裁剪
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (message.streaming) Modifier
                            else Modifier.animateContentSize(animationSpec = tween(durationMillis = 220))
                        )
                        .squircleClip(cornerRadius = cardCorner)
                        .clickable {
                            haptics.tap()
                            toolExpanded = !toolExpanded
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        // 表头给最小高度，避免 28.dp 图标按钮把整行撑高、上下留白不均
                        modifier = Modifier.heightIn(min = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = message.toolName ?: stringResource(R.string.ai_tool),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSecondaryContainer,
                        )
                        if (message.streaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                size = 12.dp,
                                strokeWidth = 2.dp,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (message.content.isNotBlank()) {
                            // 复制在左、展开/收在右（纯图标）：展开态显示向上箭头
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
                                    tint = colorScheme.onSecondaryContainer,
                                )
                            }
                            // 展开显示 CollapseList、收起显示 ExpandList，静止时也能一眼看出开合状态
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    toolExpanded = !toolExpanded
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(
                                        if (toolExpanded) MiuixIcons.Symbol.CollapseList
                                        else MiuixIcons.Symbol.ExpandList,
                                    ),
                                    contentDescription = stringResource(
                                        if (toolExpanded) R.string.ai_tool_collapse else R.string.ai_tool_expand
                                    ),
                                    modifier = Modifier.size(18.dp),
                                    tint = colorScheme.onSecondaryContainer,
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
                        SelectionContainer(
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Text(
                                text = linkifyAiText(message.content, colorScheme.primary),
                                modifier = Modifier
                                    .alpha(contentAlpha)
                                    .heightIn(max = 260.dp)
                                    .consumeScrollAtEdge(bodyScroll)
                                    .verticalScroll(bodyScroll),
                                style = MiuixTheme.textStyles.body2,
                                fontFamily = FontFamily.Monospace,
                                color = colorScheme.onSecondaryContainer,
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    stringResource(
                                        R.string.ai_go_to_page,
                                        message.navigationTitle.orEmpty(),
                                    )
                                )
                            }
                        }
                    }
                    val capability = message.capability
                    if (capability != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .squircleSurface(color = colorScheme.tertiaryContainer, cornerRadius = 12.dp)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ai_capability_needed),
                                style = MiuixTheme.textStyles.body1,
                                color = colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.ai_capability_hint),
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onTertiaryContainer,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(capability.labelRes()),
                                    modifier = Modifier.weight(1f),
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onTertiaryContainer,
                                )
                                Switch(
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
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onTertiaryContainer,
                                    )
                                } else if (!config.allowRootAccess) {
                                    TextButton(
                                        text = stringResource(R.string.ai_root_allow_once),
                                        onClick = { pendingRootGrant = true },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AiMessageRole.ERROR -> {
            AiAppCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = colorScheme.errorContainer),
            ) {
                Text(
                    text = message.content,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.error,
                )
            }
        }
    }

    pendingRiskCapability?.let { capability ->
        val kind = capability.riskKind()
        if (kind != null) {
            AiRiskDialogMiuix(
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
        AiRiskDialogMiuix(
            kind = AiRiskKind.ROOT,
            onConfirm = {
                pendingRootGrant = false
                onGrantRoot()
            },
            onDismiss = { pendingRootGrant = false },
        )
    }
}

@Composable
private fun AiCapabilityCardsMiuix(
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    generation: Int = 0,
) {
    // 三套预置候选：「换一批」在没配模型时也能真的换内容，不依赖网络。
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
    AnimatedContent(
        targetState = generation,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 6 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(220)) { -it / 8 })
        },
        label = "capability-cards-miuix",
        modifier = modifier.fillMaxWidth(),
    ) { gen ->
    val cards = pages[gen.mod(pages.size)]
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = 2,
    ) {
        cards.forEach { (titleRes, promptRes, emoji) ->
            val title = stringResource(titleRes)
            val prompt = stringResource(promptRes)
            AiAppCard(
                modifier = Modifier.weight(1f),
                onClick = { onSuggestion(prompt) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = emoji, style = MiuixTheme.textStyles.title3)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MiuixTheme.textStyles.body1,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            // 说明文案不再限行：卡片高度由文字撑开，宁可多一点纵向空间也不留省略号。
                            text = prompt,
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
    onSuggestion: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    // 每次「换一批」都递增，用来轮换下面的预置候选；即使模型不可用也有可见变化。
    var generation by remember { mutableIntStateOf(0) }
    Column(
        // 欢迎页要在一屏内放下（含未配置横幅），因此纵向留白与间距都收紧。
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AiAvatarImage(size = 48.dp)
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
            onSuggestion = onSuggestion,
            modifier = Modifier.padding(horizontal = 16.dp),
            generation = generation,
        )
        Button(
            onClick = {
                generation++
                onRefresh()
            },
            colors = ButtonDefaults.buttonColors(),
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.ai_suggestions_refresh),
                modifier = Modifier.size(16.dp),
                tint = colorScheme.onSecondaryVariant,
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = stringResource(R.string.ai_suggestions_refresh),
                style = MiuixTheme.textStyles.button,
            )
        }
    }
}

/** 思考过程卡片：默认只占一行，生成中在标题行滚动最新内容，点击展开全文。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AiThinkingCardMiuix(
    reasoning: String,
    reasoningMs: Long,
    streaming: Boolean,
) {
    val haptics = rememberAiHaptics()
    var expanded by remember { mutableStateOf(false) }
    val preview = latestThoughtLine(reasoning)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = colorScheme.surfaceContainerHigh, cornerRadius = 10.dp)
            .animateContentSize(animationSpec = tween(220)),
    ) {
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
                modifier = Modifier.size(15.dp),
                tint = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = if (reasoningMs > 0) {
                    stringResource(R.string.ai_thought_for, formatDurationShort(reasoningMs))
                } else {
                    stringResource(R.string.ai_thought_process)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            if (!expanded && preview.isNotBlank()) {
                Text(
                    text = preview,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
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
                CircularProgressIndicator(modifier = Modifier.size(12.dp), size = 12.dp, strokeWidth = 2.dp)
            }
            Icon(
                painter = rememberSymbolPainter(
                    if (expanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                ),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (expanded) {
            Text(
                text = reasoning,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                    // 思考过程只做预览，不抢正文空间。
                    .heightIn(max = 96.dp)
                    .verticalScroll(rememberScrollState()),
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
    if (showUsage) {
        OverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = true,
            title = null,
            onDismissRequest = { showUsage = false },
            content = {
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
                        val partColors = listOf(
                            colorScheme.primary,
                            colorScheme.secondary,
                            colorScheme.primary.copy(alpha = 0.7f),
                            colorScheme.error,
                            colorScheme.primary.copy(alpha = 0.45f),
                        )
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
                                cachedColor = colorScheme.primary,
                                inputColor = colorScheme.primary.copy(alpha = 0.45f),
                                outputColor = colorScheme.secondary,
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
                                        colorScheme.primary,
                                        stringResource(R.string.ai_usage_cached),
                                        usage.cachedTokens,
                                    )
                                }
                                if (uncachedInput > 0) {
                                    AiUsageLegendMiuix(
                                        colorScheme.primary.copy(alpha = 0.45f),
                                        stringResource(R.string.ai_usage_input),
                                        uncachedInput,
                                    )
                                }
                                if (usage.outputTokens > 0) {
                                    AiUsageLegendMiuix(
                                        colorScheme.secondary,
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
                            (usage.cachedTokens * 100 / usage.inputTokens).coerceIn(0, 100)
                        } else {
                            0
                        }
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_cache_hit,
                            stringResource(
                                R.string.ai_usage_cache_hit_value,
                                cachePercent,
                                formatCompactTokens(usage.cachedTokens),
                            ),
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_output,
                            formatCompactTokens(usage.outputTokens),
                        )
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_speed,
                            stringResource(R.string.ai_usage_tokens_per_sec, speed.toString()),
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
    backdrop: Backdrop? = null,
) {
    var showFullScreen by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    // 记录正文实际行数：只有超过一行时才把全屏图标放右下角，单行仍在本行右对齐。
    var inputLineCount by remember { mutableStateOf(1) }
    val haptics = rememberAiHaptics()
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
        // 提问卡并入输入区排版：紧贴输入框上方，列表高度随之收缩。
        question?.let {
            AiQuestionPanelMiuix(question = it, onAnswer = onAnswerQuestion)
        }
        RevealAnimatedVisibility(visible = error != null) {
            AiAppCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = colorScheme.errorContainer),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = error.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.error,
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_close),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.error,
                        )
                    }
                }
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
        PendingImagesRowMiuix(images = pendingImages, onRemove = onRemoveImage)
        PendingFilesRowMiuix(files = pendingFiles, onRemove = onRemoveFile)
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
                    val addAttachmentDescription = stringResource(R.string.ai_add_attachment)
                    Text(
                        text = "+",
                        style = MiuixTheme.textStyles.title1,
                        color = colorScheme.primary,
                        modifier = Modifier.semantics {
                            contentDescription = addAttachmentDescription
                        },
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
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
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    ) {
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            onTextLayout = { inputLineCount = it.lineCount },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused },
                            textStyle = MiuixTheme.textStyles.body1.copy(
                                color = colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            maxLines = 5,
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 12.dp,
                                            // 单行时图标与正文同一行，右侧要给图标让位；多行时图标在底部带里，正文可用满宽。
                                            end = if (inputFocused && inputLineCount <= 1) 30.dp else 4.dp,
                                            top = 10.dp,
                                            // 多行时才在底部留出图标带；单行不需要额外高度。
                                            bottom = if (inputFocused && inputLineCount > 1) 30.dp else 10.dp,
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
                                        if (inputFocused && inputLineCount <= 1) {
                                            Alignment.CenterEnd
                                        } else {
                                            Alignment.BottomEnd
                                        },
                                    )
                                    // 单行时上下都不留额外间距，保证图标上下距离相等；
                                    // 多行时保留 6dp 底部间距，贴住最后一行右下角。
                                    .padding(
                                        end = if (inputFocused && inputLineCount <= 1) 0.dp else 4.dp,
                                        bottom = if (inputFocused && inputLineCount <= 1) 0.dp else 6.dp,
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
                            tint = colorScheme.primary,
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
    onAccept: () -> Unit,
    onExit: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    var checked by remember { mutableStateOf(false) }
    OverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = true,
        title = stringResource(R.string.ai_disclaimer_title),
        onDismissRequest = onExit,
        content = {
            Text(
                text = stringResource(R.string.ai_disclaimer_body),
                style = MiuixTheme.textStyles.body2,
                modifier = Modifier
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    state = ToggleableState(checked),
                    onClick = { checked = !checked },
                )
                Text(
                    text = stringResource(R.string.ai_disclaimer_check),
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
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
                        onAccept()
                    },
                    enabled = checked,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}

@Composable
internal fun AiRiskDialogMiuix(
    kind: AiRiskKind,
    phrase: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    var checked by remember(kind, phrase) { mutableStateOf(false) }
    val phraseState = key(kind, phrase) { rememberTextFieldState("") }
    val phraseMatches = phrase == null ||
        phraseState.text.toString().trim().equals(phrase, ignoreCase = true)
    OverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = true,
        title = stringResource(R.string.ai_risk_title),
        onDismissRequest = onDismiss,
        content = {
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
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    state = ToggleableState(checked),
                    onClick = { checked = !checked },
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
                        onConfirm()
                    },
                    enabled = checked && phraseMatches,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}
