package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.util.sharedOkHttpBuilder
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.annotation.StringRes
import com.sukisu.ultra.R
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 一个 MCP 工具。
 *
 * [inputSchemaJson] 保留服务器返回的原始 JSON Schema 字符串，直接交给模型即可；
 * [serverId] / [serverName] 用来在多服务器场景下定位工具的来源。
 *
 * [readOnlyHint] 来自 MCP 规范里 tools/list 返回的 `annotations.readOnlyHint`：
 * `true` 表示服务器声明这个工具不会产生副作用，`false` 表示明确会写，`null` 表示服务器没声明。
 * 上层据此做「写入是否要确认」的分级；没声明时不能当成只读，仍按写入处理。
 */
data class AiMcpTool(
    val serverId: String,
    val serverName: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String,
    val readOnlyHint: Boolean? = null,
)

/**
 * MCP 工具返回的一张图片（MCP 规范里的 ImageContent）。
 *
 * [base64] 已去掉 `data:...;base64,` 前缀；[mimeType] 取服务器返回的 mimeType，缺省按 image/png。
 */
data class AiMcpImage(val mimeType: String, val base64: String)

/**
 * tools/call 结果里的一个 content block，按服务器返回的原始顺序排列。
 *
 * 旧实现把文本和图片分两个桶再各自拼接，文本与图片的相对顺序就此丢失：
 * 模型看到的「某张图的说明」可能被排到所有文字之后。用块列表保留顺序，
 * 上层遍历 [AiMcpToolResult.blocks] 即可按原始位置消费。
 */
sealed class AiMcpBlock {
    /** 文本块；纯空白文本块在解析阶段就被丢弃，不会出现在这里。 */
    data class Text(val text: String) : AiMcpBlock()

    /** 图片块；[imageIndex] 是它在 [AiMcpToolResult.images] 里的下标，[image] 是同一张图。 */
    data class Image(val imageIndex: Int, val image: AiMcpImage) : AiMcpBlock()
}

/**
 * tools/call 的完整结果。
 *
 * [blocks] 是 content 的原始顺序；[text] 与 [images] 是它的两种投影，
 * 保留是因为已有调用方（以及测试）只按这两个字段取值：[text] 的拼接口径与旧版
 * callTool 完全一致（只拼文本块、换行分隔），[images] 保持 content 中出现顺序。
 */
data class AiMcpToolResult(
    val text: String,
    val images: List<AiMcpImage> = emptyList(),
    val blocks: List<AiMcpBlock> = emptyList(),
)

/**
 * MCP（Model Context Protocol）客户端，只实现 Streamable HTTP 传输，不支持 stdio。
 *
 * 协议版本：initialize 先提议当前版本，服务器回带已知兼容旧版本时
 * 按回传版本继续本次会话；未知版本明确报不兼容。
 *
 * 传输要点：
 * - 所有 JSON-RPC 消息都 POST 到同一个服务器 URL；
 * - `Accept` 同时声明 `application/json` 与 `text/event-stream`；
 * - initialize 响应里的 `Mcp-Session-Id` 会在后续请求中回传；
 * - 响应既可能是单个 JSON，也可能是一条 SSE 事件流，两种都要解析。
 */
object AiMcpClient {

    private const val TAG = "AiMcpClient"

    /** MCP 协议版本，与请求的 initialize.params.protocolVersion 保持一致。 */
    private const val PROTOCOL_VERSION = "2025-03-26"

    /**
     * 客户端接受的协议版本集合。
     *
     * initialize 仍先提议最新的 [PROTOCOL_VERSION]；若服务器回带集合内的旧版本（如
     * 2024-11-05 / 2024-10-07），就按回传版本继续本次会话；回带集合外的未知版本直接报不兼容。
     */
    private val SUPPORTED_PROTOCOL_VERSIONS = setOf(
        PROTOCOL_VERSION,
        "2024-11-05",
        "2024-10-07",
    )

    /** 手动跟随跳转的最大跳数；超过即断开，避免被跳转链拖死。 */
    private const val MAX_REDIRECT_HOPS = 5

    /** 需要手动逐跳处理的重定向状态码。 */
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    private const val SESSION_HEADER = "Mcp-Session-Id"
    private const val PROTOCOL_HEADER = "MCP-Protocol-Version"

    /** 普通请求（initialize / notifications / tools/list）的单次 HTTP 总超时（含读 SSE 流的时间）。 */
    private const val CALL_TIMEOUT_SECONDS = 30L

    /**
     * tools/call 的单次总超时。
     *
     * 工具调用可能等服务器内部的长动作（本机酷安服务要拿 root 执行，最长约 25s）再加网络往返，
     * 30s 会把正常的慢工具判成超时；只给 tools/call 放宽，其它请求仍是 30s。
     */
    private const val CALL_TOOL_TIMEOUT_SECONDS = 90L

