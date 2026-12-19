package com.sukisu.ultra.ai.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * 内嵌 MCP 服务的协议层：JSON-RPC 2.0 over HTTP POST（Streamable HTTP，协议版本 2025-03-26）。
 *
 * 只返回 application/json，不实现 SSE —— 客户端 AiMcpClient 接受纯 JSON 响应。
 */
internal object LocalMcpProtocol {
    /** 与 AiMcpClient.PROTOCOL_VERSION 对齐 */
    const val PROTOCOL_VERSION: String = "2025-03-26"

    /** initialize 响应里回带的会话头，后续请求宽松校验（不校验也不报错） */
    const val SESSION_HEADER: String = "Mcp-Session-Id"

    /** 响应内容类型 */
    const val CONTENT_TYPE_JSON: String = "application/json; charset=utf-8"

    /** 单个工具调用的最长执行时间，超时后取消并回 isError 结果 */
    /**
     * 单个工具调用的最长执行时间。
     *
     * 必须比客户端的 90 秒短：两边相等时总是客户端先超时，用户看到的是通用网络错误，
     * 而服务端这里本来能回一句「哪个工具超时了」。
     */
    const val TOOL_TIMEOUT_SECONDS: Long = 60L

    /** 同时执行的工具数上限；酷安接口会占 root 与网络，不宜开太大 */
    private const val TOOL_THREADS = 4

    /** 工具排队上限：满了直接回「服务繁忙」，不无限堆任务 */
    private const val TOOL_QUEUE_CAPACITY = 16

    // JSON-RPC 错误码
    private const val CODE_PARSE_ERROR = -32700
    private const val CODE_INVALID_REQUEST = -32600
    private const val CODE_METHOD_NOT_FOUND = -32601
    private const val CODE_INVALID_PARAMS = -32602

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 工具执行线程池。
     *
     * HTTP 工作线程只负责收发，工具在这里跑：慢工具最多占满 [TOOL_THREADS] 个线程，
     * 不会把 HTTP 层一起拖死（以前 runBlocking 直接跑在 worker 里，4 个慢调用就让 ping 排队）。
     * 线程空闲 30 秒自动回收，随服务启停不需要显式关闭。
     */
    private val toolExecutor: ThreadPoolExecutor = ThreadPoolExecutor(
        TOOL_THREADS,
        TOOL_THREADS,
        30L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(TOOL_QUEUE_CAPACITY),
        ThreadFactory { runnable -> Thread(runnable, "local-mcp-tool").apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }

    /** 一次 HTTP 响应结果；body 为 null 表示空正文（例如 notifications/initialized 的 202） */
    internal class HttpResult(
        val status: Int,
        val body: String?,
        val headers: Map<String, String> = emptyMap(),
    )

    /** tools/call 的两种结局：正常结果，或需要以 JSON-RPC error 回给客户端的参数错误 */
    private sealed interface CallOutcome {
        class Ok(val result: LocalMcpToolResult) : CallOutcome
        class Err(val code: Int, val message: String) : CallOutcome
    }

    /**
     * 处理一个 JSON-RPC 请求体，返回要写回的 HTTP 响应。
     *
     * @param body 原始请求体
     * @param sessionId 进程内固定的会话 id
     */
    fun handle(body: String, sessionId: String): HttpResult {
        val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
            ?: return HttpResult(400, errorBody(null, CODE_PARSE_ERROR, "请求体不是合法的 JSON"))
        val request = parsed as? JsonObject
            ?: return HttpResult(400, errorBody(null, CODE_INVALID_REQUEST, "请求体必须是 JSON 对象"))

        val method = (request["method"] as? JsonPrimitive)?.contentOrNull
            ?: return HttpResult(400, errorBody(request["id"], CODE_INVALID_REQUEST, "缺少 method 字段"))

        val rawId: JsonElement? = request["id"]
        // 没有 id 的一律当通知：JSON-RPC 2.0 规定通知不得回响应体，客户端只看 HTTP 状态码。
        // 以前对未知通知回 error，有的客户端会把它当成「服务端坏了」。
        if (rawId == null || rawId is JsonNull) {
            return HttpResult(202, null)
        }
        // JSON-RPC 2.0：id 只允许 string / number / null；对象、数组这类容器类型直接判非法请求，
        // 不再原样回显（P3-36）。
        if (rawId !is JsonPrimitive) {
            return HttpResult(
                200,
                errorBody(null, CODE_INVALID_REQUEST, "id 类型不合法：必须为字符串、数字或 null"),
                mapOf(SESSION_HEADER to sessionId),
            )
        }

        val params = request["params"] as? JsonObject
        val result: JsonElement = when (method) {
            "initialize" -> buildJsonObject {
                // 客户端会带自己的 protocolVersion；我们只实现一个版本，因此总是回自己的版本，
                // 由客户端决定是否继续（MCP 规范：服务器不支持的版本回自己支持的版本）。
                put("protocolVersion", PROTOCOL_VERSION)
                put("capabilities", buildJsonObject { put("tools", buildJsonObject { }) })
                put("serverInfo", buildJsonObject {
                    put("name", LocalMcpServer.BUILTIN_SERVER_NAME)
                    put("version", LocalMcpServer.SERVER_VERSION)
                })
            }
            "ping" -> buildJsonObject { }
            "tools/list" -> buildJsonObject { put("tools", toolsArray()) }
            "tools/call" -> when (val outcome = callTool(params)) {
                is CallOutcome.Err -> return HttpResult(
                    200,
                    errorBody(rawId, outcome.code, outcome.message),
                    mapOf(SESSION_HEADER to sessionId),
                )
                is CallOutcome.Ok -> contentResult(outcome.result)
            }
            else -> return HttpResult(
                200,
                errorBody(rawId, CODE_METHOD_NOT_FOUND, "不支持的方法：$method"),
                mapOf(SESSION_HEADER to sessionId),
            )
        }

        val response = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", rawId)
            put("result", result)
        }
        return HttpResult(200, response.toString(), mapOf(SESSION_HEADER to sessionId))
    }

