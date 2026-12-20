package com.sukisu.ultra.ai

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArraySet

/**
 * 一个 MCP 服务器配置。
 *
 * [url] 是 Streamable HTTP 端点（只支持 https，本机调试允许 http://127.0.0.1 与
 * http://localhost）。[headers] 会附加到每个请求上，可用于 Bearer Token 等鉴权。
 */
/**
 * 存进配置里的 MCP 工具条目：只保留名字和描述，够详情页展示与开关用。
 */
@Serializable
data class AiMcpToolInfo(
    val name: String,
    val description: String = "",
    /**
     * 服务器在 tools/list 里声明的 `annotations.readOnlyHint`，null = 没声明。
     * 与 [AiMcpTool.readOnlyHint] 同义，写进配置后离线也能保住读写分级。
     * 旧配置没有这个字段，靠默认值兼容。
     */
    val readOnlyHint: Boolean? = null,
)

@Serializable
data class AiMcpServer(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    /**
     * 传输方式。客户端只实现 STREAMABLE_HTTP；stdio（命令行）与 legacy SSE 握手尚未实现，
     * 导入这类条目会被跳过并提示不支持。这里保留字段仅用于兼容旧配置读取。
     */
    val transport: String = "STREAMABLE_HTTP",
    val headers: Map<String, String> = emptyMap(),
    /** 上次成功拉取到的工具；离线打开详情页时先画这一份，联网后再刷新。 */
    val tools: List<AiMcpToolInfo> = emptyList(),
    /** 用户在详情页关掉的工具名：列表展示和实际调用都会跳过。 */
    val disabledTools: List<String> = emptyList(),
)

/**
 * MCP 服务器列表的持久化。
 *
 * 独立使用 `ai_mcp` 这个 SharedPreferences 文件，避免和主配置混在一起；
 * 序列化格式变化时也只影响这一份数据。
 */
object AiMcpSettings {

    private const val PREFS_NAME = "ai_mcp"
    private const val KEY_SERVERS = "servers"

    /**
     * 解不开的旧密文暂存键（明文存放，只作为恢复线索）。
     *
     * 换机恢复后 Keystore 密钥不会跟着备份过来，旧密文注定解不开；save() 覆盖新配置前
     * 先把原始密文抄到这里，避免证据被直接抹掉。
     */
    private const val KEY_SERVERS_RECOVERY_STASH = "servers_unreadable"

    /** 上一次 [list] 是否碰到「prefs 里有密文但解不开」。 */
    @Volatile
    private var undecryptable = false

    // 详情页改成宿主导航路由后，设置页列表不会再因为「关掉详情页」而重组，
    // 增删改与工具刷新只能靠这条订阅回灌；回调在改配置的那条线程上触发，订阅方自己切主线程。
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    // 读一次配置要过 prefs + Keystore 解密（几毫秒到几十毫秒）。列表页、详情页、每次
    // 开关工具都会调 list()，全都落在主线程会白吃帧预算；这里把解析结果缓存在内存里，
    // 写路径统一失效（save() 里刷新），读路径不再重复解密。
    @Volatile
    private var cache: List<AiMcpServer>? = null

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * 串行化配置的「读整表 → 改一项 → 写整表」。
     *
     * updateTools / update / add / remove 都是读出当前列表、改完再整表覆盖保存；聊天页刷新工具
     * 与设置页保存可能在不同线程同时发生，不串行的话后写的一方会用旧列表盖掉对方刚写入的工具清单。
     * JVM 的 synchronized 可重入，所以 updateTools 内再调 update/save 不会自锁。
     */
    private val writeLock = Any()

    private fun prefs() = aiContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 是否出现过「有密文但解不开」的情况（典型是换机恢复后 Keystore 密钥缺失）。 */
    fun isUndecryptable(): Boolean = undecryptable

    /** 读取全部服务器；数据损坏时返回空列表，不让设置页崩溃。 */
    fun list(): List<AiMcpServer> {
        // 命中所见即最新：本进程是唯一写者，save() 会同步刷新这份缓存。
        cache?.let { return it }
        val p = prefs()
        val stored = AiSecureStore.getString(p, KEY_SERVERS)
        if (stored == null) {
            // 有 key 却读不出来 = 密文解不开，不是「没有数据」。换机恢复后 Keystore 密钥
            // 不在，旧密文必然解不开；不能默默当空列表，否则下一次 save() 会把它覆盖掉。
            undecryptable = p.contains(KEY_SERVERS)
            return emptyList()
        }
        undecryptable = false
        val decoded = runCatching {
            json.decodeFromString<List<AiMcpServer>>(stored)
        }.getOrDefault(emptyList())
        val result = decoded.mapNotNull { server ->
            val id = server.id.trim()
            if (id.isEmpty()) null else server.copy(id = id)
        }
        cache = result
        return result
    }

