package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sukisu.ultra.ai.R
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.io.File

@Composable
fun AiChatMiuix(
    state: AiChatUiState,
    actions: AiChatActions,
) {
    val scroll = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val haptics = rememberAiHaptics()
    BackHandler(enabled = state.pendingQuestion != null) {
        actions.onAnswerQuestion(null)
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.pendingQuestion) {
        if (state.pendingQuestion != null) keyboardController?.hide()
    }
    var showSessions by remember { mutableStateOf(false) }
    // 点删除图标先弹确认，确认后才真正删掉会话。
    var sessionToDelete by remember { mutableStateOf<AiSession?>(null) }
    val clearDialog = rememberAiConfirmDialog(AiUiMode.Miuix, onConfirm = actions.onClearHistory)
    val clearTitle = stringResource(R.string.ai_clear_history_title)
    val clearContent = stringResource(R.string.ai_clear_history_message)
    val clearConfirm = stringResource(R.string.ai_clear_history_confirm)
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val deleteTitle = stringResource(R.string.ai_delete_message_title)
    val deleteContent = stringResource(R.string.ai_delete_message_message)
    val deleteConfirm = stringResource(R.string.ai_delete_message_confirm)
    val deleteDialog = rememberAiConfirmDialog(
        AiUiMode.Miuix,
        onConfirm = {
            pendingDeleteId?.let(actions.onDeleteMessage)
            pendingDeleteId = null
        },
        onDismiss = { pendingDeleteId = null },
    )

    LaunchedEffect(
        state.messages.size,
        state.messages.lastOrNull()?.content?.length,
        state.suggestions,
        state.suggestionsLoading,
        state.isSending,
    ) {
        if (state.messages.isNotEmpty()) {
            val last = listState.layoutInfo.totalItemsCount - 1
            if (last >= 0) listState.scrollToItem(last)
        }
    }

    // 真的还能往下滚时才显示「回到底部」按钮。
    // 旧判据「最后可见项 index < 总项数-1」会被列表末尾那个永远滚不进可视区的
    // bottom Spacer 骗到：欢迎页内容占满一屏时首屏就常驻一个点不动的下滑按钮。
    // canScrollForward 只在真实可滚动余量 > 0 时为 true，首屏放得下就为 false。
    val jumpScope = rememberCoroutineScope()
    val showJumpDown = remember(listState) { derivedStateOf {
        listState.canScrollForward
    } }.value

    val fallbackTitle = remember(state.messages) {
        state.messages.firstOrNull { it.role == AiMessageRole.USER }
            ?.content?.trim()?.replace('\n', ' ')?.take(18).orEmpty()
    }
    // AI 生成的会话标题优先；为空时退回「首条用户消息前 18 字」。
    val sessionTitle = state.sessionTitle.trim().ifBlank { fallbackTitle }
    AiAppScaffold(
        // The assistant is a full-screen tool page: never let the global
        // custom background show through here.
        containerColor = colorScheme.surface,
        topBar = {
            SmallTopAppBar(
                title = if (sessionTitle.isEmpty()) stringResource(R.string.ai_chat_title) else sessionTitle,
                navigationIcon = {
                    IconButton(onClick = {
                        haptics.tap()
                        actions.onBack()
                    }) {
                        Icon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = null,
                            tint = colorScheme.onBackground,
                        )
                    }
                },
                actions = {
                    // 顺序：清空聊天记录 → 会话历史 → 设置。
                    // 模型名原先也是个文字按钮，但它只是设置的重复入口，去掉后三个图标才有固定位次。
                    IconButton(onClick = {
                        haptics.tap()
                        clearDialog.showConfirm(
                            title = clearTitle,
                            content = clearContent,
                            confirm = clearConfirm,
                        )
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = clearTitle,
                            tint = colorScheme.onBackground,
                        )
                    }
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
                },
                // 固定为小标题居中：不接滚动行为，避免上滑时标题位移/缩放。
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .imePadding(),
        ) {
            Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical()
                    .scrollEndHaptic()
                    .nestedScroll(scroll.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = 8.dp,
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
                                actions.onSend()
                            },
                            onRefresh = actions.onRefreshSuggestions,
                        )
                    }
                }
                items(state.messages, key = { it.id }) { message ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    if (!message.streaming) {
                                        haptics.longPress()
                                        pendingDeleteId = message.id
                                        deleteDialog.showConfirm(
                                            title = deleteTitle,
                                            content = deleteContent,
                                            confirm = deleteConfirm,
                                        )
                                    }
                                },
                            )
                    ) {
                        AiMessageBubbleMiuix(
                            message = message,
                            config = state.config,
                            rootGrantedForRequest = state.rootGrantedForRequest,
                            onNavigate = actions.onNavigate,
                            onCapabilityChange = actions.onSetCapability,
                            onGrantRoot = actions.onGrantRoot,
                            onRunCode = actions.onRunCode,
                            isLastAssistant = message.id == state.messages
                                .lastOrNull { it.role == AiMessageRole.ASSISTANT }?.id,
                            toolCount = state.messages.count { it.role == AiMessageRole.TOOL && it.turnId == message.turnId },
                            onRegenerate = actions.onRegenerate,
                onEditResend = actions.onEditResend,
                        )
                    }
                }
                if (state.messages.isNotEmpty() && !state.isSending) {
                    item(key = "followups") {
                        AiFollowUpSuggestionsMiuix(
                            suggestions = state.suggestions,
                            loading = state.suggestionsLoading,
                            onSuggestion = { text ->
                                actions.onInputChange(text)
                                actions.onSend()
                            },
                            onRefresh = actions.onRefreshSuggestions,
                        )
                    }
                }
                item(key = "bottom") { Spacer(Modifier.height(4.dp)) }
            }

            state.pendingQuestion?.let { question ->
                AiQuestionPanelMiuix(
                    question = question,
                    onAnswer = actions.onAnswerQuestion,
                )
            }

                if (showJumpDown && state.messages.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 12.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(colorScheme.secondaryContainer)
                        .size(40.dp),
                ) {
                    IconButton(onClick = {
                        haptics.tap()
                        jumpScope.launch {
                            val last = listState.layoutInfo.totalItemsCount - 1
                            if (last >= 0) listState.animateScrollToItem(last)
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.ai_jump_bottom),
                        )
                    }
                }
            }
        }

        AiComposerMiuix(
                value = state.input,
                isSending = state.isSending,
                error = state.error,
                pendingImages = state.pendingImages,
                onAttachImage = actions.onAttachImage,
                onRemoveImage = actions.onRemoveImage,
                onValueChange = actions.onInputChange,
                onSend = actions.onSend,
                onStop = actions.onStop,
                onDismissError = actions.onDismissError,
            config = state.config,
            searchConfig = state.searchConfig,
            onSelectModel = actions.onSelectModel,
            onSetThinkingMode = actions.onSetThinkingMode,
            onSetSearchEnabled = actions.onSetSearchEnabled,
            onOpenSettings = actions.onOpenSettings,
            )
        }
    }

    if (showSessions) {
        OverlayDialog(
            show = true,
            title = stringResource(R.string.ai_sessions),
            onDismissRequest = { showSessions = false },
            content = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                ) {
                    items(state.sessions, key = { it.id }) { session ->
                        val active = session.id == state.activeSessionId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) colorScheme.secondaryContainer else Color.Transparent)
                                .clickable {
                                    haptics.select()
                                    actions.onSwitchSession(session.id)
                                    showSessions = false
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
                TextButton(
                    text = stringResource(R.string.ai_new_chat),
                    onClick = {
                        actions.onNewSession()
                        showSessions = false
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
        )
    }

    sessionToDelete?.let { target ->
        OverlayDialog(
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
                            showSessions = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(
                            textColor = colorScheme.error,
                        ),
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
        OverlayDialog(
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceContainerHighest)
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
            .clip(RoundedCornerShape(18.dp))
            .background(colorScheme.secondaryContainer)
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
    toolCount: Int = 0,
    onRegenerate: () -> Unit = {},
    onEditResend: (String, String) -> Unit = { _, _ -> },

) {
    val copy = rememberAiCopyText()
    val haptics = rememberAiHaptics()
    var pendingRiskCapability by remember { mutableStateOf<AiCapability?>(null) }
    var pendingRootGrant by remember { mutableStateOf(false) }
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
                        .clip(
                            RoundedCornerShape(
                                topStart = 22.dp,
                                topEnd = 22.dp,
                                bottomStart = 22.dp,
                                bottomEnd = 8.dp,
                            )
                        )
                        .background(colorScheme.primary)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = message.content,
                        style = MiuixTheme.textStyles.body1,
                        color = colorScheme.onPrimary,
                    )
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
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.ai_edit_message),
                            modifier = Modifier.size(15.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.tap()
                            copy(message.content)
                        },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Copy,
                            contentDescription = stringResource(R.string.ai_copy),
                            modifier = Modifier.size(15.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (editing) {
                var draft by remember(message.id, editing) { mutableStateOf(message.content) }
                OverlayDialog(
                    show = true,
                    title = stringResource(R.string.ai_edit_message),
                    onDismissRequest = { editing = false },
                    content = {
                        TextField(
                            value = draft,
                            onValueChange = { draft = it },
                            useLabelAsPlaceholder = false,
                            singleLine = false,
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
                                    if (draft.isNotBlank()) {
                                        editing = false
                                        onEditResend(message.id, draft)
                                    }
                                },
                                enabled = draft.isNotBlank(),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    },
                )
            }
        }

        AiMessageRole.ASSISTANT -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.Top,
            ) {
                AiAvatarImage(
                    modifier = Modifier.padding(end = 8.dp),
                    size = 34.dp,
                )
                // weight 从气泡 Box 挪到外层 Column：气泡与下方图标行共用同一宽度基准
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Box(
                        modifier = Modifier
                            .clip(
                                RoundedCornerShape(
                                    topStart = 8.dp,
                                    topEnd = 22.dp,
                                    bottomStart = 22.dp,
                                    bottomEnd = 22.dp,
                                )
                            )
                            .background(colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (message.reasoning.isNotBlank()) {
                                AiThinkingCardMiuix(
                                    reasoning = message.reasoning,
                                    reasoningMs = message.reasoningMs,
                                    streaming = message.streaming,
                                )
                            }
                            if (message.content.isNotBlank()) {
                                AiMarkdownMiuix(
                                    content = message.content,
                                    allowCodeExecution = config.allowCodeExecution,
                                    onRunCode = onRunCode,
                                )
                            }
                            if (message.streaming && message.content.isBlank() && message.reasoning.isBlank()) {
                                AiSlowStatusTextMiuix()
                            }
                            if (message.streaming && message.content.isNotBlank()) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    size = 14.dp,
                                    strokeWidth = 2.dp,
                                )
                            }
                            if (message.stopped) {
                                Text(
                                    text = stringResource(R.string.ai_generation_stopped),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                    // 气泡下方一行操作：重新生成（仅最后一条助手消息）、复制，纯图标
                    if (!message.streaming && message.content.isNotBlank()) {
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isLastAssistant) {
                                IconButton(
                                    onClick = onRegenerate,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.ai_regenerate),
                                        modifier = Modifier.size(15.dp),
                                        tint = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    copy(message.content)
                                },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Copy,
                                    contentDescription = stringResource(R.string.ai_copy),
                                    modifier = Modifier.size(15.dp),
                                    tint = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                    if (message.usage != null || message.stopped) {
                        AiUsageLineMiuix(
                            message = message,
                            toolCount = toolCount,
                            contextWindow = AiSettings.activeModel(config)?.contextWindow ?: 0,
                            showContinue = message.stopped && isLastAssistant,
                            onContinue = onRegenerate,
                        )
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
            // 卡片圆角与点击态共用同一个值：水波纹会被裁到这个形状里，四角不会溢出卡片
            val cardCorner = 16.dp
            val cardShape = RoundedCornerShape(cardCorner)
            AiAppCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = cardCorner,
                // 卡片自带内边距归零，改由内部 Column 控制，点击态才能铺满整张卡片
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(color = colorScheme.secondaryContainer),
            ) {
                Column(
                    // 执行卡片上下内边距统一为 10.dp
                    // animateContentSize：展开/收起时卡片高度平滑过渡，不靠插入空节点占位
                    // 整张卡片可点：点标题或卡片空白处都能展开/收起；clip 在 clickable 之前，水波纹按卡片圆角裁剪
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = tween(durationMillis = 220))
                        .clip(cardShape)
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
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Copy,
                                    contentDescription = stringResource(R.string.ai_copy),
                                    modifier = Modifier.size(15.dp),
                                    tint = colorScheme.onSecondaryContainer,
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
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(
                                        if (toolExpanded) R.string.ai_tool_collapse else R.string.ai_tool_expand
                                    ),
                                    modifier = Modifier
                                        .size(15.dp)
                                        .rotate(arrowRotation),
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
                                    .verticalScroll(rememberScrollState()),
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
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.tertiaryContainer)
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
                    color = colorScheme.onErrorContainer,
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
                modifier = Modifier.weight(1f).clickable { onSuggestion(prompt) },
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
                contentDescription = null,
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

/** 思考过程卡片：生成中自动展开，结束后自动折叠，点击标题随时展开。 */
@Composable
private fun AiThinkingCardMiuix(
    reasoning: String,
    reasoningMs: Long,
    streaming: Boolean,
) {
    val haptics = rememberAiHaptics()
    var expanded by remember { mutableStateOf(streaming) }
    LaunchedEffect(streaming) {
        if (!streaming) expanded = false
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colorScheme.surfaceContainerHigh)
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.select()
                    expanded = !expanded
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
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
                modifier = Modifier.weight(1f),
            )
            if (streaming) {
                CircularProgressIndicator(modifier = Modifier.size(12.dp), size = 12.dp, strokeWidth = 2.dp)
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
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
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

/** 慢模型还没吐字时轮换的提示文案。 */
@Composable
private fun AiSlowStatusTextMiuix() {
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
private fun AiUsageLineMiuix(
    message: AiChatMessage,
    toolCount: Int,
    contextWindow: Int,
    showContinue: Boolean,
    onContinue: () -> Unit,
) {
    val usage = message.usage
    val haptics = rememberAiHaptics()
    var showUsage by remember { mutableStateOf(false) }
    val speed = if (usage != null && message.generationMs > 0) {
        (usage.outputTokens * 1000L / message.generationMs).toInt()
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (summary.isNotBlank()) Text(
            text = summary,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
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
        OverlayDialog(
            show = true,
            title = stringResource(R.string.ai_usage_title),
            onDismissRequest = { showUsage = false },
            content = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (usage != null) {
                        AiUsageDetailRowMiuix(R.string.ai_usage_input, formatCompactTokens(usage.inputTokens))
                        AiUsageDetailRowMiuix(R.string.ai_usage_cached, formatCompactTokens(usage.cachedTokens))
                        AiUsageDetailRowMiuix(R.string.ai_usage_output, formatCompactTokens(usage.outputTokens))
                        if (usage.reasoningTokens > 0) {
                            AiUsageDetailRowMiuix(R.string.ai_usage_reasoning, formatCompactTokens(usage.reasoningTokens))
                        }
                        AiUsageDetailRowMiuix(R.string.ai_usage_total, formatCompactTokens(usage.totalTokens))
                        AiUsageDetailRowMiuix(
                            R.string.ai_usage_speed,
                            stringResource(R.string.ai_usage_tokens_per_sec, speed.toString()),
                        )
                        if (message.generationMs > 0) {
                            AiUsageDetailRowMiuix(
                                R.string.ai_usage_duration,
                                formatDurationShort(message.generationMs),
                            )
                        }
                        if (contextWindow > 0) {
                            AiUsageDetailRowMiuix(
                                R.string.ai_usage_context,
                                stringResource(
                                    R.string.ai_usage_context_window,
                                    formatCompactTokens(usage.inputTokens),
                                    formatCompactTokens(contextWindow),
                                ),
                            )
                        }
                    }
                    if (message.reasoningMs > 0) {
                        AiUsageDetailRowMiuix(
                            R.string.ai_thought_process,
                            formatDurationShort(message.reasoningMs),
                        )
                    }
                }
            },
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
    onAttachImage: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onDismissError: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(visible = error != null) {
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
                        color = colorScheme.onErrorContainer,
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_close),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
        PendingImagesRow(images = pendingImages, onRemove = onRemoveImage)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colorScheme.surfaceContainerHigh)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onAttachImage, enabled = !isSending) {
                    Text(
                        text = "+",
                        style = MiuixTheme.textStyles.title1,
                        color = colorScheme.primary,
                    )
                }
                TextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = stringResource(R.string.ai_chat_input_hint),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = if (isSending) onStop else onSend,
                    enabled = isSending || value.isNotBlank(),
                ) {
                    Icon(
                        imageVector = if (isSending) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(
                            if (isSending) R.string.ai_stop else R.string.ai_send
                        ),
                        tint = colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AiDisclaimerDialogMiuix(
    onAccept: () -> Unit,
    onExit: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    var checked by remember { mutableStateOf(false) }
    OverlayDialog(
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
    var phraseInput by remember(kind, phrase) { mutableStateOf("") }
    val phraseMatches = phrase == null || phraseInput.trim().equals(phrase, ignoreCase = true)
    OverlayDialog(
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
                TextField(
                    value = phraseInput,
                    onValueChange = { phraseInput = it.take(32) },
                    label = stringResource(R.string.ai_advanced_phrase),
                    useLabelAsPlaceholder = true,
                    maxLines = 1,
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
