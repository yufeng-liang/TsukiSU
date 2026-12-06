package com.sukisu.ultra.ai

import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 一个聊天会话：标题 + 轮次快照。
 *
 * 存 [AiTurn] 快照（role/content 以及 reasoning、usage、工具名、耗时等元数据），
 * 便于重进会话时恢复展示；图片路径等纯运行时字段不持久化。
 */
@Serializable
data class AiSession(
    val id: String,
    val title: String = "",
    val updatedAt: Long = 0L,
    val turns: List<AiTurn> = emptyList(),
    /** 本会话选择的 MCP 服务；null 表示默认全选全局启用的服务。 */
    val mcpServerIds: Set<String>? = null,
)

/**
 * 多会话存储。
 *
 * 用 SharedPreferences 存一段 JSON（几十条会话的量级足够），不引 Room。
 * 会话列表整体读写，`save` 内部按 id 覆盖。
 *
 * 线程模型：
 * - 解码结果缓存在 `cached` 里，读路径（list/load/visible）只碰内存，不再每次全量解析；
 * - 写路径先改缓存，再把列表快照交给 `persistQueue`，由 `ioScope` 在 IO 线程做
 *   JSON 编码与 SharedPreferences 落盘，主线程不再承担编解码；
 * - 落盘任务串行且只保留最新一份快照（CONFLATED），保证「后写覆盖先写」，同时避免
 *   流式结束、切会话连续触发写时堆积一堆已过期的全量编码。
 */
object AiSessionStore {

    private const val PREFS = "ai_sessions"
    private const val KEY_SESSIONS = "sessions_json"
    private const val KEY_ACTIVE = "active_session_id"
    private const val MAX_SESSIONS = 100

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 只用来跑落盘任务，不参与任何业务调度。 */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 待落盘的会话列表快照。容量 1：连续写只保留最新一份，避免堆积过期的全量编码。 */
    private val persistQueue = Channel<List<AiSession>>(Channel.CONFLATED)

    /** 解码后的会话列表缓存；null 表示还没读过盘。读写都在 [lock] 保护下进行。 */
    private var cached: List<AiSession>? = null

    /** 保护 [cached]，并把「改缓存」与「取快照」做成一个原子操作。 */
    private val lock = Any()

    init {
        // 单消费者串行落盘：后提交的快照一定覆盖先提交的，编码与写盘都不在主线程。
        ioScope.launch {
            for (snapshot in persistQueue) {
                runCatching {
                    val encoded = json.encodeToString(snapshot)
                    prefs().edit().putString(KEY_SESSIONS, encoded).apply()
                }
            }
        }
    }

    private fun prefs() = aiContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    /** 必须持锁调用：缓存命中直接返回，未命中才解码一次并回填缓存。 */
    private fun loadAllLocked(): List<AiSession> {
        cached?.let { return it }
        val raw = prefs().getString(KEY_SESSIONS, null)
        val all = if (raw == null) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<AiSession>>(raw) }
                .getOrDefault(emptyList())
        }
        val sorted = all.sortedByDescending { it.updatedAt }
        cached = sorted
        return sorted
    }

    /** 把快照交给 IO 线程落盘；调用方（通常是主线程）立即返回。 */
    private fun schedulePersist(snapshot: List<AiSession>) {
        persistQueue.trySend(snapshot)
    }

    fun list(): List<AiSession> = synchronized(lock) { loadAllLocked() }

    fun save(session: AiSession) {
        val snapshot = synchronized(lock) {
            val all = loadAllLocked().filterNot { it.id == session.id }
                .plus(session)
                .sortedByDescending { it.updatedAt }
                .take(MAX_SESSIONS)
            cached = all
            all
        }
        schedulePersist(snapshot)
    }

    fun delete(id: String) {
        val snapshot = synchronized(lock) {
            val all = loadAllLocked().filterNot { it.id == id }
            cached = all
            all
        }
        schedulePersist(snapshot)
        if (activeId() == id) {
            prefs().edit().remove(KEY_ACTIVE).apply()
        }
    }

    fun load(id: String): AiSession? = list().firstOrNull { it.id == id }

    /** 弹窗里要展示的会话，过滤规则见 [visibleSessions]。 */
    fun visible(activeId: String): List<AiSession> = visibleSessions(list(), activeId)

    fun create(title: String = ""): AiSession = AiSession(
        id = "s_" + System.currentTimeMillis().toString(36) + "_" + (1000..9999).random(),
        title = title,
        updatedAt = System.currentTimeMillis(),
    )

    fun activeId(): String = prefs().getString(KEY_ACTIVE, "").orEmpty()

    fun setActiveId(id: String) {
        prefs().edit().putString(KEY_ACTIVE, id).apply()
    }

    /** 当前会话；没有就建一个并设为当前。 */
    fun ensureActive(): AiSession {
        val id = activeId()
        val existing = if (id.isNotEmpty()) load(id) else null
        if (existing != null) return existing
        val created = create()
        save(created)
        setActiveId(created.id)
        return created
    }
}
