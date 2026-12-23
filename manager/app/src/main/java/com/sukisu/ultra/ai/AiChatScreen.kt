package com.sukisu.ultra.ai

import android.content.Intent
import android.net.Uri
import com.sukisu.ultra.R

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.ai.local.ui.CoolapkCaptchaGate
import kotlinx.coroutines.launch

/**
 * One conversation shared by the chat screen and the home-card status, so the
 * home entry can show a running request after navigating back.
 */
@Composable
fun rememberAiChatViewModel(): AiChatViewModel {
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    return if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
}

@Composable
private fun rememberShowAiHomeCard(): Boolean {
    val host = AiAssistant.requireHost()
    var show by remember { mutableStateOf(host.showAiHomeCard()) }
    DisposableEffect(host) {
        val registration = host.registerShowAiHomeCardListener {
            show = host.showAiHomeCard()
        }
        onDispose { registration.close() }
    }
    return show
}

private data class AiShareMessage(
    val target: AiChatMessage,
    val user: AiChatMessage?,
    val assistantImages: List<String>,
)

/**
 * The assistant chat. Navigation is delegated to the host: [onClose] pops the
 * chat, [onOpenSettings] pushes the settings page, and [onNavigate] handles a
 * tool's host-defined destination.
 */
@Composable
fun AiChatScreen(
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onNavigate: (AiNavigationTarget) -> Unit,
    miuix: Boolean = false,
) {
    val model = rememberAiChatViewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    // 备份恢复会整体换掉会话表，但 ViewModel 挂在 Activity 上还在：重新进入聊天页时
    // 查一次恢复版本号，变了就按新会话重建消息列表（没恢复过时是空操作）。
    LaunchedEffect(model) { model.syncAfterRestore() }
    // 用与实际发送相同的解析路径，避免 currentProviderId 无 key 时检测到别的供应商。
    val activeResolved = AiSettings.resolveActiveProvider(state.config)
    val activeProvider = activeResolved.provider
    val activeModel = activeResolved.model
    val imageModelId = activeResolved.modelId
    val imageModelKey = listOf(
        imageModelId,
        activeProvider?.id,
        activeProvider?.endpoint,
        activeProvider?.modelsDevProviderKey,
        activeModel?.imagesKnown,
        activeModel?.imagesResolved,
        activeModel?.supportsImages,
    )
    val initialImageSupport = remember(imageModelKey) {
        ModelCatalog.cachedImageInputSupport(activeProvider, imageModelId)
    }
    var imageInputSupport by remember(imageModelKey) { mutableStateOf(initialImageSupport) }
    var imageInputChecking by remember(imageModelKey) {
        mutableStateOf(initialImageSupport == AiImageInputSupport.Unknown)
    }
    LaunchedEffect(imageModelKey) {
        val current = ModelCatalog.cachedImageInputSupport(activeProvider, imageModelId)
        imageInputSupport = current
        imageInputChecking = current == AiImageInputSupport.Unknown
        if (current == AiImageInputSupport.Unknown) {
            val resolved = ModelCatalog.imageInputSupport(activeProvider, imageModelId)
            imageInputSupport = resolved
            imageInputChecking = false
            if (resolved != AiImageInputSupport.Unknown) {
                model.rememberImageInputSupport(resolved)
            }
        }
    }
    val latestState = rememberUpdatedState(state)
    val latestOnClose = rememberUpdatedState(onClose)
    val latestOnOpenSettings = rememberUpdatedState(onOpenSettings)
    val latestOnNavigate = rememberUpdatedState(onNavigate)
    val context = LocalContext.current
    val localNetworkPermissionDenied = stringResource(R.string.ai_local_network_permission_denied)
    val homeEntryEnabled = rememberShowAiHomeCard()
    var disclaimerAccepted by remember {
        mutableStateOf(AiDisclaimer.isAccepted(context))
    }
    val latestDisclaimerAccepted = rememberUpdatedState(disclaimerAccepted)

    LaunchedEffect(homeEntryEnabled) {
        if (!homeEntryEnabled) {
            model.stop()
            onClose()
        }
    }

    val currentHomeEntryEnabled by rememberUpdatedState(homeEntryEnabled)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // 从后台回到页面时，输入框的焦点还在，窗口拿回焦点时系统会替它重连输入法，看起来像「自动弹键盘」。
    // 用 ON_STOP 判断「真的进了后台」：切到别的 App 一定走 STOP，普通弹窗只走 PAUSE，
    // 这样用户点输入框打字时不会被误清焦点。
    var stoppedInBackground by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stoppedInBackground = true }
    LifecycleResumeEffect(model) {
        if (!currentHomeEntryEnabled) {
            model.stop()
            onClose()
        } else {
            model.refreshConfig()
            // 宿主可能比 ViewModel 晚装配好，那时 init 里的订阅是空跑；回到前台再补一次。
            model.observeFlashState()
            if (disclaimerAccepted) model.ensureSuggestions()
            if (stoppedInBackground) {
                stoppedInBackground = false
                // 清焦点后输入法不会再被重连，键盘保持收起；再次点输入框仍能正常弹出。
                // 不用 force：force 会连带清掉输入框自身的焦点态，回来点输入框可能要先点两下。
                focusManager.clearFocus()
                keyboardController?.hide()
            }
        }
        onPauseOrDispose { }
    }

    LaunchedEffect(state.messages.isEmpty(), disclaimerAccepted) {
        if (disclaimerAccepted && state.messages.isEmpty()) model.ensureSuggestions()
    }

    val attachScreenshotLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { model.attachImage(it) } }
    val attachFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { model.attachFile(it) } }
    val attachMediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { model.attachFile(it) } }
    val attachDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { model.attachFile(it) } }
    val openImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> model.onFilePicked(uri) }
    val createImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/*")
    ) { uri -> model.onFilePicked(uri) }
    val openFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> model.onFilePicked(uri) }
    val createFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> model.onFilePicked(uri) }
    LaunchedEffect(state.pendingFilePicker?.id) {
        val request = state.pendingFilePicker ?: return@LaunchedEffect
        when (request.mode) {
            AiFilePickerMode.OPEN_IMAGE ->
                openImageLauncher.launch(arrayOf("image/*"))
            AiFilePickerMode.CREATE_IMAGE ->
                createImageLauncher.launch(request.suggestedName.ifBlank { "theme-image.png" })
            AiFilePickerMode.OPEN_FILE ->
                openFileLauncher.launch(arrayOf("*/*"))
            AiFilePickerMode.CREATE_FILE ->
                createFileLauncher.launch(request.suggestedName.ifBlank { "SukiSU-file" })
        }
    }

    var pendingNetworkAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val networkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingNetworkAction?.invoke()
        } else {
            model.reportError(localNetworkPermissionDenied)
        }
        pendingNetworkAction = null
    }
    val runWithLocalNetwork: (() -> Unit) -> Unit = remember(context) {
        { action ->
            if (AiLocalNetwork.needsPermission(context, latestState.value.config)) {
                pendingNetworkAction = action
                networkPermissionLauncher.launch(AiLocalNetwork.PERMISSION)
            } else {
                action()
            }
        }
    }

    var pendingRunCommand by remember { mutableStateOf<String?>(null) }
    // 分享图：只记录消息 id，渲染内容从当前消息表实时取，避免复制正文。
    var shareMessageId by remember { mutableStateOf<String?>(null) }
    // 多张助手图片多选分享、Markdown 导出确认、后台任务面板的状态都放在页面层，
    // 弹窗盖住整页且不随会话列表滚动重建。
    var shareImagePaths by remember { mutableStateOf<List<String>?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportIncludeThinking by remember { mutableStateOf(AiExportPrefs.includeThinking(context)) }
    var pendingExportMarkdown by remember { mutableStateOf<String?>(null) }
    var showBackgroundTasks by remember { mutableStateOf(false) }
    var backgroundTasks by remember { mutableStateOf(listOf<AiBackgroundTask>()) }
    val uiScope = rememberCoroutineScope()
    LaunchedEffect(state.flashState) {
        backgroundTasks = mergeBackgroundTasks(backgroundTasks, state.flashState)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val markdown = pendingExportMarkdown
        pendingExportMarkdown = null
        if (uri != null && markdown != null) {
            uiScope.launch {
                val ok = writeExportToUri(context, uri, markdown)
                android.widget.Toast.makeText(
                    context,
                    context.getString(if (ok) R.string.ai_export_saved else R.string.ai_export_failed),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val runDialog = rememberAiConfirmDialog(
        if (miuix) AiUiMode.Miuix else AiUiMode.Material,
        onConfirm = {
            pendingRunCommand?.let(model::runCodeBlock)
            pendingRunCommand = null
        },
        onDismiss = { pendingRunCommand = null },
    )
    val runTitle = stringResource(R.string.ai_run_code_title)
    val runMessage = stringResource(R.string.ai_run_code_message)
    val runConfirm = stringResource(R.string.ai_run_code_confirm)

    // 快捷条要求落到设置页的某一组：先把目标登记进一次性信使，再交给宿主导航。
    val openSettings: (AiSettingsTarget?) -> Unit = remember {
        { target ->
            if (target != null) AiSettingsFocus.request(target)
            latestOnOpenSettings.value()
        }
    }

    // 所有由用户点击触发的动作统一在入口处震一下；输入框、滑杆等连续输入不包。
    val haptics = rememberAiHaptics()
    fun tapped(action: () -> Unit): () -> Unit = {
        haptics.tap()
        action()
    }

    fun <T> tapped(action: (T) -> Unit): (T) -> Unit = {
        haptics.tap()
        action(it)
    }

    val actions = remember(model, miuix, runDialog, runWithLocalNetwork, openSettings) {
        AiChatActions(
        onBack = { latestOnClose.value() },
        onInputChange = model::onInputChange,
        onSend = tapped {
            if (latestDisclaimerAccepted.value) {
                runWithLocalNetwork { model.send() }
            }
        },
        onStop = tapped(model::stop),
        onClearAllSessions = tapped(model::clearAllSessions),
        onApprove = tapped(model::approvePending),
        onApproveAlways = tapped(model::approveAlwaysForRequest),
        onDeny = tapped(model::denyPending),
        onOpenSettings = tapped(openSettings),
        onGrantRoot = tapped(model::grantRootForRequest),
        onAnswerQuestion = tapped(model::answerQuestion),
        onRunCode = tapped { code ->
            pendingRunCommand = code
            val preview = if (code.length > 600) code.take(600) + "\n…" else code
            runDialog.showConfirm(
                title = runTitle,
                content = "$runMessage\n\n$preview",
                confirm = runConfirm,
            )
        },
        onDeleteMessage = tapped(model::deleteMessage),
        onNewSession = tapped(model::newSession),
        onSwitchSession = model::switchSession,
        onDeleteSession = tapped(model::deleteSession),
        onRenameSession = { id, title -> model.renameSession(id, title) },
        onRegenerate = tapped(model::regenerate),
        onShareMessage = { id -> shareMessageId = id },
        onShareImages = { paths -> shareImagePaths = paths },
        onExportConversation = tapped { showExportDialog = true },
        onOpenBackgroundTasks = tapped { showBackgroundTasks = true },
        onDismissError = tapped(model::clearError),
        onRetryError = tapped(model::retryLastError),
        onDismissErrorMessage = model::dismissErrorMessage,
        onClearAllErrors = tapped(model::clearAllErrors),
        onErrorAction = { action ->
            when (action.target) {
                AiErrorRecoveryTarget.OPEN_AI_SETTINGS -> openSettings(AiSettingsTarget.Model)
                AiErrorRecoveryTarget.OPEN_WRITE_PERMISSIONS -> openSettings(AiSettingsTarget.WriteScope)
                AiErrorRecoveryTarget.OPEN_SEARCH_SETTINGS -> openSettings(AiSettingsTarget.Search)
                AiErrorRecoveryTarget.RETRY -> model.retryLastError()
                AiErrorRecoveryTarget.OPEN_NETWORK_SETTINGS -> openSettings(AiSettingsTarget.Model)
                AiErrorRecoveryTarget.NONE -> {
                    val url = action.url
                    if (url != null && isHttpUrl(url)) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                }
            }
        },
        onRefreshSuggestions = tapped {
            if (latestDisclaimerAccepted.value) {
                runWithLocalNetwork { model.refreshSuggestions() }
            }
        },
        onRefreshStarters = tapped {
            if (latestDisclaimerAccepted.value) {
                runWithLocalNetwork { model.refreshStarterCards() }
            }
        },
        onAttachImage = tapped {
            attachScreenshotLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onPasteClipboard = tapped {
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            val clip = clipboard?.primaryClip
            val item = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
            val uri = item?.uri
            val text = item?.let { runCatching { it.coerceToText(context)?.toString() }.getOrNull() }
            when {
                uri != null -> model.attachClipboardUri(uri)
                !text.isNullOrBlank() -> model.handlePastedText(text)
                else -> android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.ai_clipboard_empty),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        },
        onRemoveImage = tapped(model::removePendingImage),
        onPickImage = tapped {
            attachScreenshotLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onPickFile = tapped { attachFileLauncher.launch(arrayOf("*/*")) },
        onPickMedia = tapped { attachMediaLauncher.launch(arrayOf("audio/*", "video/*")) },
        onPickDocument = tapped {
            attachDocumentLauncher.launch(
                arrayOf(
                    "application/pdf",
                    "text/*",
                    "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-powerpoint",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                )
            )
        },
        onRemoveFile = tapped(model::removePendingFile),
        onToggleSessionMcp = { id, enabled ->
            haptics.tap()
            model.setSessionMcpEnabled(id, enabled)
        },
        onAddMcpServer = model::addMcpServer,
        onRefreshMcpServers = model::refreshMcpServers,
        onResumeQueue = tapped(model::resumeQueue),
        onEditQueued = model::editQueued,
        onDeleteQueued = tapped(model::removeQueued),
        onEditResend = model::editAndResend,
        onStartEditMessage = model::startEditMessage,
        onUpdateEditingText = model::updateEditingText,
        onCancelEditMessage = model::cancelEditMessage,
        onSetCapability = model::setCapability,
        onSelectModel = model::selectModel,
        onSetThinkingMode = model::setThinkingMode,
        onSetSearchEnabled = model::setSearchEnabled,
        onNavigate = tapped { target -> latestOnNavigate.value(target) },
        onFlashAdopt = model::adoptFlashState,
        onFlashOpen = tapped(model::openFlashDialog),
        onFlashClose = tapped(model::closeFlashDialog),
        onFlashReboot = tapped(model::rebootAfterFlash),
        onFlashUninstall = tapped(model::uninstallFlashResidue),
        onFlashCancel = tapped(model::cancelFlash),
        onFlashAsk = tapped(model::askAboutFlash),
        )
    }

    // 刷入期间屏幕不能自己熄：脚本常停在「按音量键继续」，黑屏后用户看不到提示。
    // 挂在 Activity Window 上而不是某个卡片 View 上：卡片滚出视口会被 LazyColumn 回收，
    // 挂在卡片上的常亮会跟着失效，而刷入其实还在跑。
    AiKeepScreenOn(active = state.flashState?.isRunning == true)

    // 会话切换时重建聊天子树，滚动位置、跟随状态、钉住状态不能跨会话沿用。
    key(state.activeSessionId) {
        if (state.isRestoring) {
            // 恢复后在 IO 线程读会话，读完前用占位页盖住旧消息，避免同步读大会话卡住主线程。
            AiChatRestoreLoading(miuix = miuix)
        } else if (miuix) {
            AiChatMiuix(
                state = state,
                actions = actions,
                imageInputSupport = imageInputSupport,
                imageInputChecking = imageInputChecking,
            )
        } else {
            AiChatMaterial(
                state = state,
                actions = actions,
                imageInputSupport = imageInputSupport,
                imageInputChecking = imageInputChecking,
            )
        }
    }

    // 刷入浮层挂在聊天页外层：卡片在聊天流里，浮层要盖住整页，且不随列表滚动重建。
    if (miuix) {
        AiModuleFlashDialogMiuix(
            show = state.flashDialogVisible,
            state = state.flashState,
            softReboot = state.flashSoftReboot,
            onDismiss = actions.onFlashClose,
            onReboot = actions.onFlashReboot,
            onUninstall = actions.onFlashUninstall,
            onCancel = actions.onFlashCancel,
            onAsk = actions.onFlashAsk,
            // 这个模块的残留已经清理过：浮层要把「卸载残留」换成不可点的「已清理」。
            // flashState 可能为 null（无任务），contains 不接受可空 String，所以先 let 再判 == true。
            cleaned = state.flashState?.let { it.id in state.flashCleanedIds } == true,
        )
    } else {
        AiModuleFlashDialogMaterial(
            show = state.flashDialogVisible,
            state = state.flashState,
            softReboot = state.flashSoftReboot,
            onDismiss = actions.onFlashClose,
            onReboot = actions.onFlashReboot,
            onUninstall = actions.onFlashUninstall,
            onCancel = actions.onFlashCancel,
            onAsk = actions.onFlashAsk,
            cleaned = state.flashState?.let { it.id in state.flashCleanedIds } == true,
        )
    }

    // 酷安人机验证：工具命中易盾挑战时弹一次，验完凭证落盘、原请求原地重试。
    // 挂在聊天页外层而不是某张卡片上：验证窗要盖住整页，也不该随消息滚出视口就消失。
    CoolapkCaptchaGate(miuix = miuix)

    val shareMessage = shareMessageId?.let { id ->
        val index = state.messages.indexOfLast { it.id == id }
        if (index < 0) {
            null
        } else {
            val target = state.messages[index]
            val user = state.messages.take(index)
                .lastOrNull { it.role == AiMessageRole.USER }
            // 工具生成的图片挂在同轮 TOOL 消息的 imagePath / imagePaths 上，按时间线反查所属 Turn 一并带进分享图。
            val turn = buildAiTimeline(state.messages)
                .filterIsInstance<AiTimelineEntry.Turn>()
                .firstOrNull { entry -> entry.messages.any { it.id == id } }
            AiShareMessage(target, user, collectMessageImagePaths(turn?.messages.orEmpty()))
        }
    }
    if (shareMessage != null) {
        AiShareDialog(
            assistant = shareMessage.target.content,
            title = state.sessionTitle,
            userPrompt = shareMessage.user?.content,
            miuix = miuix,
            onDismiss = { shareMessageId = null },
            userImages = shareMessage.user?.images.orEmpty(),
            userFiles = shareMessage.user?.files.orEmpty(),
            assistantImages = shareMessage.assistantImages,
        )
    }

    if (showExportDialog) {
        if (miuix) {
            AiExportDialogMiuix(
                includeThinking = exportIncludeThinking,
                onToggleThinking = { value ->
                    exportIncludeThinking = value
                    AiExportPrefs.setIncludeThinking(context, value)
                },
                onConfirm = {
                    val now = System.currentTimeMillis()
                    pendingExportMarkdown = buildConversationMarkdown(
                        title = state.sessionTitle,
                        exportedAtMillis = now,
                        messages = state.messages,
                        options = AiExportOptions(includeThinking = exportIncludeThinking),
                    )
                    showExportDialog = false
                    exportLauncher.launch(
                        safeExportFileName(state.sessionTitle, now) + ".md"
                    )
                },
                onDismiss = { showExportDialog = false },
            )
        } else {
            AiExportDialogMaterial(
                includeThinking = exportIncludeThinking,
                onToggleThinking = { value ->
                    exportIncludeThinking = value
                    AiExportPrefs.setIncludeThinking(context, value)
                },
                onConfirm = {
                    val now = System.currentTimeMillis()
                    pendingExportMarkdown = buildConversationMarkdown(
                        title = state.sessionTitle,
                        exportedAtMillis = now,
                        messages = state.messages,
                        options = AiExportOptions(includeThinking = exportIncludeThinking),
                    )
                    showExportDialog = false
                    exportLauncher.launch(
                        safeExportFileName(state.sessionTitle, now) + ".md"
                    )
                },
                onDismiss = { showExportDialog = false },
            )
        }
    }

    if (showBackgroundTasks) {
        val onCancelTask: (String) -> Unit = { id ->
            if (state.flashState?.id == id) model.cancelFlash()
        }
        if (miuix) {
            AiBackgroundTaskPanelMiuix(
                tasks = backgroundTasks,
                onCancel = onCancelTask,
                onDismiss = { showBackgroundTasks = false },
            )
        } else {
            AiBackgroundTaskPanelMaterial(
                tasks = backgroundTasks,
                onCancel = onCancelTask,
                onDismiss = { showBackgroundTasks = false },
            )
        }
    }

    shareImagePaths?.let { paths ->
        var selected by remember(paths) { mutableStateOf(selectAll(paths)) }
        val onToggle: (String) -> Unit = { path -> selected = toggleSelection(selected, path) }
        val onShare: () -> Unit = {
            val chosen = selectedPathsInOrder(paths, selected)
            shareImagePaths = null
            if (chosen.isNotEmpty()) {
                uiScope.launch {
                    val ok = shareAiImageFiles(context, chosen, state.sessionTitle)
                    if (!ok) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.ai_share_images_failed),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        if (miuix) {
            AiMultiImageShareDialogMiuix(
                paths = paths,
                selected = selected,
                onToggle = onToggle,
                onSelectAll = { selected = selectAll(paths) },
                onShare = onShare,
                onDismiss = { shareImagePaths = null },
            )
        } else {
            AiMultiImageShareDialogMaterial(
                paths = paths,
                selected = selected,
                onToggle = onToggle,
                onSelectAll = { selected = selectAll(paths) },
                onShare = onShare,
                onDismiss = { shareImagePaths = null },
            )
        }
    }

    if (!disclaimerAccepted) {
        val onAccept = {
            AiDisclaimer.accept(context)
            disclaimerAccepted = true
        }
        val onExit = onClose
        if (miuix) {
            AiDisclaimerDialogMiuix(onAccept = onAccept, onExit = onExit)
        } else {
            AiDisclaimerDialogMaterial(onAccept = onAccept, onExit = onExit)
        }
    }
}

@Immutable
data class AiChatActions(
    val onBack: () -> Unit,
    val onInputChange: (String) -> Unit,
    val onSend: () -> Unit,
    val onStop: () -> Unit,
    val onClearAllSessions: () -> Unit,
    val onApprove: () -> Unit,
    val onApproveAlways: () -> Unit,
    val onDeny: () -> Unit,
    /** 打开助手设置；带上目标分组时，设置页会滚到那一组并高亮。 */
    val onOpenSettings: (AiSettingsTarget?) -> Unit,
    val onGrantRoot: () -> Unit,
    val onAnswerQuestion: (AiQuestionAnswer?) -> Unit,
    val onRunCode: (String) -> Unit,
    val onDeleteMessage: (String) -> Unit,
    val onNewSession: () -> Unit = {},
    val onSwitchSession: (String) -> Unit = {},
    val onDeleteSession: (String) -> Unit = {},
    /** 重命名会话；参数是会话 id 与新标题（调用侧已做非空/长度校验）。 */
    val onRenameSession: (String, String) -> Unit = { _, _ -> },
    val onRegenerate: () -> Unit,
    /** 打开分享图预览；参数是助手消息 id。 */
    val onShareMessage: (String) -> Unit = {},
    val onEditResend: (String, String) -> Unit = { _, _ -> },
    val onStartEditMessage: (String, String) -> Unit = { _, _ -> },
    val onUpdateEditingText: (String, String) -> Unit = { _, _ -> },
    val onCancelEditMessage: () -> Unit = {},
    val onDismissError: () -> Unit,
    val onRetryError: () -> Unit = {},
    val onDismissErrorMessage: (String) -> Unit = {},
    val onClearAllErrors: () -> Unit = {},
    val onErrorAction: (AiErrorAction) -> Unit = {},
    val onRefreshSuggestions: () -> Unit,
    /** 欢迎页提问卡「换一批」：有模型时由模型生成新卡片，否则轮换本地内置卡片。 */
    val onRefreshStarters: () -> Unit = onRefreshSuggestions,
    val onNavigate: (AiNavigationTarget) -> Unit,
    val onSetCapability: (AiCapability, Boolean) -> Unit,
    /** Opens the system picker so the user can attach a screenshot. */
    val onAttachImage: () -> Unit,
    val onPasteClipboard: () -> Unit = {},
    /** Removes one attached screenshot by index. */
    val onRemoveImage: (Int) -> Unit,
    /** 加号弹层里的图片入口：打开系统选图并作为图片附件。 */
    val onPickImage: () -> Unit = {},
    /** 加号弹层里的文件入口：打开系统文件选择器并作为文件附件。 */
    val onPickFile: () -> Unit = {},
    /** 加号弹层里的媒体入口：音频 / 视频文件。 */
    val onPickMedia: () -> Unit = {},
    /** 加号弹层里的文档入口：PDF / 文本 / Office 文档。 */
    val onPickDocument: () -> Unit = {},
    /** 移除一个待发送文件附件。 */
    val onRemoveFile: (Int) -> Unit = {},
    /** 切换当前会话是否启用某个 MCP 服务。 */
    val onToggleSessionMcp: (String, Boolean) -> Unit = { _, _ -> },
    /** 从聊天页加号弹层新增一个 MCP 服务器（写库并刷新列表）。 */
    val onAddMcpServer: (AiMcpServer) -> Unit = {},
    /** 打开加号弹层的 MCP 页时刷新已启用服务器的工具清单（用于显示「已启用 N 个工具」）。 */
    val onRefreshMcpServers: () -> Unit = {},
    /** 继续发送被暂停的待发送队列。 */
    val onResumeQueue: () -> Unit = {},
    /** 编辑一条待发送消息的文本。 */
    val onEditQueued: (String, String) -> Unit = { _, _ -> },
    /** 删除一条待发送消息。 */
    val onDeleteQueued: (String) -> Unit = {},
    /** 输入框里的模型快捷切换。 */
    val onSelectModel: (String) -> Unit = {},
    /** 输入框里的推理强度快捷切换。 */
    val onSetThinkingMode: (AiThinkingMode) -> Unit = {},
    /** 输入框里的联网搜索总开关。 */
    val onSetSearchEnabled: (Boolean) -> Unit = {},
    /** 点历史刷入卡片时，把落盘的终态快照接管成当前状态。 */
    val onFlashAdopt: (AiModuleFlashState) -> Unit = {},
    /** 展开模块刷入全屏浮层（点聊天流里的进度卡片）。 */
    val onFlashOpen: () -> Unit = {},
    /** 收起刷入浮层。 */
    val onFlashClose: () -> Unit = {},
    /** 刷入完成后直接重启（软/硬由设置里的软重启偏好决定）。 */
    val onFlashReboot: () -> Unit = {},
    /** 刷入失败后卸载残留模块；参数是这条刷入自己的模块 id。 */
    val onFlashUninstall: (String) -> Unit = {},
    /** 取消还在下载阶段的刷入任务。 */
    val onFlashCancel: () -> Unit = {},
    /** 把刷入结果带回对话，让助手解读。 */
    val onFlashAsk: () -> Unit = {},
    /** 打开会话导出 Markdown 确认弹窗。 */
    val onExportConversation: () -> Unit = {},
    /** 打开后台任务面板。 */
    val onOpenBackgroundTasks: () -> Unit = {},
    /** 助手轮次含多张图片时打开多选分享弹窗。 */
    val onShareImages: (List<String>) -> Unit = {},
)
