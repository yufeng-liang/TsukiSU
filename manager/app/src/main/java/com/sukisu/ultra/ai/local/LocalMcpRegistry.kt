package com.sukisu.ultra.ai.local

import com.sukisu.ultra.ai.local.tools.CoolapkAppDetailTool
import com.sukisu.ultra.ai.local.tools.CoolapkAuthorDigestTool
import com.sukisu.ultra.ai.local.tools.CoolapkAuthorTool
import com.sukisu.ultra.ai.local.tools.CoolapkBoardTool
import com.sukisu.ultra.ai.local.tools.CoolapkCaptchaTool
import com.sukisu.ultra.ai.local.tools.CoolapkDoctorTool
import com.sukisu.ultra.ai.local.tools.CoolapkFeedDetailTool
import com.sukisu.ultra.ai.local.tools.CoolapkGetUrlTool
import com.sukisu.ultra.ai.local.tools.CoolapkHomeTool
import com.sukisu.ultra.ai.local.tools.CoolapkLoginStatusTool
import com.sukisu.ultra.ai.local.tools.CoolapkNotifyTool
import com.sukisu.ultra.ai.local.tools.CoolapkReadImageTool
import com.sukisu.ultra.ai.local.tools.CoolapkSearchTool
import com.sukisu.ultra.ai.local.tools.CoolapkSecondhandTool
import com.sukisu.ultra.ai.local.tools.CoolapkSuggestTool
import com.sukisu.ultra.ai.local.tools.CoolapkTopicTool
import com.sukisu.ultra.ai.local.tools.CoolapkUserFeedsTool
import com.sukisu.ultra.ai.local.tools.CoolapkUserProfileTool

import kotlinx.serialization.json.JsonObject

/**
 * 本机（进程内）MCP 服务对外暴露的一个工具。
 *
 * 业务工具只要实现这个接口并登记到 [LocalMcpRegistry] 即可，不用改 HTTP 层与协议层。
 */
internal interface LocalMcpTool {
    /** 工具名，必须唯一，也是 tools/call 里的 name 字段 */
    val name: String

    /** 工具说明，直接作为 tools/list 的 description 下发 */
    val description: String

    /** JSON Schema 文本，tools/list 时解析成 inputSchema 对象 */
    val inputSchemaJson: String

    /** 执行工具；抛异常时协议层会转成 isError=true 的文本结果 */
    suspend fun call(arguments: JsonObject): LocalMcpToolResult

    /**
     * true 表示这是服务自检工具：只在设置页详情里展示，不通过 tools/list 下发给模型。
     *
     * 远程版把 echo / local_status 当运维端点，本来就不进模型工具表；本地内置后同样没必要
     * 让模型多背两份用不上的 schema，业务工具保持默认 false。
     */
    val internalOnly: Boolean get() = false
}

/**
 * 一张随工具结果返回的图片。
 *
 * 字段与 MCP 规范的 image content 一一对应：base64 序列化后就是 data 字段，mimeType 原样下发。
 */
internal data class LocalMcpImage(
    val mimeType: String,
    val base64: String,
)

/**
 * 工具执行结果：一段可读文本 + 若干图片。
 *
 * text 为空字符串时不写进 content 数组，只下发图片；图片列表为空时就是纯文本结果。
 */
internal data class LocalMcpToolResult(
    val text: String,
    val images: List<LocalMcpImage> = emptyList(),
    /** true 表示这次调用失败：内容仍是可读中文说明，但协议层会下发 isError=true */
    val isError: Boolean = false,
) {
    companion object {
        /** 纯文本结果的便捷构造，避免各处重复写 images 默认值 */
        fun of(text: String): LocalMcpToolResult = LocalMcpToolResult(text)

        /** 只带图片、不带文本的结果；名字不用 images，避免和同名属性在调用处混淆 */
        fun imageOnly(items: List<LocalMcpImage>): LocalMcpToolResult = LocalMcpToolResult("", items)

        /**
         * 失败结果：文本照旧给模型看，同时置 isError，让客户端能区分「执行失败」与「正常但内容为空」。
         * 工具内部捕获异常时应该用它，而不是 of()，否则协议层无法判断成败。
         */
        fun fail(text: String): LocalMcpToolResult =
            LocalMcpToolResult(text, isError = true)
    }
}

/**
 * 酷安工具的集中构造点。
 *
 * 18 个工具类的构造签名一旦变化，只需要改这里，不用动注册表与协议层。
 * HTTP 客户端全进程共用一个实例，懒创建，避免每次 tools/list 都新建连接池。
 */
internal object CoolapkToolFactory {
    @Volatile
    private var sharedClient: CoolapkHttpClient? = null

