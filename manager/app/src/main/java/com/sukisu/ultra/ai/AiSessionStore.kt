package com.sukisu.ultra.ai

import androidx.core.content.edit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/** 用户重命名会话时允许的标题长度上限：列表与顶栏都是单行省略，过长没有阅读价值。 */
internal const val AI_SESSION_TITLE_MAX_LENGTH = 40

/**
 * 一个聊天会话：标题 + 轮次快照。
 *
 * 存 [AiTurn] 快照（role/content 以及 reasoning、usage、工具名、耗时、工具图片路径等元数据），
 * 便于重进会话时恢复展示；用户随文发送的图片/文件仍走附件旁路快照，不写进轮次 JSON。
 */
@Serializable
data class AiSession(
    val id: String,
    val title: String = "",
    val updatedAt: Long = 0L,
    val turns: List<AiTurn> = emptyList(),
    /** 本会话选择的 MCP 服务；null 表示默认全选全局启用的服务。 */
    val mcpServerIds: Set<String>? = null,
    /**
     * 标题是否由用户手动改过。
     *
     * 用户改名后，后台自动生成的标题不再回写覆盖；缺省 false 兼容旧数据（旧会话没有这个字段，
     * 反序列化时按 false 处理，仍走自动标题）。
     */
    val customTitle: Boolean = false,
    /**
     * 早期对话的压缩摘要（见 [AiContextCompression]）；空表示没有压缩过。
     * 旧数据没有这几个字段时按默认值处理：没有摘要、覆盖 0 条、指纹为空。
     */
    val contextSummary: String = "",
    /** 摘要覆盖的 [turns] 前缀条数。 */
    val contextSummaryTurns: Int = 0,
    /** 摘要覆盖的轮次前缀指纹；历史被编辑/删除后对不上，摘要自动作废。 */
    val contextSummaryFingerprint: String = "",
)

/** 会话列表用的轻量元数据：只够画列表和排序，不含轮次。 */
@Serializable
data class AiSessionMeta(
    val id: String,
    val title: String = "",
    val updatedAt: Long = 0L,
    val turnCount: Int = 0,
)

/**
 * 一条用户消息随附的图片/文件旁路快照（与落盘轮次按序号对齐）。
 *
 * [AiTurn] 不落附件（见 AiSettings.kt），进程重建后内存里的 `images`/`files` 会丢；
 * 这里把附件按会话单独存一份 JSON，重发（重新生成 / 编辑重发）时按轮次序号取回。
 * 读不到时调用方保持现状（纯文本重发），不崩。
 */
data class AiAttachmentGroup(
    val images: List<AiImage> = emptyList(),
    val files: List<AiFileAttachment> = emptyList(),
)

/**
 * 附件旁路快照的持久化结构（与 [AiAttachmentGroup] 一一对应）。
 *
 * 除了写 `ai_sessions/attachments/<id>.json`，备份归档也直接序列化这几个类型，
 * 恢复时再写回会话的附件文件——所以它们不能是 private，字段名就是归档格式的一部分。
 */
@Serializable
data class StoredAttachmentImage(val mimeType: String = "", val base64: String = "")

