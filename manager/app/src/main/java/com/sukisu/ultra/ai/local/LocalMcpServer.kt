package com.sukisu.ultra.ai.local

import android.content.Context
import android.content.SharedPreferences
import com.sukisu.ultra.ai.AiMcpServer
import com.sukisu.ultra.ai.AiMcpSettings
import com.sukisu.ultra.ai.AiSecureStore
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.aiContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 手机端进程内的 MCP 服务（Streamable HTTP，JSON-RPC over POST /mcp）。
 *
 * 设计要点：
 * - 只绑回环地址 127.0.0.1，端口交给系统分配（bind 0），不对外暴露；
 * - 不引入任何第三方 HTTP 依赖，用 java.net.ServerSocket 手写最小 HTTP/1.1；
 * - 每个请求都校验 Authorization: Bearer <token>，token 随机生成并加密存放；
 * - accept 在守护线程里跑，请求处理走固定小线程池，主线程不做阻塞 IO。
 */
object LocalMcpServer {
    /** 内置服务器在 AiMcpSettings 里的固定 id */
    const val BUILTIN_SERVER_ID: String = "builtin-coolapk"

    /**
     * 内置服务器显示名。取字符串资源，跟随系统语言；资源取不到时退回中文兜底。
     * 之所以不是 const，是因为要读资源；调用点写的都是 LocalMcpServer.BUILTIN_SERVER_NAME，不受影响。
     */
    val BUILTIN_SERVER_NAME: String get() = builtinDisplayName()

    /** 资源里的显示名；应用上下文还没注入时（理论上只在单测里）用中文兜底。 */
    private fun builtinDisplayName(): String =
        runCatching { aiContext.getString(R.string.ai_mcp_builtin_server_name) }.getOrElse { "酷安 MCP" }

    /** 服务版本，用于 initialize 的 serverInfo.version 与 local_status */
    internal const val SERVER_VERSION: String = "1.0.0"

    private const val BIND_ADDRESS: String = "127.0.0.1"
    private const val MCP_PATH: String = "/mcp"
    private const val CRLF: String = "\r\n"

    // 本机 MCP 自己的偏好文件（token 走 AiSecureStore 加密）
    private const val PREFS_NAME: String = "ai_mcp_local"
    private const val KEY_AUTH_TOKEN: String = "auth_token"
    private const val KEY_REGISTERED_ONCE: String = "registered_once"

    private const val AUTH_SCHEME: String = "Bearer"
    private const val MAX_BODY_BYTES: Int = 1 shl 20
    private const val MAX_LINE_BYTES: Int = 8 * 1024
    /** 请求头总字节预算：单行有上限，行数不设上限照样能被慢慢拖死 */
    private const val MAX_HEADER_BYTES: Int = 64 * 1024
    /** 请求头数量上限：配合总字节预算，防止海量小头部占住 worker */
    private const val MAX_HEADERS: Int = 64
    /** 从连上到读完请求头的总时长预算；比 soTimeout 短，专治每 29 秒发一个字节 */
    private const val HEADER_DEADLINE_MS: Long = 5_000L
    /** 读完请求体的总时长预算：body 也不能被慢滴连接长期占着 worker 线程 */
    private const val BODY_DEADLINE_MS: Long = 10_000L
    private const val SOCKET_TIMEOUT_MS: Int = 30_000
    // HTTP 工作线程只做收发，工具在协议层自己的线程池里跑；这里开到 16 是因为协议层
    // 等工具结果时会占住一个 worker（future.get），8 个并发工具调用就能把 ping 一起排队。
    private const val WORKER_THREADS: Int = 16

    /** 同时打开的连接上限；本机客户端只会有一条长连接，超出的直接断开，避免耗尽文件句柄 */
    private const val MAX_CONNECTIONS: Int = 24
    private const val HEX_CHARS: String = "0123456789abcdef"
    private const val TRANSPORT_STREAMABLE_HTTP: String = "STREAMABLE_HTTP"

    private val lock = Any()
    private val random = SecureRandom()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var workers: ExecutorService? = null

    @Volatile
    private var port: Int = 0

    @Volatile
    private var authToken: String? = null