    /**
     * 读超时兜底。
     *
     * SSE 是逐事件推送的：只要服务器不长时间静默，读超时就不会触发；
     * 拿它兜住「连接建立后服务端一个字都不发」的挂死情况。
     */
    private const val READ_TIMEOUT_SECONDS = 90L

    /**
     * 单个 SSE 事件 data 的字节上限。
     *
     * 一次 tools/call 的完整 JSON-RPC 响应（连同 base64 图片）就是一条事件，所以上限必须覆盖
     * AiTools 的工具图片预算（单张 base64 ≤ 4MB、单次合计 ≤ 4MB），再留一倍余量给文本与 JSON 结构；
     * 1MB 会把任何真实照片判成超限。超过这个数才说明服务器在灌垃圾，而不是在返回一条响应。
     */
    private const val MAX_SSE_EVENT_BYTES = 8 * 1024 * 1024

    /** 单次调用累计读取的 SSE 字节上限，挡住无限事件流；必须大于单事件上限，给握手等其它事件留出空间。 */
    private const val MAX_SSE_TOTAL_BYTES = 16 * 1024 * 1024

    /**
     * 非 SSE 的整包 JSON 响应体字节上限（8 MB）。
     *
     * 这条分支本来就要把整包读进内存再解析，所以按字节上限整包缓冲；读到上限还没结束就立刻断开，
     * 不让异常/恶意 server 靠一个超大响应把内存打爆。SSE 流式分支走 [readEventStream]，逐事件
     * 累计字节，不受这个整包上限约束。
     *
     * 上限必须覆盖 AiTools 的工具图片预算：本地酷安 MCP 服务器固定回 application/json，
     * coolapk_read_image 会把最多 4 张图以 base64 塞进同一份响应（单张 ≤ 4MB、合计 ≤ 4MB），
     * 再加上说明文本与 JSON 结构；2MB 的上限会让 base64 后 1.5～4MB 的真实手机照片直接报
     * MCP_BODY_TOO_LARGE。8MB 在 4MB 图片预算外留了一倍余量。
     */
    private const val MAX_JSON_BODY_BYTES = 8 * 1024 * 1024

    /** tools/list 分页上限，防止服务器返回异常 cursor 造成死循环。 */
    private const val MAX_TOOL_PAGES = 20

    private const val MAX_ERROR_BODY = 500

    /** image block 缺 mimeType 时的兜底类型。 */
    private const val DEFAULT_IMAGE_MIME_TYPE = "image/png"

    /** 宽松的 base64 字符校验，只用来挡掉明显不是 base64 的垃圾数据。 */
    private val BASE64_PATTERN = Regex("^[A-Za-z0-9+/=_-]+$")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /** 会话缓存上限：常见场景只有一两台服务器，8 个足够，又不会随着改地址无限增长。 */
    private const val MAX_SESSIONS = 8

    /** 公共客户端：只设读超时，具体请求再按用途叠加 callTimeout。 */
    private val baseClient: OkHttpClient by lazy {
        sharedOkHttpBuilder()
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // 关闭 OkHttp 自动重定向：跳转目标必须由我们逐跳复验地址合法性，
            // 且跨 host 时清掉自定义鉴权头，不能让 OkHttp 默默把头带到第三方站点。
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** 普通 JSON-RPC 请求（initialize、tools/list、通知）用的客户端。 */
    private val client: OkHttpClient by lazy {
        baseClient.newBuilder()
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /** tools/call 专用客户端：慢工具走 [CALL_TOOL_TIMEOUT_SECONDS]。 */
    private val toolCallClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .callTimeout(CALL_TOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 按服务器缓存的会话，无 Mcp-Session-Id 的无状态服务器不缓存。
     *
     * 访问序 LinkedHashMap + removeEldestEntry 就是 LRU：超过 [MAX_SESSIONS] 淘汰最久未用的一个，
     * 换几次服务器地址也不会把会话对象一直堆在内存里；外面套 synchronizedMap 保证并发安全。
     */
    private val sessions: MutableMap<String, McpSession> = Collections.synchronizedMap(
        object : LinkedHashMap<String, McpSession>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, McpSession>): Boolean =
                size > MAX_SESSIONS
        },
    )

    // ------------------------------------------------------------------
    // 公开 API
    // ------------------------------------------------------------------

    /**
     * 列出某个服务器提供的工具，并保留失败原因。
     *
     * 连接失败返回 [Result.failure]，服务器正常但没有工具返回 [Result.success] 的空列表。
     * 设置页与 mcp_list 靠这个区分「连不上」和「没有工具」。
     */
    suspend fun listToolsResult(server: AiMcpServer): Result<List<AiMcpTool>> = withContext(Dispatchers.IO) {
        try {
            Result.success(loadTools(server))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "列出 MCP 工具失败：${server.name}", error)
            Result.failure(error)
        }
    }

    /** 兼容旧调用：失败时返回空列表；需要错误详情时用 [listToolsResult]。 */
    suspend fun listTools(server: AiMcpServer): List<AiMcpTool> =
        listToolsResult(server).getOrDefault(emptyList())