@Serializable
data class StoredAttachmentFile(
    val name: String = "",
    val mimeType: String = "",
    val base64: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
data class StoredAttachmentGroup(
    val images: List<StoredAttachmentImage> = emptyList(),
    val files: List<StoredAttachmentFile> = emptyList(),
)

@Serializable
data class StoredAttachmentSnapshot(val groups: List<StoredAttachmentGroup> = emptyList())

/**
 * 一次恢复写回的结果：写了几条、因上限丢了几条、删了几条。
 *
 * [dropped] 只算「被 1000 条上限挤掉」的；[failed] 是「写文件失败」的。两者分开是因为原因
 * 完全不同：前者是容量满了（再删点旧会话就能进），后者是磁盘写不进去（要用户腾空间）。
 * 混成一个数，文案只能挑一个原因说，总有一半是错的。
 *
 * [status] 说明这一趟到底跑没跑完：
 * - [Status.DONE]：正常跑完，上面的计数都作数；
 * - [Status.BUSY]：执行前发现有一轮正在生成，整趟没动（见 [AiChatActivity.isGenerating]）；
 * - [Status.STALLED]：队列超时或队列里抛了异常，**不保证一条都没写**，但没能在预期时间内完成。
 * 后两种都不是「归档坏了」，调用方要据此给一句「稍后再试」，而不是报「没有内容可恢复」。
 */
data class SessionRestoreResult(
    val written: Int,
    val dropped: Int = 0,
    val removed: Int = 0,
    val failed: Int = 0,
    val status: Status = Status.DONE,
) {
    enum class Status { DONE, BUSY, STALLED }
}

/**
 * 多会话存储。
 *
 * 存法：prefs 里一份**索引**（id / 标题 / 更新时间 / 轮次数），每个会话的轮次单独一个文件
 * （`filesDir/ai_sessions/<id>.json`）。早期版本把全部会话塞在 prefs 的一个 `sessions_json`
 * 字符串里，条数上限 100；改成索引 + 分文件之后：
 *
 * - 每轮回复结束只写**自己那一个文件**，不再把所有会话重新编码一遍；
 * - 会话弹窗只读索引，不为画 1000 个标题把所有轮次读进内存；
 * - 上限提到 [MAX_SESSIONS]（1000），旧数据在第一次读盘时迁移一次。
 *
 * 线程模型：
 * - 读路径（index/visible/titles/load）只碰内存索引 + 一个小的 LRU 会话缓存；
 * - 写路径先更新内存索引（调用方立刻能读到自己刚存的会话），再把落盘任务交给串行
 *   [ioScope]：**先写会话文件、再写索引**。顺序反过来的话，进程在两步之间被杀会留下
 *   「索引里有、文件不在」的死条目，会话就直接消失了。
 * - 恢复（[applyRestore]）也走同一个串行队列：它要整表替换，不能和正在进行的保存交错。
 */
object AiSessionStore {

    private const val PREFS = "ai_sessions"
    private const val KEY_INDEX = "index_json"
    private const val KEY_SESSIONS = "sessions_json"
    private const val KEY_ACTIVE = "active_session_id"
    private const val DIR = "ai_sessions"

    /** 上限。到顶之后按 last updated 淘汰最旧的一条。 */
    private const val MAX_SESSIONS = 1000

    /**
     * 单个会话保留的消息条数上限。
     *
     * 选 500 条的理由：正常多轮对话一轮 = 一条 user + 一条 assistant，500 条约等于 250 轮，
     * 早已超过主流模型的上下文窗口；继续堆旧消息只会让会话 JSON 无限变大、重进会话时解析更慢，
     * 却喂不进模型（模型侧另有 maxHistoryTurns / maxHistoryChars 截断）。取 500 而不是更保守的
     * 200，是给长文档、长排查对话留余量，避免正常使用被提前裁断。
     *
     * 裁剪只动落盘历史：首条 system 系统提示始终保留（它决定模型人格与工具许可），其余从最旧
     * 开始丢、留最新的；被裁掉的只是更早的历史上下文，最近对话不受影响。
     */
    const val MAX_TURNS_PER_SESSION = 500

    /** 只缓存最近碰过的几个会话：列表靠索引，轮次按需读。 */
    private const val CACHE_SESSIONS = 16

    /** 附件旁路快照目录（位于 filesDir，随会话数据一起清理）。 */
    private const val ATTACH_DIR = "attachments"

    /**
     * 单会话附件快照总大小上限（base64 字节）。
     *
     * 图片 5×4MB、文件 5×10MB 是发送侧上限；旁路快照不应该把 filesDir 撑爆，
     * 超过就整体降级为不落盘（重发时按纯文本处理），而不是写半截大文件。
     */
    private const val MAX_ATTACHMENT_SNAPSHOT_BYTES = 24L * 1024 * 1024

    /**
     * 等恢复队列的上限。
     *
     * 恢复本身是「写 N 个文件 + 写一次索引」，1000 条也就几十毫秒；要等这么久说明队列被堵住了
     * （后台写盘卡死、线程被占），再等下去只会让界面一直转圈。超时按「没跑完」报，用户重试即可。
     */
    private const val RESTORE_TIMEOUT_MS = 30_000L

    /** 单测可调短超时（默认与生产一致 30s），只应在测试里改并复位。 */
    @Volatile
    internal var restoreTimeoutMsForTest: Long = RESTORE_TIMEOUT_MS

    /**
     * 单测用：清空进程内缓存/索引/代数，让下一个测试从给定 fake prefs + filesDir 重新加载。
     * 不碰串行队列；测试在调用前应确保上一轮队列已落完。
     */
    internal fun resetForTest() {
        synchronized(lock) {
            liveIndex = null
            persistedIndex = mutableListOf()
            persistedReady = false
            cache.clear()
            restoreGeneration = 0
            restoreEpoch = 0
            restoreTimeoutMsForTest = RESTORE_TIMEOUT_MS
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 只用来跑落盘任务，不参与任何业务调度。 */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 串行落盘队列。不能用 CONFLATED：两次保存是两条不同的会话，丢掉一条就是丢消息。 */
    private val queue = Channel<Op>(Channel.UNLIMITED)

    /** 保护 [liveIndex] / [persistedIndex] / [cache]。 */
    private val lock = Any()

    /**
     * 按会话分片的写锁：同一会话的「读最新快照 → 改字段 → 写回」在同一把锁里串行完成，
     * 不同会话互不阻塞。没有这把锁时，两路并发写同一会话会各自拿旧快照整条覆盖，
     * 后写的一路把对方刚改的标题 / MCP 勾选 / 轮次盖掉（见审查 P2-01）。
     */
    private val sessionLocks = ConcurrentHashMap<String, Any>()

    private fun sessionLock(id: String): Any = sessionLocks.getOrPut(id) { Any() }

    /** 读路径看到的索引：包含刚 save 还没落盘的那些。 */
    private var liveIndex: List<AiSessionMeta>? = null

    /** 已经写进索引文件的那些；只有 IO 线程改它。 */
    private var persistedIndex: MutableList<AiSessionMeta> = mutableListOf()
    private var persistedReady = false

    /**
     * 恢复代数：每跑一次恢复 +1。
     *
     * 写入操作带着发起时的代数，执行时比一下：小于当前值说明它是「恢复之前就排队」的旧快照，
     * 不能覆盖恢复结果（见 [Op.Put]）。
     */
    private var restoreGeneration = 0

    /**
     * 恢复版本号：每次恢复写回完成后 +1（只有真正动过会话表才加）。
     *
     * [restoreGeneration] 是给落盘队列挡旧快照用的；这个是给**活着的界面**看的：
     * 聊天页的 ViewModel 挂在 Activity 上，备份恢复在别的页面完成后它还留着恢复前的
     * 消息快照，回到聊天页时比对一下 [restoreEpoch] 就知道要按新会话表重载。
     */
    private var restoreEpoch = 0

    /** 最近读/写过的会话；按访问顺序淘汰。 */
    private val cache = object : LinkedHashMap<String, AiSession>(CACHE_SESSIONS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AiSession>?): Boolean =
            size > CACHE_SESSIONS
    }

    /**
     * [generation] 是发起这次写入时 [restoreGeneration] 的值。
     *
     * 恢复（尤其覆盖）会把整张表换掉；一次「恢复开始前就发起的保存」如果在恢复之后才轮到执行，
     * 它写回去的是恢复前的半截快照，会把刚恢复出来的会话盖掉。执行时比一下代数就知道该不该写。
     * 这一招只挡「恢复期间已经排队的那些」——恢复之后才发起的保存代数更新，照常落盘。
     */
    private sealed interface Op {
        val generation: Int

        data class Put(val session: AiSession, override val generation: Int) : Op
        data class Delete(val id: String, override val generation: Int) : Op
        /** 清空全部会话：写空索引并删除目录里的会话文件与附件快照。 */
        data class DeleteAll(override val generation: Int) : Op
        /** 附件旁路快照随会话一起走串行队列，避免与会话文件写入交错。 */
        data class PutAttachments(
            val sessionId: String,
            val groups: List<StoredAttachmentGroup>,
            override val generation: Int,
        ) : Op
        /** 只清附件旁路快照，不动会话正文（清空聊天记录时配套使用）。 */
        data class DeleteAttachments(
            val sessionId: String,
            override val generation: Int,
        ) : Op
        data class Restore(
            val incoming: List<AiSession>,
            val replace: Boolean,
            val attachments: Map<String, StoredAttachmentSnapshot>,
            val done: CompletableDeferred<SessionRestoreResult>,
        ) : Op {
            override val generation: Int get() = 0
        }
        /** 单测栅栏：前面的写/恢复都处理完才 complete，保证测试切换环境前队列已空。 */
        data class Barrier(val done: CompletableDeferred<Unit>) : Op {
            override val generation: Int get() = 0
        }
    }

    init {
        // 单消费者串行落盘：迁移 → 之后的所有写。迁移必须在任何 Put 之前跑完，
        // 否则会拿旧 blob 覆盖掉刚存进来的会话。
        ioScope.launch {
            runCatching { migrateIfNeeded() }
            for (op in queue) {
                runCatching { handle(op) }
            }
        }
    }

    /** 单测用栅栏：等串行队列把之前排队的写/恢复处理完（含 init 迁移）。 */
    internal suspend fun awaitIdleForTest() {
        val done = CompletableDeferred<Unit>()
        queue.trySend(Op.Barrier(done))
        withTimeout(15_000L) { done.await() }
    }

    private fun prefs() = aiContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    private fun dir(): File = File(aiContext.filesDir, DIR).also { it.mkdirs() }

    // ------------------------------------------------------------------ 读

    /** 必须持锁调用：缓存命中直接返回，未命中才读盘并把元数据接上。 */
    private fun liveLocked(): List<AiSessionMeta> {
        liveIndex?.let { return it }
        val base = if (prefs().contains(KEY_INDEX)) {
            val raw = prefs().getString(KEY_INDEX, null)
            val decoded = runCatching { json.decodeFromString<List<AiSessionMeta>>(raw.orEmpty()) }.getOrNull()
            if (decoded != null) {
                decoded
            } else {
                // 索引 JSON 损坏：尝试从磁盘上还在的会话文件重建一份，避免条目整体消失。
                Log.w("AiSessionStore", "Session index unreadable; rebuilding from session files.")
                rebuildIndexFromFiles()
            }
        } else {
            // 迁移还没跑完：直接读旧 blob 的元数据。首读成本与旧版本一致，之后就走索引了。
            emptyList()
        }
        // 上次迁移有会话没写成文件时会故意留着旧 blob（见 migrateIfNeeded）：那些会话既不在
        // 索引里、也没有自己的文件，读路径必须把它们补进列表，否则用户会以为记录丢了。
        val list = (base + pendingLegacyLocked(base)).sortedByDescending { it.updatedAt }
        liveIndex = list
        return list
    }

    /** 索引损坏时从会话文件重建元数据清单；损坏文件已被 [quarantineCorrupt] 隔离，这里只捡可读的。 */
    private fun rebuildIndexFromFiles(): List<AiSessionMeta> {
        val dir = dir()
        val files = dir.listFiles { f ->
            f.isFile && f.name.endsWith(".json") &&
                !f.name.contains(".attachments.") && !f.name.contains(".corrupt-")
        } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching { json.decodeFromString<AiSession>(file.readText()) }
                .getOrNull()
                ?.takeIf { it.id.isNotBlank() }
                ?.let { metaOf(it) }
        }.sortedByDescending { it.updatedAt }
    }

    /** 必须持锁调用：旧 blob 里还没迁移完的那几条（索引里已有同 id 的以索引为准）。 */
    private fun pendingLegacyLocked(base: List<AiSessionMeta>): List<AiSessionMeta> {
        if (!prefs().contains(KEY_SESSIONS)) return emptyList()
        val known = base.mapTo(mutableSetOf()) { it.id }
        return decodeLegacy(prefs().getString(KEY_SESSIONS, null))
            .filter { it.id.isNotBlank() && it.id !in known }
            .map { metaOf(it) }
    }

    fun index(): List<AiSessionMeta> = synchronized(lock) { liveLocked() }

    /** 会话名列表：新会话编号要用，读索引就够，不必把轮次全读出来。 */
    fun titles(): List<String> = index().map { it.title }

    /**
     * 全部会话（含轮次）。只给备份用：1000 条会逐个读文件，不要在 UI 线程上调。
     *
     * 迁移没完成时索引会缺几条，`load()` 对没有文件的那几条会回落到旧 blob（见 [load]），
     * 所以这里不必再按 `KEY_INDEX` 分叉。
     */
    fun list(): List<AiSession> = index().mapNotNull { meta -> load(meta.id) }

    fun load(id: String): AiSession? {
        val cached = cachedListed(id)
        if (cached != null) return cached
        val session = readFromDisk(id) ?: legacySession(id) ?: return null
        synchronized(lock) { cache[id] = session }
        return session
    }

    /**
     * 异步读会话：缓存命中直接返回；未命中把磁盘读 + JSON 解码放到 [Dispatchers.IO]，
     * 避免主线程在长历史 / 缓存未命中时做文件 IO 与大 JSON 解析（见审查 P2-7）。
     * 回到调用线程后结果一次性回填缓存；代数闸门由 ViewModel 在调用前后自行校验。
     */
    suspend fun loadAsync(id: String): AiSession? = withContext(Dispatchers.IO) {
        val cached = cachedListed(id)
        if (cached != null) return@withContext cached
        val session = readFromDisk(id) ?: legacySession(id) ?: return@withContext null
        synchronized(lock) { cache[id] = session }
        session
    }

    /** 缓存命中且该会话仍在索引里；已被删除/淘汰的条目从缓存清掉。 */
    private fun cachedListed(id: String): AiSession? {
        val cached = synchronized(lock) { cache[id] } ?: return null
        val stillListed = synchronized(lock) { liveIndex?.any { it.id == id } }
        if (stillListed != false) return cached
        synchronized(lock) { cache.remove(id) }
        return null
    }

    /**
     * 读单会话文件；解码失败时把损坏文件改名隔离（保留数据不删），再回落到旧 blob。
     *
     * 文件被写一半杀掉、外部改动或字段不兼容都会让反序列化异常；旧写法直接返回 null，
     * 条目从列表消失且没有恢复途径。改名 `.corrupt-<时间戳>` 后文件仍在磁盘上，
     * 下次启动不会重复解析失败，用户也能从备份/隔离文件里找回。
     */
    private fun readFromDisk(id: String): AiSession? {
        val file = File(dir(), fileNameFor(id))
        if (!file.isFile) return null
        val session = runCatching { json.decodeFromString<AiSession>(file.readText()) }.getOrNull()
        if (session == null) quarantineCorrupt(file)
        return session
    }

    /** 损坏文件改名隔离：保留原始内容，仅追加 `.corrupt-<时间戳>` 后缀，不删除。 */
    private fun quarantineCorrupt(file: File) {
        runCatching {
            val stamp = System.currentTimeMillis().toString()
            val target = File(file.parentFile, file.nameWithoutExtension + ".corrupt-$stamp.json")
            if (file.renameTo(target)) {
                Log.w("AiSessionStore", "Quarantined corrupt session file: ${file.name} -> ${target.name}")
            }
        }
    }

    /** 迁移失败留下的旧 blob 里的某一条：那条会话的文件还没写出来，只能从这里读。 */
    private fun legacySession(id: String): AiSession? {
        if (!prefs().contains(KEY_SESSIONS)) return null
        return decodeLegacy(prefs().getString(KEY_SESSIONS, null)).firstOrNull { it.id == id }
    }

    /** 弹窗里要展示的会话，过滤规则见 [visibleSessions]。只带标题，轮次在切过去时再读。 */
    fun visible(activeId: String): List<AiSession> = synchronized(lock) {
        liveLocked()
            .filter { it.turnCount > 0 || it.id == activeId }
            .map { AiSession(id = it.id, title = it.title, updatedAt = it.updatedAt) }
    }

    fun create(title: String = ""): AiSession = AiSession(
        id = "s_" + System.currentTimeMillis().toString(36) + "_" + (1000..9999).random(),
        title = title,
        updatedAt = System.currentTimeMillis(),
    )

    /** 每次恢复写回都会递增；聊天页在回到前台时比对它，变化了就按新的会话表重载界面。 */
    fun restoreEpoch(): Int = synchronized(lock) { restoreEpoch }

    /**
     * 当前写入代数。调用方在发起后台写任务前取一次，写回时作为 expectedGeneration 传回：
     * 期间如果发生过清空全部会话 / 备份恢复，代数已经增加，旧任务会被拒绝，
     * 不能把清空前的会话快照重新写回来。
     */
    fun writeGeneration(): Int = synchronized(lock) { restoreGeneration }

    fun activeId(): String = prefs().getString(KEY_ACTIVE, "").orEmpty()

    fun setActiveId(id: String) {
        prefs().edit().putString(KEY_ACTIVE, id).apply()
    }

    // ------------------------------------------------------------------ 写

    fun save(session: AiSession) {
        saveChecked(session, expectedGeneration = null)
    }

    /**
     * 保存会话；传了 [expectedGeneration] 时，若发起后发生过清空/恢复则放弃本次写入并返回 false。
     * 代数检查与 liveIndex/cache 更新在同一把锁里，不会在检查通过后又被清空插队。
     */
    private fun saveChecked(session: AiSession, expectedGeneration: Int?): Boolean {
        // 先在入口裁好轮次：后面的内存缓存、队列里的 Put 都用这份裁剪后的快照，
        // 保证落盘文件与内存一致（见 [capTurns]）。
        val capped = session.copy(turns = capTurns(session.turns))
        val evicted: List<String>
        val generation: Int
        synchronized(lock) {
            if (expectedGeneration != null && restoreGeneration != expectedGeneration) return false
            val current = liveLocked()
            val next = (current.filterNot { it.id == capped.id } + metaOf(capped))
                .sortedByDescending { it.updatedAt }
                .take(MAX_SESSIONS)
            val kept = next.mapTo(mutableSetOf()) { it.id }
            liveIndex = next
            cache[capped.id] = capped
            evicted = current.mapNotNull { if (it.id !in kept) it.id else null }
            // 被挤掉的会话同时从缓存里清掉：留着它，`load()` 还能把已经删掉的会话交出去。
            evicted.forEach { cache.remove(it) }
            generation = restoreGeneration
        }
        // 先删被上限挤掉的，再写新的：反过来的话新一轮 Put 会把它们又写回索引。
        evicted.forEach { queue.trySend(Op.Delete(it, generation)) }
        queue.trySend(Op.Put(capped, generation))
        return true
    }

    fun delete(id: String) {
        val generation = synchronized(lock) {
            liveIndex = liveLocked().filterNot { it.id == id }
            cache.remove(id)
            restoreGeneration
        }
        queue.trySend(Op.Delete(id, generation))
        if (activeId() == id) {
            prefs().edit().remove(KEY_ACTIVE).apply()
        }
    }

    /**
     * 清空全部会话：索引、当前会话 id、会话文件与附件快照一起清掉。
     *
     * 递增 [restoreGeneration] 让清空之前已经排进落盘队列、还没执行的旧写入失效，
     * 否则刚删完的会话可能被队列里迟到的 Put 重新写回磁盘和索引。
     * 旧版迁移遗留的 blob（[KEY_SESSIONS]）也一并删除，避免下次读取时被 [pendingLegacyLocked] 补回列表。
     */
    fun deleteAll() {
        val generation = synchronized(lock) {
            liveIndex = emptyList()
            cache.clear()
            restoreGeneration++
            restoreGeneration
        }
        prefs().edit().remove(KEY_ACTIVE).remove(KEY_SESSIONS).apply()
        queue.trySend(Op.DeleteAll(generation))
    }

    /**
     * 基于最新快照原子更新一个会话。
     *
     * 调用方只提供自己负责字段的改动 [transform]；读最新快照、套用改动、写回在同一会话的
     * 分片锁内完成。两路并发写同一会话时，后写的一方从更新后的快照出发，不会把对方刚改的
     * 标题 / MCP 勾选 / 轮次用旧快照盖掉。[transform] 返回 null 表示放弃这次更新（不写盘）。
     *
     * 会话不存在时先按空快照建一条再套用；[transform] 不应抛异常，调用方自己兜底。
     *
     * @return 写回后的快照；放弃更新时返回 null。
     */
    fun updateSession(
        id: String,
        expectedGeneration: Int? = null,
        transform: (AiSession) -> AiSession?,
    ): AiSession? {
        if (id.isBlank()) return null
        if (expectedGeneration != null && writeGeneration() != expectedGeneration) return null
        synchronized(sessionLock(id)) {
            val current = load(id) ?: AiSession(id = id, updatedAt = System.currentTimeMillis())
            val next = transform(current) ?: return null
            if (!saveChecked(next, expectedGeneration)) return null
            return next
        }
    }

    /**
     * 清空一个会话的轮次与附件快照，保留标题 / MCP 勾选 / 手动改名标记等元数据。
     *
     * 用于聊天页「清空聊天记录」：只清内存而不落盘会导致切会话 / 进程重建后旧记录回潮，且下一次
     * 请求仍把旧上下文喂给模型。这里把空轮次快照落盘、附件文件一并删除（附件 base64 不再
     * 占 filesDir），再走串行队列，不与正常落盘 / 恢复交错。
     */
    fun clearSession(id: String) {
        if (id.isBlank()) return
        synchronized(sessionLock(id)) {
            val current = load(id) ?: AiSession(id = id, updatedAt = System.currentTimeMillis())
            // 轮次清空后旧摘要也一并失效（它描述的正是被清掉的那段历史）。
            val emptied = current.copy(
                turns = emptyList(),
                contextSummary = "",
                contextSummaryTurns = 0,
                contextSummaryFingerprint = "",
                updatedAt = System.currentTimeMillis(),
            )
            val generation = synchronized(lock) {
                val nextIndex = liveLocked().filterNot { it.id == id } + metaOf(emptied)
                liveIndex = nextIndex.sortedByDescending { it.updatedAt }
                cache[id] = emptied
                restoreGeneration
            }
            queue.trySend(Op.Put(emptied, generation))
            queue.trySend(Op.DeleteAttachments(id, generation))
        }
    }

    // ------------------------------------------------- 附件旁路快照

    private fun attachFileFor(sessionId: String): File =
        File(File(dir(), ATTACH_DIR), fileNameFor(sessionId) + ".attachments.json")

    /**
     * 保存会话的附件快照，与落盘轮次按序号对齐。
     *
     * 走串行 IO 队列：不与会话文件写入交错；tmp + rename 原子写。整体超大小上限时降级为
     * 不落盘（重发按纯文本处理），不写半截大文件。失败不影响会话历史本身。
     */
    fun saveAttachmentGroups(
        sessionId: String,
        groups: List<AiAttachmentGroup>,
        expectedGeneration: Int? = null,
    ) {
        if (sessionId.isBlank()) return
        if (expectedGeneration != null && writeGeneration() != expectedGeneration) return
        val totalBytes = groups.sumOf { group ->
            group.images.sumOf { it.base64.length } + group.files.sumOf { it.base64.length }
        }
        if (totalBytes > MAX_ATTACHMENT_SNAPSHOT_BYTES) {
            Log.w("AiSessionStore", "Attachment snapshot too large for session $sessionId; skipped.")
            return
        }
        val stored = groups.map { group ->
            StoredAttachmentGroup(
                images = group.images.map { StoredAttachmentImage(it.mimeType, it.base64) },
                files = group.files.map {
                    StoredAttachmentFile(it.name, it.mimeType, it.base64, it.sizeBytes)
                },
            )
        }
        val generation = synchronized(lock) {
            if (expectedGeneration != null && restoreGeneration != expectedGeneration) -1 else restoreGeneration
        }
        if (generation < 0) return
        queue.trySend(Op.PutAttachments(sessionId, stored, generation))
    }

    /** 读回附件快照；文件缺失/损坏时返回空列表，调用方保持现状（纯文本重发）不崩。 */
    fun loadAttachmentGroups(sessionId: String): List<AiAttachmentGroup> {
        if (sessionId.isBlank()) return emptyList()
        val snapshot = readAttachmentSnapshot(sessionId) ?: return emptyList()
        return snapshot.groups.map { group ->
            AiAttachmentGroup(
                images = group.images.map { AiImage(it.mimeType, it.base64) },
                files = group.files.map { AiFileAttachment(it.name, it.mimeType, it.base64, it.sizeBytes) },
            )
        }
    }

    /** 读附件快照的原始结构；没有文件或解码失败返回 null。 */
    private fun readAttachmentSnapshot(sessionId: String): StoredAttachmentSnapshot? {
        val file = attachFileFor(sessionId)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString<StoredAttachmentSnapshot>(file.readText())
        }.getOrNull()
    }

    /**
     * 备份导出用：所有仍存在会话的附件快照（只读索引里列出的会话，孤儿文件不算）。
     * 没有附件的会话不出现在结果里，归档不会多出一堆空对象。
     */
    fun exportAttachmentSnapshots(): Map<String, StoredAttachmentSnapshot> = buildMap {
        index().forEach { meta ->
            val snapshot = readAttachmentSnapshot(meta.id) ?: return@forEach
            if (snapshot.groups.isNotEmpty()) put(meta.id, snapshot)
        }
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

    /**
     * 恢复写回：一次把整批会话放进存储，并给出「写了几条 / 因上限丢了几条 / 删了几条」。
     *
     * [replace] = true 是覆盖：本机独有的会话会被删掉；false 是兼容：只把 [incoming] 里
     * 那些写进来（调用方已经按 id/时间挑过），其余本机会话原样保留。
     *
     * 走串行队列而不是直接写：恢复可能和正在收尾的一轮对话交错，两边同时改索引会丢条目。
     *
     * [attachments] 是归档里随会话一起带来的附件快照（会话 id → 快照）。只对本次真正写回的
     * 会话生效；归档没带某条会话的附件时，会删掉本机同 id 会话残留的附件文件。
     */
    suspend fun applyRestore(
        incoming: List<AiSession>,
        replace: Boolean,
        attachments: Map<String, StoredAttachmentSnapshot> = emptyMap(),
    ): SessionRestoreResult {
        val done = CompletableDeferred<SessionRestoreResult>()
        if (queue.trySend(Op.Restore(incoming, replace, attachments, done)).isFailure) {
            return SessionRestoreResult(written = 0, status = SessionRestoreResult.Status.STALLED)
        }
        return withContext(Dispatchers.IO) {
            try {
                // 超时兜底：队列里真卡住（写索引被堵、后台线程被占）时不能让恢复界面一直转圈。
                withTimeout(restoreTimeoutMsForTest) { done.await() }
            } catch (cancelled: CancellationException) {
                // withTimeout 抛的是 CancellationException 的子类；调用方自己取消要照原样抛出去，
                // 否则「用户点了取消」会被当成「恢复卡住了」。
                if (cancelled is TimeoutCancellationException) {
                    SessionRestoreResult(written = 0, status = SessionRestoreResult.Status.STALLED)
                } else {
                    throw cancelled
                }
            } catch (@Suppress("TooGenericExceptionCaught") error: Throwable) {
                // 队列里抛了异常（completeExceptionally）：不把 JDK 原文丢给用户，统一按"没跑完"处理。
                SessionRestoreResult(written = 0, status = SessionRestoreResult.Status.STALLED)
            }
        }
    }

    // ------------------------------------------------------------- IO 线程

    private fun migrateIfNeeded() {
        val hasIndex = prefs().contains(KEY_INDEX)
        if (hasIndex) {
            persistedIndex = decodeIndex(prefs().getString(KEY_INDEX, null)).toMutableList()
            persistedReady = true
            // 索引在、旧 blob 也在：上次迁移有会话没写成文件（见下面的 failed 分支），接着迁移。
            if (!prefs().contains(KEY_SESSIONS)) return
        }
        val raw = prefs().getString(KEY_SESSIONS, null)
        if (raw == null) {
            if (!hasIndex) writeIndex(emptyList())
            return
        }
        val legacy = runCatching { json.decodeFromString<List<AiSession>>(raw) }.getOrNull()
        if (legacy == null) {
            // 旧 blob 读不出来：**不写索引、也不删 blob**，读路径继续走 blob，下次启动再试。
            // （以前这里会把 persistedReady 置真，之后第一条 Put 用只含新会话的索引把旧数据永久挡住。）
            return
        }
        val merged = if (hasIndex) synchronized(lock) { persistedLocked().toMutableList() } else mutableListOf()
        val known = merged.mapTo(mutableSetOf()) { it.id }
        var failed = 0
        legacy.asSequence()
            .filter { it.id.isNotBlank() && it.id !in known }
            .distinctBy { it.id }
            .sortedByDescending { it.updatedAt }
            .take(MAX_SESSIONS)
            .forEach { legacy ->
                // 老 blob 里的会话同样按单会话上限裁一遍，避免迁移后把全量历史又落回盘上。
                val session = legacy.copy(turns = capTurns(legacy.turns))
                val file = File(dir(), fileNameFor(session.id))
                if (!file.isFile) {
                    val ok = runCatching {
                        writeSessionFile(file, json.encodeToString(session))
                    }.isSuccess
                    if (!ok) {
                        // 写不进去（磁盘满 / 目录不可写）：这一条**不能**只留在内存里，
                        // 也不能把 blob 删掉——它下次启动还要重试。计数留着决定删不删 blob。
                        failed++
                        return@forEach
                    }
                }
                merged += metaOf(session)
            }
        // 只写迁移出来的这批：迁移期间主线程 save() 的新会话会由后面的 Put 自己补进索引。
        writeIndex(merged.sortedByDescending { it.updatedAt }.take(MAX_SESSIONS))
        if (failed == 0) {
            // 全部落盘才敢删旧 blob。任何一条失败都留着：读路径会把没迁移过来的补进列表，
            // 下次启动再迁移一次；删掉就等于把那条会话永久丢了。
            prefs().edit().remove(KEY_SESSIONS).commit()
        }
    }

    private fun handle(op: Op) {
        when (op) {
            is Op.Put -> {
                // 恢复开始前就排队的旧快照不写：它会把刚恢复出来的会话盖回恢复前的样子。
                if (isStale(op.generation)) return
                // 入口虽已裁过，这里再兜底裁一次：队列里可能躺着改造前排队的旧全量快照。
                val session = op.session.copy(turns = capTurns(op.session.turns))
                writeSessionFile(File(dir(), fileNameFor(session.id)), json.encodeToString(session))
                val next = synchronized(lock) {
                    val index = persistedLocked()
                    index.removeAll { it.id == session.id }
                    index.add(0, metaOf(session))
                    index.sortByDescending { it.updatedAt }
                    while (index.size > MAX_SESSIONS) {
                        index.removeAt(index.lastIndex)
                    }
                    index.toList()
                }
                writeIndex(next)
            }

            is Op.Delete -> {
                if (isStale(op.generation)) return
                // 先写索引、再删文件：反过来在两步之间被杀，索引里会留着「有记录、没文件」的死条目。
                val next = synchronized(lock) {
                    val index = persistedLocked()
                    index.removeAll { it.id == op.id }
                    index.toList()
                }
                writeIndex(next)
                File(dir(), fileNameFor(op.id)).delete()
                // 会话删掉后附件快照一并清理，不留垃圾。
                runCatching { attachFileFor(op.id).delete() }
                synchronized(lock) { cache.remove(op.id) }
            }

            is Op.DeleteAll -> {
                if (isStale(op.generation)) return
                // 同样先写空索引、再清文件：中途被杀时索引已经指向空表，不会复活旧会话。
                writeIndex(emptyList())
                dir().listFiles()?.forEach { file ->
                    runCatching { if (file.isDirectory) file.deleteRecursively() else file.delete() }
                }
                synchronized(lock) { cache.clear() }
            }

            is Op.PutAttachments -> {
                if (isStale(op.generation)) return
                val snapshot = StoredAttachmentSnapshot(op.groups)
                writeSessionFile(attachFileFor(op.sessionId), json.encodeToString(snapshot))
                pruneOrphanAttachments()
            }

            is Op.DeleteAttachments -> {
                if (isStale(op.generation)) return
                runCatching { attachFileFor(op.sessionId).delete() }
                pruneOrphanAttachments()
            }

            // 队列里抛异常也要让等待方知道：completeExceptionally 会被 applyRestore 折成 STALLED，
            // 而不了结它就是一个永远不会有人敲的接力棒——恢复界面会一直转圈。
            is Op.Restore -> runCatching { restoreNow(op) }
                .onSuccess { result -> op.done.complete(result) }
                .onFailure { error -> op.done.completeExceptionally(error) }

            is Op.Barrier -> op.done.complete(Unit)
        }
    }

    /** 这次写入是不是「恢复之前就发起」的旧快照。 */
    private fun isStale(generation: Int): Boolean =
        synchronized(lock) { generation < restoreGeneration }

    private fun restoreNow(op: Op.Restore): SessionRestoreResult {
        // 闸门下沉到这里：`AiChatBackupSource` 入口已经查过一次，这次查的是「检查之后、排队期间
        // 才开始的那一轮」。生成中的一轮收尾时会整条写回；让它先结束，比"恢复了但少最后几条"好。
        //
        // 「是否在生成」与「恢复代数自增」必须放在同一把锁里：以前先查标志、再单独自增，
        // 窄窗内入队的 Put 带着旧代数，执行时被判 stale 丢弃，可能丢掉最后几条未落盘消息。
        val generating = synchronized(lock) {
            val running = AiChatActivity.isGenerating
            if (!running) restoreGeneration++
            running
        }
        if (generating) {
            return SessionRestoreResult(written = 0, status = SessionRestoreResult.Status.BUSY)
        }
        // 从这一刻起，任何「现在之前发起」的保存都不能再往盘上写——它们带的是旧快照。

        val current = synchronized(lock) { liveLocked().toList() }
        // 归档恢复进来的会话同样先按单会话上限裁轮次，写盘与索引都用这份裁剪后的快照。
        val incoming = op.incoming
            .filter { it.id.isNotBlank() }
            .sortedByDescending { it.updatedAt }
            .distinctBy { it.id }
            .map { it.copy(turns = capTurns(it.turns)) }

        val target = LinkedHashMap<String, AiSessionMeta>()
        if (!op.replace) current.forEach { target[it.id] = it }
        incoming.forEach { target[it.id] = metaOf(it) }
        val capped = target.values
            .sortedByDescending { it.updatedAt }
            .take(MAX_SESSIONS)
        val keptIds = capped.mapTo(mutableSetOf()) { it.id }

        val kept = incoming.filter { it.id in keptIds }
        // 真正的删除数 = 本机有、而恢复后不再有的会话。两种模式共用这一个口径：
        // 覆盖是「本机独有的全删」，兼容是「被 1000 上限挤掉的那些」——后者以前报 0，
        // 用户看到「删了 0 条」而磁盘上明明少了几条最旧的会话。
        val removed = current.count { it.id !in keptIds }

        // 先写会话文件、再写索引、最后删多余文件：任何一步之间被杀，索引都还指向存在的文件。
        // 反过来先删再写，中途失败就会留下「索引里有、文件不在」的死条目，会话直接消失。
        val failedIds = mutableSetOf<String>()
        kept.forEach { session ->
            val written = runCatching {
                writeSessionFile(File(dir(), fileNameFor(session.id)), json.encodeToString(session))
            }.isSuccess
            if (!written) {
                failedIds += session.id
                return@forEach
            }
            // 会话正文写成功才写附件；附件写失败不把会话从索引里拿掉（正文才是主数据）。
            runCatching {
                writeRestoredAttachments(
                    sessionId = session.id,
                    snapshot = op.attachments[session.id],
                    turnCount = session.turns.size,
                )
            }.onFailure { error ->
                Log.w("AiSessionStore", "Failed to restore attachments for ${session.id}", error)
            }
        }
        // 写失败的不能留在索引里：留着等于告诉界面「这条会话在」，点开却是空的。
        val finalMetas = capped.filterNot { it.id in failedIds }
        writeIndex(finalMetas)
        // 覆盖：本机独有的删掉；兼容：被上限挤掉的删掉。两种都只看最终留下的那一批——
        // 文件留在盘上但索引里没有，只会变成永远读不到、也删不掉的垃圾。
        current.forEach { meta ->
            if (meta.id !in keptIds) {
                File(dir(), fileNameFor(meta.id)).delete()
                // 被恢复删掉的会话，附件快照一并清理。
                runCatching { attachFileFor(meta.id).delete() }
            }
        }
        pruneOrphanAttachments()
        synchronized(lock) {
            liveIndex = finalMetas
            // 恢复之后缓存里可能躺着被删掉的会话（覆盖删掉的本机会话、被上限挤掉的）：
            // 只留最终还在索引里的那些，其余按需重读。
            cache.keys.toList().filter { it !in keptIds }.forEach { cache.remove(it) }
            // 通知活着的聊天页：内存里的会话快照已经过期，回到前台时按新表重载。
            restoreEpoch++
        }
        return SessionRestoreResult(
            written = kept.size - failedIds.size,
            dropped = incoming.size - kept.size,
            removed = removed,
            failed = failedIds.size,
        )
    }

    /**
     * 恢复时把归档带来的附件快照写回 `attachments/<id>.json`。
     *
     * - 归档里有：分组与轮次按序号对齐，只保留和最终落盘轮次一样多的**末尾**分组
     *   （轮次裁剪丢的是最旧的，附件分组要同步丢最旧的；也兜住旧数据里两边条数对不上的情况）；
     * - 归档里没有（老归档 / 这条会话本来就没附件）：删掉本机同 id 的旧附件文件。走到这里
     *   的会话正文刚被归档整条替换，旧的附件分组和新的轮次对不上号，留着只会把旧图配错消息。
     * 分组为空时同样删掉旧文件。
     */
    private fun writeRestoredAttachments(
        sessionId: String,
        snapshot: StoredAttachmentSnapshot?,
        turnCount: Int,
    ) {
        val file = attachFileFor(sessionId)
        if (snapshot == null) {
            runCatching { file.delete() }
            return
        }
        val groups = if (snapshot.groups.size > turnCount) {
            snapshot.groups.takeLast(turnCount)
        } else {
            snapshot.groups
        }
        if (groups.isEmpty()) {
            runCatching { file.delete() }
            return
        }
        writeSessionFile(file, json.encodeToString(StoredAttachmentSnapshot(groups)))
    }

    /** 必须持锁调用；第一次用时把索引文件读进来。 */
    private fun persistedLocked(): MutableList<AiSessionMeta> {
        if (!persistedReady) {
            persistedIndex = decodeIndex(prefs().getString(KEY_INDEX, null)).toMutableList()
            persistedReady = true
        }
        return persistedIndex
    }

    private fun writeIndex(list: List<AiSessionMeta>) {
        synchronized(lock) {
            persistedIndex = list.toMutableList()
            persistedReady = true
        }
        prefs().edit().putString(KEY_INDEX, json.encodeToString(list)).commit()
    }

    // ------------------------------------------------------------------ 杂项

    private fun decodeIndex(raw: String?): List<AiSessionMeta> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AiSessionMeta>>(raw) }
            .onFailure { Log.w("AiSessionStore", "Index JSON unreadable: ${it.message}") }
            .getOrDefault(emptyList())
            .sortedByDescending { it.updatedAt }
    }

    private fun decodeLegacy(raw: String?): List<AiSession> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<AiSession>>(raw) }
            .onFailure { Log.w("AiSessionStore", "Legacy blob unreadable: ${it.message}") }
            .getOrDefault(emptyList())
    }

    /**
     * 把单会话轮次裁到 [MAX_TURNS_PER_SESSION] 以内，裁剪结果随会话一起落盘（内存缓存与磁盘文件
     * 用的是同一份裁剪后的列表，避免「内存裁了、盘上还是全量」的不一致）。
     *
     * 首条若为 system（系统提示）整条保留；其余从最旧开始丢、留最新。当前落盘的轮次里并不存
     * system 消息（系统提示每次发送时按配置现算），这里保留 system 只是防御性写法，兼容老数据
     * 或将来可能写入的系统条目。
     */
    internal fun capTurns(turns: List<AiTurn>): List<AiTurn> {
        if (turns.size <= MAX_TURNS_PER_SESSION) return turns
        val first = turns.first()
        val head = if (first.role == "system") listOf(first) else emptyList()
        val rest = if (first.role == "system") turns.drop(1) else turns
        return head + rest.takeLast(MAX_TURNS_PER_SESSION - head.size)
    }

    private fun metaOf(session: AiSession) = AiSessionMeta(
        id = session.id,
        title = session.title,
        updatedAt = session.updatedAt,
        turnCount = session.turns.size,
    )

    /** 会话 id 来自归档（外部可写），落成文件名前必须收窄；认不出的用哈希兜底。 */
    internal fun fileNameFor(id: String): String =
        if (SAFE_ID.matches(id)) "$id.json" else sha256Hex(id) + ".json"

    internal fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** 清理索引里已不存在的会话留下的附件快照；只在 IO 串行队列里调用。 */
    private fun pruneOrphanAttachments() {
        val dir = File(dir(), ATTACH_DIR)
        if (!dir.isDirectory) return
        val expected = synchronized(lock) {
            persistedLocked().map { attachFileFor(it.id).name }.toSet()
        }
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in expected) runCatching { file.delete() }
        }
    }

    /**
     * 会话文件整写：先写同目录的 `.tmp`，再 rename 覆盖。
     *
     * 直接 `writeText` 时，如果进程在写一半被系统杀掉（低内存、用户强停），磁盘上会留下
     * 半截 JSON。下次启动解析这条会话失败，它就从列表里消失——对话记录是用户数据，
     * 不能接受这种窗口。rename 在同一文件系统内是原子的，读者要么看到旧文件、要么看到新文件。
     *
     * rename 失败（少见：目标被占用、文件系统不支持）时退回直接写，至少内容仍是完整的。
     */
    private fun writeSessionFile(file: File, text: String) {
        // 附件快照在子目录（ai_sessions/attachments/）里，父目录不先建出来小文件会写失败。
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(text)
            if (tmp.renameTo(file)) return
            file.writeText(text)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private val SAFE_ID = Regex("[A-Za-z0-9._-]{1,64}")
}