    /**
     * 覆盖保存整个列表，按 id 去重（后出现的覆盖先出现的）。
     *
     * @return 落盘是否成功。成功后才刷新内存缓存与订阅回调；失败时保留旧缓存，
     *   避免进程内列表和磁盘不一致。返回值可被调用方忽略（备份恢复路径就是如此）。
     */
    fun save(servers: List<AiMcpServer>): Boolean {
        synchronized(writeLock) {
            val unique = LinkedHashMap<String, AiMcpServer>()
            servers.forEach { server ->
                val id = server.id.trim()
                if (id.isEmpty()) return@forEach
                unique[id] = server.copy(id = id)
            }
            val p = prefs()
            if (undecryptable) {
                // 换机恢复后 Keystore 密钥不随备份，旧密文注定解不开。先把原始密文抄到
                // servers_unreadable 留证，再写入用户的新配置；stash 不参与正常读取，
                // 也不会覆盖用户刚保存的列表，只是给后续恢复尝试留一份原始数据。
                p.getString(KEY_SERVERS, null)?.let { raw ->
                    p.edit().putString(KEY_SERVERS_RECOVERY_STASH, raw).apply()
                }
            }
            val next = unique.values.toList()
            // Keystore 不可用时硬失败会抛异常；这里收敛成"跳过本次落盘"，不能把设置页点崩。
            val stored = runCatching { AiSecureStore.putString(p, KEY_SERVERS, json.encodeToString(next)) }
            if (stored.isFailure) {
                Log.w("AiMcpSettings", "保存 MCP 服务器列表失败，保留旧缓存未刷新", stored.exceptionOrNull())
                return false
            }
            cache = next
            undecryptable = false
            listeners.forEach { runCatching { it() } }
            return true
        }
    }

    /** 新增服务器；同址条目已存在时并入（按 URL 去重，见 [mergeByUrl]），避免出现重复项。 */
    fun add(server: AiMcpServer) {
        synchronized(writeLock) {
            val normalized = server.copy(id = server.id.trim())
            save(mergeByUrl(list(), normalized))
        }
    }

    /**
     * 按地址并入已有条目：纯函数，便于单测。
     *
     * 列表里已有同一规范化 URL 的条目时并入该条目（保留原 id、本地工具清单与禁用名单），
     * 只更新用户新填的名称 / 地址 / 启用态 / 请求头；没有同址条目才追加。
     * 这样手动表单、加号弹层等各入口落库时都不会堆出同址重复条目。
     */
    internal fun mergeByUrl(
        current: List<AiMcpServer>,
        incoming: AiMcpServer,
    ): List<AiMcpServer> {
        val match = current.firstOrNull { sameEndpointUrl(it.url, incoming.url) }
            ?: return current + incoming
        val merged = match.copy(
            name = incoming.name.ifBlank { match.name },
            url = incoming.url,
            enabled = incoming.enabled,
            transport = incoming.transport,
            headers = incoming.headers,
        )
        return current.map { if (it.id == match.id) merged else it }
    }

    /** 两条地址是否同址：规范化后比较；规范化失败回退到 trim 后原值比较。 */
    private fun sameEndpointUrl(a: String, b: String): Boolean {
        val na = normalizeUrl(a) ?: return false
        val nb = normalizeUrl(b) ?: return false
        return na == nb
    }

    private fun normalizeUrl(raw: String): String? = runCatching {
        AiMcpClient.validUrl(raw).toString()
    }.getOrNull() ?: raw.trim().ifBlank { null }

    /** 按 id 更新服务器；找不到时追加。 */
    fun update(server: AiMcpServer) {
        synchronized(writeLock) {
            val normalized = server.copy(id = server.id.trim())
            val current = list()
            val next = if (current.any { it.id == normalized.id }) {
                current.map { if (it.id == normalized.id) normalized else it }
            } else {
                current + normalized
            }
            save(next)
        }
    }

    /** 只覆盖工具缓存，名称、地址和用户关掉的开关都保留（详情页刷新工具时用）。 */
    fun updateTools(id: String, tools: List<AiMcpToolInfo>) {
        synchronized(writeLock) {
            val current = list().firstOrNull { it.id == id.trim() } ?: return
            update(current.copy(tools = tools))
        }
    }

    /** 按 id 删除服务器。 */
    fun remove(id: String) {
        synchronized(writeLock) {
            save(list().filterNot { it.id == id.trim() })
        }
    }

    /** 订阅配置变更（增改删、启停、工具缓存刷新）；返回取消订阅的句柄。 */
    fun observe(listener: () -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }
}