    private suspend fun loadTools(server: AiMcpServer): List<AiMcpTool> {
        val tools = mutableListOf<AiMcpTool>()
        withSession(server) { session ->
            var cursor: String? = null
            var page = 0
            do {
                val payload = buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", 2 + page)
                    put("method", "tools/list")
                    if (!cursor.isNullOrBlank()) {
                        putJsonObject("params") { put("cursor", cursor) }
                    }
                }
                val result = postRpc(server, session, payload).body.requireResult()
                val array = result["tools"] as? JsonArray ?: JsonArray(emptyList())
                array.forEach { element ->
                    val tool = element as? JsonObject ?: return@forEach
                    val name = tool.string("name")?.takeIf { it.isNotBlank() } ?: return@forEach
                    tools += AiMcpTool(
                        serverId = server.id,
                        serverName = server.name,
                        name = name,
                        description = tool.string("description")
                            ?: tool.string("title")
                            ?: "",
                        inputSchemaJson = (tool["inputSchema"] as? JsonObject)?.toString() ?: "{}",
                        // 服务器声明了只读能力就带上；没声明保持 null（上层按写入处理）。
                        readOnlyHint = (tool["annotations"] as? JsonObject)
                            ?.get("readOnlyHint")
                            ?.let { (it as? JsonPrimitive)?.booleanOrNull },
                    )
                }
                cursor = result.string("nextCursor")
                page++
            } while (!cursor.isNullOrBlank() && page < MAX_TOOL_PAGES)
        }
        return tools
    }

    /** 兼容旧调用：只要文本部分，签名与行为保持不变。 */
    suspend fun callTool(
        server: AiMcpServer,
        toolName: String,
        argumentsJson: String,
    ): String = callToolRich(server, toolName, argumentsJson).text

    /**
     * 调用工具，同时收集 text 与 image 两类 content block；失败抛异常由上层处理。
     *
     * [argumentsJson] 必须是 JSON 对象字符串（空串按 `{}` 处理）。
     * `result.isError == true` 时抛 [IllegalStateException]，文本取自 content。
     * data 缺失、或明显不是 base64 的图片 block 直接跳过：一张坏图不该让整个调用失败。
     * 图片数量与体积上限由调用方决定（见 AiTools 的 MCP_CALL_TOOL 分支）。
     */
    suspend fun callToolRich(
        server: AiMcpServer,
        toolName: String,
        argumentsJson: String,
    ): AiMcpToolResult = withContext(Dispatchers.IO) {
        if (toolName.isBlank()) {
            throw McpException(McpError.INVALID_TOOL, R.string.ai_mcp_err_invalid_tool)
        }
        val arguments = parseArguments(argumentsJson)
        // tools/call 可能有副作用：会话过期时只清理缓存并抛错，不自动重发，避免重复执行。
        withSession(server, retryOnSessionExpired = false) { session ->
            val payload = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 3)
                put("method", "tools/call")
                putJsonObject("params") {
                    put("name", toolName)
                    put("arguments", arguments)
                }
            }
            val result = postRpc(server, session, payload, toolCall = true).body.requireResult()
            val content = result["content"] as? JsonArray ?: JsonArray(emptyList())
            // 按 content 的原始顺序收集块：文本和图片混排时，相对位置是语义的一部分。
            // 空白文本块照旧丢弃（与旧版 mapNotNull + joinToString 的口径一致）。
            val blocks = ArrayList<AiMcpBlock>(content.size)
            val images = ArrayList<AiMcpImage>()
            content.forEach { element ->
                val block = element as? JsonObject ?: return@forEach
                when (block.string("type")) {
                    "text" -> block.string("text")?.let { blocks += AiMcpBlock.Text(it) }
                    "image" -> imageContent(block)?.let { image ->
                        blocks += AiMcpBlock.Image(imageIndex = images.size, image = image)
                        images += image
                    }
                }
            }
            // text 仍然只拼文本块，保持旧调用方与测试依赖的拼接口径。
            val text = blocks.filterIsInstance<AiMcpBlock.Text>().joinToString("\n") { it.text }
            if ((result["isError"] as? JsonPrimitive)?.booleanOrNull == true) {
                // 工具自己返回的错误文案作为结果内容抛出；文案为空时用本地化兜底。
                // 用专门的子类标记：上层（mapAiErrorMessage）会把它当可读错误原样交给模型与用户，
                // 而不是像未知异常那样只剩一句「未知错误」。
                throw McpToolException(
                    text.ifBlank { aiContext.getString(R.string.ai_mcp_err_tool_failed) },
                )
            }
            AiMcpToolResult(text = text, images = images, blocks = blocks)
        }
    }

    /**
     * 只做一次 initialize 握手（含 notifications/initialized），用于设置页
     * 验证地址、鉴权头和协议版本是否可用。
     */
    suspend fun ping(server: AiMcpServer): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // 每次都重新握手，确保设置页的「测试连接」反映服务器当前状态。
            val session = initialize(server)
            if (session.id != null) sessions[sessionKey(server)] = session
            Result.success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            sessions.remove(sessionKey(server))
            Result.failure(error)
        }
    }

    // ------------------------------------------------------------------
    // 会话管理
    // ------------------------------------------------------------------

    private data class McpSession(val id: String?, val protocolVersion: String)

    private data class RpcResponse(val body: JsonObject, val sessionId: String?)

    /**
     * 在具备会话的情况下执行 [block]；缓存失效（HTTP 404）时重新初始化。
     *
     * [retryOnSessionExpired] 为 false 时只清理失效会话并把异常抛给调用方，
     * 用于可能有副作用的请求（如 tools/call），避免重复执行。
     *
     * 缓存未命中 / 过期后的握手按服务器 key 单飞：并发请求在同一把 key 锁内二次检查缓存，
     * 只会真正 initialize 一次，避免 check-then-act 竞态下重复握手。
     */
    private suspend fun <T> withSession(
        server: AiMcpServer,
        retryOnSessionExpired: Boolean = true,
        block: suspend (McpSession) -> T,
    ): T {
        val key = sessionKey(server)
        sessions[key]?.takeIf { it.id != null }?.let { cached ->
            try {
                return block(cached)
            } catch (error: McpHttpException) {
                // 服务器重启或会话过期时返回 404，丢掉缓存重新握手。
                if (!error.sessionExpired) throw error
                sessions.remove(key)
                if (!retryOnSessionExpired) throw error
            }
        }
        val mutex = handshakeLocks.computeIfAbsent(key) { Mutex() }
        val session = mutex.withLock {
            // 拿到锁后再查一次缓存：等待期间可能已有别的协程握好手写完缓存。
            sessions[key]?.takeIf { it.id != null } ?: run {
                val fresh = initialize(server)
                if (fresh.id != null) sessions[key] = fresh
                fresh
            }
        }
        try {
            return block(session)
        } catch (error: McpHttpException) {
            if (!error.sessionExpired) throw error
            sessions.remove(key)
            if (!retryOnSessionExpired) throw error
            // 新会话第一次请求就 404：服务器可能刚重启，允许重新握手一次。
            val retry = initialize(server)
            if (retry.id != null) sessions[key] = retry
            return block(retry)
        }
    }

    /** 每个服务器 key 一把握手锁；key 来自 sessionKey，条目数受 MAX_SESSIONS 同口径约束。 */
    private val handshakeLocks = ConcurrentHashMap<String, Mutex>()

    /** 完整执行 initialize → notifications/initialized，返回可复用的会话。 */
    private suspend fun initialize(server: AiMcpServer): McpSession {
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "initialize")
            putJsonObject("params") {
                put("protocolVersion", PROTOCOL_VERSION)
                putJsonObject("capabilities") {}
                putJsonObject("clientInfo") {
                    put("name", "SukiSU")
                    put("version", "1.0")
                }
            }
        }
        val response = executeRpc(server, null, payload, payload["id"])
        val result = response.body.requireResult()
        val negotiated = negotiateProtocolVersion(result.string("protocolVersion"))
        val session = McpSession(
            id = response.sessionId?.takeIf { it.isNotBlank() },
            protocolVersion = negotiated,
        )
        // initialize 之后必须发送 initialized 通知；服务器通常返回 202 且无正文。
        val notification = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }
        executeRpc(server, session, notification, expectedId = null)
        return session
    }

    /**
     * 协商协议版本：响应里没带版本就用自己提议的；带了已知兼容版本就接受并按它继续；
     * 集合外的未知 / 不兼容版本明确报错，而不是默认放行。
     */
    private fun negotiateProtocolVersion(serverVersion: String?): String {
        val proposed = serverVersion?.takeIf { it.isNotBlank() } ?: return PROTOCOL_VERSION
        if (proposed in SUPPORTED_PROTOCOL_VERSIONS) return proposed
        throw McpException(
            McpError.PROTOCOL_MISMATCH,
            R.string.ai_fix_mcp_err_protocol_version,
            proposed,
        )
    }

    private suspend fun postRpc(
        server: AiMcpServer,
        session: McpSession,
        payload: JsonObject,
        toolCall: Boolean = false,
    ): RpcResponse {
        return executeRpc(server, session, payload, payload["id"], toolCall = toolCall)
    }

    /**
     * 会话缓存键：id + 地址 + 排序后的请求头，做 sha256 后取前 16 位十六进制。
     *
     * 旧实现直接拼 Map.hashCode()：那只是各项哈希的和，不同的头组合很容易撞在一起，
     * 撞了就会把 A 服务器鉴权后的会话拿去请求 B 服务器（或反过来）,所以改成摘要。
     */
    private fun sessionKey(server: AiMcpServer): String {
        val canonical = buildString {
            append(server.id).append('\n').append(server.url.trim())
            server.headers.entries
                .filter { it.key.isNotBlank() }
                .sortedWith(compareBy({ it.key.trim().lowercase() }, { it.value }))
                .forEach { (name, value) ->
                    append('\n').append(name.trim().lowercase()).append('=').append(value)
                }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    // ------------------------------------------------------------------
    // HTTP / JSON-RPC
    // ------------------------------------------------------------------

    private fun buildRequest(
        server: AiMcpServer,
        url: HttpUrl,
        session: McpSession?,
        payload: JsonObject,
        attachCustomHeaders: Boolean = true,
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(mediaType))
        // 自定义头先加，协议必需的头后加，保证关键头不会被配置项覆盖。
        // 跨 host 跳转时 [attachCustomHeaders] 为 false：Authorization 等自定义头不能跟着到第三方站点。
        if (attachCustomHeaders) {
            server.headers.forEach { (name, value) ->
                if (name.isNotBlank()) builder.header(name.trim(), value)
            }
        }
        builder.header("Accept", "application/json, text/event-stream")
        builder.header("Content-Type", "application/json")
        session?.id?.let { builder.header(SESSION_HEADER, it) }
        session?.protocolVersion?.let { builder.header(PROTOCOL_HEADER, it) }
        return builder.build()
    }

    /**
     * 发送一条 JSON-RPC 消息并读取响应。响应可能是 application/json，
     * 也可能是 text/event-stream。
     *
     * 重定向不交给 OkHttp 自动跟随：这里手动逐跳处理，每跳都用 [validUrl] 复验目标地址；
     * 跳到不同 host 时清掉自定义鉴权头与会话标识，只保留协议必需的 Accept / Content-Type。
     */
    private suspend fun executeRpc(
        server: AiMcpServer,
        session: McpSession?,
        payload: JsonObject,
        expectedId: JsonElement?,
        toolCall: Boolean = false,
    ): RpcResponse {
        // tools/call 用放宽了 callTimeout 的客户端，其它请求保持 30s。
        val http = if (toolCall) toolCallClient else client
        var currentUrl = validUrl(server.url)
        var currentSession = session
        var attachCustom = true
        var hops = 0
        redirectLoop@ while (true) {
            val request = buildRequest(server, currentUrl, currentSession, payload, attachCustom)
            val requestHadSession = currentSession?.id != null
            val call = http.newCall(request)
            // 协程取消时立刻取消 OkHttp 调用：invokeOnCompletion 要等阻塞的 execute() 返回才回调，
            // 取消时根本等不到，服务器挂住的长请求会把已取消的协程继续拖住。
            val cancelWatcher = CoroutineScope(currentCoroutineContext()).cancelCallOnCancel(call)
            try {
                call.execute().use { response ->
                    if (response.code in REDIRECT_CODES) {
                        if (hops >= MAX_REDIRECT_HOPS) {
                            throw McpException(
                                McpError.TOO_MANY_REDIRECTS,
                                R.string.ai_fix_mcp_err_too_many_redirects,
                            )
                        }
                        val location = response.header("Location")
                        val resolved = location?.let { response.request.url.resolve(it) }?.toString()
                        val target = runCatching { validUrl(resolved ?: "") }.getOrNull()
                            ?: throw McpException(McpError.INVALID_URL, R.string.ai_mcp_url_invalid)
                        val crossHost = target.host.lowercase() != response.request.url.host.lowercase()
                        hops += 1
                        currentUrl = target
                        if (crossHost) {
                            // 跨站跳转：旧服务器的会话 id、协议版本头与自定义鉴权头一律不带过去。
                            currentSession = null
                            attachCustom = false
                        }
                        continue@redirectLoop
                    }
                    if (!response.isSuccessful) {
                        val detail = runCatching { response.body.string() }
                            .getOrDefault("")
                            .take(MAX_ERROR_BODY)
                        // 原始响应体只进日志；界面只看到状态码 + 本地化文案。
                        Log.w(TAG, "MCP HTTP ${response.code}: $detail")
                        // 404 只有在本次请求带了会话 id 时才算会话过期；
                        // 没有会话的端点 404 是地址不存在 / 不可达，不重握手，直接报不同文案。
                        if (response.code == 404 && !requestHadSession) {
                            throw McpException(
                                McpError.ENDPOINT_NOT_FOUND,
                                R.string.ai_fix_mcp_err_endpoint_not_found,
                            )
                        }
                        throw McpHttpException(response.code, sessionExpired = response.code == 404)
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    val stream = contentType.contains("text/event-stream")
                    val body = when {
                        // 通知类请求（notifications/initialized 等）没有 id，不该消费事件流：
                        // 服务器可能一直挂着不关，读下去只会把调用卡到超时。
                        stream && expectedId == null -> JsonObject(emptyMap())
                        stream -> readEventStream(response, expectedId)
                        else -> {
                            val text = readBoundedJsonBody(response)
                                ?: throw McpException(
                                    McpError.BODY_TOO_LARGE,
                                    R.string.ai_mcp_err_body_too_large,
                                )
                            if (text.isBlank()) {
                                // notifications/initialized 等通知的 202 响应没有正文。
                                JsonObject(emptyMap())
                            } else {
                                json.parseToJsonElement(text) as? JsonObject
                                    ?: throw McpException(
                                        McpError.NON_JSON,
                                        R.string.ai_mcp_err_non_json,
                                    )
                            }
                        }
                    }
                    return RpcResponse(body, response.header(SESSION_HEADER))
                }
            } catch (error: IOException) {
                // call.cancel() 触发的 IOException 属于取消，转成 CancellationException 让上层收手。
                currentCoroutineContext().ensureActive()
                throw error
            } finally {
                cancelWatcher.cancel()
            }
        }
    }

    /**
     * 读取非 SSE 的整包 JSON 响应体，卡在 [MAX_JSON_BODY_BYTES] 以内。
     *
     * @return 读到的正文；正文超过上限返回 null（调用方据此抛「响应体过大」）。
     */
    private fun readBoundedJsonBody(response: Response): String? {
        val source = response.body.source()
        val sink = ByteArray(MAX_JSON_BODY_BYTES)
        var read = 0
        while (read < MAX_JSON_BODY_BYTES) {
            val n = source.read(sink, read, MAX_JSON_BODY_BYTES - read)
            if (n == -1) break
            read += n
        }
        // 没读完就已经撞到上限 = 响应体超限；读完了（流已耗尽）才算正常。
        if (read >= MAX_JSON_BODY_BYTES && !source.exhausted()) return null
        return String(sink.copyOf(read), Charsets.UTF_8)
    }

    /**
     * 解析 SSE 事件流。
     *
     * 按空行切分事件，把同一事件的多行 `data:` 拼起来，只接受带 `jsonrpc` 字段的 JSON 对象。
     * `event:` 决定这段 data 算不算响应：只有 event 为空（规范默认 message）或 event=message 时
     * 才当作 JSON-RPC 响应，服务器推的通知事件不会被误认成结果；`id:` / `retry:` 只在客户端
     * 自己做断线续传时需要，这里忽略。[expectedId] 非空时匹配对应 id。
     *
     * 逐行累计字节并卡两道上限：[MAX_SSE_EVENT_BYTES] 挡单个事件的垃圾数据，
     * [MAX_SSE_TOTAL_BYTES] 挡「一直推个不停」的流；超限直接抛错断开，
     * 免得一条不合作的服务器把内存和连接一直占着。
     */
    private fun readEventStream(response: Response, expectedId: JsonElement?): JsonObject {
        val source = response.body.source()
        val data = StringBuilder()
        var eventName = ""
        var lastResponse: JsonObject? = null
        var totalBytes = 0
        // 单个事件 data 累计的 UTF-8 字节数；不能用 String.length（那是 UTF-16 码元数，
        // 多字节中文 / emoji 会被低估，字节上限形同虚设）。
        var eventBytes = 0
        while (true) {
            val line = source.readUtf8Line() ?: break
            // readUtf8Line 不含换行符，多算一个字节当换行。
            totalBytes += line.toByteArray(Charsets.UTF_8).size + 1
            if (totalBytes > MAX_SSE_TOTAL_BYTES) {
                Log.w(TAG, "MCP 事件流累计字节超限（${MAX_SSE_TOTAL_BYTES / (1024 * 1024)}MB），已断开")
                throw McpException(
                    McpError.STREAM_TOO_LARGE,
                    R.string.ai_mcp_err_stream_too_large,
                )
            }
            when {
                // 空行 = 一个事件结束；没有 data 也要把 event 名重置，别污染下一个事件。
                line.isEmpty() -> {
                    if (data.isNotEmpty()) {
                        val message = parseEventData(data.toString())
                        data.clear()
                        eventBytes = 0
                        val isResponseEvent = eventName.isEmpty() || eventName == "message"
                        if (message != null && isResponseEvent) {
                            if (expectedId == null || message["id"] == expectedId) return message
                            if (message["id"] != null) lastResponse = message
                        }
                    }
                    eventName = ""
                }

                // 以冒号开头的是 SSE 注释/心跳。
                line.startsWith(":") -> Unit

                line.startsWith("data:") -> {
                    val appended = line.removePrefix("data:").trimStart()
                    if (data.isNotEmpty()) {
                        data.append('\n')
                        eventBytes += 1
                    }
                    data.append(appended)
                    eventBytes += appended.toByteArray(Charsets.UTF_8).size
                    if (eventBytes > MAX_SSE_EVENT_BYTES) {
                        Log.w(TAG, "MCP 单个 SSE 事件超限（${MAX_SSE_EVENT_BYTES / 1024}KB），已断开")
                        throw McpException(
                            McpError.EVENT_TOO_LARGE,
                            R.string.ai_mcp_err_event_too_large,
                        )
                    }
                }

                line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()

                // id: / retry: 当前实现用不到，显式忽略，避免被当成数据拼进 JSON。
                line.startsWith("id:") || line.startsWith("retry:") -> Unit

                else -> Unit
            }
        }
        // 流没有以空行收尾时，最后一段 data 也要尝试解析。
        if (data.isNotEmpty()) {
            val message = parseEventData(data.toString())
            val isResponseEvent = eventName.isEmpty() || eventName == "message"
            if (message != null && isResponseEvent &&
                (expectedId == null || message["id"] == expectedId)
            ) {
                return message
            }
        }
        return lastResponse ?: throw McpException(
            McpError.NO_RESPONSE,
            R.string.ai_mcp_err_no_response,
        )
    }

    private fun parseEventData(raw: String): JsonObject? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return null
        return obj.takeIf { it["jsonrpc"] != null }
    }

    private fun parseArguments(argumentsJson: String): JsonObject {
        val text = argumentsJson.trim().ifEmpty { "{}" }
        val element = runCatching { json.parseToJsonElement(text) }.getOrElse { error ->
            // 原始解析异常只进日志，界面只看到本地化的「参数不是合法 JSON」。
            Log.w(TAG, "MCP 工具参数 JSON 解析失败", error)
            throw McpException(McpError.BAD_ARGUMENTS, R.string.ai_mcp_err_bad_arguments)
        }
        return element as? JsonObject
            ?: throw McpException(McpError.BAD_ARGUMENTS, R.string.ai_mcp_err_bad_arguments)
    }

    /**
     * 地址放行谓词：纯判断、不抛异常、不访问宿主上下文之外的副作用，供设置区、导入、
     * 归档恢复等共用同一套口径。规则与 [validUrl] 完全一致：
     *
     * https 一律放行；http 只无条件放行本机回环（127.0.0.1 / localhost / ::1），
     * 供本机自建服务与单元测试使用。RFC1918 私网的 http 只在可调试包里放行：
     * 正式包允许明文 http 等于把 Authorization 头送到不受控的网络上。
     */
    internal fun isAllowedUrl(raw: String): Boolean {
        val url = raw.trim().toHttpUrlOrNull() ?: return false
        val host = url.host.lowercase().trim('[', ']')
        val loopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
        val privateLanHttp = isPrivateIpv4(host) && isDebuggableBuild()
        return url.scheme == "https" || (url.scheme == "http" && (loopback || privateLanHttp))
    }

    /**
     * 服务器地址校验，导入与调用共用（AiMcpImport 也走这里）。
     * 校验不过抛 [McpException]（INVALID_URL）；放行口径见 [isAllowedUrl]。
     */
    internal fun validUrl(raw: String): HttpUrl {
        val url = raw.trim().toHttpUrlOrNull()
            ?: throw McpException(McpError.INVALID_URL, R.string.ai_mcp_url_invalid)
        if (!isAllowedUrl(raw)) {
            throw McpException(McpError.INVALID_URL, R.string.ai_mcp_url_invalid)
        }
        return url
    }

    /**
     * 当前进程是否可调试包。debug 构建的 applicationInfo 带 FLAG_DEBUGGABLE。
     *
     * 本模块没有开启 buildConfig 特性（build.gradle.kts 里 buildFeatures 只有 compose），
     * 拿不到 BuildConfig.DEBUG，所以直接读运行时的包标记；宿主没装好时按正式包处理（更严格）。
     */
    private fun isDebuggableBuild(): Boolean = runCatching {
        val info = AiAssistant.requireHost().context.applicationInfo
        (info.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }.getOrDefault(false)

    /** RFC1918 私网 IPv4：10/8、172.16/12、192.168/16。 */
    internal fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return when {
            parts[0] == 10 -> true
            parts[0] == 172 && parts[1] in 16..31 -> true
            parts[0] == 192 && parts[1] == 168 -> true
            else -> false
        }
    }

    private fun JsonObject.requireResult(): JsonObject {
        val error = this["error"] as? JsonObject
        if (error != null) {
            val code = (error["code"] as? JsonPrimitive)?.intOrNull
            val message = error.string("message").orEmpty()
            // 服务器原始错误码与消息只进日志，界面只看到本地化的「服务器返回错误」。
            Log.w(TAG, "MCP RPC 错误 code=$code: $message")
            throw McpException(McpError.RPC_ERROR, R.string.ai_mcp_err_rpc_error)
        }
        return this["result"] as? JsonObject
            ?: throw McpException(McpError.MISSING_RESULT, R.string.ai_mcp_err_missing_result)
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * 解析一个 image content block，得到 [AiMcpImage]；数据不可用时返回 null 让调用方跳过。
     *
     * 兼容 `data:image/png;base64,xxxx` 这种带前缀的写法；data 为空或含非 base64 字符时返回 null。
     */
    private fun imageContent(block: JsonObject): AiMcpImage? {
        val raw = block.string("data") ?: return null
        var data = raw.trim()
        var mimeType = block.string("mimeType") ?: block.string("mime_type")
        if (data.startsWith("data:", ignoreCase = true)) {
            val comma = data.indexOf(',')
            if (comma <= 0) return null
            if (mimeType == null) {
                // 前缀形如 image/png;base64。
                mimeType = data.substring(5, comma).substringBefore(';')
            }
            data = data.substring(comma + 1)
        }
        data = data.filterNot { it.isWhitespace() }
        if (data.isEmpty() || !BASE64_PATTERN.matches(data)) return null
        return AiMcpImage(mimeType = normalizeImageMimeType(mimeType), base64 = data)
    }

    /** 只接受 image/ 开头 类型；缺省或明显不对时退回 png。 */
    private fun normalizeImageMimeType(raw: String?): String {
        val value = raw?.trim()?.lowercase().orEmpty()
        return if (value.startsWith("image/") && value.length <= 64) value else DEFAULT_IMAGE_MIME_TYPE
    }

    /** HTTP 层错误；[sessionExpired] 仅在带会话 id 的请求收到 404 时为 true。 */
    private class McpHttpException(
        statusCode: Int,
        val sessionExpired: Boolean,
        cause: Throwable? = null,
    ) : IOException(
        if (sessionExpired) {
            McpException.format(McpError.SESSION_EXPIRED, R.string.ai_fix_mcp_err_session_expired)
        } else {
            McpException.format(McpError.HTTP_ERROR, R.string.ai_mcp_err_http_error, statusCode)
        },
        cause,
    )

    /** 对外错误码：稳定字符串，和本地化文案一起展示，便于反馈与排查。 */
    internal object McpError {
        const val INVALID_URL = "MCP_INVALID_URL"
        const val NON_JSON = "MCP_NON_JSON"
        const val MISSING_RESULT = "MCP_MISSING_RESULT"
        const val RPC_ERROR = "MCP_RPC_ERROR"
        const val NO_RESPONSE = "MCP_NO_RESPONSE"
        const val EVENT_TOO_LARGE = "MCP_EVENT_TOO_LARGE"
        const val STREAM_TOO_LARGE = "MCP_STREAM_TOO_LARGE"
        const val BODY_TOO_LARGE = "MCP_BODY_TOO_LARGE"
        const val BAD_ARGUMENTS = "MCP_BAD_ARGUMENTS"
        const val INVALID_TOOL = "MCP_INVALID_TOOL"
        const val HTTP_ERROR = "MCP_HTTP_ERROR"
        const val TOOL_FAILED = "MCP_TOOL_FAILED"
        const val PROTOCOL_MISMATCH = "MCP_PROTOCOL_MISMATCH"
        const val ENDPOINT_NOT_FOUND = "MCP_ENDPOINT_NOT_FOUND"
        const val SESSION_EXPIRED = "MCP_SESSION_EXPIRED"
        const val TOO_MANY_REDIRECTS = "MCP_TOO_MANY_REDIRECTS"
    }

    /**
     * 统一对外错误：消息 =「错误码 + 本地化文案」。原始异常信息（解析失败原因、服务端原始报文）
     * 只写进日志，不带到界面。
     */
    internal class McpException(
        val code: String,
        @StringRes val resId: Int,
        vararg val args: Any,
        cause: Throwable? = null,
    ) : Exception(format(code, resId, *args), cause) {
        companion object {
            /**
             * 消息 =「错误码 + 本地化文案」。
             *
             * 本地化取不到时（例如纯 JVM 单元测试里没有 host / 资源不可用）退回「错误码 + 参数」，
             * 不能让格式化本身抛异常：异常构造期抛出会把真正的错误类型换掉，
             * 上层按类型做的处理（如 404 会话失效重握手）就永远进不去。
             */
            fun format(code: String, @StringRes resId: Int, vararg args: Any): String {
                val localized = runCatching { aiContext.getString(resId, *args) }.getOrNull()
                return when {
                    !localized.isNullOrBlank() -> "[$code] $localized"
                    // 没有本地化文案时退回参数本身：参数通常就是给人看的那一段信息
                    args.isNotEmpty() -> "[$code] " + args.joinToString(" ")
                    // 连参数都没有就别再把错误码当文案重复一遍（那会拼成 [MCP_X] MCP_X）
                    else -> "[$code]"
                }
            }
        }
    }

    /**
     * 工具自己以 `isError = true` 返回的可读错误文案（如读图全部被跳过时的原因）。
     *
     * 继承 [IllegalStateException] 保持旧调用方与单测的捕获口径；单独成类是为了让
     * mapAiErrorMessage 能识别出「这是工具给的可读文案」，原样透给模型与用户，
     * 而不是归进未知异常只剩一句「未知错误」。
     */
    internal class McpToolException(message: String) : IllegalStateException(message)
}