    /** 在途连接数，用于 [MAX_CONNECTIONS] 限流 */
    private val inFlight = AtomicInteger(0)

    /** 进程内固定的会话 id，initialize 响应回带，后续请求不强制校验 */
    private val sessionId: String by lazy { "local-" + randomHex(8) }

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    internal val currentPort: Int
        get() = port

    /** 当前监听端点；未启动时端口为 0 */
    internal fun currentEndpoint(): String = "http://$BIND_ADDRESS:$port$MCP_PATH"

    /**
     * 幂等启动服务：已在跑就直接返回端点。
     *
     * @param context 调用方持有的 Context。传入后只做一次引用保存（applicationContext 写进
     *   CoolapkRuntime.appContext），供凭据读取、设备码生成使用；这里不碰 blob 提取等重活，
     *   避免在 UI 线程或主线程启动路径上做耗时操作。旧的无参调用保持可用。
     * @return http://127.0.0.1:<port>/mcp
     */
    fun ensureStarted(context: Context? = null): String {
        // 上下文先落下来：即便本次调用走的是「已在运行」的快速返回分支，也要记住
        context?.applicationContext?.let { app -> CoolapkRuntime.appContext = app }
        serverSocket?.let { if (!it.isClosed) return currentEndpoint() }

        // token 可能要读加密偏好（首次还要写盘），放在锁外做；它自己有一把锁，
        // 不该和 bind 抢同一把全局锁，否则冷启动时 UI 线程会被磁盘 IO 顶住。
        ensureToken()
        return synchronized(lock) {
            val current = serverSocket
            if (current != null && !current.isClosed) return@synchronized currentEndpoint()
            val socket = ServerSocket()
            try {
                socket.reuseAddress = true
                // 只绑回环地址，端口 0 表示交给系统分配
                socket.bind(InetSocketAddress(BIND_ADDRESS, 0))
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw IllegalStateException("本机 MCP 服务启动失败：${e.message}", e)
            }
            serverSocket = socket
            port = socket.localPort
            startAcceptLoop(socket)
            // 端口每次启动都会变，已经写进设置的内置条目要跟着更新
            syncRegisteredEntry()
            currentEndpoint()
        }
    }

    /** 停止服务；重复调用无副作用 */
    fun stop() {
        synchronized(lock) {
            val socket = serverSocket
            serverSocket = null
            port = 0
            runCatching { socket?.close() }
            workers?.let { pool -> runCatching { pool.shutdownNow() } }
            workers = null
        }
    }

    /** 内置服务器在 AiMcpSettings 里的配置项（含 Bearer 头）；内部会确保服务已启动 */
    fun serverEntry(): AiMcpServer {
        val url = runCatching { ensureStarted() }.getOrElse { "http://$BIND_ADDRESS:0$MCP_PATH" }
        val headers = runCatching { mapOf("Authorization" to "$AUTH_SCHEME ${ensureToken()}") }
            .getOrElse { emptyMap() }
        return AiMcpServer(
            id = BUILTIN_SERVER_ID,
            name = BUILTIN_SERVER_NAME,
            url = url,
            transport = TRANSPORT_STREAMABLE_HTTP,
            headers = headers,
        )
    }

    /**
     * 首次使用时把内置条目写进 AiMcpSettings；已存在时同步显示名、url 与 Authorization，
     * 不覆盖用户改过的开关、工具缓存与禁用列表。用户手动删掉后不再自动写回。
     * 显示名也一起刷新，是为了让老版本装过的「酷安（本机）」升级后自动变成新名字。
     */
    fun ensureRegistered() {
        // 启动失败时不要往设置里写 :0 端点：条目一旦写成 http://127.0.0.1:0/mcp 就永远连不上，
        // 而 registered_once 落盘后本进程不再重试，用户只能手动删掉重加。失败就留给下次。
        val started = runCatching { ensureStarted() }.isSuccess
        synchronized(lock) {
            val existing = runCatching { AiMcpSettings.list() }.getOrNull() ?: return@synchronized
            if (existing.any { it.id == BUILTIN_SERVER_ID }) {
                if (started) syncRegisteredEntry()
                return@synchronized
            }
            if (!started) return@synchronized
            if (registeredOnce()) return@synchronized
            runCatching {
                AiMcpSettings.add(serverEntry())
                markRegisteredOnce()
            }
        }
    }