    private fun toolsArray(): JsonArray = buildJsonArray {
        // 只下发 exposed()：echo / local_status 是服务自检端点，不进模型工具表
        LocalMcpRegistry.exposed().forEach { tool ->
            add(buildJsonObject {
                put("name", tool.name)
                put("description", tool.description)
                put("inputSchema", schemaOf(tool))
            })
        }
    }

    /** 工具的 JSON Schema 文本解析失败时退化成最小对象 schema，避免整条响应挂掉 */
    private fun schemaOf(tool: LocalMcpTool): JsonElement =
        runCatching { json.parseToJsonElement(tool.inputSchemaJson) }
            .getOrElse { buildJsonObject { put("type", "object") } }

    /**
     * 执行工具。
     *
     * 名称缺失、工具不存在、参数不符合 schema 时回 [CallOutcome.Err]（JSON-RPC -32602）；
     * 工具自身抛异常、超时、线程池拒绝时回 isError=true 的文本结果，语义是「调用成功但执行失败」。
     *
     * 取消路径：超时后 [future.cancel(true)] 会中断工具线程——runBlocking 据此取消在跑的协程，
     * OkHttp 调用在协程取消时断开连接，RootShell 的进程等待被中断后会强杀 su 子进程。
     * 残留限制：个别阻塞式 IO（如流读取阻塞、不响应中断的原生调用）不会立刻唤醒，
     * 这部分只能等 RootShell 自身的 25s 超时兜底回收；要完全闭环需要改 RootShell / 工具实现，
     * 不在本协议层独占文件范围内。
     */
    private fun callTool(params: JsonObject?): CallOutcome {
        val name = (params?.get("name") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return CallOutcome.Err(CODE_INVALID_PARAMS, "tools/call 缺少参数 name")
        val tool = LocalMcpRegistry.find(name)
            ?: return CallOutcome.Err(CODE_INVALID_PARAMS, "未知工具：$name")
        // 模型偶尔把 arguments 传成字符串化的 JSON；以前直接当空对象，静默按默认参数执行，
        // 结果看起来「工具正常返回但数据不对」。这里显式解析，解析不出来就报参数错误。
        val arguments = when (val raw = params.get("arguments")) {
            null, is JsonNull -> buildJsonObject { }
            is JsonObject -> raw
            is JsonPrimitive -> runCatching { json.parseToJsonElement(raw.content) }.getOrNull() as? JsonObject
                ?: return CallOutcome.Err(CODE_INVALID_PARAMS, "arguments 必须是 JSON 对象")
            else -> return CallOutcome.Err(CODE_INVALID_PARAMS, "arguments 必须是 JSON 对象")
        }
        validateArguments(tool, arguments)?.let { reason ->
            return CallOutcome.Err(CODE_INVALID_PARAMS, reason)
        }
        val future = runCatching {
            toolExecutor.submit(Callable {
                // 提交后、开跑前若已被取消，直接退出，不再占工具线程。
                if (Thread.currentThread().isInterrupted) throw InterruptedException("工具已被取消")
                runBlocking { tool.call(arguments) }
            })
        }.getOrElse {
            return CallOutcome.Ok(LocalMcpToolResult.fail("工具 $name 未能执行：服务繁忙，请稍后重试"))
        }
        return try {
            CallOutcome.Ok(future.get(TOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS))
        } catch (e: TimeoutException) {
            // cancel(true) 会中断工具线程：runBlocking 会据此取消在跑的协程，
            // OkHttp 的 enqueue 调用在协程取消时断开连接；RootShell 的进程等待被中断后也会强杀子进程。
            future.cancel(true)
            CallOutcome.Ok(LocalMcpToolResult.fail("工具 $name 执行超过 $TOOL_TIMEOUT_SECONDS 秒，已取消"))
        } catch (e: InterruptedException) {
            future.cancel(true)
            Thread.currentThread().interrupt()
            CallOutcome.Ok(LocalMcpToolResult.fail("工具 $name 被中断"))
        } catch (e: ExecutionException) {
            val cause = e.cause ?: e
            CallOutcome.Ok(
                LocalMcpToolResult.fail("工具 $name 执行失败：${cause.message ?: cause.javaClass.simpleName}"),
            )
        }
    }

    /**
     * 按工具自己的 inputSchema 校验 arguments，返回第一处问题的中文说明。
     *
     * 只校验 required 与声明的类型：够挡住把 uid 填成对象的低级错误，
     * 又不至于把 schema 里没写的宽松参数（例如后端新增的可选字段）误判成非法。
     */
    private fun validateArguments(tool: LocalMcpTool, arguments: JsonObject): String? {
        val schema = schemaOf(tool) as? JsonObject ?: return null
        val properties = schema["properties"] as? JsonObject
        val required = (schema["required"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .orEmpty()
        required.firstOrNull { key -> arguments[key] == null || arguments[key] is JsonNull }?.let { key ->
            return "缺少必填参数 $key"
        }
        if (properties == null) return null
        // 刻意不拦「多余参数」：模型偶尔会多带一个键（例如把上一轮参数一起塞进来），
        // 为此直接 -32602 只会打断对话；工具自己忽略未知键即可。
        // required 与类型错误才是真的传错了，必须回错误让调用方改。
        arguments.forEach { (key, value) ->
            val spec = properties[key] as? JsonObject ?: return@forEach
            val expected = (spec["type"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
            if (!typeMatches(expected, value)) return "参数 $key 应为 $expected"
        }
        return null
    }

    /** JSON Schema 的基础类型判定；未列出的类型（联合类型等）一律放过 */
    private fun typeMatches(expected: String, value: JsonElement): Boolean = when (expected) {
        "string" -> value is JsonPrimitive && value !is JsonNull && value.isString
        "integer" -> (value as? JsonPrimitive)?.contentOrNull?.toLongOrNull() != null
        "number" -> (value as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() != null
        "boolean" -> (value as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() != null
        "array" -> value is JsonArray
        "object" -> value is JsonObject
        "null" -> value is JsonNull
        else -> true
    }

    /**
     * 把工具结果装成 MCP 规范的 content 数组。
     *
     * 顺序固定：先文本块（text 非空时才放），再逐张图片块；图片字段名就是 data 与 mimeType。
     * 文本与图片同时为空时补一个空文本块，避免下发 content: []（部分客户端会当成非法结果）。
     * isError 取工具自己给的值：失败但仍有可读文本时，客户端才会提示「工具报错」而不是当成正常内容。
     */
    private fun contentResult(result: LocalMcpToolResult): JsonElement = buildJsonObject {
        put("content", buildJsonArray {
            if (result.text.isNotEmpty()) {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", result.text)
                })
            } else if (result.images.isEmpty()) {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", "")
                })
            }
            result.images.forEach { image ->
                add(buildJsonObject {
                    put("type", "image")
                    put("data", image.base64)
                    put("mimeType", image.mimeType)
                })
            }
        })
        put("isError", result.isError)
    }

    private fun errorBody(id: JsonElement?, code: Int, message: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id ?: JsonNull)
        put("error", buildJsonObject {
            put("code", code)
            put("message", message)
        })
    }.toString()
}