    private val clientLock = Any()

    /** 取共享的 HTTP 客户端；构造签名是唯一可能需要跟着 http-core 改的地方 */
    fun client(): CoolapkHttpClient = synchronized(clientLock) {
        sharedClient ?: CoolapkHttpClient().also { sharedClient = it }
    }

    /** 构造全部酷安工具，顺序即 tools/list 的下发顺序 */
    fun build(): List<LocalMcpTool> {
        val http = client()
        return listOf(
            CoolapkSearchTool(http),
            CoolapkFeedDetailTool(http),
            CoolapkUserProfileTool(http),
            CoolapkUserFeedsTool(http),
            CoolapkAuthorTool(http),
            CoolapkAuthorDigestTool(http),
            CoolapkHomeTool(http),
            CoolapkBoardTool(http),
            CoolapkSecondhandTool(http),
            CoolapkTopicTool(http),
            CoolapkAppDetailTool(http),
            CoolapkNotifyTool(http),
            CoolapkSuggestTool(http),
            CoolapkLoginStatusTool(http),
            CoolapkReadImageTool(http),
            CoolapkGetUrlTool(),
            // 收尾两个是运维工具：验证码入口与自检，摆在最后，不抢业务工具的位置
            CoolapkCaptchaTool(http),
            CoolapkDoctorTool(http),
        )
    }
}

/**
 * 工具注册表：所有可用工具的唯一来源。
 *
 * 自检工具（echo、local_status）随进程常驻；酷安工具首次被访问时才构造（懒加载），
 * 构造失败只记录原因、不抛给协议层，保证 tools/list 至少还能列出自检工具。
 */
/** 酷安工具构造失败后的冷却时间：这段时间内 tools/list 只列自检工具 */
private const val COOLAPK_LOAD_BACKOFF_MS = 3_000L

internal object LocalMcpRegistry {
    private val builtinTools: List<LocalMcpTool> = listOf(
        EchoTool(),
        LocalStatusTool(),
    )

    @Volatile
    private var coolapkTools: List<LocalMcpTool>? = null

    @Volatile
    private var coolapkLoadError: String? = null

    /** 构造失败后的最早重试时间点；0 表示不冷却 */
    @Volatile
    private var coolapkRetryAt: Long = 0L

    private val lock = Any()

    /**
     * 酷安工具懒加载。
     *
     * 关键点：构造失败时不写缓存。以前失败结果会被当成「已加载的空列表」永久缓存，
     * 于是一次瞬时失败（例如首次创建 HTTP 客户端时内存紧张）就让整个进程再也拿不到酷安工具。
     * 现在失败只记录原因并退避 [COOLAPK_LOAD_BACKOFF_MS] 毫秒，之后任何 tools/list 都会自动重试。
     */
    private fun coolapk(): List<LocalMcpTool> {
        coolapkTools?.let { return it }
        if (System.currentTimeMillis() < coolapkRetryAt) return emptyList()
        return synchronized(lock) {
            coolapkTools?.let { return@synchronized it }
            if (System.currentTimeMillis() < coolapkRetryAt) return@synchronized emptyList()
            runCatching { CoolapkToolFactory.build() }
                .onSuccess { loaded ->
                    coolapkLoadError = null
                    coolapkRetryAt = 0L
                    coolapkTools = loaded
                }
                .onFailure { error ->
                    coolapkLoadError = error.message ?: error.javaClass.simpleName
                    coolapkRetryAt = System.currentTimeMillis() + COOLAPK_LOAD_BACKOFF_MS
                }
                .getOrElse { emptyList() }
        }
    }

    /** 当前全部工具，顺序即 tools/list 的下发顺序 */
    fun all(): List<LocalMcpTool> = builtinTools + coolapk()

    /**
     * 对外（tools/list）暴露的工具：滤掉 [LocalMcpTool.internalOnly] 的自检工具。
     *
     * 只影响列表，不影响 tools/call：知道名字仍然能调 echo / local_status 排障。
     */
    fun exposed(): List<LocalMcpTool> {
        val list = all().filterNot { it.internalOnly }
        // 酷安工具懒加载失败时这里会是空列表，下发给客户端等于「这个服务器没有工具」，
        // 模型连失败原因都看不到。临时把 local_status 放出去，至少能自检查到原因。
        return list.ifEmpty { builtinTools.filter { it.name == "local_status" } }
    }

    /** 按名字查工具，tools/call 用 */
    fun find(name: String): LocalMcpTool? = all().firstOrNull { it.name == name }

    /** 酷安工具懒加载失败的原因，供 local_status 自检；未曾失败时为 null */
    fun coolapkLoadError(): String? = coolapkLoadError
}
