package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiModuleFlashService
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.local.LocalMcpServer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLConnection
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlin.time.Duration.Companion.milliseconds

/** Longest edge kept when a picked screenshot is re-encoded for upload. */
private const val MAX_IMAGE_EDGE = 1568

/** How many screenshots may be attached to a single message. */
private const val MAX_PENDING_IMAGES = 5

/** How many arbitrary files may be attached to a single message. */
private const val MAX_PENDING_FILES = 5

/** 10 MB raw file cap; base64 is checked again when building the API payload. */
private const val MAX_FILE_BYTES = 10L * 1024 * 1024

/** 生成中待发送队列的上限；超出后拒绝新入队并给出提示，不静默丢弃已起草的消息。 */
private const val MAX_QUEUED_MESSAGES = 8

/**
 * 旧版单会话历史（SharedPreferences 的 chat_history）保留的条数上限。
 *
 * 它只是给老版本 / 老归档兼容用的副本：每轮都整段序列化写进 prefs，条数太多会拖慢
 * 每轮收尾。完整会话由 AiSessionStore 按会话存（最多 500 条）。
 */
private const val LEGACY_HISTORY_MAX_TURNS = 100

/**
 * Downscales a picked image and re-encodes it as JPEG/80 before base64.
 *
 * Vision endpoints reject very large payloads and mobile data makes big bodies
 * expensive, so the picture is resized rather than sent as-is.
 */
private fun decodeForUpload(context: Context, uri: Uri): AiImage {
    // 有界读取：最大 20 MB，超过立刻抛 AiImageTooLargeException（由 attachImage 区分提示），
    // 避免异常 ContentProvider 塞超大文件把整个文件读进内存导致 OOM。
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        readBoundedBytes(input, MAX_IMAGE_PICK_BYTES) ?: throw AiImageTooLargeException()
    } ?: error("cannot open picked image")
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("not an image")
    val longest = maxOf(bitmap.width, bitmap.height)
    val scaled = if (longest > MAX_IMAGE_EDGE) {
        val ratio = MAX_IMAGE_EDGE.toFloat() / longest
        Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    } else {
        bitmap
    }
    val output = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 80, output)
    if (scaled !== bitmap) scaled.recycle()
    bitmap.recycle()
    return AiImage(
        mimeType = "image/jpeg",
        base64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP),
    )
}

enum class AiMessageRole { USER, ASSISTANT, TOOL, ERROR }

// List 字段会让整个类被判成不稳定，流式时其它消息只能跟着重组；这里显式承诺不可变。
@Immutable
data class AiChatMessage(
    val id: String,
    val role: AiMessageRole,
    val content: String,
    val streaming: Boolean = false,
    /** 思考过程（reasoning / thinking），与正文分开保存。 */
    val reasoning: String = "",
    /** 本轮思考耗时，毫秒；0 表示没有思考内容。 */
    val reasoningMs: Long = 0,
    /** 本轮从发请求到收尾的耗时，毫秒；用于显示生成速度。 */
    val generationMs: Long = 0,
    /** 从发出请求到收到第一个正文/思考 token 的耗时，毫秒；0 表示未记录。 */
    val firstTokenMs: Long = 0,
    /** 本轮请求累计的 token 用量，仅助手消息会带。 */
    val usage: AiUsage? = null,
    /** 当前工具回合的单轮 token 用量；用于计算本轮速度，避免多轮累计值高估。 */
    val roundUsage: AiUsage? = null,
    /**
     * 本回合所有请求轮次「真正在吐 token」的时间之和（毫秒）。
     * -1 表示未记录（旧历史），展示时退回旧口径；0 表示已记录但没有流式吐字阶段
     * （非流式响应），此时不显示速度。多轮工具调用时，平均速度与「生成耗时」
     * 以它为准，才能和累计的「输出」token 对得上。
     */
    val turnStreamMs: Long = -1,
    /** 用户主动停止时置位，用来显示「已停止」而不是正常完成。 */
    val stopped: Boolean = false,
    /** 同一轮对话（含工具往返）共用的分组 id。 */
    val turnId: String = "",
    val toolName: String? = null,
    /** Set by open_app_page for a clickable tool-card button. */
    val navigation: AiNavigationTarget? = null,
    val navigationTitle: String? = null,
    /**
     * 工具卡片（导航按钮 / 刷入卡 / 图片条 / 能力面板）相对回复正文的位置。
     * 模型通过工具参数 `placement` 指定，默认 [AiCardPlacement.AFTER_TEXT] 排在正文下方的底部。
     */
    val cardPlacement: AiCardPlacement = AiCardPlacement.DEFAULT,
    /** 工具卡片的稳定 id；正文中的 `[[ui_card:<cardId>]]` 标记据此把卡片插到任意段落位置。 */
    val cardId: String? = null,
    /** Set when a write tool was blocked by a disabled capability. */
    val capability: AiCapability? = null,
    /** 用户消息随文发送的图片；随会话附件旁路快照持久化，重启后仍可显示/点开大图。 */
    val images: List<AiImage> = emptyList(),
    /** 用户消息随文发送的文件；随会话附件旁路快照持久化，重启后仍可点开系统「打开方式」。 */
    val files: List<AiFileAttachment> = emptyList(),
    /** Local image produced or selected by an image tool. */
    val imagePath: String? = null,
    /** MCP 工具返回的图片落盘路径（可能多张），只有工具消息会用到。 */
    val imagePaths: List<String> = emptyList(),
    /** 思考开始时间（助手）或工具实际开始执行时间（工具），uptimeMillis；0 表示未记录。 */
    val startedAt: Long = 0,
    /** 思考结束时间（助手）或工具执行结束时间（工具），uptimeMillis；0 表示未记录。 */
    val finishedAt: Long = 0,
    /** 工具调用的原始参数 JSON，供底部详情面板展示。 */
    val toolArguments: String = "",
    /** 模块刷入任务 id；非刷入工具为 null。卡片据此订阅宿主侧的刷入状态。 */
    val flashId: String? = null,
    /**
     * 刷入终态快照；工具返回时抄自宿主状态。
     *
     * 宿主状态只活在进程内存里，进程被回收后重进会话就查不到这条任务，卡片会整块消失。
     * 有快照兜底，历史会话里仍能画出结果卡片（只读，进度类字段不再变）。
     */
    val flashSnapshot: AiFlashSnapshot? = null,
    /**
     * 助手消息内部按事件顺序记录的内容分段（思考/正文可交错）。
     *
     * 对齐 rikkahub 的 UIMessagePart：正文与思考不再靠两个聚合字段排序，而是按模型
     * 实际吐出的先后存入 parts；旧数据或尚未写出首段增量时为空，由
     * [effectiveParts] 按旧字段兜底推导。
     */
    val parts: List<AiMessagePart> = emptyList(),
    /** 搜索工具产出的结构化来源；旧会话为空时由工具正文回退解析。 */
    val sources: List<AiCitationSource> = emptyList(),
    /** ERROR 消息是否可安全重试（仅瞬态网络/超时/限流/5xx）；旧消息默认 false。 */
    val retryable: Boolean = false,
)

/**
 * 是否作为轮次落盘（同时决定附件快照里的序号）。
 *
 * 除了有正文/思考的消息，只发了图片或文件、正文为空的用户消息也必须保留，
 * 否则重启后这条消息连同附件会一起从历史里消失。正文空白但带工具生成图路径
 * （imagePath/imagePaths）的工具消息同样保留，否则重启后对应的图片条会消失。
 */
internal fun AiChatMessage.isPersistedTurn(): Boolean {
    if (role != AiMessageRole.USER && role != AiMessageRole.ASSISTANT && role != AiMessageRole.TOOL) return false
    val hasToolImage = role == AiMessageRole.TOOL && (!imagePath.isNullOrBlank() || imagePaths.isNotEmpty())
    val hasParts = role == AiMessageRole.ASSISTANT && parts.any { it.text.isNotBlank() }
    return content.isNotBlank() || reasoning.isNotBlank() || hasParts ||
        images.isNotEmpty() || files.isNotEmpty() || hasToolImage
}

/**
 * 落盘历史的纯变换：过滤可持久化轮次 → 取最近 [AiSessionStore.MAX_TURNS_PER_SESSION] 条 →
 * 映射成 [AiTurn] + 附件组（与 persistHistory 落盘口径一致）。抽成纯函数便于
 * 单测直接验证保存-重载闭环；消息顺序、条数上限与附件快照按序号对齐的规则保持不变。
 */
/** 当前消息列表按落盘口径一共有多少「轮次」，用于上下文检查点的「已覆盖 / 总共」展示。 */
internal fun countPersistedTurns(messages: List<AiChatMessage>): Int =
    messages.count { it.isPersistedTurn() }.coerceAtMost(AiSessionStore.MAX_TURNS_PER_SESSION)

internal fun buildPersistedHistory(
    messages: List<AiChatMessage>,
): List<Pair<AiTurn, AiAttachmentGroup>> =
    messages
        .filter { it.isPersistedTurn() }
        .takeLast(AiSessionStore.MAX_TURNS_PER_SESSION)
        .map { message ->
            AiTurn(
                role = when (message.role) {
                    AiMessageRole.ASSISTANT -> "assistant"
                    AiMessageRole.TOOL -> "tool"
                    else -> "user"
                },
                content = message.content,
                // 助手消息把内部 part 顺序一起落盘；工具/用户消息仍走各自字段，parts 留空。
                parts = if (message.role == AiMessageRole.ASSISTANT) message.effectiveParts() else emptyList(),
                reasoning = message.reasoning,
                reasoningMs = message.reasoningMs,
                generationMs = message.generationMs,
                firstTokenMs = message.firstTokenMs,
                toolName = message.toolName,
                startedAt = message.startedAt,
                finishedAt = message.finishedAt,
                toolArguments = message.toolArguments,
                // 卡片相对正文的位置随消息落盘，历史恢复后 before_text/after_text 仍保持一致。
                cardPlacement = message.cardPlacement.wireValue,
                cardId = message.cardId,
                // 导航目标/标题与能力卡状态也必须落盘：只存工具名和正文的话，
                // 重启会话后 search_app_help 的「前往」导航卡会整张消失。
                navigation = snapshotAiNavigation(message.navigation),
                navigationTitle = message.navigationTitle,
                capability = message.capability?.name,
                // 图片路径必须跟着消息落盘：只写 content 的话重启后只剩「返回 N 张图片」的文字，
                // 聊天里对应的图片条会消失。注意：落盘的是 cacheDir 下的绝对路径，图片本体在易失
                // 缓存里（见 saveToolImages 的 KDoc），缓存被清理 / 数据目录迁移 / 重装后路径失效，
                // 界面走加载失败占位，不崩。
                imagePath = message.imagePath,
                imagePaths = message.imagePaths,
                sources = message.sources,
                flashId = message.flashId,
                flash = message.flashSnapshot,
                turnId = message.turnId,
                stopped = message.stopped,
                usage = message.usage,
                roundUsage = message.roundUsage,
                turnStreamMs = message.turnStreamMs,
            ) to AiAttachmentGroup(message.images, message.files)
        }

enum class AiFilePickerMode { OPEN_IMAGE, CREATE_IMAGE, OPEN_FILE, CREATE_FILE }

data class AiFilePickerRequest(
    val id: String,
    val mode: AiFilePickerMode,
    val title: String,
    val suggestedName: String = "",
)

data class AiPendingApproval(
    val request: AiApprovalRequest,
)

/** 生成中排队等待发送的一条消息；仅当前会话内存，不落盘。 */
@Immutable
data class AiQueuedMessage(
    val id: String,
    val text: String,
    val images: List<AiImage> = emptyList(),
    val files: List<AiFileAttachment> = emptyList(),
)

/** 会话里保存的 MCP 勾选可能含已停用服务，执行与 UI 都只认交集。 */
internal fun effectiveSessionMcpIds(sessionIds: Set<String>?, enabledIds: Set<String>): Set<String> =
    (sessionIds ?: enabledIds) intersect enabledIds

/** 失败请求快照：仅当错误被判定为可重试时保留，供 ERROR 卡片就地重试。 */
@Immutable
data class AiFailedRequest(
    val text: String,
    val images: List<AiImage> = emptyList(),
    val files: List<AiFileAttachment> = emptyList(),
)

@Immutable
data class AiChatUiState(
    val config: AiConfig = AiConfig(),
    val messages: List<AiChatMessage> = emptyList(),
    /** 会话列表（最近更新在前）。 */
    val sessions: List<AiSession> = emptyList(),
    /** 当前会话 id。 */
    val activeSessionId: String = "",
    /** AI 生成的会话标题；空 = 顶栏退回首条用户消息。 */
    val sessionTitle: String = "",
    /**
     * 当前会话已生效的早期对话压缩摘要；空表示没有压缩过。
     * 只用于在时间线顶部画摘要卡片，真正生效的校验在 buildInitialMessages 里按会话重新做。
     */
    val contextSummary: String = "",
    /** 摘要覆盖了会话前多少条轮次；用于检查点卡片与上下文页展示覆盖范围。 */
    val contextSummaryTurns: Int = 0,
    /** 最近一条回复对应的上下文占用快照（输入 + 输出 token）；为空表示暂无数据或刚压缩完。 */
    val contextUsage: AiContextUsage? = null,
    /** 当前模型上下文窗口大小（token）；0 表示未知（未上报）。 */
    val contextWindow: Int = 0,
    /** 正在执行上下文压缩任务（手动或自动）；期间发送入队、停止按钮可取消。 */
    val isCompressing: Boolean = false,
    val input: String = "",
    val isSending: Boolean = false,
    /**
     * 备份恢复后正在后台重新载入会话：界面显示加载占位页，期间 [send]/[regenerate] 等
     * 发送入口一律拦挡，避免拿恢复前的旧消息快照继续聊并写回覆盖恢复结果。
     */
    val isRestoring: Boolean = false,
    val pendingApproval: AiPendingApproval? = null,
    /** A multiple-choice question waiting at the bottom of the chat. */
    val pendingQuestion: AiUserQuestion? = null,
    /** 正停在对话权限卡片上等待用户打开的能力；非空时这一轮会暂停计时，打开开关后自动重试工具调用。 */
    val pendingCapability: AiCapability? = null,
    /** ask_user 面板提交后、协程收尾前为 true；用于禁用提交按钮并显示「提交中」。 */
    val questionSubmitting: Boolean = false,
    val error: String? = null,
    /** 最近一次可重试失败请求；成功/session 切换/用户停止后清空。 */
    val lastFailedRequest: AiFailedRequest? = null,
    /** 正在编辑的历史用户消息 id 与其草稿文本；按会话持久化，切会话/重启后仍保留。 */
    val editingMessageId: String? = null,
    val editingText: String = "",
    val suggestions: List<String> = emptyList(),
    val suggestionsLoading: Boolean = false,
    /** 欢迎页当前一批模型生成的提问卡；空 = 使用本地内置卡片，按 [starterPage] 轮换。 */
    val starterCards: List<AiStarterCard> = emptyList(),
    val starterCardsLoading: Boolean = false,
    /** 每次「换一批」递增，同时驱动本地卡片轮换与切换动画。 */
    val starterPage: Int = 0,
    val pendingFilePicker: AiFilePickerRequest? = null,
    val rootGrantedForRequest: Boolean = false,
    /** Screenshots the user attached to the next message. */
    val pendingImages: List<AiImage> = emptyList(),
    /** Arbitrary files attached to the next message. */
    val pendingFiles: List<AiFileAttachment> = emptyList(),
    /** MCP servers enabled globally in assistant settings. */
    val mcpServers: List<AiMcpServer> = emptyList(),
    /** 当前会话选择的 MCP 服务；null 表示默认全选全局启用的服务。 */
    val sessionMcpServerIds: Set<String>? = null,
    /** 生成中排队等待发送的消息（仅当前会话内存，不持久化）。 */
    val queuedMessages: List<AiQueuedMessage> = emptyList(),
    /** 用户停止生成后队列是否暂停，等待手动恢复。 */
    val queuePaused: Boolean = false,
    /** 联网搜索配置：输入框下方的快捷入口要显示总开关与各服务商状态。 */
    val searchConfig: AiSearchConfig = AiSearchConfig(),
    /** 宿主当前（或最近一次）的模块刷入状态；null 表示还没刷过。 */
    val flashState: AiModuleFlashState? = null,
    /** 重启按钮显示「软重启」还是「重启」，跟随设置里的软重启偏好。 */
    val flashSoftReboot: Boolean = false,
    /** 刷入全屏浮层是否展开。 */
    val flashDialogVisible: Boolean = false,
    /** 已经清理过残留的刷入任务 id：卡片上的「卸载残留」要换成不可点的「已清理」。 */
    val flashCleanedIds: Set<String> = emptySet(),
    /** 当前 [flashState] 属于哪个会话；历史卡片接管来的状态不能跨会话泄漏到浮层。 */
    val flashOwnerSessionId: String? = null,
)

/**
 * Chat loop for the scoped assistant. The only side effects it can trigger are
 * the tools in [AiTools]; every write is gated by the user's capability toggles
 * and, optionally, an approval dialog.
 */
class AiChatViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<AiChatUiState> = _uiState.asStateFlow()

    /** 给设置页取初值用：在组合外用，避免在 Composable 里直接读 StateFlow.value。 */
    fun currentConfig(): AiConfig = uiState.value.config

    /**
     * 订阅宿主的模块刷入状态。
     *
     * 刷入是跨页面的长任务：用户可能去别的页面看完再回来，也可能刷完才切回聊天页。
     * 这里只订阅一次，之后每次状态变化都回写到 [AiChatUiState.flashState]，卡片与浮层都读它。
     * 宿主还没装配好时静默跳过，界面在 onResume 时会再调一次。
     */
    fun observeFlashState() {
        if (flashSubscription != null) return
        val service = runCatching { AiAssistant.requireHost().moduleFlash }.getOrNull() ?: return
        flashSubscription = runCatching {
            service.observe { state -> _uiState.update { it.copy(flashState = state) } }
        }.getOrNull()
        _uiState.update {
            it.copy(
                flashState = service.current(),
                flashSoftReboot = runCatching { service.softRebootPreferred() }.getOrDefault(false),
            )
        }
    }

    /**
     * 把一条历史快照当成当前任务。
     *
     * 点历史卡片上的「发送给AI」「卸载残留」时先走这里，让后续动作读到正确的模块 id 与名字；
     * 有任务正在跑时不动，避免把运行中的状态顶掉。
     */
    fun adoptFlashState(state: AiModuleFlashState) {
        // 有任务正在跑时不接管历史卡片：接管会让「卸载残留」「打开日志」读到另一个任务的
        // 模块 id 与日志。但静默返回等于用户点了没反应，必须给一句可见提示。
        if (_uiState.value.flashState?.isRunning == true) {
            showToast(aiContext.getString(R.string.ai_module_flash_busy))
            return
        }
        if (_uiState.value.flashState?.id == state.id) return
        // 历史卡片只在当前会话里有意义：接管前先把它记到当前会话名下，
        // 切到别的会话时这个归属对不上，浮层就不会拿着别的会话的日志弹出来。
        _uiState.update { it.copy(flashState = state, flashOwnerSessionId = it.activeSessionId) }
    }

    /**
     * 工具收尾时抄一份宿主状态做快照。
     *
     * 直接问宿主而不是读 [AiChatUiState.flashState]：订阅回调是另一条协程，
     * 工具刚返回时界面状态可能还没被推过来。
     */
    private fun flashSnapshotOf(id: String?): AiFlashSnapshot? {
        if (id.isNullOrBlank()) return null
        val current = runCatching { AiAssistant.requireHost().moduleFlash?.current() }.getOrNull() ?: return null
        if (current.id != id) return null
        // 运行中也要落快照。以前这里 return null，结果是「等按键」类任务在 await 超时收尾后
        // 消息既没有 live 也没有快照，用户此时强杀进程再进来，整张卡片连同日志一起消失。
        // 读回时 resolvedPhase() 会把运行态映射成 CANCELLED，界面显示的是保守结论
        // （「结果未确认」），不会假装成功，也不会永远转圈。
        return current.toFlashSnapshot(cleaned = id in _uiState.value.flashCleanedIds)
    }

    /** 点进度卡片展开全屏浮层。 */
    fun openFlashDialog() {
        val state = _uiState.value
        val flash = state.flashState ?: return
        // 从历史卡片接管来的状态只属于那个会话：归属对不上就不弹，避免串日志。
        val owner = state.flashOwnerSessionId
        if (owner != null && owner != state.activeSessionId) return
        // owner 为 null 说明这条状态是进程重启后从磁盘恢复的（没有会话来源）。
        // 这时只认「当前会话里确实有这条刷入的消息」，否则任何会话点开都能看到别的日志。
        if (owner == null && state.messages.none { it.flashId == flash.id }) return
        if (flash.id.isBlank()) return
        _uiState.update { it.copy(flashDialogVisible = true) }
    }

    fun closeFlashDialog() {
        _uiState.update { it.copy(flashDialogVisible = false) }
    }

    /** 卡片上的重启按钮：软/硬重启由宿主按设置决定，与刷入页行为一致。 */
    fun rebootAfterFlash() {
        val service = runCatching { AiAssistant.requireHost().moduleFlash }.getOrNull()
        if (service == null) {
            showToast(aiContext.getString(R.string.ai_module_flash_cleanup_no_service))
            return
        }
        viewModelScope.launch {
            // 重启失败（缺 root、安全模式）以前完全静默，用户会以为按钮没反应。
            runCatching { service.reboot() }
                .onFailure { showToast(aiContext.getString(R.string.ai_module_flash_reboot_failed)) }
        }
    }

    /**
     * 刷入失败后卸载残留：模块 id 取自刷入状态，不需要模型再给一遍。
     *
     * 每一步都要有可见反馈：以前是静默 runCatching，用户点了按钮什么都没发生，
     * 分不清是没点到、没残留、还是真失败了。
     */
    fun uninstallFlashResidue(moduleId: String? = null) {
        // 优先用卡片自己那条刷入的模块 id：全局 flashState 可能已被另一个任务覆盖，
        // 那样点历史卡片 A 会去删任务 B 的目录，属于危险写操作打错目标。
        val resolved = moduleId?.trim().orEmpty().ifBlank {
            _uiState.value.flashState?.moduleId.orEmpty()
        }
        if (resolved.isBlank()) {
            // 从历史快照恢复的卡片可能没有 id（module.prop 没读到），这时要说明白而不是没反应。
            showToast(aiContext.getString(R.string.ai_module_flash_cleanup_no_id))
            return
        }
        val service = runCatching { AiAssistant.requireHost().moduleFlash }.getOrNull()
        if (service == null) {
            showToast(aiContext.getString(R.string.ai_module_flash_cleanup_no_service))
            return
        }
        // 连点会发两次清理请求：第一次把目录删掉，第二次回「没有找到残留」，
        // 用户看到的是互相矛盾的两条提示。用一次性的闸把它挡住。
        if (cleaningModuleId != null) return
        cleaningModuleId = resolved
        viewModelScope.launch {
            try {
                cleanupResidue(service, resolved)
            } finally {
                cleaningModuleId = null
            }
        }
    }

    private suspend fun cleanupResidue(service: AiModuleFlashService, resolved: String) {
        val result = runCatching { service.uninstallResidue(resolved) }.getOrNull()
        val message = when {
            result == null || result.failed ->
                aiContext.getString(R.string.ai_module_flash_cleanup_failed, resolved)
            result.markedInstalledForRemoval ->
                aiContext.getString(R.string.ai_module_flash_cleanup_marked, resolved)
            result.removedPendingDir ->
                aiContext.getString(R.string.ai_module_flash_cleanup_removed, resolved)
            else -> aiContext.getString(R.string.ai_module_flash_cleanup_none, resolved)
        }
        // 清掉了 / 本来就干净 / 已打上卸载标记，都算这件事办完了：记下 id，
        // 卡片上的「卸载残留」随即变成不可点的「已清理」，用户不必再点第二次。
        if (result != null && !result.failed) {
            // 要标的是「这条模块 id 对应的那次刷入」，不是全局当前任务：
            // 用户可能正在看另一次刷入，按全局 id 标会把它的按钮也变成「已清理」。
            val flashId = _uiState.value.messages
                .lastOrNull { it.flashSnapshot?.moduleId == resolved }
                ?.flashId
                ?: _uiState.value.flashState?.takeIf { it.moduleId == resolved }?.id
            if (flashId != null) {
                _uiState.update { state ->
                    state.copy(
                        flashCleanedIds = state.flashCleanedIds + flashId,
                        // 顺手把标记写进消息快照：只留内存的话，重启 App 后历史卡片
                        // 又会变回可点的「卸载残留」，用户以为上一次白点了。
                        messages = state.messages.map { message ->
                            if (message.flashId == flashId && message.flashSnapshot != null) {
                                message.copy(flashSnapshot = message.flashSnapshot.copy(cleaned = true))
                            } else {
                                message
                            }
                        },
                    )
                }
                persistHistory()
            }
        }
        showToast(message)
    }

    /** 轻提示：刷入相关的即时结果（清理成功/失败）不值得占用对话流。 */
    private fun showToast(message: String) {
        Toast.makeText(aiContext, message, Toast.LENGTH_SHORT).show()
    }

    /** 取消下载中的任务；已经进入刷入阶段后不允许中断。 */
    fun cancelFlash() {
        val id = _uiState.value.flashState?.id ?: return
        // 以前这里把结果整个吞掉：服务返回 false（已经进入刷入阶段、或已经结束）时，
        // 用户点了取消、按钮没反应、也没有任何提示，只能反复点。失败必须说出来。
        val cancelled = runCatching {
            AiAssistant.requireHost().moduleFlash?.cancel(id) ?: false
        }.getOrDefault(false)
        if (!cancelled) {
            showToast(aiContext.getString(R.string.ai_module_flash_cancel_too_late))
        }
    }

    /** 「让助手看看」：把刷入结果带回对话，由模型解读下一步。 */
    fun askAboutFlash() {
        val flash = _uiState.value.flashState ?: return
        if (_uiState.value.isSending) return
        _uiState.update { it.copy(flashDialogVisible = false) }
        startSend(aiContext.getString(R.string.ai_module_flash_ask_prompt, flash.displayName), emptyList())
    }

    private var chatJob: Job? = null
    private var compressionJob: Job? = null
    private var compressionToken = 0
    /** 最近一次历史落盘任务：手动压缩前先等它结束，避免读到上一轮回复落盘前的旧会话。 */
    private var lastPersistJob: Job? = null
    /** 最近一次摘要编辑/清除的落盘任务：压缩前先等它结束，避免覆盖刚改好的摘要或把它读成旧值。 */
    private var contextMetaJob: Job? = null
    private val draftStore by lazy { AiDraftStoreHolder.get(aiContext.filesDir) }
    private var draftPersistJob: Job? = null
    /** 每次启动/停止生成递增；旧协程的 finally 不得覆盖新任务的状态。 */
    private var sendToken = 0
    /** 用户每主动停止一次生成就加一；job 的 finally 用它区分正常结束与用户停止。 */
    private var stopEpoch = 0
    /** 会话标题刷新任务；新一轮完成后取消上一轮，避免旧标题晚到覆盖新标题。 */
    private var titleJob: Job? = null
    /** MCP 工具刷新任务：重复进入 MCP 页时取消上一轮，避免并发刷新互相覆盖工具缓存。 */
    private var mcpRefreshJob: Job? = null
    @Volatile
    private var mcpRefreshToken = 0

    // 流式增量的中转站：攒够 50ms 才写一次 UI，避免每个 chunk 都触发全列表重排。
    private val streamBuffer = StringBuilder()
    private val streamBufferLock = Any()
    private var streamBufferId: String? = null
    private var streamLastFlushAt = 0L
    // 思考内容单独缓冲，节奏比正文更慢，避免每个 reasoning chunk 都重排消息列表。
    private val reasoningBuffer = StringBuilder()
    private val reasoningBufferLock = Any()
    private var reasoningBufferId: String? = null
    private var reasoningLastFlushAt = 0L
    // 兜底补刷：没有新 chunk 到达时，按间隔把缓冲里的尾巴刷到 UI。
    private val bufferedFlushLock = Any()
    private var bufferedFlushJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var questionDeferred: CompletableDeferred<String?>? = null
    private var historyGeneration = 0
    /**
     * 已经尝试过上下文压缩并失败的位置（"会话 id:已覆盖轮次数:前缀指纹"）。
     * 同一个边界在冷却时间内只尝试一次，避免每次发送都卡在同一处失败并反复弹错误卡；
     * 修改配置、清空/编辑/删除历史、切换会话会立即清掉，冷却结束后也会自动重试。
     */
    private var contextCompressionSkippedKey: String? = null
    private var contextCompressionSkippedAtMs: Long = 0L
    /**
     * 串行化「历史快照落盘」与「清空聊天记录 / 清空全部会话」。
     *
     * persistHistory 会先在 IO 线程做过滤/映射，如果清空动作在这期间完成，旧协程醒来后
     * 仍会写回清空前的会话与旧版历史，导致刚清掉的内容复活。两边共用这把锁，并在锁内
     * 复核代数，保证清空后旧落盘一定被放弃；清空前已在写的内容则由清空动作覆盖。
     */
    private val historyWriteLock = Any()
    /** 恢复重载的序号：只有最新一次重载的 IO 结果可以落回界面。 */
    private var restoreLoadToken = 0
    /**
     * 上次同步过的 [AiSessionStore.restoreEpoch]。备份恢复会整体换掉会话表，
     * 但 ViewModel 挂在 Activity 上不会重建；回到聊天页时比对它发现变化就重载。
     */
    private var seenRestoreEpoch = AiSessionStore.restoreEpoch()
    /**
     * 本轮已经「始终允许」过的授权格（[AiApprovalRequest.grantKey]）。
     *
     * 早先是一个布尔：勾一次「本次请求始终允许」就放行本轮所有可记住的工具。专栏接入后
     * 太粗——一个专题里装模块、写文件、跑命令混在一起，只能整轮全开或整轮全关。
     * 现在按格记：专栏常规步骤共用「工具 + 专题 + 内容摘要」这一格，命令类根本不参与。
     */
    private val autoApprovedGrants = mutableSetOf<String>()
    /**
     * 每格授权在「放行当时」记下的权限指纹。
     *
     * 缓存命中时要重新比对：等待审批期间用户改了权限设置，旧授权不能继续沿用，
     * 指纹变了就作废缓存、重新走确认（见审查 P3-2）。
     */
    private val autoApprovedFingerprints = mutableMapOf<String, String>()
    private var suggestionJob: Job? = null
    private var suggestionGeneration = 0
    private var suggestionRequestedGeneration = -1

    // 欢迎页提问卡：模型一次生成两批（8 张），第一批立刻展示、第二批留给下一次「换一批」，
    // 用完或用户主动刷新时再请求下一批。请求失败或无模型时回落到本地三套内置卡片。
    private var starterJob: Job? = null
    private var starterRequestGeneration = 0
    private var starterRequested = false
    private var starterPool: List<List<AiStarterCard>> = emptyList()
    private val seenStarterTitles = mutableSetOf<String>()
    private var filePickerDeferred: CompletableDeferred<Uri?>? = null
    private var rootGrantedForRequest = false
    /** 正停在权限卡片上等待的能力，以及等待用户打开它的挂起点（打开→true，暂不开启/超时/停止→false）。 */
    private var pendingCapability: AiCapability? = null
    private var capabilityRequestDeferred: CompletableDeferred<Boolean>? = null
    /** 宿主刷入状态的订阅；只建一次，跟着 ViewModel 活。 */
    private var flashSubscription: AutoCloseable? = null

    /** 正在清理的模块 id：非空表示有一次清理没结束，用来挡住连点。 */
    private var cleaningModuleId: String? = null

    private fun initialState(): AiChatUiState {
        val config = AiSettings.load()
        val searchConfig = AiSearchSettings.load()
        // 冷启动不在主线程读盘 / 解码：先给轻量态，会话轮次与附件组在 init 的 IO 协程里回填
        // （见审查 P2-02）。回填前用加载占位页盖住，避免先闪「空会话」再跳出旧消息。
        val session = if (config.keepHistory) {
            // 只取已记录的当前会话 id；快照内容等 IO 回填，不在构造期同步读文件。
            AiSessionStore.activeId().takeIf { it.isNotEmpty() }?.let { AiSession(id = it) }
        } else {
            AiSessionStore.create()
        }
        val restoring = config.keepHistory && session != null
        return AiChatUiState(
            config = config,
            searchConfig = searchConfig,
            messages = emptyList(),
            sessions = emptyList(),
            activeSessionId = session?.id.orEmpty(),
            sessionTitle = "",
            // 恢复已有会话时不要预置欢迎页的默认建议：它在空会话里才用得上，
            // 若先随首帧渲染出「聊天建议」行、随后又被 refreshSuggestions 清掉，消息内容会瞬间跳一下。
            suggestions = if (restoring) emptyList() else defaultSuggestions(),
            mcpServers = AiMcpSettings.list().filter { it.enabled },
            sessionMcpServerIds = null,
            // 有历史要回填时先进入加载态，IO 读完一次性换上并复位。
            isRestoring = restoring,
        )
    }

    /** 冷启动回填会话轮次 / 附件组：与 [reloadAfterRestore] 同一条 IO 读取路径。 */
    private fun loadInitialSession() {
        if (!_uiState.value.config.keepHistory) return
        val generation = historyGeneration
        val epoch = seenRestoreEpoch
        viewModelScope.launch(Dispatchers.IO) {
            val session = AiSessionStore.ensureActive()
            val restored = restoredMessages(session.turns, AiSessionStore.loadAttachmentGroups(session.id))
            val summary = AiContextCompression.effectiveSummary(session)
            val restoredUsage = contextUsageForLoadedSession(restored, summary.coveredTurns)
            val sessions = AiSessionStore.visible(session.id)
            val draft = draftStore.load(session.id)
            _uiState.update { state ->
                // 载入期间已经切会话 / 恢复过：旧结果不要覆盖新状态。
                if (generation != historyGeneration || epoch != AiSessionStore.restoreEpoch()) {
                    state
                } else {
                    // 载入窗口期内用户已经发消息 / 输入 / 挂待发附件：回填的历史不能覆盖已产生的
                    // 消息与发送态（冷启动没有 active session 时首帧不进加载占位，用户可直接发送）。
                    val alreadyInteracted = state.isSending || state.messages.isNotEmpty() ||
                        state.input.isNotBlank() || state.pendingImages.isNotEmpty() ||
                        state.pendingFiles.isNotEmpty() || state.queuedMessages.isNotEmpty()
                    if (alreadyInteracted) {
                        // 只补齐会话身份与元数据，消息、输入、待发附件、队列原样保留。
                        state.copy(
                            activeSessionId = session.id,
                            sessionMcpServerIds = session.mcpServerIds,
                            flashCleanedIds = cleanedIdsOf(session.turns),
                            contextSummary = summary.text,
                            contextSummaryTurns = summary.coveredTurns,
                            isRestoring = false,
                        )
                    } else {
                        val fields = draftFields(draft)
                        state.copy(
                            messages = restored,
                            sessions = sessions,
                            activeSessionId = session.id,
                            sessionTitle = session.title,
                            sessionMcpServerIds = session.mcpServerIds,
                            flashCleanedIds = cleanedIdsOf(session.turns),
                            contextSummary = summary.text,
                            contextSummaryTurns = summary.coveredTurns,
                            contextUsage = restoredUsage,
                            input = fields.text,
                            pendingImages = fields.images,
                            pendingFiles = fields.files,
                            editingMessageId = fields.editingMessageId,
                            editingText = fields.editingText,
                            suggestions = emptyList(),
                            suggestionsLoading = false,
                            isRestoring = false,
                        )
                    }
                }
            }
        }
    }

    init {
        observeFlashState()
        loadInitialSession()
        ensureBuiltinMcpRegistered()
    }

    /**
     * 内置酷安 MCP 只在设置页注册的话，全新安装且没进过 MCP 设置页的用户在聊天里
     * 调 mcp_list 只会看到「没有配置 MCP 服务器」，系统提示里让它主动查酷安就落空了。
     * 进聊天页时补一次幂等注册；用户手动删掉后 ensureRegistered 的 registered_once
     * 会尊重该决定，不会强行写回。
     */
    private fun ensureBuiltinMcpRegistered() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                LocalMcpServer.ensureRegistered()
            } catch (_: Exception) {
                // 注册失败不该拖垮聊天页；mcp_list 里会照实返回不可用的原因。
            }
            val servers = runCatching {
                AiMcpSettings.list().filter { it.enabled }
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(mcpServers = servers) }
        }
    }


    /** 把落盘的轮次还原成界面消息，切会话与删除后回退都用这一套。 */
    private fun restoredMessages(
        turns: List<AiTurn>,
        groups: List<AiAttachmentGroup> = emptyList(),
    ): List<AiChatMessage> = turns.mapIndexed { index, turn ->
        // 附件旁路快照与轮次按序号对齐；取不到就按纯文本还原，不崩。
        val group = groups.getOrNull(index)
        // 图片路径做白名单校验：归档/历史若被篡改，把路径指向 cacheDir 之外的文件，
        // 这里一律丢弃（imagePath 置空、imagePaths 过滤为合法列表），避免回填后界面去读其他文件。
        val trustedImagePath = turn.imagePath?.takeIf {
            isAllowedMessageImageCachePath(aiContext.cacheDir, it)
        }
        val trustedImagePaths = turn.imagePaths.filter {
            isAllowedMessageImageCachePath(aiContext.cacheDir, it)
        }
        // 旧会话没落盘 navigation 字段：对 search_app_help 从结果正文里的
        // `工具卡已挂载可点击按钮「前往 ...」→ page:module` 兜底重建，修复历史卡消失。
        val legacyHelpNav = if (turn.navigation == null) {
            recoverLegacyHelpNavigation(turn.toolName, turn.content, turn.navigationTitle)
        } else {
            null
        }
        val restoredNavigation = restoreAiNavigation(turn.navigation) ?: legacyHelpNav?.first
        val restoredNavigationTitle = turn.navigationTitle?.takeIf { it.isNotBlank() } ?: legacyHelpNav?.second
        AiChatMessage(
            id = newId(),
            role = when (turn.role) {
                "assistant" -> AiMessageRole.ASSISTANT
                "tool" -> AiMessageRole.TOOL
                else -> AiMessageRole.USER
            },
            content = turn.content,
            parts = if (turn.role == "assistant") turn.parts else emptyList(),
            reasoning = turn.reasoning,
            reasoningMs = turn.reasoningMs,
            generationMs = turn.generationMs,
            firstTokenMs = turn.firstTokenMs,
            usage = turn.usage,
            roundUsage = turn.roundUsage,
            turnStreamMs = turn.turnStreamMs,
            stopped = turn.stopped,
            turnId = turn.turnId,
            toolName = turn.toolName,
            navigation = restoredNavigation,
            navigationTitle = restoredNavigationTitle,
            cardId = turn.cardId?.takeIf { it.isNotBlank() },
            capability = turn.capability?.let { name -> AiCapability.entries.firstOrNull { it.name == name } },
            startedAt = turn.startedAt,
            finishedAt = turn.finishedAt,
            toolArguments = turn.toolArguments,
            cardPlacement = AiCardPlacement.parse(turn.cardPlacement),
            imagePath = trustedImagePath,
            imagePaths = trustedImagePaths,
            sources = turn.sources,
            flashId = turn.flashId,
            flashSnapshot = turn.flash,
            images = group?.images.orEmpty(),
            files = group?.files.orEmpty(),
        )
    }

    /**
     * 载入会话时恢复上下文占用：如果最近一条助手回复已经落在摘要覆盖范围内，
     * 说明它是压缩前的旧回复，下一次请求不再发送同样的上下文，圆环按设计显示为灰色空环。
     */
    private fun contextUsageForLoadedSession(
        messages: List<AiChatMessage>,
        coveredTurns: Int,
    ): AiContextUsage? = contextUsageAfterCovered(messages, coveredTurns)

    /** 新建会话：当前已经是空白会话时不重复创建，避免一直点一直多出空白会话。 */
    fun newSession() {
        if (_uiState.value.messages.isEmpty()) return
        createNewSession()
    }

    /**
     * 从帮助页「问 AI」进入聊天页：不能沿用上一段对话。
     *
     * 只要有历史消息、排队内容、待发附件/文件、草稿或正在生成的回合，就新建会话；
     * 当前已经是完全空白的新会话时直接复用它，避免只问一次也堆出一串空会话。
     */
    fun startFreshSession() {
        val state = _uiState.value
        val hasPreviousContent = state.messages.isNotEmpty() ||
            state.queuedMessages.isNotEmpty() ||
            state.pendingImages.isNotEmpty() ||
            state.pendingFiles.isNotEmpty() ||
            state.input.isNotBlank() ||
            state.editingMessageId != null ||
            state.isSending
        if (hasPreviousContent) createNewSession()
    }

    /** 新会话默认名带序号（会话 1、会话 2……），与提供商新增共用一套编号规则。 */
    private fun numberedSessionTitle(): String = nextNumberedName(
        AiSessionStore.titles(),
        aiContext.getString(R.string.ai_session_default_name).orEmpty().ifBlank { "Session %1\$d" },
    )

    /** 真正创建一个新会话（删除当前会话时也要强制创建）。 */
    private fun createNewSession(persistCurrent: Boolean = true) {
        clearContextCompressionSkip()
        val previousState = _uiState.value
        persistDraftSnapshot(previousState.activeSessionId, previousState)
        endActiveRunForSessionChange()
        if (persistCurrent) persistHistory()
        val created = AiSessionStore.create(numberedSessionTitle())
        AiSessionStore.save(created)
        AiSessionStore.setActiveId(created.id)
        _uiState.update {
            it.copy(
                messages = emptyList(),
                sessionTitle = created.title,
                activeSessionId = created.id,
                sessions = AiSessionStore.visible(created.id),
                contextSummary = "",
                contextSummaryTurns = 0,
                contextUsage = null,
                // 队列只属于当前会话，新建会话必须清空，避免串消息。
                queuedMessages = emptyList(),
                queuePaused = false,
                sessionMcpServerIds = null,
                input = "",
                pendingImages = emptyList(),
                pendingFiles = emptyList(),
                editingMessageId = null,
                editingText = "",
                error = null,
                lastFailedRequest = null,
                // 上一会话的建议（含欢迎页默认建议）不能带进空白会话，否则发送后会先显示旧建议。
                suggestions = emptyList(),
                suggestionsLoading = false,
                // 刷入浮层属于上一个会话：不关掉就会在新会话里凭空弹出来。
                flashDialogVisible = false,
                flashCleanedIds = emptySet(),
                flashOwnerSessionId = null,
            )
        }
    }

    /**
     * 从落盘的轮次里捞回「已清理」标记。
     *
     * 只存在内存里的话，重启 App 后历史卡片又变回可点的「卸载残留」，
     * 用户会以为上一次白点了。
     */
    private fun cleanedIdsOf(turns: List<AiTurn>): Set<String> = turns
        .mapNotNull { turn -> if (turn.flash?.cleaned == true) turn.flashId else null }
        .toSet()

    /**
     * 重命名会话：标题写进会话元数据并随会话文件落盘，重启后保留。
     *
     * 改名同时把 [AiSession.customTitle] 置真，之后后台自动生成的标题不会再覆盖用户起的名字。
     * 校验在弹窗侧先做一遍；这里再兜底一次，避免绕过 UI 传入空名或超长名。
     *
     * @return 校验失败时返回错误文案资源 id；成功返回 null。
     */
    fun renameSession(id: String, rawTitle: String): Int? {
        val title = rawTitle.trim()
        if (title.isEmpty()) return R.string.ai_session_name_empty
        if (title.length > AI_SESSION_TITLE_MAX_LENGTH) return R.string.ai_session_name_too_long
        // 会话读取与落盘丢到 IO 协程：缓存未命中时不在主线程做文件 IO 与 JSON 解码。
        viewModelScope.launch(Dispatchers.IO) {
            // 原子更新：在最新快照上只改标题与 customTitle，不和并行的轮次落盘互相覆盖。
            val updated = AiSessionStore.updateSession(id) { session ->
                session.copy(title = title, customTitle = true)
            } ?: return@launch
            _uiState.update { state ->
                state.copy(
                    sessions = AiSessionStore.visible(state.activeSessionId),
                    sessionTitle = if (id == state.activeSessionId) updated.title else state.sessionTitle,
                )
            }
        }
        return null
    }

    /** 切换会话：先落盘当前，再载入目标会话的轮次。 */
    fun switchSession(id: String) {
        if (id == _uiState.value.activeSessionId) return
        clearContextCompressionSkip()
        val previousState = _uiState.value
        persistDraftSnapshot(previousState.activeSessionId, previousState)
        endActiveRunForSessionChange()
        persistHistory()
        val generation = historyGeneration
        viewModelScope.launch(Dispatchers.IO) {
            val target = AiSessionStore.loadAsync(id) ?: return@launch
            // 载盘期间又切了会话/新建：旧结果不能覆盖新会话（代数闸门不回退）。
            if (generation != historyGeneration) return@launch
            AiSessionStore.setActiveId(id)
            val groups = AiSessionStore.loadAttachmentGroups(id)
            val draft = draftStore.load(id)
            val fields = draftFields(draft)
            val restored = restoredMessages(target.turns, groups)
            val summary = AiContextCompression.effectiveSummary(target)
            val restoredUsage = contextUsageForLoadedSession(restored, summary.coveredTurns)
            _uiState.update {
                it.copy(
                    messages = restored,
                    sessionTitle = target.title,
                    activeSessionId = id,
                    sessions = AiSessionStore.visible(id),
                    contextSummary = summary.text,
                    contextSummaryTurns = summary.coveredTurns,
                    contextUsage = restoredUsage,
                    queuedMessages = emptyList(),
                    queuePaused = false,
                    sessionMcpServerIds = target.mcpServerIds,
                    input = fields.text,
                    pendingImages = fields.images,
                    pendingFiles = fields.files,
                    editingMessageId = fields.editingMessageId,
                    editingText = fields.editingText,
                    error = null,
                    lastFailedRequest = null,
                    // 建议按当前会话内容生成：切换会话后旧会话的 chip 不能留在新会话底部。
                    suggestions = emptyList(),
                    suggestionsLoading = false,
                    flashDialogVisible = false,
                    flashCleanedIds = cleanedIdsOf(target.turns),
                    flashOwnerSessionId = null,
                )
            }
        }
    }

    /**
     * 删除会话。
     *
     * 删的是当前会话时，优先退到最近一个还有内容的会话，一条都不剩才新建，
     * 免得删完凭空多出一个空白会话。
     */
    fun deleteSession(id: String) {
        val wasActive = id == _uiState.value.activeSessionId
        // 活跃会话删除前先收集内存消息里的生成图 / 工具图路径回收（imagePath/imagePaths 已随轮次
        // 落盘，但删会话时不回头从历史读取回收）；非活跃会话拿不到内存消息，缓存图由容量上限淘汰兜底。
        val activeImagePaths = if (wasActive) collectMessageImagePaths(_uiState.value.messages) else emptyList()
        if (wasActive) {
            endActiveRunForSessionChange()
            clearPersistedDraft(id)
        }
        AiSessionStore.delete(id)
        if (activeImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, activeImagePaths)
            }
        }
        if (!wasActive) {
            _uiState.update { it.copy(sessions = AiSessionStore.visible(it.activeSessionId)) }
            return
        }
        val generation = historyGeneration
        viewModelScope.launch(Dispatchers.IO) {
            // 只读索引挑「最近一个还有内容的」，再单独把那一条读出来：删一个会话不该把
            // 1000 个会话文件全读一遍。第一条读盘失败（文件被删、内容坏了）就继续看下一条。
            val fallback = AiSessionStore.visible("")
                .firstNotNullOfOrNull { meta -> AiSessionStore.loadAsync(meta.id) }
            // 载盘期间又切了会话：旧回退结果不能覆盖新会话。
            if (generation != historyGeneration) return@launch
            if (fallback == null) {
                _uiState.update {
                    it.copy(activeSessionId = "", input = "", pendingImages = emptyList(), pendingFiles = emptyList())
                }
                createNewSession(persistCurrent = false)
                return@launch
            }
            AiSessionStore.setActiveId(fallback.id)
            val groups = AiSessionStore.loadAttachmentGroups(fallback.id)
            val draft = draftStore.load(fallback.id)
            val fields = draftFields(draft)
            val restored = restoredMessages(fallback.turns, groups)
            val summary = AiContextCompression.effectiveSummary(fallback)
            val restoredUsage = contextUsageForLoadedSession(restored, summary.coveredTurns)
            _uiState.update {
                it.copy(
                    messages = restored,
                    sessionTitle = fallback.title,
                    activeSessionId = fallback.id,
                    sessions = AiSessionStore.visible(fallback.id),
                    contextSummary = summary.text,
                    contextSummaryTurns = summary.coveredTurns,
                    contextUsage = restoredUsage,
                    queuedMessages = emptyList(),
                    queuePaused = false,
                    sessionMcpServerIds = fallback.mcpServerIds,
                    input = fields.text,
                    pendingImages = fields.images,
                    pendingFiles = fields.files,
                    editingMessageId = fields.editingMessageId,
                    editingText = fields.editingText,
                    error = null,
                    lastFailedRequest = null,
                    flashDialogVisible = false,
                    flashCleanedIds = cleanedIdsOf(fallback.turns),
                    flashOwnerSessionId = null,
                    // 回退到别的会话：建议跟着会话走，旧会话的 chip 一并清掉。
                    suggestions = emptyList(),
                    suggestionsLoading = false,
                )
            }
        }
    }

    /** 当前实际请求目标的稳定身份，用于判断切换模型/供应商。 */
    private fun activeModelIdentity(config: AiConfig): String {
        val resolved = AiSettings.resolveActiveProvider(config)
        return listOf(
            resolved.provider?.id.orEmpty(),
            resolved.endpoint,
            resolved.modelId,
        ).joinToString("\u0000")
    }

    /** 图片能力不足时的用户提示；Supported 返回 null。 */
    private fun imageInputError(support: AiImageInputSupport): String? = when (support) {
        AiImageInputSupport.Supported -> null
        AiImageInputSupport.Unsupported -> aiContext.getString(R.string.ai_plus_image_unsupported)
        AiImageInputSupport.Unknown -> aiContext.getString(R.string.ai_plus_image_unknown)
    }

    /** 把已确认的图片能力写回当前供应商目录，供发送前的同步硬校验使用。 */
    private fun persistImageInputSupport(support: AiImageInputSupport) {
        val config = AiSettings.load()
        val resolved = AiSettings.resolveActiveProvider(config)
        val provider = resolved.provider ?: return
        val modelId = resolved.modelId.takeIf { it.isNotBlank() } ?: return
        if (config.providers.none { it.id == provider.id }) return
        val supportsImages = support == AiImageInputSupport.Supported
        val providers = config.providers.map { candidate ->
            if (candidate.id != provider.id) {
                candidate
            } else if (candidate.models.any { it.id == modelId }) {
                candidate.copy(
                    models = candidate.models.map { model ->
                        if (model.id == modelId) {
                            model.copy(supportsImages = supportsImages, imagesResolved = true)
                        } else {
                            model
                        }
                    },
                )
            } else {
                candidate.copy(
                    models = candidate.models + AiModelInfo(
                        id = modelId,
                        supportsImages = supportsImages,
                        imagesResolved = true,
                    ),
                )
            }
        }
        val updated = config.copy(providers = providers)
        if (updated == config) return
        AiSettings.save(updated)
        _uiState.update { it.copy(config = updated) }
    }

    /** 聊天页异步检测完成后回写；Unknown 不落盘，下次仍会重新检测。 */
    fun rememberImageInputSupport(support: AiImageInputSupport) {
        if (support != AiImageInputSupport.Unknown) persistImageInputSupport(support)
    }

    fun refreshConfig() {
        val config = AiSettings.load()
        val search = AiSearchSettings.load()
        // 备份恢复在别的页面完成，聊天页的 ViewModel 还活着：存储里的会话表被整体换过时，
        // 这里按新的当前会话重建界面状态。否则屏幕还显示恢复前的消息，此时再发一条消息，
        // 收尾保存会把内存里的旧快照写回、把刚恢复的会话盖掉。
        if (syncAfterRestoreIfNeeded(config, search)) return
        val previous = _uiState.value.config
        val modelChanged = activeModelIdentity(previous) != activeModelIdentity(config)
        _uiState.update {
            it.copy(
                config = config,
                searchConfig = search,
                mcpServers = AiMcpSettings.list().filter { server -> server.enabled },
                pendingImages = if (modelChanged) emptyList() else it.pendingImages,
                error = if (modelChanged && it.pendingImages.isNotEmpty()) {
                    aiContext.getString(R.string.ai_pending_images_cleared)
                } else {
                    it.error
                },
            )
        }
        // 等待权限卡片期间用户去设置页打开了对应能力：回来（ON_RESUME 会调这里）时直接放行并重试。
        maybeGrantPendingCapability(config)
    }

    /**
     * 聊天页重新进入组合时调用：只比对 [AiSessionStore.restoreEpoch]，没恢复过时是空操作。
     *
     * 和 [refreshConfig] 里的检查共用同一套逻辑：有的导航实现不会让页面重新走一遍
     * ON_RESUME，所以进入组合时也主动查一次，保证恢复后返回聊天页一定能看到新会话。
     */
    fun syncAfterRestore() {
        val epoch = AiSessionStore.restoreEpoch()
        if (epoch == seenRestoreEpoch) return
        syncAfterRestoreIfNeeded(AiSettings.load(), AiSearchSettings.load())
    }

    /** 恢复版本号变了就按新的会话表重建界面并返回 true；没变返回 false。 */
    private fun syncAfterRestoreIfNeeded(config: AiConfig, search: AiSearchConfig): Boolean {
        val restoreEpoch = AiSessionStore.restoreEpoch()
        if (restoreEpoch == seenRestoreEpoch) return false
        seenRestoreEpoch = restoreEpoch
        reloadAfterRestore(config, search)
        return true
    }

    /**
     * 备份恢复写回会话表后重建界面状态。
     *
     * 先切到 [AiChatUiState.isRestoring] 让界面显示加载占位页，再在 IO 线程读当前会话
     * （与 [initialState] 冷启动同一条读取路径），读完一次性换上并结束加载态——恢复的会话
     * 可能有 500 轮和大量附件，同步读会卡主线程。加载期间界面被占位页盖住，发送入口也
     * 做了拦挡，不会有人拿旧状态继续聊并覆盖恢复结果。
     * 旧的排队消息、建议任务、输入框与待发附件都基于恢复前的会话，一并作废。
     */
    private fun reloadAfterRestore(config: AiConfig, search: AiSearchConfig) {
        val oldState = _uiState.value
        persistDraftSnapshot(oldState.activeSessionId, oldState)
        // 恢复会整体替换会话：先停掉仍在后台跑的旧流并丢弃未刷完的缓冲，
        // 否则旧补刷定时器醒来后会把旧增量写到恢复出来的会话上（甚至追加一条永远生成中的消息）。
        stop()
        clearBufferedStreamData()
        historyGeneration++
        suggestionGeneration++
        suggestionRequestedGeneration = -1
        val token = ++restoreLoadToken
        _uiState.update { state ->
            state.copy(
                config = config,
                searchConfig = search,
                mcpServers = AiMcpSettings.list().filter { server -> server.enabled },
                isRestoring = true,
                error = null,
                // 与切换会话同一套清理：排队消息、输入框和待发附件都属于恢复前的那条会话。
                queuedMessages = emptyList(),
                queuePaused = false,
                input = "",
                pendingImages = emptyList(),
                pendingFiles = emptyList(),
                flashDialogVisible = false,
                flashOwnerSessionId = null,
            )
        }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val session = if (config.keepHistory) AiSessionStore.ensureActive() else AiSessionStore.create()
                val restored = if (config.keepHistory) {
                    restoredMessages(session.turns, AiSessionStore.loadAttachmentGroups(session.id))
                } else {
                    emptyList()
                }
                val sessions = if (config.keepHistory) AiSessionStore.visible(session.id) else emptyList()
                val draft = if (config.keepHistory) draftStore.load(session.id) else null
                Pair(Triple(session, restored, sessions), draft)
            }
            if (token != restoreLoadToken) return@launch
            val (basic, draft) = loaded
            val (session, restored, sessions) = basic
            val fields = draftFields(draft)
            val summary = if (config.keepHistory) AiContextCompression.effectiveSummary(session) else AiContextCompression.EffectiveSummary()
            val restoredUsage = if (config.keepHistory) contextUsageForLoadedSession(restored, summary.coveredTurns) else null
            _uiState.update { state ->
                // 重载期间用户已经敲字 / 加附件 / 打开编辑时保留现场，不让恢复出来的草稿覆盖。
                val userInteracted = state.input.isNotBlank() ||
                    state.pendingImages.isNotEmpty() ||
                    state.pendingFiles.isNotEmpty() ||
                    state.editingMessageId != null
                state.copy(
                    messages = restored,
                    sessions = sessions,
                    activeSessionId = session.id,
                    sessionTitle = if (config.keepHistory) session.title else "",
                    sessionMcpServerIds = session.mcpServerIds,
                    contextSummary = summary.text,
                    contextSummaryTurns = summary.coveredTurns,
                    contextUsage = restoredUsage,
                    flashCleanedIds = if (config.keepHistory) cleanedIdsOf(session.turns) else emptySet(),
                    input = if (userInteracted) state.input else fields.text,
                    pendingImages = if (userInteracted) state.pendingImages else fields.images,
                    pendingFiles = if (userInteracted) state.pendingFiles else fields.files,
                    editingMessageId = if (userInteracted) state.editingMessageId else fields.editingMessageId,
                    editingText = if (userInteracted) state.editingText else fields.editingText,
                    lastFailedRequest = null,
                    // 恢复会整体换掉会话内容，旧会话的建议不能留到恢复后的界面上。
                    suggestions = emptyList(),
                    suggestionsLoading = false,
                    isRestoring = false,
                )
            }
        }
    }

    /**
     * 刷新已启用 MCP 服务器的工具清单，并同步到加号弹层的数据源 [AiChatUiState.mcpServers]。
     *
     * 「已启用 N 个工具」数的是 [AiMcpServer.tools] 缓存，而内置酷安 MCP 的工具缓存只有进过设置页
     * 详情（或新加服务器）才会写入；直接从聊天页点加号进 MCP 页时缓存是空表，就会误显示 0。
     * 进入 MCP 页时调用：先确保内置服务注册并同步端口，再逐个刷新已启用服务器；
     * 必须串行刷新，因为 [refreshMcpTools] 内部的 [AiMcpSettings.updateTools] 是对整张配置表做
     * 读-改-写，多个服务器并发刷新会互相覆盖掉对方刚写入的工具清单。每刷新完一个就重读列表更新界面。
     */
    fun refreshMcpServers() {
        mcpRefreshJob?.cancel()
        val token = ++mcpRefreshToken
        mcpRefreshJob = viewModelScope.launch {
            val servers = withContext(Dispatchers.IO) {
                runCatching { LocalMcpServer.ensureRegistered() }
                runCatching { AiMcpSettings.list().filter { it.enabled } }.getOrNull()
            } ?: return@launch
            if (token != mcpRefreshToken) return@launch
            _uiState.update { it.copy(mcpServers = servers) }
            // 整个「拉取工具 + 写回配置」放到 IO 线程：refreshMcpTools 成功后会同步调用
            // AiMcpSettings.updateTools（涉及配置加密与落盘），不能占用主线程。
            withContext(Dispatchers.IO) {
                for (server in servers) {
                    if (token != mcpRefreshToken) return@withContext
                    refreshMcpTools(server)
                    val refreshed = runCatching { AiMcpSettings.list().filter { it.enabled } }.getOrNull()
                        ?: continue
                    if (token != mcpRefreshToken) return@withContext
                    _uiState.update { it.copy(mcpServers = refreshed) }
                }
            }
        }
    }

    /** 从聊天页新增 MCP 服务器：写库后刷新会话可见的服务器列表，并拉一遍 tools/list。 */
    fun addMcpServer(server: AiMcpServer) {
        viewModelScope.launch(Dispatchers.IO) {
            AiMcpSettings.add(server)
            refreshConfig()
            // 刚加完就把工具清单拉一遍，点进详情页 / 下一轮工具调用时不用再等一次网络；
            // 刷新失败不影响保存（refreshMcpTools 内部已吞网络异常返回 null）。
            refreshMcpTools(server)
        }
    }

    /** Persist edits from the settings page without starting a chat turn. */
    fun updateConfig(config: AiConfig) {
        clearContextCompressionSkip()
        val previous = _uiState.value.config
        AiSettings.save(config)
        if (previous.keepHistory && !config.keepHistory) AiSettings.clearHistory()
        val modelChanged = activeModelIdentity(previous) != activeModelIdentity(config)
        _uiState.update {
            it.copy(
                config = config,
                contextWindow = if (modelChanged) {
                    AiSettings.activeModel(config)?.contextWindow?.takeIf { window -> window > 0 } ?: 0
                } else {
                    it.contextWindow
                },
                pendingImages = if (modelChanged) emptyList() else it.pendingImages,
                error = if (modelChanged && it.pendingImages.isNotEmpty()) {
                    aiContext.getString(R.string.ai_pending_images_cleared)
                } else {
                    it.error
                },
            )
        }
        maybeGrantPendingCapability(config)
    }

    /** 聊天页解析出当前模型的上下文窗口后回传，供自动压缩与上下文页共用。 */
    fun updateContextWindow(window: Int) {
        val normalized = window.coerceAtLeast(0)
        if (_uiState.value.contextWindow == normalized) return
        _uiState.update { it.copy(contextWindow = normalized) }
    }

    /** 修改自动上下文压缩开关 / 阈值；写入专家 JSON 兼容字段并立即生效。 */
    fun updateAutoCompressSettings(enabled: Boolean, threshold: Float) {
        val config = _uiState.value.config
        val next = config.withContextCompressionSettings(
            AiContextCompressionSettings(enabled = enabled, threshold = threshold)
        )
        if (next == config) return
        clearContextCompressionSkip()
        updateConfig(next)
    }

    /**
     * 手动压缩上下文：把当前摘要和接下来的 [keepRecentTurns] 之外的历史合并成新摘要。
     * [additionalPrompt] 是给压缩模型的附加说明（可空）。
     */
    fun compressContextManually(additionalPrompt: String = "", keepRecentTurns: Int = 0) {
        val state = _uiState.value
        if (state.isSending || state.isCompressing || state.isRestoring) return
        val sessionId = state.activeSessionId
        val config = state.config
        if (sessionId.isBlank() || !config.keepHistory) return
        val generation = historyGeneration
        startCompressionTask(
            config = config,
            sessionId = sessionId,
            generation = generation,
            additionalPrompt = additionalPrompt,
            keepRecentTurns = keepRecentTurns.coerceAtLeast(0),
            auto = false,
            awaitJob = lastPersistJob,
        )
    }

    /** 编辑摘要正文（保留覆盖轮次与指纹）；空白内容直接忽略，由弹窗侧禁用保存。 */
    fun updateContextSummary(text: String) {
        val state = _uiState.value
        if (state.isSending || state.isCompressing || state.isRestoring) return
        if (state.contextSummary.isBlank()) return
        val sanitized = AiContextCompression.sanitizeSummary(text)
        if (sanitized.isBlank()) return
        val sessionId = state.activeSessionId
        if (sessionId.isBlank()) return
        clearContextCompressionSkip()
        _uiState.update { it.copy(contextSummary = sanitized) }
        contextMetaJob = viewModelScope.launch(Dispatchers.IO) {
            AiSessionStore.updateSession(sessionId) { session ->
                if (session.contextSummary.isBlank() || session.contextSummaryTurns <= 0) {
                    null
                } else {
                    session.copy(
                        contextSummary = sanitized,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    /** 清除摘要检查点：只清摘要字段，不删除原始消息；旧历史重新参与发送预算。 */
    fun clearContextSummary() {
        val state = _uiState.value
        if (state.isSending || state.isCompressing || state.isRestoring) return
        val sessionId = state.activeSessionId
        if (sessionId.isBlank()) return
        clearContextCompressionSkip()
        _uiState.update {
            it.copy(
                contextSummary = "",
                contextSummaryTurns = 0,
            )
        }
        contextMetaJob = viewModelScope.launch(Dispatchers.IO) {
            AiSessionStore.updateSession(sessionId) { session ->
                if (session.contextSummary.isEmpty() &&
                    session.contextSummaryTurns == 0 &&
                    session.contextSummaryFingerprint.isEmpty()
                ) {
                    null
                } else {
                    session.copy(
                        contextSummary = "",
                        contextSummaryTurns = 0,
                        contextSummaryFingerprint = "",
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    /**
     * 输入框里的模型快捷切换。
     *
     * 落盘口径与设置页一致：写当前供应商的 modelId，同时同步顶层字段，
     * 并把推理档位重置成 AUTO —— 换模型后旧的高档位对新模型可能不合法。
     */
    fun selectModel(modelId: String) {
        if (modelId.isBlank()) return
        val config = _uiState.value.config
        val provider = AiSettings.activeProvider(config)
        val next = if (provider != null && config.providers.any { it.id == provider.id }) {
            config.copy(
                providers = config.providers.map {
                    if (it.id == provider.id) {
                        it.copy(modelId = modelId, thinkingMode = AiThinkingMode.AUTO)
                    } else {
                        it
                    }
                },
                currentModelId = modelId,
                model = modelId,
                thinkingMode = AiThinkingMode.AUTO,
            )
        } else {
            config.copy(
                model = modelId,
                currentModelId = modelId,
                thinkingMode = AiThinkingMode.AUTO,
            )
        }
        updateConfig(next)
    }

    /** 输入框里的推理强度快捷切换，同样写供应商与顶层两份。 */
    fun setThinkingMode(mode: AiThinkingMode) {
        val config = _uiState.value.config
        val provider = AiSettings.activeProvider(config)
        val next = if (provider != null && config.providers.any { it.id == provider.id }) {
            config.copy(
                providers = config.providers.map {
                    if (it.id == provider.id) it.copy(thinkingMode = mode) else it
                },
                thinkingMode = mode,
            )
        } else {
            config.copy(thinkingMode = mode)
        }
        updateConfig(next)
    }

    /** 输入框里的联网搜索总开关：只动 searchEnabled，服务商与顺序保持不变。 */
    fun setSearchEnabled(enabled: Boolean) {
        val next = _uiState.value.searchConfig.copy(searchEnabled = enabled)
        AiSearchSettings.save(next)
        _uiState.update { it.copy(searchConfig = next) }
    }

    fun saveConfig(config: AiConfig) {
        updateConfig(config)
        if (_uiState.value.messages.isEmpty()) {
            suggestionGeneration++
            suggestionRequestedGeneration = -1
            resetStarterCards()
            ensureSuggestions()
        }
    }

    /** 配置或历史变化后丢弃旧的模型卡片缓存，让欢迎页按新能力重新生成。 */
    private fun resetStarterCards() {
        starterJob?.cancel()
        starterRequestGeneration++
        starterPool = emptyList()
        starterRequested = false
        seenStarterTitles.clear()
        _uiState.update {
            it.copy(
                starterCards = emptyList(),
                starterCardsLoading = false,
                starterPage = 0,
            )
        }
    }

    /** Enable a capability from the inline agent-style permission card. */
    fun setCapability(capability: AiCapability, enabled: Boolean) {
        val config = AiSettings.load()
        // 级联依赖（开常驻 root 同时开超级用户数据、开主题写入同时开主题读取等）写在登记表的 write 里。
        val updated = AiCapabilityRegistry.of(capability).write(config, enabled)
        // saveConfig → updateConfig 里会调 maybeGrantPendingCapability：卡片上的开关就是这次申请的回答，
        // 打开后立刻放行，停在卡片上的这次工具调用会自动重试，不需要用户再发「我打开了，继续」。
        saveConfig(updated)
        if (capability == AiCapability.ROOT && enabled) grantRootForRequest()
    }

    /** Allow root only for the current user request. */
    fun grantRootForRequest() {
        rootGrantedForRequest = true
        _uiState.update { it.copy(rootGrantedForRequest = true) }
        // 本轮正停在 root 权限卡片上等决定：点「仅本次允许」后立即放行并重试那次工具调用。
        if (pendingCapability == AiCapability.ROOT) capabilityRequestDeferred?.complete(true)
    }

    /** 用户在权限卡片上点「暂不开启」：结束这次等待，把拒绝结果交回模型收尾。 */
    fun declinePendingCapability() {
        capabilityRequestDeferred?.complete(false)
    }

    /** 配置里已经打开了正在等待的能力（卡片开关 / 设置页 / suggest_setting）：立刻放行让工具调用自动重试。 */
    private fun maybeGrantPendingCapability(config: AiConfig) {
        val pending = pendingCapability ?: return
        if (AiCapabilityRegistry.of(pending).read(config)) {
            capabilityRequestDeferred?.complete(true)
        }
    }

    fun onInputChange(value: String) {
        val state = _uiState.value
        // 粘贴超大文本（而不是键盘输入/恢复草稿）：交给附件策略，避免把几万字塞进输入框。
        if (value.length > AiAttachmentPolicy.MAX_PASTE_TEXT_CHARS &&
            value.length > state.input.length + 2000 &&
            state.input.isBlank()
        ) {
            handlePastedText(value)
            return
        }
        _uiState.update { it.copy(input = value) }
        scheduleDraftPersist()
    }

    private fun draftSnapshot(state: AiChatUiState): AiStoredDraft = AiStoredDraft(
        text = state.input,
        images = state.pendingImages,
        files = state.pendingFiles,
        editingMessageId = state.editingMessageId,
        editingText = state.editingText,
        updatedAt = System.currentTimeMillis(),
    )

    /** 输入变化后 300ms 防抖写盘；每份快照在捕获时绑定会话与内容，切会话不会串写。 */
    private fun scheduleDraftPersist() {
        val state = _uiState.value
        val sessionId = state.activeSessionId
        if (sessionId.isBlank()) return
        val draft = draftSnapshot(state)
        draftPersistJob?.cancel()
        draftPersistJob = viewModelScope.launch {
            delay(300)
            withContext(Dispatchers.IO) { draftStore.save(sessionId, draft) }
        }
    }

    /** 离开当前会话前捕获快照并落盘；先取消未触发的防抖任务，避免旧内容覆盖新内容。 */
    private fun persistDraftSnapshot(sessionId: String, state: AiChatUiState) {
        if (sessionId.isBlank()) return
        val draft = draftSnapshot(state)
        draftPersistJob?.cancel()
        draftPersistJob = null
        viewModelScope.launch(Dispatchers.IO) { draftStore.save(sessionId, draft) }
    }

    private fun clearPersistedDraft(sessionId: String) {
        if (sessionId.isBlank()) return
        draftPersistJob?.cancel()
        draftPersistJob = null
        viewModelScope.launch(Dispatchers.IO) { draftStore.clear(sessionId) }
    }

    private data class DraftFields(
        val text: String,
        val images: List<AiImage>,
        val files: List<AiFileAttachment>,
        val editingMessageId: String?,
        val editingText: String,
    )

    private fun draftFields(draft: AiStoredDraft?): DraftFields =
        if (draft == null) {
            DraftFields("", emptyList(), emptyList(), null, "")
        } else {
            DraftFields(
                text = draft.text,
                images = draft.images,
                files = draft.files,
                editingMessageId = draft.editingMessageId,
                editingText = draft.editingText,
            )
        }

    /** 打开历史用户消息编辑弹窗；草稿文本进入状态，随会话防抖落盘。 */
    fun startEditMessage(messageId: String, initialText: String) {
        _uiState.update {
            it.copy(editingMessageId = messageId, editingText = initialText)
        }
        scheduleDraftPersist()
    }

    fun updateEditingText(messageId: String, value: String) {
        _uiState.update { state ->
            if (state.editingMessageId == messageId) state.copy(editingText = value) else state
        }
        scheduleDraftPersist()
    }

    fun cancelEditMessage() {
        _uiState.update { it.copy(editingMessageId = null, editingText = "") }
        scheduleDraftPersist()
    }

    /**
     * 处理剪贴板/粘贴文本：短文本留在输入框；超长转 .txt 附件；附件名额满则安全截断并提示。
     */
    fun handlePastedText(raw: String) {
        val state = _uiState.value
        val decision = AiAttachmentPolicy.preparePastedText(
            raw = raw,
            existingFileCount = state.pendingFiles.size,
            maxFiles = MAX_PENDING_FILES,
        )
        when (decision) {
            is PasteTextDecision.PlainText -> {
                if (decision.text.isEmpty()) return
                applyPastedText(decision.text, replaceInput = state.input.isBlank())
            }
            is PasteTextDecision.AsAttachment -> {
                val attachment = AiFileAttachment(
                    name = decision.name,
                    mimeType = decision.mimeType,
                    base64 = decision.base64,
                    sizeBytes = decision.sizeBytes,
                )
                val added = _uiState.value.pendingFiles.size < MAX_PENDING_FILES
                _uiState.update { current ->
                    if (current.pendingFiles.size >= MAX_PENDING_FILES) {
                        current.copy(error = aiContext.getString(R.string.ai_file_limit, MAX_PENDING_FILES))
                    } else {
                        current.copy(pendingFiles = current.pendingFiles + attachment, error = null)
                    }
                }
                if (added) showToast(aiContext.getString(R.string.ai_pasted_text_attached))
                scheduleDraftPersist()
            }
            is PasteTextDecision.Truncated -> {
                applyPastedText(decision.text, replaceInput = state.input.isBlank())
                _uiState.update {
                    it.copy(error = aiContext.getString(R.string.ai_pasted_text_truncated, decision.originalChars))
                }
            }
        }
    }

    private fun applyPastedText(text: String, replaceInput: Boolean) {
        _uiState.update { state ->
            val merged = when {
                replaceInput || state.input.isBlank() -> text
                else -> state.input + text
            }
            state.copy(input = merged, error = null)
        }
        scheduleDraftPersist()
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    /** 关闭一条时间线 ERROR 消息；不影响其他错误或普通消息。 */
    fun dismissErrorMessage(id: String) {
        _uiState.update { state ->
            state.copy(messages = dismissErrorMessage(state.messages, id))
        }
    }

    /** 清理当前错误横幅与时间线里全部 ERROR 消息，并废弃失败请求快照。 */
    fun clearAllErrors() {
        _uiState.update { state ->
            state.copy(
                error = null,
                lastFailedRequest = null,
                messages = clearAllErrorMessages(state.messages),
            )
        }
    }

    /**
     * 对可重试的失败请求就地重发。
     *
     * 只对瞬态错误开放（UI 侧按 retryable 显示按钮）：截掉最后一条用户消息及其后的
     * 失败占位/ERROR，再重新 startSend，避免重复气泡；非可重试错误不会走到这里。
     */
    fun retryLastError() {
        val state = _uiState.value
        if (state.isSending || state.isCompressing || state.isRestoring) return
        val payload = state.lastFailedRequest ?: return
        val lastUserIndex = state.messages.indexOfLast { it.role == AiMessageRole.USER }
        val kept = if (lastUserIndex >= 0) state.messages.take(lastUserIndex) else
            clearAllErrorMessages(state.messages)
        val droppedPaths = collectMessageImagePaths(state.messages.drop(kept.size))
        _uiState.update {
            it.copy(
                messages = kept,
                error = null,
                lastFailedRequest = null,
            )
        }
        if (droppedPaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, droppedPaths)
            }
        }
        if (!startSend(payload.text, payload.images, payload.files, appendUserMessage = true)) {
            // 配置/权限类阻断仍会通过 state.error 展示，不恢复旧快照，避免留下不可用的重试入口。
            _uiState.update { it.copy(lastFailedRequest = null) }
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(error = message) }
    }

    fun onFilePicked(uri: Uri?) {
        // 选择器给的是一次性读权限：用户要是在确认卡上多停留一会儿，授权可能已过期。
        // 能持久化就持久化，读不到也不影响主流程（刷入侧还有 root 兜底）。
        if (uri != null) {
            runCatching {
                aiContext.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        filePickerDeferred?.complete(uri)
    }

    private suspend fun requestFile(
        mode: AiFilePickerMode,
        title: String,
        suggestedName: String = "",
    ): Uri? {
        val deferred = CompletableDeferred<Uri?>()
        filePickerDeferred = deferred
        _uiState.update {
            it.copy(
                pendingFilePicker = AiFilePickerRequest(
                    id = newId(),
                    mode = mode,
                    title = title,
                    suggestedName = suggestedName,
                )
            )
        }
        return try {
            withTimeoutOrNull((5 * 60 * 1000L).milliseconds) { deferred.await() }
        } finally {
            filePickerDeferred = null
            _uiState.update { it.copy(pendingFilePicker = null) }
        }
    }

    /** Generate a fresh set once per chat session (openers or follow-ups). */
    fun ensureSuggestions() {
        ensureStarterCards()
        if (suggestionRequestedGeneration == suggestionGeneration) return
        suggestionRequestedGeneration = suggestionGeneration
        // 首屏用默认快捷问法兜底，后台再换成模型生成的，不额外闪一个转圈。
        refreshSuggestions(showSpinner = false)
    }

    /**
     * 首屏自动加载一次欢迎页提问卡：有模型时后台生成，成功后替换本地内置卡片；
     * 没配模型、无网络权限或请求失败时保持本地卡片，不额外弹错误。
     */
    fun ensureStarterCards() {
        if (starterRequested) return
        starterRequested = true
        requestStarterCards(showSpinner = false, initial = true)
    }

    /** 用户点欢迎页「换一批」：优先消费上一批模型结果里剩下的那一页，否则请求模型新生成。 */
    fun refreshStarterCards() {
        requestStarterCards(showSpinner = true, initial = false)
    }

    private fun requestStarterCards(showSpinner: Boolean, initial: Boolean) {
        val current = _uiState.value
        val nextPage = current.starterPage + if (initial) 0 else 1
        if (starterPool.isNotEmpty()) {
            val next = starterPool.first()
            starterPool = starterPool.drop(1)
            _uiState.update {
                it.copy(
                    starterPage = nextPage,
                    starterCards = next,
                    starterCardsLoading = false,
                )
            }
            return
        }
        val config = AiSettings.load()
        val canUseModel = config.enabled && config.isConfigured &&
            !AiLocalNetwork.needsPermission(aiContext, config)
        if (!canUseModel) {
            starterJob?.cancel()
            _uiState.update {
                it.copy(
                    starterPage = nextPage,
                    starterCards = emptyList(),
                    starterCardsLoading = false,
                )
            }
            return
        }
        starterJob?.cancel()
        val requestGeneration = ++starterRequestGeneration
        // 手动刷新先切回本地卡片并转圈，避免旧卡片停在原地像没响应；首屏自动加载不转圈。
        _uiState.update {
            if (initial) {
                it.copy(starterCardsLoading = false)
            } else {
                it.copy(
                    starterPage = nextPage,
                    starterCards = emptyList(),
                    starterCardsLoading = showSpinner,
                )
            }
        }
        val avoid = buildStarterAvoidSet()
        val fastTask = AiSettings.fastTask(config, temperature = 0.8f)
        starterJob = viewModelScope.launch {
            val raw = try {
                withTimeoutOrNull(SUGGESTION_TIMEOUT_MS.milliseconds) {
                    AiApiClient.complete(
                        config = fastTask.config,
                        messages = listOf(
                            AiApiMessage("system", starterCardsPrompt(config, avoid)),
                            AiApiMessage("user", "Generate the cards now."),
                        ),
                        tools = emptyList(),
                        useTools = false,
                        maxTokens = 1400,
                        modelIdOverride = fastTask.modelId,
                    ).text
                }.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ""
            }
            val cards = parseAiStarterCards(raw, excludedTitles = avoid)
            if (requestGeneration != starterRequestGeneration) return@launch
            val pages = cards.chunked(STARTER_CARDS_PER_PAGE)
                .filter { it.size == STARTER_CARDS_PER_PAGE }
            if (pages.isEmpty()) {
                _uiState.update { it.copy(starterCardsLoading = false) }
                return@launch
            }
            pages.flatten().forEach { seenStarterTitles += it.title }
            starterPool = pages.drop(1)
            _uiState.update {
                it.copy(
                    starterPage = nextPage,
                    starterCards = pages.first(),
                    starterCardsLoading = false,
                )
            }
        }
    }

    private fun buildStarterAvoidSet(): Set<String> = buildSet {
        AiWelcomePrompts.pages.flatten().forEach { add(aiContext.getString(it.titleRes)) }
        addAll(seenStarterTitles)
        addAll(_uiState.value.starterCards.map { it.title })
        starterPool.flatten().forEach { add(it.title) }
    }

    private fun starterCardsPrompt(config: AiConfig, avoid: Set<String>): String {
        val locale = aiContext.resources.configuration.locales[0]
        val language = locale.getDisplayLanguage(locale)
        val capabilities = capabilitySummary(config)
        val avoidText = avoid.joinToString("; ")
        return """
            You design starter prompt cards for the welcome page of the built-in AI assistant of
            SukiSU Ultra Manager, an Android kernel-level root manager.
            Generate 8 distinct cards that the user can tap; tapping a card sends its "prompt" directly.
            Each card has:
            - "title": a short label, 2-10 Chinese characters or 2-4 English words;
            - "prompt": a self-contained message in $language, at most 80 Chinese characters or 120 English characters, written like a real user, naming a concrete goal;
            - "emoji": a single emoji that clearly represents the card's subject, e.g. 📱 🔍 🔄 📦 🛡️ 🧩 💬 💾 🎨 👑 🧰 ⚙️ ✨.
            Requirements:
            - Prefer cards that exercise real assistant tools the user has enabled; cover varied areas (device check, detector fix, module update/flash, hiding, backup, theme, superuser, logs, extensions).
            - Make prompts specific and actionable, not generic Q&A or small talk.
            - Pick a semantically accurate emoji for each card; use a different emoji across cards when topics differ.
            - Never suggest raw shell commands, firmware flashing, uninstalling, disabling the assistant, unsafe actions, manual-only screens, or tasks needing a scope that is disabled.
            - Do not repeat any of these titles or prompts: $avoidText
            Allowed capabilities: $capabilities
            Return JSON only, with no markdown or explanation:
            {"cards":[{"title":"...","prompt":"...","emoji":"📱"}]}
        """.trimIndent()
    }

    /**
     * 生成 4 条聊天建议。
     *
     * @param showSpinner 只有用户手动点刷新时才显示转圈；回答结束后的自动生成
     *   在后台完成，避免主回复已经结束、角落还在转圈。
     */
    fun refreshSuggestions(showSpinner: Boolean = true) {
        val config = AiSettings.load()
        val hasConversation = _uiState.value.messages.any {
            it.role == AiMessageRole.USER || it.role == AiMessageRole.ASSISTANT
        }
        // 欢迎页展示的是提问卡片而不是「聊天建议」chip；空会话不发这次无用的模型请求。
        if (!hasConversation) {
            suggestionJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    suggestions = state.suggestions.ifEmpty { defaultSuggestions() },
                    suggestionsLoading = false,
                )
            }
            return
        }
        if (!config.continueAsking) {
            suggestionJob?.cancel()
            _uiState.update { it.copy(suggestions = emptyList(), suggestionsLoading = false) }
            return
        }
        if (!config.enabled || !config.isConfigured) {
            _uiState.update {
                it.copy(suggestions = defaultSuggestions(), suggestionsLoading = false)
            }
            return
        }
        if (AiLocalNetwork.needsPermission(aiContext, config)) {
            _uiState.update {
                it.copy(suggestions = defaultSuggestions(), suggestionsLoading = false)
            }
            return
        }
        suggestionJob?.cancel()
        val requestGeneration = suggestionGeneration
        _uiState.update { it.copy(suggestionsLoading = showSpinner) }
        // 聊天建议与会话标题共用快速模型，避免占用主模型、也避免两处各配一份模型。
        val fastTask = AiSettings.fastTask(config, temperature = 0.7f)
        suggestionJob = viewModelScope.launch {
            val recent = _uiState.value.messages
                .filter { it.role == AiMessageRole.USER || it.role == AiMessageRole.ASSISTANT }
                .filter { it.content.isNotBlank() }
                .takeLast(6)
                .joinToString("\n") { message ->
                    val role = if (message.role == AiMessageRole.USER) "user" else "assistant"
                    "$role: ${message.content.take(400)}"
                }
            val raw = try {
                withTimeoutOrNull(SUGGESTION_TIMEOUT_MS.milliseconds) {
                    AiApiClient.complete(
                        config = fastTask.config,
                        messages = listOf(
                            AiApiMessage(
                                "system",
                                suggestionPrompt(recent, _uiState.value.suggestions, config),
                            ),
                            AiApiMessage("user", "Generate the suggestions now."),
                        ),
                        tools = emptyList(),
                        useTools = false,
                        maxTokens = 700,
                        modelIdOverride = fastTask.modelId,
                    ).text
                }.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ""
            }
            val suggestions = (parseSuggestions(raw) + defaultSuggestions())
                .distinct()
                .take(4)
            if (requestGeneration != suggestionGeneration) return@launch
            _uiState.update {
                it.copy(suggestions = suggestions, suggestionsLoading = false)
            }
        }
    }

    /** 当前开启的能力摘要：给欢迎页卡片生成和聊天建议共用，避免两边漏写新能力。 */
    private fun capabilitySummary(config: AiConfig): String = buildList {
        add("manager/root status")
        if (config.allowRootAccess) add("root shell and device probes")
        if (config.allowThemeRead || config.allowThemeWrite) add("theme and appearance")
        if (config.allowExtensionAccess) add("extension status and SuSFS/KPM state")
        if (config.allowModuleAccess) add("installed modules and the module repository")
        if (config.allowSuperuserAccess) add("superuser apps and temporary-root status")
        if (config.allowSuperuserRootControl) add("permanent root review")
        if (config.allowSuperuserTemporaryRoot) add("temporary root")
        if (config.allowSuperuserSwitch) add("global su mode")
        if (config.allowModuleInstall) add("module installation")
        if (config.allowModuleFlash) add("module zip flashing")
        if (config.allowWebAccess) add("web/GitHub module discovery and built-in Coolapk MCP")
        if (config.allowBackupWrite) add("module, partition and repo-config backups (create, restore, delete, import; local and cloud)")
        if (config.allowThemeStoreRead || config.allowThemeStoreWrite) add("theme store browsing and downloads")
        if (config.allowProxyWrite) add("GitHub proxy status and mode")
        if (config.allowModuleOps) add("module enable, uninstall, action scripts and update checks")
        if (config.allowSettingsWrite) add("manager settings and the live wallpaper")
        if (config.allowMaintenanceWrite) add("SU logs, SELinux, the kernel module blocklist and bug reports")
        if (config.allowPackageRename) add("the manager package name")
    }.joinToString(", ")

    private fun suggestionPrompt(
        recentConversation: String,
        previous: List<String>,
        config: AiConfig,
    ): String {
        val locale = aiContext.resources.configuration.locales[0]
        val language = locale.getDisplayLanguage(locale)
        val context = if (recentConversation.isBlank()) {
            "The conversation has not started yet. Suggest opener ideas."
        } else {
            "Suggest what this user would naturally say next.\nRecent conversation:\n$recentConversation"
        }
        val avoid = if (previous.isEmpty()) {
            ""
        } else {
            "Do not repeat these previous suggestions: ${previous.joinToString("; ")}"
        }
        val capabilities = capabilitySummary(config)
        return """
            Act as the user of SukiSU Ultra Manager, an Android kernel-level root manager.
            Generate four appropriate next messages the user could send.
            Reply directly with the suggestions separated by newlines; no JSON, numbering, quotes or markdown.
            Use $language, the UI language. Each suggestion must be at most 10 characters and imitate the user's tone.
            Keep them practical and limited to: manager/root status, appearance, extensions, superuser,
            modules, theme store, settings and diagnostics. Allowed capabilities: $capabilities.
            Never suggest arbitrary shell, raw firmware flashing, uninstalling, or disabling the assistant.
            $context
            $avoid
        """.trimIndent()
    }

    private fun parseSuggestions(raw: String): List<String> {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val array = runCatching {
            when (val parsed = Json.parseToJsonElement(cleaned)) {
                is JsonArray -> parsed
                is JsonObject -> parsed["suggestions"] as? JsonArray
                else -> null
            }
        }.getOrNull()
        val values = array?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?: cleaned.lineSequence()
                .map { line ->
                    line.trim()
                        .trimStart('-', '*', '•')
                        .replace(Regex("^\\d+[.)]\\s*"), "")
                        .trim()
                }
                .filter { it.isNotEmpty() }
                .toList()
        return values
            .mapNotNull(::sanitizeAiSuggestion)
            .distinct()
            .shuffled()
            .take(4)
    }

    // 未配置模型时「换一批」也要有变化：按欢迎页的三套预设卡片轮换短标题，
    // 与卡片展示的能力保持一致，避免兜底建议又回到「随便聊聊」这类空泛模板。
    private var fallbackSuggestionRotation = 0

    private fun defaultSuggestions(): List<String> {
        val pages = AiWelcomePrompts.pages
        val page = pages[fallbackSuggestionRotation % pages.size]
        fallbackSuggestionRotation++
        return page.map { aiContext.getString(it.titleRes) }
    }

    /**
     * 清空所有会话：删除本机全部会话文件、附件快照与当前会话 id，再新建一个空会话回到初始态。
     *
     * 和 [clearHistory] 不同，这里清的是所有会话而不只是当前会话，所以走 [AiSessionStore.deleteAll]
     * （会同时让清空前排队未执行的旧落盘失效）；最后调用 [createNewSession] 保证界面仍有一条可用会话。
     */
    fun clearAllSessions() {
        val activeImagePaths = collectMessageImagePaths(_uiState.value.messages)
        // 停止生成并递增代数闸门，清空后旧协程 / 旧建议响应不能写回新会话。
        endActiveRunForSessionChange()
        synchronized(historyWriteLock) {
            AiSettings.clearHistory()
            AiSessionStore.deleteAll()
        }
        draftPersistJob?.cancel()
        draftPersistJob = null
        viewModelScope.launch(Dispatchers.IO) { draftStore.clearAll() }
        resetStarterCards()
        _uiState.update {
            it.copy(
                error = null,
                lastFailedRequest = null,
                suggestions = defaultSuggestions(),
                suggestionsLoading = false,
            )
        }
        if (activeImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, activeImagePaths)
            }
        }
        createNewSession(persistCurrent = false)
    }

    fun clearHistory() {
        clearContextCompressionSkip()
        historyGeneration++
        suggestionGeneration++
        suggestionRequestedGeneration = -1
        suggestionJob?.cancel()
        stop()
        synchronized(historyWriteLock) { AiSettings.clearHistory() }
        val activeId = _uiState.value.activeSessionId
        clearPersistedDraft(activeId)
        val activeImagePaths = collectMessageImagePaths(_uiState.value.messages)
        // 复用 resetStarterCards：它会取消在途请求并递增代数闸门，防止清空后旧响应回填旧卡片。
        resetStarterCards()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                sessionTitle = "",
                contextSummary = "",
                contextSummaryTurns = 0,
                contextUsage = null,
                input = "",
                pendingImages = emptyList(),
                pendingFiles = emptyList(),
                editingMessageId = null,
                editingText = "",
                error = null,
                lastFailedRequest = null,
                queuedMessages = emptyList(),
                queuePaused = false,
                suggestions = defaultSuggestions(),
                suggestionsLoading = false,
                starterCards = emptyList(),
                starterCardsLoading = false,
                starterPage = 0,
            )
        }
        // 清空必须落盘：只清内存的话，切会话 / 进程重建后旧轮次与附件快照会回潮，
        // 下一次请求的 buildInitialMessages 还会读到旧上下文（见审查 P1-1）。
        if (activeId.isNotEmpty() || activeImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, activeImagePaths)
                if (activeId.isNotEmpty()) AiSessionStore.clearSession(activeId)
            }
        }
    }

    fun deleteMessage(id: String) {
        clearContextCompressionSkip()
        invalidateContextSummary()
        val removedImagePaths = collectMessageImagePaths(_uiState.value.messages.filter { it.id == id })
        _uiState.update { state -> state.copy(messages = state.messages.filterNot { it.id == id }) }
        if (removedImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, removedImagePaths)
            }
        }
        if (_uiState.value.messages.isEmpty()) {
            suggestionGeneration++
            suggestionRequestedGeneration = -1
            _uiState.update { it.copy(suggestions = emptyList(), suggestionsLoading = false) }
        }
        persistHistory(historyGeneration)
    }

    /**
     * Run a shell block the user tapped Run on. The result is appended as a local
     * tool card; it is never fed back to the model automatically.
     */
    fun runCodeBlock(command: String) {
        val config = AiSettings.load()
        if (!config.allowCodeExecution) {
            appendErrorMessage(aiContext.getString(R.string.ai_code_execution_disabled))
            return
        }
        if (command.isBlank()) return
        val id = newId()
        _uiState.update { state ->
            state.copy(
                messages = state.messages + AiChatMessage(
                    id = id,
                    role = AiMessageRole.TOOL,
                    content = aiContext.getString(R.string.ai_code_running),
                    streaming = true,
                    toolName = aiContext.getString(R.string.ai_code_tool),
                )
            )
        }
        viewModelScope.launch {
            val output = AiCodeExecutor.run(command)
            _uiState.update { state ->
                state.copy(
                    messages = state.messages.map { message ->
                        if (message.id == id) {
                            message.copy(content = output, streaming = false)
                        } else {
                            message
                        }
                    }
                )
            }
        }
    }

    fun approvePending() {
        approvalDeferred?.complete(true)
    }

    /** Skip every remaining approval dialog until this user request finishes. */
    fun approveAlwaysForRequest() {
        // 只对「允许记住」的请求打开自动通过：run_shell 的 allowRemember=false，
        // 即使这个入口被误触，也不会把后续 root shell 写操作变成自动放行。
        _uiState.value.pendingApproval?.request?.takeIf { it.allowRemember }?.let {
            autoApprovedGrants += it.grantKey
            autoApprovedFingerprints[it.grantKey] = AiPermissionFingerprint.of(AiSettings.load())
        }
        approvalDeferred?.complete(true)
    }

    fun denyPending() {
        approvalDeferred?.complete(false)
    }

    fun stop() {
        val wasSending = _uiState.value.isSending
        val wasCompressing = _uiState.value.isCompressing
        if (chatJob != null) {
            stopEpoch++
            sendToken++
        }
        if (wasCompressing) {
            compressionToken++
            compressionJob?.cancel()
            compressionJob = null
        }
        chatJob?.cancel()
        chatJob = null
        suggestionJob?.cancel()
        approvalDeferred?.cancel()
        approvalDeferred = null
        questionDeferred?.cancel()
        questionDeferred = null
        capabilityRequestDeferred?.cancel()
        capabilityRequestDeferred = null
        pendingCapability = null
        // 先补思考再补正文：同一条消息里 part 顺序必须按事件先后落进 parts，
        // 否则流结束时最后一批思考可能被写到正文后面。
        flushAssistantReasoning()
        flushAssistantDelta()
        _uiState.update { state ->
            state.copy(
                isSending = false,
                isCompressing = false,
                suggestionsLoading = false,
                pendingApproval = null,
                pendingQuestion = null,
                pendingCapability = null,
                questionSubmitting = false,
                lastFailedRequest = null,
                // 用户停止生成时队列还有内容：保留队列并暂停，等用户手动继续。
                queuePaused = when {
                    (wasSending || wasCompressing) && state.queuedMessages.isNotEmpty() -> true
                    state.queuedMessages.isEmpty() -> false
                    else -> state.queuePaused
                },
                messages = state.messages
                    // 停止时保留正在流式的空占位：它会被标成「已停止生成」，
                    // 用户点停止后仍能看到反馈，而不是消息凭空消失。
                    .filterNot {
                        it.role == AiMessageRole.ASSISTANT &&
                            it.content.isBlank() && it.reasoning.isBlank() && !it.streaming
                    }
                    .map { if (it.streaming) it.copy(streaming = false, stopped = true) else it },
            )
        }
    }

    /** 切换/新建/删除会话前调用：旧协程即使晚到也不能再写新会话的状态或历史。 */
    private fun endActiveRunForSessionChange() {
        historyGeneration++
        suggestionGeneration++
        suggestionRequestedGeneration = -1
        suggestionJob?.cancel()
        titleJob?.cancel()
        stop()
    }

    /**
     * Decodes one picked image, downscales it and keeps it as pending input.
     *
     * Screenshots are downscaled to a 1568px long edge and re-encoded as JPEG
     * before base64, matching what vision endpoints accept and keeping the
     * request body small enough for mobile networks.
     */
    fun attachImage(uri: Uri) {
        val config = AiSettings.load()
        val resolved = AiSettings.resolveActiveProvider(config)
        val cached = ModelCatalog.cachedImageInputSupport(resolved.provider, resolved.modelId)
        if (cached == AiImageInputSupport.Unsupported) {
            _uiState.update { it.copy(error = imageInputError(cached)) }
            return
        }
        // 记录发起时的会话归属与代数：解码/检测期间切了会话或新建，结果丢弃、不写新会话输入。
        val ownerSessionId = _uiState.value.activeSessionId
        val ownerGeneration = historyGeneration
        viewModelScope.launch(Dispatchers.IO) {
            val support = if (cached == AiImageInputSupport.Supported) {
                cached
            } else {
                ModelCatalog.imageInputSupport(resolved.provider, resolved.modelId)
            }
            imageInputError(support)?.let { error ->
                _uiState.update { it.copy(error = error) }
                return@launch
            }
            // 解码/检测期间切换了会话：不要把图片挂到新会话上。
            if (ownerSessionId != _uiState.value.activeSessionId || ownerGeneration != historyGeneration) {
                return@launch
            }
            // 选图/检测期间切换了模型：不要把图片挂到新模型上。
            val current = AiSettings.resolveActiveProvider(AiSettings.load())
            if (current.provider?.id != resolved.provider?.id ||
                current.endpoint != resolved.endpoint ||
                current.modelId != resolved.modelId
            ) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_image_model_changed)) }
                return@launch
            }
            if (cached != AiImageInputSupport.Supported) {
                persistImageInputSupport(support)
            }
            val image = try {
                decodeForUpload(aiContext, uri)
            } catch (_: AiImageTooLargeException) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_image_too_large)) }
                return@launch
            } catch (_: Throwable) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_image_unreadable)) }
                return@launch
            }
            _uiState.update { state ->
                if (state.pendingImages.size >= MAX_PENDING_IMAGES) {
                    state.copy(error = aiContext.getString(R.string.ai_image_limit, MAX_PENDING_IMAGES))
                } else {
                    state.copy(pendingImages = state.pendingImages + image, error = null)
                }
            }
            scheduleDraftPersist()
        }
    }

    fun removePendingImage(index: Int) {
        _uiState.update { state ->
            state.copy(pendingImages = state.pendingImages.filterIndexed { i, _ -> i != index })
        }
        scheduleDraftPersist()
    }

    /** Attach an arbitrary local file (≤10 MB) as base64 for the next message. */
    fun attachFile(uri: Uri) {
        // 记录发起时的会话归属与代数：读取期间切了会话或新建，结果丢弃、不写新会话输入。
        val ownerSessionId = _uiState.value.activeSessionId
        val ownerGeneration = historyGeneration
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = aiContext.contentResolver
            var name = "attachment"
            var declaredSize = -1L
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            name = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: name
                            declaredSize = cursor.getLong(1)
                        }
                    }
            }
            if (declaredSize > MAX_FILE_BYTES) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_file_too_large)) }
                return@launch
            }
            // 有界读取（≤10 MB）：有些 ContentProvider 不报 SIZE（declaredSize=-1）或谎报，
            // 不能直接 readBytes() 把任意大文件塞进内存。
            val bytes = try {
                resolver.openInputStream(uri)?.use { input ->
                    readBoundedBytes(input, MAX_FILE_BYTES) ?: throw AiImageTooLargeException()
                } ?: run {
                    _uiState.update { it.copy(error = aiContext.getString(R.string.ai_file_unreadable)) }
                    return@launch
                }
            } catch (_: AiImageTooLargeException) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_file_too_large)) }
                return@launch
            } catch (_: Throwable) {
                _uiState.update { it.copy(error = aiContext.getString(R.string.ai_file_unreadable)) }
                return@launch
            }
            // 读取期间切换了会话：文件归属旧会话，丢弃不写状态。
            if (ownerSessionId != _uiState.value.activeSessionId || ownerGeneration != historyGeneration) {
                return@launch
            }
            val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() }
                ?: URLConnection.guessContentTypeFromName(name)
                ?: "application/octet-stream"
            val attachment = AiFileAttachment(name, mime, Base64.encodeToString(bytes, Base64.NO_WRAP), bytes.size.toLong())
            _uiState.update { state ->
                if (state.pendingFiles.size >= MAX_PENDING_FILES) {
                    state.copy(error = aiContext.getString(R.string.ai_file_limit, MAX_PENDING_FILES))
                } else {
                    state.copy(pendingFiles = state.pendingFiles + attachment, error = null)
                }
            }
            scheduleDraftPersist()
        }
    }

    fun removePendingFile(index: Int) {
        _uiState.update { state ->
            state.copy(pendingFiles = state.pendingFiles.filterIndexed { i, _ -> i != index })
        }
        scheduleDraftPersist()
    }

    /** 当前会话真正可用的 MCP：null=全局启用全集，否则与全局启用集合取交集。 */
    private fun effectiveMcpServerIds(): Set<String> {
        val global = AiMcpSettings.list().filter { it.enabled }.map { it.id }.toSet()
        val chosen = _uiState.value.sessionMcpServerIds ?: return global
        return chosen intersect global
    }

    fun setSessionMcpEnabled(serverId: String, enabled: Boolean) {
        val state = _uiState.value
        val global = AiMcpSettings.list().filter { it.enabled }.map { it.id }.toSet()
        if (serverId !in global) return
        val current = effectiveSessionMcpIds(state.sessionMcpServerIds, global)
        val next = (if (enabled) current + serverId else current - serverId) intersect global
        viewModelScope.launch(Dispatchers.IO) {
            // 原子更新：在最新快照上只改 MCP 勾选，避免并行的轮次落盘用旧快照把勾选盖掉。
            AiSessionStore.updateSession(state.activeSessionId) { session ->
                session.copy(mcpServerIds = next)
            }
            _uiState.update {
                it.copy(
                    sessionMcpServerIds = next,
                    sessions = AiSessionStore.visible(it.activeSessionId),
                )
            }
        }
    }

    fun send() {
        val state = _uiState.value
        // 恢复后正在重新载入会话：此时界面是加载占位页，也挡掉任何非界面触发的发送。
        if (state.isRestoring) return
        val text = state.input.trim()
        val images = state.pendingImages
        val files = state.pendingFiles
        if (text.isEmpty() && images.isEmpty() && files.isEmpty()) return
        // 生成中再点发送 = 把当前输入排进队列，不打断当前生成。
        if (state.isSending || state.isCompressing) {
            enqueue()
            return
        }
        startSend(text, images, files)
    }

    /** 把当前输入与待发图片加入队列。 */
    fun enqueue() {
        val state = _uiState.value
        if (state.isRestoring) return
        val text = state.input.trim()
        val images = state.pendingImages
        val files = state.pendingFiles
        if (text.isEmpty() && images.isEmpty() && files.isEmpty()) return
        if (images.isNotEmpty()) {
            val resolved = AiSettings.resolveActiveProvider(AiSettings.load())
            val support = ModelCatalog.cachedImageInputSupport(resolved.provider, resolved.modelId)
            imageInputError(support)?.let { error ->
                _uiState.update { it.copy(error = error) }
                return
            }
        }
        // 队列上限：满了就拒绝新入队，输入框与附件保留在原处，等槽位空出后可再发；
        // 不静默丢弃最旧条目，避免用户已经写好的消息被悄悄删掉。
        if (state.queuedMessages.size >= MAX_QUEUED_MESSAGES) {
            _uiState.update {
                it.copy(error = aiContext.getString(R.string.ai_queue_full))
            }
            return
        }
        // 正停在权限卡片上等用户决定时确实入队了新消息：视为放弃这次申请，结束等待让模型收尾，
        // 新消息随后按队列顺序发出（不必一直等到权限等待超时）。
        // 放在所有校验之后：空输入、图片不支持、队列已满都会提前返回，不能还没入队就把权限等待结掉。
        if (pendingCapability != null) capabilityRequestDeferred?.complete(false)
        val queued = AiQueuedMessage(id = newId(), text = text, images = images, files = files)
        val sessionId = state.activeSessionId
        _uiState.update {
            it.copy(
                queuedMessages = it.queuedMessages + queued,
                input = "",
                pendingImages = emptyList(),
                pendingFiles = emptyList(),
                error = null,
            )
        }
        clearPersistedDraft(sessionId)
    }

    fun removeQueued(id: String) {
        _uiState.update { state ->
            val remaining = state.queuedMessages.filterNot { it.id == id }
            state.copy(
                queuedMessages = remaining,
                queuePaused = if (remaining.isEmpty()) false else state.queuePaused,
            )
        }
    }

    /** 编辑队列项只改文本；空文本不允许保存。 */
    fun editQueued(id: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                queuedMessages = state.queuedMessages.map { queued ->
                    if (queued.id == id) queued.copy(text = trimmed) else queued
                },
            )
        }
    }

    /** 恢复暂停的队列：为空时什么都不做，正在生成时只清除暂停标记。 */
    fun resumeQueue() {
        val state = _uiState.value
        if (state.queuedMessages.isEmpty()) return
        _uiState.update { it.copy(queuePaused = false) }
        if (!state.isSending && !state.isCompressing) sendNextQueued()
    }

    /** 取队首自动开始下一轮；启动失败（配置缺失等）时暂停并保留该条。 */
    private fun sendNextQueued() {
        val state = _uiState.value
        if (state.isSending || state.isCompressing || state.queuePaused) return
        val next = state.queuedMessages.firstOrNull() ?: return
        if (startSend(next.text, next.images, next.files, clearComposer = false)) {
            _uiState.update { it.copy(queuedMessages = it.queuedMessages.filterNot { message -> message.id == next.id }) }
        } else {
            _uiState.update { it.copy(queuePaused = true) }
        }
    }

    /** Re-runs the last user turn, dropping the assistant answer it produced. */
    fun regenerate() {
        if (_uiState.value.isSending || _uiState.value.isCompressing || _uiState.value.isRestoring) return
        val messages = _uiState.value.messages
        val lastUserIndex = messages.indexOfLast { it.role == AiMessageRole.USER }
        if (lastUserIndex < 0) return
        val lastUser = messages[lastUserIndex]
        var images = lastUser.images
        var files = lastUser.files
        if (images.isEmpty() && files.isEmpty()) {
            // 进程重建 / 切会话后内存附件已丢：从旁路快照按轮次序号取回；取不到就提示并按纯文本重发。
            val group = attachmentGroupAt(
                messages,
                lastUser.id,
                AiSessionStore.loadAttachmentGroups(_uiState.value.activeSessionId),
            )
            if (group != null) {
                images = group.images
                files = group.files
            } else {
                showToast(aiContext.getString(R.string.ai_fix_rt_attachments_expired))
            }
        }
        val kept = messages.subList(0, lastUserIndex + 1).toList()
        val droppedImagePaths = collectMessageImagePaths(messages.subList(lastUserIndex + 1, messages.size))
        _uiState.update { it.copy(messages = kept, error = null, lastFailedRequest = null) }
        if (droppedImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, droppedImagePaths)
            }
        }
        persistHistory()
        startSend(
            lastUser.content,
            images,
            files,
            appendUserMessage = false,
        )
    }

    /**
     * 按 persistHistory 同样的过滤规则数序号，从附件快照里取目标用户消息的附件组；
     * 快照与轮次按序号对齐，取不到（进程重建后快照已清理等）返回 null，由调用方降级处理。
     */
    private fun attachmentGroupAt(
        messages: List<AiChatMessage>,
        messageId: String,
        snapshot: List<AiAttachmentGroup>,
    ): AiAttachmentGroup? {
        var index = -1
        for (message in messages) {
            if (message.isPersistedTurn()) {
                index++
                if (message.id == messageId) return snapshot.getOrNull(index)
            }
        }
        return null
    }

    /** Replaces one user message and re-runs everything after it. */
    fun editAndResend(messageId: String, newText: String) {
        if (_uiState.value.isSending || _uiState.value.isCompressing || _uiState.value.isRestoring) return
        val messages = _uiState.value.messages
        val index = messages.indexOfFirst { it.id == messageId && it.role == AiMessageRole.USER }
        if (index < 0) return
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        val original = messages[index]
        var images = original.images
        var files = original.files
        if (images.isEmpty() && files.isEmpty()) {
            // 进程重建 / 切会话后内存附件已丢：从旁路快照按轮次序号取回；取不到就提示并按纯文本重发。
            val group = attachmentGroupAt(
                messages,
                original.id,
                AiSessionStore.loadAttachmentGroups(_uiState.value.activeSessionId),
            )
            if (group != null) {
                images = group.images
                files = group.files
            } else {
                showToast(aiContext.getString(R.string.ai_fix_rt_attachments_expired))
            }
        }
        val edited = original.copy(content = trimmed, streaming = false, images = images, files = files)
        val kept = messages.subList(0, index).toList() + edited
        val droppedImagePaths = collectMessageImagePaths(messages.subList(index + 1, messages.size))
        _uiState.update {
            it.copy(
                messages = kept,
                error = null,
                lastFailedRequest = null,
                editingMessageId = null,
                editingText = "",
            )
        }
        if (droppedImagePaths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                deleteMessageImageCache(aiContext.cacheDir, droppedImagePaths)
            }
        }
        clearContextCompressionSkip()
        invalidateContextSummary()
        persistHistory()
        startSend(
            trimmed,
            images,
            files,
            appendUserMessage = false,
        )
    }

    private fun startSend(
        text: String,
        images: List<AiImage>,
        files: List<AiFileAttachment> = emptyList(),
        appendUserMessage: Boolean = true,
        clearComposer: Boolean = true,
    ): Boolean {
        if (_uiState.value.isSending || _uiState.value.isCompressing) return false
        val config = AiSettings.load()
        if (!config.enabled) {
            _uiState.update { it.copy(error = aiContext.getString(R.string.ai_error_disabled).orEmpty()) }
            return false
        }
        // 显式解析当前供应商：多供应商配置下 endpoint/model 可能都不在 AiConfig 旧字段上。
        val resolved = AiSettings.resolveActiveProvider(config)
        if (resolved.endpoint.isBlank() || resolved.modelId.isBlank()) {
            _uiState.update { it.copy(error = aiContext.getString(R.string.ai_error_not_configured).orEmpty()) }
            return false
        }
        if (images.isNotEmpty()) {
            val support = ModelCatalog.cachedImageInputSupport(resolved.provider, resolved.modelId)
            imageInputError(support)?.let { error ->
                _uiState.update { it.copy(error = error) }
                return false
            }
        }
        if (AiLocalNetwork.needsPermission(aiContext, config)) {
            _uiState.update {
                it.copy(error = aiContext.getString(R.string.ai_local_network_permission_denied))
            }
            return false
        }
        autoApprovedGrants.clear()
        autoApprovedFingerprints.clear()
        rootGrantedForRequest = false
        capabilityRequestDeferred?.cancel()
        capabilityRequestDeferred = null
        pendingCapability = null
        _uiState.update { it.copy(rootGrantedForRequest = false, pendingCapability = null) }
        suggestionJob?.cancel()
        val bubbleText = when {
            text.isNotEmpty() -> text
            files.isNotEmpty() -> aiContext.getString(R.string.ai_file_only_message, files.size)
            else -> ""
        }
        // 本轮之前没有任何用户消息 = 首轮对话；只有首轮才生成会话标题。
        val userMessage = if (appendUserMessage) {
            AiChatMessage(newId(), AiMessageRole.USER, bubbleText, images = images, files = files)
        } else {
            null
        }
        val sessionId = _uiState.value.activeSessionId
        _uiState.update {
            it.copy(
                input = if (clearComposer) "" else it.input,
                pendingImages = if (clearComposer) emptyList() else it.pendingImages,
                pendingFiles = if (clearComposer) emptyList() else it.pendingFiles,
                editingMessageId = if (clearComposer) null else it.editingMessageId,
                editingText = if (clearComposer) "" else it.editingText,
                messages = if (userMessage != null) it.messages + userMessage else it.messages,
                isSending = true,
                error = null,
                lastFailedRequest = null,
                suggestionsLoading = false,
            )
        }
        if (clearComposer) clearPersistedDraft(sessionId)
        val generation = historyGeneration
        val stopEpochAtLaunch = stopEpoch
        val sendTokenAtLaunch = ++sendToken
        chatJob = viewModelScope.launch {
            // 恢复聊天记录时会检查这个计数：生成中的这一轮在收尾时会把整份会话快照写回，
            // 和「整表替换」的恢复撞在一起，后者写进去的会话会被半截盖掉。
            AiChatActivity.begin()
            try {
                runChat(config, text, generation, images, files, appendUserMessage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == historyGeneration) {
                    // 原始异常只进日志，气泡上只展示按类别翻译后的可读文案。
                    Log.w("AiChat", "send failed: ${error.javaClass.simpleName}: ${error.message}")
                    val message = mapAiErrorMessage(error)
                    val retryable = isRetryableSendFailure(error, message)
                    appendErrorMessage(message, retryable = retryable)
                    if (retryable) {
                        _uiState.update {
                            it.copy(
                                lastFailedRequest = AiFailedRequest(text, images, files),
                            )
                        }
                    }
                }
            } finally {
                AiChatActivity.end()
                // 仅当前任务可以收尾；用户停止后立刻发新消息时，旧 finally 不得把新任务的 isSending 改回 false。
                if (generation == historyGeneration) {
                    if (sendTokenAtLaunch != sendToken) {
                        // 用户停止后旧任务被新任务取代：只补落盘，不再改状态或续队。
                        persistHistory(generation)
                    } else {
                        val stoppedByUser = stopEpoch != stopEpochAtLaunch
                        _uiState.update { state ->
                            state.copy(
                                isSending = false,
                                pendingApproval = null,
                                pendingQuestion = null,
                                pendingCapability = null,
                                questionSubmitting = false,
                                messages = state.messages.map { it.copy(streaming = false) },
                                queuePaused = when {
                                    stoppedByUser && state.queuedMessages.isNotEmpty() -> true
                                    state.queuedMessages.isEmpty() -> false
                                    else -> state.queuePaused
                                },
                            )
                        }
                        persistHistory(generation)
                        // 正常结束（成功/失败/空响应）才自动续队；用户停止时保持暂停。
                        if (!stoppedByUser) sendNextQueued()
                    }
                }
            }
        }
        return true
    }

    private suspend fun runChat(
        config: AiConfig,
        userText: String,
        generation: Int,
        images: List<AiImage> = emptyList(),
        files: List<AiFileAttachment> = emptyList(),
        appendCurrentUser: Boolean = true,
    ) {
        val apiMessages = buildInitialMessages(config, userText, images, files, appendCurrentUser)
        var round = 0
        var actionRounds = 0
        // 纯提问（ask_user）轮次单独计数：它不消耗动作工具预算，但也要有兜底，
        // 防止模型反复追问让外层 while(true) 一直挂住（见审查 P2-8）。
        var questionRounds = 0
        val runJob = currentCoroutineContext()[Job]
        val turnId = newId()
        var turnUsage: AiUsage? = null
        // 整轮口径的计时：首轮起点、各轮有效吐字时长之和、首轮的 TTFT。
        // 多轮工具调用时，token 是整轮累加的，耗时/速度也必须按整轮算，否则
        // 「输出」是三轮之和、「生成耗时」却只有最后一轮，两个数字对不上。
        // 「有效吐字时长」对正常流式是首 token → 结束，对攒批下发的轮次是整轮耗时
        // （见 aiResolveRoundTiming）。
        var turnStartedAt = 0L
        var turnStreamMs = 0L
        var turnFirstTokenMs: Long? = null
        while (true) {
            if (generation != historyGeneration) return
            val assistantId = newId()
            appendAssistantPlaceholder(assistantId, turnId)
            var started = false
            val reasoningBuilder = StringBuilder()
            val generationStartedAt = SystemClock.uptimeMillis()
            if (turnStartedAt == 0L) turnStartedAt = generationStartedAt
            var firstTokenAt = 0L
            var firstReasoningAt = 0L
            var lastReasoningAt = 0L
            var firstContentAt = 0L
            fun markFirstToken() {
                if (firstTokenAt == 0L) firstTokenAt = SystemClock.uptimeMillis()
            }
            val reasoningSink: (String) -> Unit = reasoningSink@{ chunk ->
                // runJob 被 stop() 取消后立刻停止接收：即使底层连接有残包晚到，也不能再往
                // 已经被标成「已停止生成」的消息里追加内容。
                if (generation != historyGeneration || runJob?.isActive != true) return@reasoningSink
                markFirstToken()
                // 思考耗时从第一段推理算到正文开始，排队/建环境的时间不计进来；
                // 这段等待由用量卡里的「首字延迟」单独展示。
                val now = SystemClock.uptimeMillis()
                if (firstReasoningAt == 0L) {
                    firstReasoningAt = now
                    updateAssistantReasoningStart(assistantId, now)
                }
                lastReasoningAt = now
                reasoningBuilder.append(chunk)
                appendAssistantReasoning(assistantId, chunk)
            }
            // 长文本附件只在这条消息里按需读取：解码一次，工具表和执行都复用这份结果。
            val longAttachments = withContext(Dispatchers.IO) {
                AiAttachmentReader.longTextAttachments(files)
            }
            val tools = if (config.toolCalling) AiTools.specsFor(config, longAttachments) else emptyList()
            val deltaSink: (String) -> Unit = deltaSink@{ chunk ->
                if (generation != historyGeneration || runJob?.isActive != true) return@deltaSink
                markFirstToken()
                if (firstContentAt == 0L) firstContentAt = SystemClock.uptimeMillis()
                started = true
                appendAssistantDelta(assistantId, chunk)
            }
            // 实际发出去的工具表：下面 400/404/422 兜底重试会改成空表，
            // 上下文构成要按真正发出去的那份估算，工具定义占比才不会虚高。
            var requestTools = tools
            val completion = try {
                AiApiClient.complete(
                    config = config,
                    messages = apiMessages,
                    tools = requestTools,
                    useTools = requestTools.isNotEmpty(),
                    maxTokens = config.advancedOptions().maxOutputTokens,
                    onDelta = deltaSink,
                    onReasoning = reasoningSink,
                    // 只回工具调用、没有正文/思考的轮次：第一帧 tool_calls 也要记成首 token，
                    // 否则这一轮的首字时刻为空，TTFT 和生成耗时会失真。
                    onToolCallDelta = {
                        if (generation == historyGeneration && runJob?.isActive == true) markFirstToken()
                    },
                )
            } catch (error: AiApiException) {
                val rejectedTools = !started && requestTools.isNotEmpty() &&
                    error.statusCode?.let { it in setOf(400, 404, 422) } == true
                if (!rejectedTools) throw error
                requestTools = emptyList()
                AiApiClient.complete(
                    config = config,
                    messages = apiMessages,
                    tools = requestTools,
                    useTools = false,
                    maxTokens = config.advancedOptions().maxOutputTokens,
                    onDelta = deltaSink,
                    onReasoning = reasoningSink,
                    onToolCallDelta = {
                        if (generation == historyGeneration && runJob?.isActive == true) markFirstToken()
                    },
                )
            }

            if (generation != historyGeneration) return

            // 非流式返回要整段写，先把流式缓冲里剩的字补上，顺序才不会乱。
            // 同一条消息里先写思考再写正文；流式交错时由 append* 里的互斥预刷保持事件顺序。
            flushAssistantReasoning()
            flushAssistantDelta()
            val reasoningText = reasoningBuilder.toString().ifBlank { completion.reasoning }
            if (reasoningBuilder.isEmpty() && reasoningText.isNotBlank()) {
                writeAssistantReasoning(assistantId, reasoningText)
            }
            val finishedAt = SystemClock.uptimeMillis()
            // 非流式正文是在 complete() 返回后一次性写入的，这里补上首段正文时间。
            if (firstContentAt == 0L) firstContentAt = finishedAt
            // 思考耗时按首段推理到推理结束计算；正文开始只作为兜底终点。
            // 供应商把推理缓冲到最后一次性返回时拿不到该区间，宁可显示「思考过程」也不虚报；
            // 中转攒批下发时区间只有几毫秒，由 aiResolveReasoningMs 退回整段耗时，
            // 否则思考卡会显示成「用时 0.0s」。
            val reasoningEndAt = when {
                lastReasoningAt > firstReasoningAt -> lastReasoningAt
                firstReasoningAt > 0L -> firstContentAt
                else -> 0L
            }
            val reasoningMs = aiResolveReasoningMs(
                reasoningText = reasoningText,
                requestStartedAt = generationStartedAt,
                firstReasoningAt = firstReasoningAt,
                reasoningEndAt = reasoningEndAt,
            )
            // 本轮耗时拆成两段：首 token 之前（排队/预填充）和之后真正吐字的时间。
            // 非流式（或代理把整段 body 一次返回）没有「逐 token 到达」的过程，
            // 不能把解析耗时的几毫秒当成生成耗时；流式被中转攒批下发时同理，
            // 生成耗时退回整轮耗时，避免速度算出几百上千 tok/s。
            val roundTiming = aiResolveRoundTiming(
                streamed = completion.streamed,
                startedAt = generationStartedAt,
                firstTokenAt = firstTokenAt,
                finishedAt = finishedAt,
                // 有的供应商只在最后一轮给 usage；没给时按本轮收到的文本粗估输出量。
                outputTokens = completion.usage?.outputTokens?.takeIf { it > 0 }
                    ?: estimateTextTokens(completion.text + reasoningText),
            )
            val roundFirstTokenMs = roundTiming.firstTokenMs
            val roundStreamMs = roundTiming.streamMs
            turnStreamMs += roundStreamMs
            if (turnFirstTokenMs == null) turnFirstTokenMs = roundFirstTokenMs
            val turnDurationMs = (finishedAt - turnStartedAt).coerceAtLeast(0L)
            val roundUsage = completion.usage?.let { usage ->
                usage.copy(
                    contextInputTokens = usage.inputTokens,
                    // 没有真实 prompt token 时不挂估算值，否则会与累计输入对不上。
                    contextParts = if (usage.inputTokens > 0) {
                        estimateContextParts(apiMessages, requestTools, usage.inputTokens)
                    } else {
                        null
                    },
                )
            }
            turnUsage = mergeUsage(turnUsage, roundUsage)
            updateAssistantMeta(
                assistantId,
                reasoningMs,
                turnDurationMs,
                turnFirstTokenMs ?: 0L,
                turnUsage,
                roundUsage = roundUsage,
                turnStreamMs = turnStreamMs,
                startedAt = firstReasoningAt,
                finishedAt = reasoningEndAt,
            )
            if (!started && completion.text.isNotBlank()) {
                appendAssistantDelta(assistantId, completion.text)
                started = true
            }
            if (started || reasoningText.isNotBlank()) {
                finishAssistantMessage(assistantId)
            } else {
                removeEmptyAssistant(assistantId)
            }

            if (completion.text.isBlank() && completion.toolCalls.isEmpty()) {
                appendErrorMessage(aiContext.getString(R.string.ai_error_empty_response))
                return
            }

            val toolCalls = completion.toolCalls.mapIndexed { index, call ->
                if (call.id.isBlank()) call.copy(id = "call_${round}_$index") else call
            }
            apiMessages += AiApiMessage(
                role = "assistant",
                content = completion.text,
                toolCalls = toolCalls,
            )

            if (completion.toolCalls.isEmpty()) {
                if (generation != historyGeneration) return
                val persistJob = persistHistory(generation)
                // 回答结束后后台换一批；不显示转圈，避免和主回复的结束状态打架。
                refreshSuggestions(showSpinner = false)
                // 标题刷新独立协程执行，不阻塞 isSending 复位与主回复收尾。
                // 每轮都根据最新对话更新，让标题始终概括当前会话内容。
                maybeRefreshSessionTitle(config)
                // 回复结束后按模型上下文窗口占比判断是否需要自动压缩；压缩任务与下一轮共用任务槽。
                maybeAutoCompressAfterReply(generation, persistJob)
                return
            }
            if (!config.toolCalling) {
                appendErrorMessage(aiContext.getString(R.string.ai_error_tool_calling_disabled))
                return
            }
            // Choosing from ask_user is a conversation turn, not an action.
            // Do not let repeated choices consume the action-tool budget.
            val onlyQuestions = toolCalls.all { it.name == AiTools.ASK_USER_TOOL }
            if (onlyQuestions) {
                // 连续纯提问也设软上限：达到后结束本轮并提示，保证主循环一定可退出。
                if (questionRounds >= MAX_QUESTION_ROUNDS) {
                    appendErrorMessage(aiContext.getString(R.string.ai_fix_rt_question_rounds))
                    return
                }
                questionRounds++
            } else {
                if (actionRounds >= config.advancedOptions().maxToolRounds) {
                    appendErrorMessage(aiContext.getString(R.string.ai_error_tool_rounds))
                    return
                }
                actionRounds++
            }
            round++

            for (call in toolCalls) {
                if (generation != historyGeneration) return
                val callId = call.id
                // The ask_user tool renders its own question panel and message;
                // a "Running ask_user(...)" tool card would only add noise.
                val toolMessageId = if (call.name == AiTools.ASK_USER_TOOL) null else newId()
                // 工具卡片的稳定 id：优先用 tool_call_id（模型能看到同一 id 写在结果提示里），
                // 缺失/含非法字符时清洗或用消息 id 兜底；正文 `[[ui_card:<cardId>]]` 据此定位卡片。
                val cardId = toolMessageId?.let { sanitizeUiCardId(call.id, it) }
                // 卡片展示位置从工具参数读取：默认 after_text（正文底部），只有模型显式传
                // before_text 才留在思维块/正文之前。独立于具体工具，所有内置卡片统一生效。
                val cardPlacement = parseAiCardPlacement(call.arguments)
                if (toolMessageId != null) {
                    val label = "${call.name}(${call.arguments.take(160)})"
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages + AiChatMessage(
                                id = toolMessageId,
                                role = AiMessageRole.TOOL,
                                content = "Running $label…",
                                streaming = true,
                                toolName = call.name,
                                turnId = turnId,
                                toolArguments = call.arguments,
                                cardPlacement = cardPlacement,
                                cardId = cardId,
                            )
                        )
                    }
                }
                var navTarget: AiNavigationTarget? = null
                var navTitle: String? = null
                var capability: AiCapability? = null
                var imagePath: String? = null
                // MCP 工具返回的图片：先攒在这里，等工具消息写进上下文后再补一条 user 消息。
                var toolImages: List<AiImage> = emptyList()
                var permissionWaits = 0
                var resultText: String? = null
                var toolStartedAt = 0L
                var flashId: String? = null
                fun markToolStart() {
                    toolStartedAt = SystemClock.uptimeMillis()
                    toolMessageId?.let { updateToolStartedAt(it, toolStartedAt) }
                }
                // 先按进入执行计时；若中途弹出审批，批准后再重置起点，审批等待不计入工具耗时。
                markToolStart()
                while (resultText == null) {
                    // 每轮工具调用前清空：上一轮 MCP 工具留下的图片不能带到这一轮。
                    toolImages = emptyList()
                    val toolConfig = AiSettings.load()
                    // 记下与授权有关的配置指纹：只有这些开关真的变了，这次审批才算作废。
                    val permissionAtCall = AiPermissionFingerprint.of(toolConfig)
                    try {
                        resultText = AiTools.execute(
                            call = call,
                            config = toolConfig,
                            rootGranted = rootGrantedForRequest,
                            onProgress = { text ->
                                toolMessageId?.let { updateToolMessage(it, text) }
                            },
                            onNavigation = { target, title ->
                                navTarget = target
                                navTitle = title
                            },
                            onImage = { path -> imagePath = path },
                            onToolImages = { images -> toolImages = images },
                            onPickFile = { mode, title, suggestedName ->
                                requestFile(mode, title, suggestedName)
                            },
                            ask = { question -> requestQuestion(question) },
                            onConfigChanged = { refreshConfig() },
                            sessionMcpServerIds = effectiveMcpServerIds(),
                            // 立刻把 id 写进工具消息：卡片从任务启动那一秒就能画出来。
                            onFlash = { id ->
                                flashId = id
                                toolMessageId?.let { updateToolFlashId(it, id) }
                            },
                            attachments = longAttachments,
                        ) { request ->
                            val approved = requestApproval(request)
                            // 等待审批期间用户改了权限设置：按新权限重新发起，不能沿用旧快照。
                            // 只比权限相关字段，不比「配置被重新读过」这件事本身。
                            val allowed = approved &&
                                AiPermissionFingerprint.of(AiSettings.load()) == permissionAtCall
                            if (allowed) markToolStart()
                            allowed
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (required: AiPermissionRequiredException) {
                        capability = required.capability
                        // 能力没开：先就地在工具消息上展示权限卡片，并让这一轮停在这里等用户决定。
                        // 用户打开卡片上的开关（root 还可选「仅本次允许」）后立刻重试这次工具调用，
                        // 不需要用户再说「我打开了，继续」；超时、点「暂不开启」或发新消息则把拒绝交回模型。
                        // 只对「开关确实还关着」的能力等待，且每次工具调用最多等两次，避免级联依赖或异常把循环挂死。
                        if (permissionWaits < MAX_CAPABILITY_WAITS &&
                            toolMessageId != null &&
                            !AiCapabilityRegistry.of(required.capability).read(toolConfig)
                        ) {
                            permissionWaits++
                            updateToolMessagePermission(
                                id = toolMessageId,
                                capability = required.capability,
                                content = if (required.capability == AiCapability.ROOT) {
                                    "Root access is required for this request. " +
                                        "Allow it for this request or enable it in settings."
                                } else {
                                    required.message ?: "Permission required for ${required.capability.modelLabel}."
                                },
                            )
                            if (requestCapabilityForRequest(required.capability, toolMessageId)) {
                                // 等用户打开开关的时间不算进工具耗时：和审批通过后一样重置起点。
                                markToolStart()
                                updateToolMessage(toolMessageId, "Permission granted. Retrying the request…")
                                capability = null
                                navTarget = null
                                navTitle = null
                                imagePath = null
                                toolImages = emptyList()
                                flashId = null
                                continue
                            }
                            capability = null
                            resultText = if (required.capability == AiCapability.ROOT) {
                                "Root access was not granted for this request. " +
                                    "Do not retry; explain which action needs root and how to enable it."
                            } else {
                                "Permission for ${required.capability.modelLabel} was not granted for this request. " +
                                    "Do not retry; explain which action needs it and how to enable it in the assistant settings."
                            }
                            break
                        }
                        if (required.capability == AiCapability.ROOT) capability = null
                        val toggle = required.toggleKey
                        // 只有 suggest_setting 白名单里的低风险键才让模型去调；allowBackupWrite 这类高风险开关不在表内，
                        // 模型照做只会拿到 "Unknown setting"，所以改成指引用户自己去写权限页打开。
                        val missing = when {
                            toggle != null && toggle in AiTools.supportedSettingKeys() ->
                                "The missing setting is $toggle. If the user agrees, call suggest_setting with key=\"$toggle\" and value=true after explaining what it enables."
                            toggle != null ->
                                "The missing setting is $toggle, and you cannot change it: ask the user to open Assistant settings > Write permissions and turn that switch on."
                            else ->
                                "This scope is a feature set with no single switch: ask the user to open Assistant settings > Write permissions and enable the specific feature."
                        }
                        resultText = "${required.message ?: "Permission required for ${required.capability.modelLabel}."} $missing " +
                            "The user has also been shown an inline switch; do not retry until they confirm."
                    } catch (error: Exception) {
                        // 工具执行失败：给模型一句分类后的可读原因（网络超时/离线/鉴权/未知），
                        // 原始异常可能带内部路径与英文堆栈，只进日志、不进对话内容。
                        Log.w("AiChat", "tool call failed: ${error.javaClass.simpleName}", error)
                        resultText = "Error: " + mapAiErrorMessage(error)
                    }
                }
                val result = resultText.orEmpty()
                if (generation != historyGeneration) return
                if (toolMessageId != null) {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages.map { message ->
                                if (message.id == toolMessageId) {
                                    message.copy(
                                        content = result,
                                        streaming = false,
                                        navigation = navTarget,
                                        navigationTitle = navTitle,
                                        cardPlacement = cardPlacement,
                                        cardId = cardId,
                                        capability = capability,
                                        imagePath = imagePath,
                                        imagePaths = emptyList(),
                                        sources = if (call.name.contains("search", ignoreCase = true) || result.contains("http")) {
                                            parseSearchSources(call.name, result)
                                        } else {
                                            emptyList()
                                        },
                                        flashId = flashId,
                                        flashSnapshot = flashSnapshotOf(flashId),
                                        startedAt = toolStartedAt,
                                        finishedAt = SystemClock.uptimeMillis(),
                                    )
                                } else {
                                    message
                                }
                            }
                        )
                    }
                }
                val hasUiCard = toolMessageId != null && cardId != null && (
                    navTarget != null ||
                        capability != null ||
                        imagePath != null ||
                        toolImages.isNotEmpty() ||
                        flashId != null
                    )
                apiMessages += AiApiMessage(
                    role = "tool",
                    // cardId 与标记用法只追加给模型看，UI 展示的原始工具结果不带这段提示。
                    content = if (hasUiCard) appendUiCardMarkerHint(result, cardId!!) else result,
                    toolCallId = callId,
                    toolName = call.name,
                )
                // 图片类工具结果（如 MCP 的 coolapk_read_image）：AiApi 只让 user 消息带图，
                // 所以在 tool 消息之后补一条说明性 user 消息，模型才知道这是工具输出而不是用户新发言。
                if (toolImages.isNotEmpty()) {
                    apiMessages += AiApiMessage(
                        role = "user",
                        content = "[MCP 工具 ${call.name} 返回的图片]\n" + AiTools.MCP_TOOL_IMAGE_NOTICE,
                        images = toolImages,
                    )

                    // 同一份图片落盘后补一条工具消息，聊天里就能看到图本身，
                    // 不必再让模型把图里的内容复述一遍。
                    val shotPaths = saveToolImages(toolImages)
                    if (shotPaths.isNotEmpty()) {
                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages + AiChatMessage(
                                    id = newId(),
                                    role = AiMessageRole.TOOL,
                                    content = aiContext.getString(
                                        R.string.ai_mcp_tool_images,
                                        call.name,
                                        shotPaths.size,
                                    ),
                                    toolName = call.name,
                                    imagePaths = shotPaths,
                                    cardPlacement = cardPlacement,
                                    cardId = cardId,
                                    turnId = turnId,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun buildInitialMessages(
        config: AiConfig,
        userText: String,
        images: List<AiImage> = emptyList(),
        files: List<AiFileAttachment> = emptyList(),
        appendCurrentUser: Boolean = true,
    ): MutableList<AiApiMessage> {
        val environment = if (config.includeContext) {
            runCatching { AiAssistant.requireHost().environment.snapshot(config.toEnvironmentScopes()) }.getOrNull()
        } else {
            null
        }
        val messages = mutableListOf(
            AiApiMessage("system", AiTools.buildSystemPrompt(config, environment))
        )
        val advanced = config.advancedOptions()
        if (config.keepHistory) {
            // 只喂「当前会话」的轮次：AiSettings.loadHistory() 读的是全局键，
            // 新开会话后仍会把上一个会话的上下文喂给模型，用户会以为上下文没清。
            // 裁剪规则（轮数、字符预算、工具记录摘要）在 AiHistoryWindow 里，有单测兜着。
            val sessionId = _uiState.value.activeSessionId
            val session = AiSessionStore.loadAsync(sessionId)
            val turns = session?.turns.orEmpty()
            // 窗口本来要把最早的轮次直接丢掉时，先用当前模型把被丢掉的一段压成摘要，
            // 之后请求带「摘要 + 最近轮次」；摘要随会话落盘并按前缀指纹校验。
            val effective = AiContextCompression.effectiveSummary(session)
            var summary = effective.text
            var covered = effective.coveredTurns
            val contextSettings = config.contextCompressionSettings()
            if (session != null && sessionId.isNotBlank() && contextSettings.enabled) {
                val plan = AiHistoryWindow.plan(
                    turns.drop(covered),
                    advanced.maxHistoryTurns,
                    advanced.maxHistoryChars,
                )
                if (plan.droppedPrefixTurns > 0) {
                    val batch = AiContextCompression.nextBatch(turns, covered, plan.droppedPrefixTurns)
                    val skipKey = "$sessionId:$covered:${AiContextCompression.fingerprint(turns, covered)}"
                    val skippedAt = contextCompressionSkippedAtMs
                    val suppressed = contextCompressionSkippedKey == skipKey &&
                        System.currentTimeMillis() - skippedAt in 0 until CONTEXT_COMPRESSION_RETRY_COOLDOWN_MS
                    if (batch.isNotEmpty() && !suppressed) {
                        val compressed = compressContext(config, summary, batch)
                        if (compressed != null) {
                            val newCovered = covered + batch.size
                            val fingerprint = AiContextCompression.fingerprint(turns, newCovered)
                            val persisted = AiSessionStore.updateSession(sessionId) { current ->
                                if (current.turns.size < newCovered ||
                                    AiContextCompression.fingerprint(current.turns, newCovered) != fingerprint
                                ) {
                                    null
                                } else {
                                    current.copy(
                                        contextSummary = compressed,
                                        contextSummaryTurns = newCovered,
                                        contextSummaryFingerprint = fingerprint,
                                    )
                                }
                            }
                            if (persisted != null) {
                                clearContextCompressionSkip()
                                summary = compressed
                                covered = newCovered
                                _uiState.update {
                                    it.copy(
                                        contextSummary = compressed,
                                        contextSummaryTurns = newCovered,
                                        contextUsage = null,
                                    )
                                }
                            }
                        } else {
                            contextCompressionSkippedKey = skipKey
                            contextCompressionSkippedAtMs = System.currentTimeMillis()
                        }
                    }
                }
            }
            messages += AiContextCompression.summaryPrefix(summary)
            messages += AiHistoryWindow.build(
                turns.drop(covered),
                advanced.maxHistoryTurns,
                advanced.maxHistoryChars,
            )
        }
        if (appendCurrentUser) {
            messages += AiApiMessage(role = "user", content = userText, images = images, files = files)
        }
        return messages
    }

    /**
     * 把一批旧轮次压成摘要。成功返回清洗后的摘要正文，失败返回 null 并在当前会话里留一张
     * 不自动消失的错误卡片（长耗时操作失败必须可见）。
     *
     * 对齐 rikkahub 修过的两个坑：
     * - 强制流式请求，避免长摘要走非流式时被网关整段掐断；
     * - 用 [AiCompletion.streamComplete] 校验流真的走到结束标记，半截摘要不落盘。
     */
    private suspend fun compressContext(
        config: AiConfig,
        previousSummary: String,
        batch: List<AiTurn>,
        additionalPrompt: String = "",
    ): String? {
        val transcript = AiContextCompression.transcript(batch)
        if (transcript.isBlank()) return null
        val requestConfig = config.copy(streaming = true, toolCalling = false)
        return try {
            val streamed = StringBuilder()
            val completion = withTimeoutOrNull(CONTEXT_COMPRESSION_TIMEOUT_MS) {
                AiApiClient.complete(
                    config = requestConfig,
                    messages = listOf(
                        AiApiMessage("system", AiContextCompression.SYSTEM_PROMPT),
                        AiApiMessage("user", AiContextCompression.userPrompt(previousSummary, transcript, additionalPrompt)),
                    ),
                    tools = emptyList(),
                    useTools = false,
                    maxTokens = config.advancedOptions().maxOutputTokens,
                    onDelta = { streamed.append(it) },
                )
            } ?: throw IOException("context compression timed out")
            if (!AiContextCompression.finishAllowsSummary(completion.streamComplete, completion.finishReason)) {
                throw IOException(
                    "context compression did not finish normally (finishReason=${completion.finishReason ?: "none"})"
                )
            }
            val raw = completion.text.ifBlank { streamed.toString() }
            val summary = AiContextCompression.sanitizeSummary(raw)
            if (summary.isBlank()) throw IOException("context compression returned empty summary")
            summary
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("AiChat", "context compression failed: ${error.javaClass.simpleName}: ${error.message}")
            appendErrorMessage(
                aiContext.getString(R.string.ai_context_compress_failed, mapAiErrorMessage(error)),
                retryable = false,
            )
            null
        }
    }

    /** 当前可用于自动压缩判断的上下文窗口：优先配置里的模型值，其次聊天页异步补全回传的值。 */
    private fun effectiveContextWindow(config: AiConfig): Int {
        val fromConfig = AiSettings.activeModel(config)?.contextWindow ?: 0
        val fromUi = _uiState.value.contextWindow
        return maxOf(fromConfig, fromUi)
    }

    /**
     * 回复正常结束后检查是否需要自动压缩：上一次回复的输入 + 输出 token 占模型窗口比例
     * 达到阈值时，后台压缩当前摘要范围之外的全部轮次（保留最近 0 轮）。
     * 同一条回复只在这里触发一次，不会因为压缩失败反复重试。
     */
    private fun maybeAutoCompressAfterReply(generation: Int, persistJob: Job?) {
        if (generation != historyGeneration) return
        val state = _uiState.value
        if (state.isCompressing || state.activeSessionId.isBlank() || !state.config.keepHistory) return
        // 用当前配置而不是本轮发送开始时的快照：回复过程中用户可能刚改了自动压缩开关、阈值或模型。
        val currentConfig = state.config
        val settings = currentConfig.contextCompressionSettings()
        if (!settings.enabled) return
        val usage = latestContextUsage(state.messages) ?: return
        val window = effectiveContextWindow(currentConfig)
        if (window <= 0) return
        if (usage.totalTokens.toDouble() / window.toDouble() < settings.threshold.toDouble()) return
        startCompressionTask(
            config = currentConfig,
            sessionId = state.activeSessionId,
            generation = generation,
            additionalPrompt = "",
            keepRecentTurns = 0,
            auto = true,
            awaitJob = persistJob,
        )
    }

    /**
     * 启动一个上下文压缩任务（手动或自动）。
     *
     * 任务放在 activity 级 ViewModel 的 viewModelScope 里，离开聊天页不会中断；
     * 与生成共用同一个任务槽：压缩期间 isCompressing=true，新消息进入队列等待，
     * 输入区停止按钮调用 [stop] 会取消这里的协程。
     */
    private fun startCompressionTask(
        config: AiConfig,
        sessionId: String,
        generation: Int,
        additionalPrompt: String,
        keepRecentTurns: Int,
        auto: Boolean,
        awaitJob: Job?,
    ) {
        val epoch = ++compressionToken
        val awaitMetaJob = contextMetaJob
        clearContextCompressionSkip()
        _uiState.update { it.copy(isCompressing = true) }
        compressionJob = viewModelScope.launch {
            AiChatActivity.begin()
            try {
                awaitJob?.join()
                awaitMetaJob?.join()
                runCompressionTask(
                    config = config,
                    sessionId = sessionId,
                    generation = generation,
                    additionalPrompt = additionalPrompt,
                    keepRecentTurns = keepRecentTurns,
                    auto = auto,
                    epoch = epoch,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("AiChat", "context compression task failed: ${error.javaClass.simpleName}: ${error.message}")
            } finally {
                AiChatActivity.end()
                if (epoch == compressionToken) {
                    compressionJob = null
                    _uiState.update { it.copy(isCompressing = false) }
                    if (!_uiState.value.queuePaused) sendNextQueued()
                }
            }
        }
    }

    private suspend fun runCompressionTask(
        config: AiConfig,
        sessionId: String,
        generation: Int,
        additionalPrompt: String,
        keepRecentTurns: Int,
        auto: Boolean,
        epoch: Int,
    ) {
        val session = withContext(Dispatchers.IO) { AiSessionStore.loadAsync(sessionId) } ?: return
        val effective = AiContextCompression.effectiveSummary(session)
        val turns = session.turns
        val startCovered = effective.coveredTurns.coerceIn(0, turns.size)
        val available = turns.size - startCovered
        val keep = keepRecentTurns.coerceIn(0, available)
        val compressCount = available - keep
        if (compressCount <= 0) {
            if (!auto) {
                showToast(aiContext.getString(R.string.ai_context_compress_nothing))
            }
            return
        }
        val targetEnd = startCovered + compressCount
        var currentSummary = effective.text
        var covered = startCovered
        var compressedAny = false
        var failed = false
        while (covered < targetEnd) {
            if (epoch != compressionToken ||
                generation != historyGeneration ||
                _uiState.value.activeSessionId != sessionId
            ) {
                return
            }
            val batch = AiContextCompression.nextBatch(turns, covered, targetEnd - covered)
            if (batch.isEmpty()) break
            val compressed = compressContext(config, currentSummary, batch, additionalPrompt)
            if (compressed == null) {
                failed = true
                break
            }
            if (epoch != compressionToken ||
                generation != historyGeneration ||
                _uiState.value.activeSessionId != sessionId
            ) {
                return
            }
            val newCovered = covered + batch.size
            val fingerprint = AiContextCompression.fingerprint(turns, newCovered)
            val persisted = withContext(Dispatchers.IO) {
                AiSessionStore.updateSession(sessionId) { current ->
                    if (current.turns.size < newCovered ||
                        AiContextCompression.fingerprint(current.turns, newCovered) != fingerprint
                    ) {
                        null
                    } else {
                        current.copy(
                            contextSummary = compressed,
                            contextSummaryTurns = newCovered,
                            contextSummaryFingerprint = fingerprint,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                }
            }
            if (persisted == null) {
                failed = true
                break
            }
            clearContextCompressionSkip()
            currentSummary = compressed
            covered = newCovered
            compressedAny = true
            _uiState.update {
                if (it.activeSessionId == sessionId) {
                    it.copy(
                        contextSummary = compressed,
                        contextSummaryTurns = newCovered,
                        contextUsage = null,
                    )
                } else {
                    it
                }
            }
        }
        if (!compressedAny && !failed && !auto && epoch == compressionToken) {
            // 选中的范围全是空白轮次等无法压缩的情况，给用户一个明确反馈。
            showToast(aiContext.getString(R.string.ai_context_compress_nothing))
        }
    }

    /**
     * Complete the currently pending ask_user call. A non-null answer is also
     * appended as a user bubble so the conversation shows what was chosen.
     */
    fun answerQuestion(answer: AiQuestionAnswer?) {
        val deferred = questionDeferred ?: return
        if (deferred.isCompleted) return
        val valid = answer?.takeIf { it.valid }
        val normalized = valid?.let { AiQuestionAnswering.formatForModel(it) }?.trim()
            ?.takeIf { it.isNotEmpty() }
        val bubble = valid?.let { AiQuestionAnswering.formatForUserBubble(it) }?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (normalized != null) {
            _uiState.update { state ->
                state.copy(
                    questionSubmitting = true,
                    messages = state.messages + AiChatMessage(
                        id = newId(),
                        role = AiMessageRole.USER,
                        content = bubble ?: normalized,
                    ),
                )
            }
        }
        deferred.complete(normalized)
    }

    private suspend fun requestQuestion(question: AiUserQuestion): String? {
        val deferred = CompletableDeferred<String?>()
        questionDeferred = deferred
        _uiState.update { state ->
            val last = state.messages.lastOrNull()
            val alreadyShown = last?.role == AiMessageRole.ASSISTANT &&
                last.content.contains(question.question)
            val questionMessage = if (alreadyShown) {
                emptyList()
            } else {
                listOf(
                    AiChatMessage(
                        id = newId(),
                        role = AiMessageRole.ASSISTANT,
                        content = buildString {
                            question.prompts.forEachIndexed { index, prompt ->
                                if (index > 0) append("\n\n")
                                append(prompt.question)
                                if (prompt.options.isNotEmpty()) {
                                    append("\n\n")
                                    prompt.options.forEach { append("- ").append(it).append('\n') }
                                }
                            }
                        }.trimEnd(),
                    )
                )
            }
            state.copy(
                pendingQuestion = question,
                questionSubmitting = false,
                messages = state.messages + questionMessage,
            )
        }
        return try {
            // 等待用户回答或主动停止；加超时兜底（与审批 / root 申请同口径），
            // 避免用户一直不点、面板被遮挡时协程永久挂起、队列不续跑。
            val answer = withTimeoutOrNull(QUESTION_TIMEOUT_MS.milliseconds) { deferred.await() }
            if (answer == null && !deferred.isCompleted) {
                // 超时视为放弃：清理提问卡，让后续队列能继续。answerQuestion 有幂等保护，
                // 超时后的重复回调不会再写状态；stop() 仍会正常取消 deferred。
                appendErrorMessage(aiContext.getString(R.string.ai_fix_rt_question_timeout))
            }
            answer
        } finally {
            if (questionDeferred === deferred) questionDeferred = null
            _uiState.update { it.copy(pendingQuestion = null, questionSubmitting = false) }
        }
    }

    /**
     * 停在工具消息上的权限卡片等待用户决定：打开卡片开关（root 还可以点「仅本次允许」）→ true，
     * 点「暂不开启」/ 发新消息 / 停止 / 超时 → false。等待期间这一轮保持打开、计时暂停；
     * 一旦有结论就把卡片从消息上摘掉——已结束的等待不再留一个点了不会自动续跑的开关。
     */
    private suspend fun requestCapabilityForRequest(capability: AiCapability, messageId: String?): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingCapability = capability
        capabilityRequestDeferred = deferred
        _uiState.update { it.copy(pendingCapability = capability) }
        return try {
            withTimeoutOrNull(CAPABILITY_REQUEST_TIMEOUT_MS.milliseconds) { deferred.await() } ?: false
        } finally {
            if (capabilityRequestDeferred === deferred) {
                pendingCapability = null
                capabilityRequestDeferred = null
                _uiState.update { it.copy(pendingCapability = null) }
            }
            // Never leave a permission card behind once the wait is over or
            // cancelled; a card without a pending request has no action left.
            if (messageId != null) {
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages.map { message ->
                            if (message.id == messageId && message.capability == capability) {
                                message.copy(capability = null)
                            } else {
                                message
                            }
                        }
                    )
                }
            }
        }
    }


    private suspend fun requestApproval(request: AiApprovalRequest): Boolean {
        // 只认「同一格」的授权：run_shell 的 allowRemember=false 永远进不来；专栏命令类步骤
        // 走 per-step（allowRemember=false + 独立 scope），常规步骤才共享专题那一格。
        if (request.allowRemember) {
            val cachedFingerprint = autoApprovedFingerprints[request.grantKey]
            val currentFingerprint = AiPermissionFingerprint.of(AiSettings.load())
            if (cachedFingerprint != null && cachedFingerprint == currentFingerprint) {
                return true
            }
            // 权限指纹已变：作废本轮缓存，重新走确认，不能沿用旧快照。
            autoApprovedGrants.remove(request.grantKey)
            autoApprovedFingerprints.remove(request.grantKey)
        }
        val deferred = CompletableDeferred<Boolean>()
        approvalDeferred = deferred
        _uiState.update { it.copy(pendingApproval = AiPendingApproval(request)) }
        return try {
            withTimeoutOrNull(APPROVAL_TIMEOUT_MS.milliseconds) { deferred.await() } ?: false
        } finally {
            approvalDeferred = null
            _uiState.update { it.copy(pendingApproval = null) }
        }
    }

    private fun appendAssistantPlaceholder(id: String, turnId: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { message ->
                    // 同一回合可能因为工具调用产生多条助手消息。用量是回合累计值，
                    // 只保留在最后一条上，避免每个「思考」卡片下面都重复一行用量。
                    if (message.role == AiMessageRole.ASSISTANT && message.turnId == turnId) {
                        message.copy(usage = null)
                    } else {
                        message
                    }
                } + AiChatMessage(
                    id = id,
                    role = AiMessageRole.ASSISTANT,
                    content = "",
                    streaming = true,
                    turnId = turnId,
                )
            )
        }
    }

    private fun removeEmptyAssistant(id: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.filterNot {
                    it.id == id && it.content.isBlank() && it.reasoning.isBlank()
                },
            )
        }
    }

    private fun updateAssistantMeta(
        id: String,
        reasoningMs: Long,
        generationMs: Long,
        firstTokenMs: Long,
        usage: AiUsage?,
        roundUsage: AiUsage? = null,
        turnStreamMs: Long = -1L,
        startedAt: Long,
        finishedAt: Long,
    ) {
        val contextUsage = roundUsage?.toContextUsage() ?: usage?.toContextUsage()
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { message ->
                    if (message.id == id) {
                        message.copy(
                            parts = applyReasoningMetaToParts(
                                parts = message.parts,
                                reasoningMs = reasoningMs,
                                startedAt = startedAt,
                                finishedAt = finishedAt,
                            ),
                            reasoningMs = reasoningMs,
                            generationMs = generationMs,
                            firstTokenMs = firstTokenMs,
                            usage = usage,
                            roundUsage = roundUsage,
                            turnStreamMs = turnStreamMs,
                            startedAt = startedAt,
                            finishedAt = finishedAt,
                        )
                    } else {
                        message
                    }
                },
                contextUsage = contextUsage ?: state.contextUsage,
            )
        }
    }

    /** 第一段推理到达时记下起点，思考卡据此实时计时。 */
    private fun updateAssistantReasoningStart(id: String, startedAt: Long) {
        _uiState.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == id) message.copy(startedAt = startedAt) else message
            })
        }
    }

    /** 工具开始执行（或审批通过后重新计时）时刷新起点。 */
    private fun updateToolStartedAt(id: String, startedAt: Long) {
        _uiState.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == id) message.copy(startedAt = startedAt) else message
            })
        }
    }

    /**
     * 刷入任务一启动就把 id 挂到工具消息上。
     *
     * 不能等工具返回才挂：刷入是阻塞调用（等脚本跑完才返回），脚本卡在「按音量键」
     * 时用户看不到任何卡片，也不知道要按键，只能干等超时。提前挂 id，卡片在任务
     * 一开始就订阅宿主状态，进度、日志尾巴与按键提示全程可见。
     */
    private fun updateToolFlashId(id: String, flashId: String) {
        _uiState.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == id) message.copy(flashId = flashId) else message
            })
        }
    }

    private fun updateToolMessage(id: String, content: String) {
        _uiState.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == id) message.copy(content = content, streaming = true) else message
            })
        }
    }

    /** Show the capability permission card while the tool call is waiting for the user to decide. */
    private fun updateToolMessagePermission(id: String, capability: AiCapability, content: String) {
        _uiState.update { state ->
            state.copy(messages = state.messages.map { message ->
                if (message.id == id) {
                    message.copy(
                        content = content,
                        streaming = true,
                        capability = capability,
                        navigation = null,
                        navigationTitle = null,
                        imagePath = null,
                    )
                } else {
                    message
                }
            })
        }
    }

    /**
     * 收流式增量：先入缓冲，最多每 [STREAM_FLUSH_INTERVAL_MS] 合并写一次 UI。
     *
     * 模型一秒能推几十个 chunk，逐个写 _uiState 会让整条消息列表重排、正在流式的那条
     * 消息还要重新解析一遍 Markdown，16ms 的帧预算根本不够用。合并到 50ms 一次后肉眼
     * 依旧连贯（每秒 20 次刷新），主线程的列表重排与解析次数却降到原来的几分之一。
     */
    private fun appendAssistantDelta(id: String, chunk: String) {
        // 若思考缓冲里还压着上一批增量，先把它刷进 UI 再收正文，确保 parts 保持事件顺序。
        flushAssistantReasoning()
        val pending = synchronized(streamBufferLock) {
            streamBufferId = id
            streamBuffer.append(chunk)
            val now = SystemClock.uptimeMillis()
            if (now - streamLastFlushAt < STREAM_FLUSH_INTERVAL_MS) {
                null
            } else {
                streamLastFlushAt = now
                streamBuffer.toString().also { streamBuffer.setLength(0) }
            }
        }
        if (pending != null) {
            writeAssistantDelta(id, pending)
        } else {
            // 没到合并间隔先压在缓冲里；万一之后没有新 chunk（网关攒包/模型停顿），
            // 靠这个定时补刷把最后一批字显示出来，不能让尾巴一直藏着。
            scheduleBufferedFlush(STREAM_FLUSH_INTERVAL_MS)
        }
    }

    /** 把缓冲里没写完的尾巴立刻补上：流结束、切工具轮次前都要调，否则会丢最后几个字。 */
    private fun flushAssistantDelta() {
        val pending = synchronized(streamBufferLock) {
            val id = streamBufferId
            if (id == null || streamBuffer.isEmpty()) {
                null
            } else {
                val text = streamBuffer.toString()
                streamBuffer.setLength(0)
                streamLastFlushAt = SystemClock.uptimeMillis()
                id to text
            }
        }
        if (pending != null) writeAssistantDelta(pending.first, pending.second)
    }

    /** 思考增量同样先缓冲，再按 100ms 合并写 UI。 */
    private fun appendAssistantReasoning(id: String, chunk: String) {
        // 与 appendAssistantDelta 对称：先刷掉压着的正文再收思考，保持交错事件在 parts 里的先后。
        flushAssistantDelta()
        val pending = synchronized(reasoningBufferLock) {
            reasoningBufferId = id
            reasoningBuffer.append(chunk)
            val now = SystemClock.uptimeMillis()
            if (now - reasoningLastFlushAt < REASONING_FLUSH_INTERVAL_MS) {
                null
            } else {
                reasoningLastFlushAt = now
                reasoningBuffer.toString().also { reasoningBuffer.setLength(0) }
            }
        }
        if (pending != null) {
            writeAssistantReasoning(id, pending)
        } else {
            scheduleBufferedFlush(REASONING_FLUSH_INTERVAL_MS)
        }
    }

    private fun flushAssistantReasoning() {
        val pending = synchronized(reasoningBufferLock) {
            val id = reasoningBufferId
            if (id == null || reasoningBuffer.isEmpty()) {
                null
            } else {
                val text = reasoningBuffer.toString()
                reasoningBuffer.setLength(0)
                reasoningLastFlushAt = SystemClock.uptimeMillis()
                id to text
            }
        }
        if (pending != null) writeAssistantReasoning(pending.first, pending.second)
    }

    /**
     * 缓冲刷新兜底定时器：到点主动把思考和正文缓冲各刷一次。
     *
     * 已经有一个待执行的补刷任务就复用，避免高频 chunk 逐个排队协程；
     * 最坏情况是思考缓冲安排了 100ms 的任务后马上切到正文，正文尾巴最多晚 50ms 左右出现。
     */
    private fun scheduleBufferedFlush(delayMs: Long, generation: Int = historyGeneration) {
        synchronized(bufferedFlushLock) {
            if (bufferedFlushJob?.isActive == true) return
            bufferedFlushJob = viewModelScope.launch {
                delay(delayMs)
                if (generation != historyGeneration) {
                    synchronized(bufferedFlushLock) { bufferedFlushJob = null }
                    // 旧代际的尾巴不能刷进新会话；若新会话已有自己的缓冲，交给下一个定时器。
                    if (hasBufferedStreamData()) scheduleBufferedFlush(delayMs)
                    return@launch
                }
                flushAssistantReasoning()
                flushAssistantDelta()
                synchronized(bufferedFlushLock) { bufferedFlushJob = null }
                // 刚好在 flush 之后又进来一批新缓冲：它当时看到旧任务还在执行就没排新任务，
                // 这里补排一次，避免尾巴失去定时兜底。
                if (hasBufferedStreamData()) scheduleBufferedFlush(delayMs)
            }
        }
    }

    /** 取消待执行的补刷定时器并清空思考/正文缓冲（会话整体替换时用）。 */
    private fun clearBufferedStreamData() {
        synchronized(bufferedFlushLock) {
            bufferedFlushJob?.cancel()
            bufferedFlushJob = null
        }
        synchronized(streamBufferLock) {
            streamBuffer.setLength(0)
            streamBufferId = null
            streamLastFlushAt = 0L
        }
        synchronized(reasoningBufferLock) {
            reasoningBuffer.setLength(0)
            reasoningBufferId = null
            reasoningLastFlushAt = 0L
        }
    }

    private fun hasBufferedStreamData(): Boolean =
        synchronized(streamBufferLock) { streamBuffer.isNotEmpty() } ||
            synchronized(reasoningBufferLock) { reasoningBuffer.isNotEmpty() }

    private fun writeAssistantReasoning(id: String, chunk: String) {
        val now = SystemClock.uptimeMillis()
        _uiState.update { state ->
            // 单遍替换；目标不存在时保持原状态（旧实现 map 不命中就等于什么都没写）。
            val replaced = state.messages.replaceById(id) {
                it.copy(
                    reasoning = it.reasoning + chunk,
                    parts = appendReasoningPart(
                        parts = it.parts,
                        chunk = chunk,
                        now = now,
                        fallbackStartedAt = it.startedAt,
                    ),
                )
            }
            if (replaced == null) state else state.copy(messages = replaced)
        }
    }

    private fun mergeUsage(current: AiUsage?, next: AiUsage?): AiUsage? {
        if (next == null) return current
        if (current == null) return next
        return AiUsage(
            inputTokens = current.inputTokens + next.inputTokens,
            outputTokens = current.outputTokens + next.outputTokens,
            cachedTokens = current.cachedTokens + next.cachedTokens,
            // 整轮命中率 = 累计命中 ÷ 累计输入，只有每一轮都上报了缓存字段才可信；
            // 有一轮没报（例如中途切到不报缓存的渠道）就标成未上报，避免拿残缺数据算出偏低的命中率。
            cacheReported = when {
                current.cacheReported == false || next.cacheReported == false -> false
                current.cacheReported == true && next.cacheReported == true -> true
                else -> null
            },
            reasoningTokens = current.reasoningTokens + next.reasoningTokens,
            totalTokens = current.totalTokens + next.totalTokens,
            // 上下文看的是最后一次请求，不是工具往返的累计值。
            contextInputTokens = next.contextInputTokens.takeIf { it > 0 }
                ?: current.contextInputTokens,
            contextParts = next.contextParts ?: current.contextParts,
        )
    }

    /**
     * 单遍按 id 替换消息：命中的交给 [transform] 改写，其余原样搬进新列表。
     *
     * 旧写法先 `any {}` 判断存在、再 `map {}` 改一遍，同一列表要走两趟；流式增量
     * 每 50ms 触发一次，消息越多两趟遍历的代价越明显。这里一次遍历同时得到
     * 「是否命中」与改写后的列表，返回 null 表示一条都没命中（由调用方决定追加还是忽略）。
     */
    private fun List<AiChatMessage>.replaceById(
        id: String,
        transform: (AiChatMessage) -> AiChatMessage,
    ): List<AiChatMessage>? {
        var found = false
        val result = ArrayList<AiChatMessage>(size)
        for (message in this) {
            if (message.id == id) {
                found = true
                result.add(transform(message))
            } else {
                result.add(message)
            }
        }
        return if (found) result else null
    }

    private fun writeAssistantDelta(id: String, chunk: String) {
        _uiState.update { state ->
            // 单遍替换；没命中时才追加一条新的流式助手消息（与旧实现的分支保持一致）。
            val replaced = state.messages.replaceById(id) {
                it.copy(
                    content = it.content + chunk,
                    parts = appendTextPart(it.parts, chunk),
                )
            }
            val messages = replaced ?: (state.messages + AiChatMessage(
                id = id,
                role = AiMessageRole.ASSISTANT,
                content = chunk,
                streaming = true,
                parts = listOf(AiMessagePart.Text(chunk)),
            ))
            state.copy(messages = messages)
        }
    }

    private fun finishAssistantMessage(id: String) {
        flushAssistantReasoning()
        flushAssistantDelta()
        _uiState.update { state ->
            // 单遍替换；目标不存在时返回原状态（旧实现产出的等值列表本来也不会触发重组）。
            val replaced = state.messages.replaceById(id) { it.copy(streaming = false) }
            if (replaced == null) state else state.copy(messages = replaced)
        }
    }

    /** 判断一次发送失败能否安全重试：分类文案、异常类型与 HTTP 状态三者取保守并集（仅瞬态）。 */
    private fun isRetryableSendFailure(error: Exception, message: String): Boolean {
        if (isRetryableAiError(message)) return true
        if (error is IOException || error is SocketTimeoutException ||
            error is ConnectException || error is UnknownHostException ||
            error is SSLException
        ) {
            return true
        }
        val code = (error as? AiApiException)?.statusCode
        return code == 429 || code in 500..599
    }

    private fun appendErrorMessage(message: String, retryable: Boolean = false) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.filterNot {
                    it.role == AiMessageRole.ASSISTANT && it.streaming &&
                        it.content.isBlank() && it.reasoning.isBlank()
                } + AiChatMessage(
                    id = newId(),
                    role = AiMessageRole.ERROR,
                    content = message,
                    retryable = retryable,
                )
            )
        }
    }

    /** 允许下一次发送重新尝试上下文压缩（失败冷却状态清零）。 */
    private fun clearContextCompressionSkip() {
        contextCompressionSkippedKey = null
        contextCompressionSkippedAtMs = 0L
    }

    /**
     * 历史内容被编辑/删除后，摘要的覆盖前缀可能已经变了：立刻收起顶部摘要卡片，
     * 并清掉会话里旧的摘要字段，下一次发送会按最新轮次重新判断是否需要压缩。
     */
    private fun invalidateContextSummary(sessionId: String = _uiState.value.activeSessionId) {
        if (sessionId.isBlank()) return
        _uiState.update { state ->
            if (state.activeSessionId == sessionId) {
                state.copy(contextSummary = "", contextSummaryTurns = 0, contextUsage = null)
            } else {
                state
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            AiSessionStore.updateSession(sessionId) { session ->
                if (session.contextSummary.isEmpty() &&
                    session.contextSummaryTurns == 0 &&
                    session.contextSummaryFingerprint.isEmpty()
                ) {
                    null
                } else {
                    session.copy(
                        contextSummary = "",
                        contextSummaryTurns = 0,
                        contextSummaryFingerprint = "",
                    )
                }
            }
        }
    }

    private fun persistHistory(generation: Int = historyGeneration): Job? {
        if (generation != historyGeneration) return null
        val config = _uiState.value.config
        if (!config.keepHistory) {
            AiSettings.clearHistory()
            return null
        }
        // 快照当前消息列表；长列表的 filter/map 变换、会话读取与编码一起下沉到 IO，
        // 避免主线程每轮收尾都跑一遍长列表遍历（见审查 P2-7）。
        val snapshot = _uiState.value.messages
        val activeId = _uiState.value.activeSessionId
        val sessionTitle = _uiState.value.sessionTitle
        val storeGeneration = AiSessionStore.writeGeneration()
        val job = viewModelScope.launch(Dispatchers.IO) {
            // 落盘保留完整会话（最多 500 条，见 AiSessionStore.MAX_TURNS_PER_SESSION）：
            // 以前这里按 maxHistoryTurns（默认 40）裁，模型上下文窗口把用户看得见的历史也一起裁没了，
            // 重进会话/恢复备份后翻不到更早的对话。发给模型时的轮数/字符预算由 AiHistoryWindow 单独负责。
            val persisted = buildPersistedHistory(snapshot)
            val turns = persisted.map { it.first }
            // 清空 / 恢复可能发生在上面过滤和映射期间：写盘前在锁内复核代数，
            // 否则清空后旧协程仍会把旧历史写回 SharedPreferences 与会话文件。
            synchronized(historyWriteLock) {
                if (generation != historyGeneration ||
                    AiSessionStore.writeGeneration() != storeGeneration
                ) {
                    return@launch
                }
                // API 历史只喂 user/assistant；工具卡内容留在会话 JSON 里供界面还原。
                // 旧版全量历史只留最近一部分，避免每轮都把几百轮写进 SharedPreferences。
                AiSettings.saveHistory(
                    turns.filter { it.role != "tool" && it.content.isNotBlank() }.takeLast(LEGACY_HISTORY_MAX_TURNS)
                )
                if (activeId.isNotEmpty()) {
                    // 原子更新：从最新快照出发合并本轮轮次；customTitle 时保留手动标题，
                    // 避免并行的标题刷新 / 改名把标题盖掉（见审查 P2-01、P3）。
                    // expectedGeneration 让已随 restoreGeneration 失效的旧快照无法重建被清掉的会话。
                    val updated = AiSessionStore.updateSession(
                        activeId,
                        expectedGeneration = storeGeneration,
                    ) { existing ->
                        existing.copy(
                            turns = turns,
                            updatedAt = System.currentTimeMillis(),
                            // 用户手动改过名（customTitle）时保留原标题，不被内存里的旧标题回写覆盖。
                            title = if (existing.customTitle) {
                                existing.title
                            } else {
                                sessionTitle.ifBlank { existing.title }
                            },
                        )
                    }
                    if (updated != null) {
                        // 附件旁路快照与轮次按序号对齐，供重发 / 进程重建后取回；读不到时按纯文本处理。
                        AiSessionStore.saveAttachmentGroups(
                            activeId,
                            persisted.map { it.second },
                            expectedGeneration = storeGeneration,
                        )
                        _uiState.update { it.copy(sessions = AiSessionStore.visible(activeId)) }
                    }
                }
            }
        }
        lastPersistJob = job
        return job
    }

    /**
     * 每轮回复完成后在后台刷新会话标题。
     *
     * 用最近几条 user/assistant 文本让模型判断是沿用旧标题还是改写；标题只是锦上添花，
     * 失败静默，绝不影响主回复的 isSending 复位。新一轮开始时取消上一轮标题请求，
     * 防止旧结果晚到覆盖新标题。
     */
    private fun maybeRefreshSessionTitle(config: AiConfig) {
        val generation = historyGeneration
        val turns = _uiState.value.messages
            .filter { it.role == AiMessageRole.USER || it.role == AiMessageRole.ASSISTANT }
            .filter { it.content.isNotBlank() }
            .takeLast(8)
            .map {
                AiTurn(
                    role = if (it.role == AiMessageRole.USER) "user" else "assistant",
                    content = it.content,
                )
            }
            .toList()
        if (turns.none { it.role == "assistant" }) return
        val previousTitle = _uiState.value.sessionTitle
        titleJob?.cancel()
        titleJob = viewModelScope.launch(Dispatchers.IO) {
            // 用户手动改过名的会话不再让自动标题回写；放到 IO 协程里读，避免主线程碰磁盘。
            val lockedId = _uiState.value.activeSessionId
            if (lockedId.isNotEmpty() && AiSessionStore.loadAsync(lockedId)?.customTitle == true) return@launch
            val title = AiTitleGenerator.refresh(config, previousTitle, turns) ?: return@launch
            // 生成期间用户可能已清空或切换会话，不要把旧标题写回新会话。
            if (generation != historyGeneration) return@launch
            if (title == _uiState.value.sessionTitle) return@launch
            val activeId = _uiState.value.activeSessionId
            if (activeId.isEmpty()) return@launch
            // customTitle 复核与写回放在同一次原子更新里：发请求后到落盘前用户手动改名
            // （customTitle=true）时，这里再核对一次并放弃回写，窄窗内不再覆盖手动标题（见审查 P3）。
            val written = AiSessionStore.updateSession(activeId) { session ->
                if (session.customTitle) null else session.copy(title = title, updatedAt = System.currentTimeMillis())
            } ?: return@launch
            _uiState.update { it.copy(sessionTitle = written.title) }
            AiSettings.saveSessionTitle(written.title)
            _uiState.update { it.copy(sessions = AiSessionStore.visible(it.activeSessionId)) }
        }
    }

    /**
     * 把工具返回的图片落盘一份，聊天里直接显示缩略图：模型看到的是 base64，
     * 用户看到的是同一张图，不必再让模型把内容复述一遍。
     * 落盘失败的单张直接跳过，不影响其余图片与工具结果文本。
     *
     * 注意：图片写在 cacheDir（易失缓存）下，返回的是其绝对路径。系统清理缓存、数据目录迁移
     * 或重装后路径会失效，历史消息回填时界面走加载失败占位（不崩）；若未来需要长期留存，
     * 应改存 filesDir 并随会话数据一起清理。
     */
    private fun saveToolImages(images: List<AiImage>): List<String> {
        val dir = File(aiContext.cacheDir, MCP_IMAGE_DIR).apply { mkdirs() }
        // 只保留最近若干张：工具图是临时素材，不该在 cacheDir 里无限增长。
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_CACHED_MCP_IMAGES)
            ?.forEach { runCatching { it.delete() } }
        return images.mapIndexedNotNull { index, image ->
            runCatching {
                val extension = image.mimeType.substringAfter('/', "png")
                    .substringBefore('+')
                    .ifBlank { "png" }
                val file = File(dir, newId() + "_" + index + "." + extension)
                file.writeBytes(Base64.decode(image.base64, Base64.DEFAULT))
                file.absolutePath
            }.getOrNull()
        }
    }
    private fun newId(): String = UUID.randomUUID().toString()

    /**
     * 释放宿主刷入状态的订阅。
     *
     * 以前没有这一步：订阅一直挂着，它持有的 lambda 又把 ViewModel 钉住，
     * 聊天页退出后整个 ViewModel 连带消息历史都留在内存里，直到进程结束。
     */
    override fun onCleared() {
        // 进程销毁/页面重建前补写最后一次草稿；先于 super 取消 viewModelScope。
        val state = _uiState.value
        if (state.activeSessionId.isNotBlank()) {
            runCatching { draftStore.save(state.activeSessionId, draftSnapshot(state)) }
        }
        draftPersistJob?.cancel()
        draftPersistJob = null
        flashSubscription?.let { runCatching { it.close() } }
        flashSubscription = null
        super.onCleared()
    }

    private companion object {
        const val SUGGESTION_TIMEOUT_MS = 30_000L
        /** 欢迎页每批展示 4 张提问卡；模型一次生成 8 张，分两页消费。 */
        const val STARTER_CARDS_PER_PAGE = 4
        const val APPROVAL_TIMEOUT_MS = 10 * 60 * 1000L
        /** 权限卡片等待超时：与审批同口径，超时视为放弃并把拒绝结果交回模型。 */
        const val CAPABILITY_REQUEST_TIMEOUT_MS = 10 * 60 * 1000L
        /**
         * 同一次工具调用最多为缺权限停几次：覆盖最长的级联依赖同时防死循环。
         * 最深的一条链是「从模块源刷入」：MODULE_FLASH → MODULE_DATA → MODULES → ROOT 共 4 个开关；
         * 且每次等待都要求该能力此刻确实还关着，用户不逐个打开就不会继续，不会无人值守空转。
         */
        const val MAX_CAPABILITY_WAITS = 4
        /** 提问卡等待超时：与审批 / root 申请同口径，超时视为放弃并让队列续跑。 */
        const val QUESTION_TIMEOUT_MS = 10 * 60 * 1000L
        /** 连续纯提问（ask_user）轮次软上限，超过即结束本轮。 */
        const val MAX_QUESTION_ROUNDS = 6
    }
}

/** 工具图片落盘目录与保留上限（张）。 */
private const val STREAM_FLUSH_INTERVAL_MS = 50L
private const val REASONING_FLUSH_INTERVAL_MS = 100L

/** 上下文压缩请求的超时（毫秒）：超时按失败退回裁剪旧记录，不能一直卡住发送。 */
private const val CONTEXT_COMPRESSION_TIMEOUT_MS = 3 * 60 * 1000L

/** 同一压缩边界失败后的重试冷却（毫秒）：配置/历史变化会立即解除，网络恢复后也会自动重试。 */
private const val CONTEXT_COMPRESSION_RETRY_COOLDOWN_MS = 5 * 60 * 1000L
private const val MAX_CACHED_MCP_IMAGES = 40