    /** 内置条目是否已经存在于 MCP 服务器设置里 */
    internal fun isRegisteredInSettings(): Boolean =
        runCatching { AiMcpSettings.list().any { it.id == BUILTIN_SERVER_ID } }.getOrDefault(false)

    // ---------------------------------------------------------------- 启动 / 线程

    private fun startAcceptLoop(server: ServerSocket) {
        val thread = Thread({ acceptLoop(server) }, "local-mcp-accept")
        thread.isDaemon = true
        thread.start()
    }

    private fun acceptLoop(server: ServerSocket) {
        var backoffMillis = 20L
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: IOException) {
                // 关服务时 accept 会抛异常，这里正常退出；其它错误指数退避后继续，
                // 以前固定 sleep 20ms，在 fd 打满时会变成实打实的忙等。
                if (server.isClosed) return
                runCatching { Thread.sleep(backoffMillis) }
                backoffMillis = (backoffMillis * 2).coerceAtMost(1_000L)
                continue
            } catch (e: SecurityException) {
                // 回环地址也绑不了（被策略拦截）：把服务标记成不可用，下次 ensureStarted 重新绑定
                markDead(server)
                return
            }
            backoffMillis = 20L
            // 限流必须在这里做：放进 worker 会在无界队列里先堆起几千个连接再被拒，
            // 本机任意进程连着建 socket 就能把进程顶到 EMFILE。
            if (inFlight.incrementAndGet() > MAX_CONNECTIONS) {
                inFlight.decrementAndGet()
                closeQuietly(client)
                continue
            }
            try {
                workerPool().execute { handleConnection(client) }
            } catch (e: Exception) {
                inFlight.decrementAndGet()
                closeQuietly(client)
            }
        }
    }

    /** 把一个坏掉的监听套接字从状态里摘掉；下次 [ensureStarted] 会重新 bind 并更新设置里的端点 */
    private fun markDead(server: ServerSocket) {
        synchronized(lock) {
            if (serverSocket === server) {
                serverSocket = null
                port = 0
            }
        }
        runCatching { server.close() }
    }

    private fun workerPool(): ExecutorService = synchronized(lock) {
        val existing = workers
        if (existing != null && !existing.isShutdown) return@synchronized existing
        val factory = ThreadFactory { runnable ->
            Thread(runnable, "local-mcp-worker").apply { isDaemon = true }
        }
        Executors.newFixedThreadPool(WORKER_THREADS, factory).also { workers = it }
    }

    // ---------------------------------------------------------------- 单连接处理

    private fun handleConnection(client: Socket) {
        // 在途计数由 acceptLoop 管：超限的连接根本没进到这里，这里只负责跑完再减回去
        try {
            client.soTimeout = SOCKET_TIMEOUT_MS
            BufferedInputStream(client.getInputStream()).use { input ->
                BufferedOutputStream(client.getOutputStream()).use { output ->
                    serveOne(input, output)
                }
            }
        } catch (e: IOException) {
            // 连接层面的异常（超时、对端断开）没什么可做的，直接断开
        } catch (e: Exception) {
            runCatching { client.close() }
        } finally {
            inFlight.decrementAndGet()
            closeQuietly(client)
        }
    }

    private fun serveOne(input: InputStream, output: OutputStream) {
        val headerDeadline = System.currentTimeMillis() + HEADER_DEADLINE_MS
        val requestLine = try {
            readLine(input, headerDeadline)
        } catch (e: IOException) {
            writeResponse(output, 408, errorPayload(-32600, "请求行读取超时"))
            return
        } ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 3) {
            writeResponse(output, 400, errorPayload(-32600, "请求行不合法"))
            return
        }
        val method = parts[0].uppercase(Locale.ROOT)
        val path = parts[1].substringBefore('?')
        val headers = try {
            readHeaders(input, headerDeadline)
        } catch (e: IOException) {
            writeResponse(output, 408, errorPayload(-32600, "请求头读取超时"))
            return
        }

        // 鉴权必须在读请求体之前：以前先读完整个 body 才校验 Authorization，
        // 未鉴权的请求也能消耗读带宽与工具线程，等于给本机任意进程留了个便宜的放大器。
        if (!isAuthorized(headers["authorization"])) {
            writeResponse(
                output = output,
                status = 401,
                body = errorPayload(-32600, "鉴权失败"),
                extraHeaders = mapOf("WWW-Authenticate" to AUTH_SCHEME),
            )
            return
        }

        if (path != MCP_PATH) {
            writeResponse(output, 404, errorPayload(-32601, "未找到该路径：$path"))
            return
        }
        if (method != "POST") {
            writeResponse(output, 405, errorPayload(-32600, "只支持 POST"), mapOf("Allow" to "POST"))
            return
        }

        // 请求体长度必须显式声明：既防止分块无限流，也避免把「没写 Content-Length」当成空 body
        if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
            writeResponse(output, 501, errorPayload(-32600, "不支持分块传输，请带 Content-Length"))
            return
        }
        val contentLength = headers["content-length"]?.trim()?.toIntOrNull()
        if (contentLength == null || contentLength < 0) {
            writeResponse(output, 411, errorPayload(-32600, "缺少 Content-Length"))
            return
        }
        if (contentLength > MAX_BODY_BYTES) {
            writeResponse(output, 413, errorPayload(-32600, "请求体过大"))
            return
        }
        val body = try {
            if (contentLength > 0) readBody(input, contentLength) else ""
        } catch (e: IOException) {
            writeResponse(output, 400, errorPayload(-32700, "请求体提前结束"))
            return
        }

        val result = LocalMcpProtocol.handle(body, sessionId)
        writeResponse(output, result.status, result.body, result.headers)
    }

    // ---------------------------------------------------------------- 鉴权

    private fun ensureToken(): String {
        authToken?.let { return it }
        synchronized(lock) {
            authToken?.let { return it }
            val prefs = localPrefs()
            val stored = prefs?.let { runCatching { AiSecureStore.getString(it, KEY_AUTH_TOKEN) }.getOrNull() }
            val value = stored?.takeIf { it.isNotBlank() } ?: randomHex(32).also { fresh ->
                if (prefs != null) runCatching { AiSecureStore.putString(prefs, KEY_AUTH_TOKEN, fresh) }
            }
            authToken = value
            return value
        }
    }

    private fun isAuthorized(header: String?): Boolean {
        val expected = authToken ?: return false
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val prefix = "$AUTH_SCHEME "
        if (!value.startsWith(prefix, ignoreCase = true)) return false
        val provided = value.substring(prefix.length).trim()
        if (provided.isEmpty()) return false
        return MessageDigest.isEqual(provided.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
    }

    // ---------------------------------------------------------------- 设置同步

    private fun syncRegisteredEntry() {
        runCatching {
            val entry = AiMcpSettings.list().firstOrNull { it.id == BUILTIN_SERVER_ID } ?: return@runCatching
            val url = currentEndpoint()
            val headers = entry.headers + ("Authorization" to "$AUTH_SCHEME ${ensureToken()}")
            val name = BUILTIN_SERVER_NAME
            if (entry.url != url || entry.headers != headers || entry.name != name) {
                AiMcpSettings.update(entry.copy(name = name, url = url, headers = headers))
            }
        }
    }

    private fun localPrefs(): SharedPreferences? =
        runCatching { aiContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()

    private fun registeredOnce(): Boolean =
        runCatching { localPrefs()?.getBoolean(KEY_REGISTERED_ONCE, false) == true }.getOrDefault(false)

    private fun markRegisteredOnce() {
        runCatching { localPrefs()?.edit()?.putBoolean(KEY_REGISTERED_ONCE, true)?.apply() }
    }

    // ---------------------------------------------------------------- HTTP 读写小工具

    /**
     * 读一行请求头。
     *
     * [deadline] 是这里的总时长预算：soTimeout 只管「单次 read」，攻击者每 29 秒丢一个字节
     * 就能一直占着这条连接不超时，所以每次 read 前都比对一次系统时间。
     */
    /** 超长单行头的占位标记：读满后把剩余字节排空到行尾，返回该标记，后续头照常解析 */
    private val LINE_OVERSIZED = "\u0000__oversized__"

    private fun readLine(input: InputStream, deadline: Long = Long.MAX_VALUE): String? {
        val buffer = ByteArrayOutputStream()
        if (System.currentTimeMillis() > deadline) throw IOException("请求头读取超时")
        var read = input.read()
        if (read == -1) return null
        var oversized = false
        while (read != -1) {
            if (System.currentTimeMillis() > deadline) {
                throw IOException("请求头读取超时")
            }
            if (read == '\n'.code) break
            if (read != '\r'.code) {
                if (buffer.size() < MAX_LINE_BYTES) buffer.write(read) else oversized = true
            }
            read = input.read()
        }
        if (oversized) return LINE_OVERSIZED
        return buffer.toString("UTF-8")
    }

    private fun readHeaders(input: InputStream, deadline: Long): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        var totalBytes = 0
        var count = 0
        while (true) {
            if (System.currentTimeMillis() > deadline || totalBytes > MAX_HEADER_BYTES) {
                throw IOException("请求头超出预算")
            }
            val line = readLine(input, deadline) ?: break
            totalBytes += line.length + 2
            if (line === LINE_OVERSIZED) {
                // 超长单行头丢弃：排空后继续解析后续头（含 Authorization），不再整段中断（P3-35）
                continue
            }
            if (line.isEmpty()) break
            if (++count > MAX_HEADERS) throw IOException("请求头数量超限")
            val index = line.indexOf(':')
            if (index <= 0) continue
            val name = line.substring(0, index).trim().lowercase(Locale.ROOT)
            headers[name] = line.substring(index + 1).trim()
        }
        return headers
    }

    /**
     * 读固定长度的请求体。
     *
     * 读不满就抛 [IOException]：以前会把半截 body 直接交给协议层，客户端看到的是
     * 「JSON 解析失败」这种误导性错误，实际是对端提前断开。整体还有 [BODY_DEADLINE_MS]
     * 时长预算，每次 read 前比对 deadline，慢滴连接超时即关连接。
     */
    private fun readBody(input: InputStream, length: Int): String {
        val data = ByteArray(length)
        val deadline = System.currentTimeMillis() + BODY_DEADLINE_MS
        var offset = 0
        while (offset < length) {
            if (System.currentTimeMillis() > deadline) {
                throw IOException("请求体读取超时")
            }
            val read = input.read(data, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        if (offset < length) throw IOException("请求体只读到 $offset/$length 字节")
        return String(data, 0, offset, Charsets.UTF_8)
    }

    private fun writeResponse(
        output: OutputStream,
        status: Int,
        body: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val bytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val head = StringBuilder()
        head.append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append(CRLF)
        head.append("Content-Type: ").append(LocalMcpProtocol.CONTENT_TYPE_JSON).append(CRLF)
        head.append("Content-Length: ").append(bytes.size).append(CRLF)
        head.append("Connection: close").append(CRLF)
        extraHeaders.forEach { (name, value) -> head.append(name).append(": ").append(value).append(CRLF) }
        head.append(CRLF)
        output.write(head.toString().toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    private fun reasonPhrase(status: Int): String = when (status) {
        200 -> "OK"
        202 -> "Accepted"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        411 -> "Length Required"
        413 -> "Payload Too Large"
        501 -> "Not Implemented"
        else -> "Internal Server Error"
    }

    private fun errorPayload(code: Int, message: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", JsonNull)
        put("error", buildJsonObject {
            put("code", code)
            put("message", message)
        })
    }.toString()

    private fun randomHex(byteCount: Int): String {
        val data = ByteArray(byteCount)
        random.nextBytes(data)
        val builder = StringBuilder(byteCount * 2)
        for (byte in data) {
            val value = byte.toInt() and 0xFF
            builder.append(HEX_CHARS[value shr 4]).append(HEX_CHARS[value and 0x0F])
        }
        return builder.toString()
    }

    private fun closeQuietly(socket: Socket) {
        runCatching { socket.close() }
    }
}
