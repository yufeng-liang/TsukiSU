package com.sukisu.ultra.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * 聊天草稿快照：每个会话一份，记录输入框文本、待发图片 / 文件、正在编辑的消息引用。
 *
 * 纯存储层，不碰 ViewModel 与界面；线程安全由内部锁保证。公开类型保持为
 * [AiImage] / [AiFileAttachment]，落盘时再映射成可序列化的内部结构。
 */
data class AiStoredDraft(
    val text: String = "",
    val images: List<AiImage> = emptyList(),
    val files: List<AiFileAttachment> = emptyList(),
    val editingMessageId: String? = null,
    val editingText: String = "",
    val updatedAt: Long = 0L,
) {
    /** 没有任何待发内容：落盘时会直接删除该会话的旧草稿文件。 */
    val isEmpty: Boolean
        get() = text.isBlank() &&
            images.isEmpty() &&
            files.isEmpty() &&
            editingMessageId.isNullOrBlank() &&
            editingText.isBlank()

    companion object {
        val EMPTY = AiStoredDraft()
    }
}

@Serializable
private data class StoredDraftImage(
    val mimeType: String = "",
    val base64: String = "",
)

@Serializable
private data class StoredDraftFile(
    val name: String = "",
    val mimeType: String = "",
    val base64: String = "",
    val sizeBytes: Long = 0L,
)

@Serializable
private data class StoredDraft(
    val text: String = "",
    val images: List<StoredDraftImage> = emptyList(),
    val files: List<StoredDraftFile> = emptyList(),
    val editingMessageId: String? = null,
    val editingText: String = "",
    val updatedAt: Long = 0L,
)

/**
 * 草稿持久化存储。
 *
 * - 每个会话一份 `*.json`，写临时文件后 rename / 替换，避免半截文件损坏已有草稿；
 * - 单会话大小超过 [MAX_DRAFT_BYTES] 时拒绝写入，已有文件保持不动；
 * - sessionId 经白名单清洗或 SHA-256 摘要哈希，杜绝 `../` 路径穿越；
 * - 所有读写走同一把锁，可被多个线程并发调用。
 */
class AiDraftStore(private val rootDir: File) {

    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    companion object {
        /** 单会话草稿大小上限（base64 口径，与会话附件快照一致）。 */
        const val MAX_DRAFT_BYTES = 24L * 1024 * 1024

        /** 集成时传入 filesDir 即可；不需要持有 Context，更不强制引用 Application。 */
        fun defaultRootDir(filesDir: File): File = File(filesDir, "ai_drafts")
    }

    /** 会话对应的草稿文件；sessionId 经过安全清洗，文件一定落在草稿目录内。 */
    fun draftFile(sessionId: String): File = synchronized(lock) {
        File(rootDir, "${safeName(sessionId)}.json")
    }

    /**
     * 保存草稿。
     *
     * - sessionId 空白：不创建文件，返回 false；
     * - 草稿为空：删除该会话旧文件并返回 true（清空输入框 / 取消编辑后不留残稿）；
     * - 超过 [MAX_DRAFT_BYTES]：不写盘、保留已有文件，返回 false；
     * - 正常写入：临时文件 + rename 原子替换。
     */
    fun save(sessionId: String, draft: AiStoredDraft): Boolean {
        if (sessionId.isBlank()) return false
        synchronized(lock) {
            if (draft.isEmpty) {
                draftFile(sessionId).delete()
                return true
            }
            if (estimateBytes(draft) > MAX_DRAFT_BYTES) return false
            rootDir.mkdirs()
            val file = draftFile(sessionId)
            val tmp = File(rootDir, file.name + ".tmp")
            try {
                val payload = json.encodeToString(toStored(draft))
                tmp.writeText(payload)
                if (!tmp.renameTo(file)) file.writeText(payload)
                return true
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    /** 读取草稿；缺文件、坏 JSON、非法 sessionId 一律返回 null，调用方按空草稿处理。 */
    fun load(sessionId: String): AiStoredDraft? {
        if (sessionId.isBlank()) return null
        synchronized(lock) {
            val file = draftFile(sessionId)
            if (!file.isFile) return null
            return runCatching {
                fromStored(json.decodeFromString<StoredDraft>(file.readText()))
            }.getOrNull()
        }
    }

    /** 删除单会话草稿；空白 sessionId 直接忽略。 */
    fun clear(sessionId: String) {
        if (sessionId.isBlank()) return
        synchronized(lock) { draftFile(sessionId).delete() }
    }

    /** 清空草稿目录内全部 `*.json`，不碰目录外任何文件。 */
    fun clearAll() {
        synchronized(lock) {
            rootDir.listFiles()?.forEach { candidate ->
                if (candidate.isFile && candidate.name.endsWith(".json")) candidate.delete()
            }
        }
    }

    private fun estimateBytes(draft: AiStoredDraft): Long =
        draft.text.toByteArray(Charsets.UTF_8).size.toLong() +
            draft.images.sumOf { it.base64.length.toLong() } +
            draft.files.sumOf { it.base64.length.toLong() }

    private fun safeName(sessionId: String): String {
        val cleaned = sessionId.trim()
        if (cleaned.isEmpty()) return "empty"
        // 只允许安全字符：字母数字、点、下划线、短横；其余整体摘要成 64 位十六进制，
        // 避免把目录分隔符 / 相对路径写进文件名。
        if (cleaned.matches(Regex("[A-Za-z0-9._-]{1,64}"))) return cleaned
        val digest = MessageDigest.getInstance("SHA-256").digest(cleaned.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun toStored(draft: AiStoredDraft): StoredDraft = StoredDraft(
        text = draft.text,
        images = draft.images.map { StoredDraftImage(it.mimeType, it.base64) },
        files = draft.files.map { StoredDraftFile(it.name, it.mimeType, it.base64, it.sizeBytes) },
        editingMessageId = draft.editingMessageId,
        editingText = draft.editingText,
        updatedAt = draft.updatedAt,
    )

    private fun fromStored(stored: StoredDraft): AiStoredDraft = AiStoredDraft(
        text = stored.text,
        images = stored.images.map { AiImage(it.mimeType, it.base64) },
        files = stored.files.map { AiFileAttachment(it.name, it.mimeType, it.base64, it.sizeBytes) },
        editingMessageId = stored.editingMessageId,
        editingText = stored.editingText,
        updatedAt = stored.updatedAt,
    )
}

/**
 * 进程内单例工厂：传入 filesDir 即懒构造；不强制引用 Application / Context。
 * 测试可用 [resetForTest] 清空单例，避免用例间串状态。
 */
object AiDraftStoreHolder {
    @Volatile
    private var store: AiDraftStore? = null

    fun get(filesDir: File): AiDraftStore =
        store ?: synchronized(this) {
            store ?: AiDraftStore(AiDraftStore.defaultRootDir(filesDir)).also { store = it }
        }

    fun resetForTest() = synchronized(this) { store = null }
}
