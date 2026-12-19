package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiChatActivity
import com.sukisu.ultra.ai.AiSessionStore
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.ai.SessionRestoreResult
import com.sukisu.ultra.data.backup.ArchiveNaming
import com.sukisu.ultra.data.backup.BackupArtifact
import com.sukisu.ultra.data.backup.BackupEntry
import com.sukisu.ultra.data.backup.BackupFailure
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupLimits
import com.sukisu.ultra.data.backup.BackupReason
import com.sukisu.ultra.data.backup.BackupSource
import com.sukisu.ultra.data.backup.ExportOutcome
import com.sukisu.ultra.data.backup.PackingProgress
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.data.backup.RestoreOutcome
import com.sukisu.ultra.data.backup.readEntryText
import com.sukisu.ultra.data.backup.runCatchingCancellable
import com.sukisu.ultra.data.backup.sha256Hex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.util.zip.GZIPOutputStream

/**
 * AI 聊天记录的备份源：会话列表（标题 + 轮次）+ 旧的单会话历史 + 当前选中会话。
 *
 * 归档是 gzip 过的 JSON（`.json.gz`）：1000 条会话的正文可能到几十 MB，压一层之后网盘和
 * 共享目录都轻松得多；旧版本产出的 `.json` 仍然能读。
 *
 * 恢复两种方式：
 * - 兼容（默认）：会话按 id 合并、`updatedAt` 大者胜，本机独有的会话保留；
 * - 覆盖：归档的会话表就是恢复后的全部会话，本机独有的会话会被删除，旧版 history 一并替换。
 *
 * 没有任何会话与历史时不产生归档（与仓库源同一约定）：空聊天记录不值得在备份列表里
 * 留一条永远恢复不出内容的记录。
 */
class AiChatBackupSource(
    private val read: () -> AiBackupCodec.ChatBundle = { readLocal() },
    private val clock: () -> Instant = { Instant.now() },
) : BackupSource {

    override val kind: BackupKind = BackupKind.AI_CHAT

    override suspend fun export(
        selected: Set<String>?,
        onPacking: (PackingProgress) -> Unit,
    ): Result<ExportOutcome> = runCatchingCancellable {
        val bundle = read()
        // 没聊过就没有聊天记录可备份：交空结果，UI 按「没有新东西可存」处理。
        if (bundle.isEmpty) return@runCatchingCancellable ExportOutcome()
        onPacking(PackingProgress(1, 1))
        val fileName = ArchiveNaming.aiChatArchiveName(ArchiveNaming.timestamp(clock()))
        val body = AiBackupCodec.renderChat(bundle).toByteArray(Charsets.UTF_8)
        // 导出前先看解压后的体积：恢复侧有这个上限，自己产出一份恢复不回来的归档等于没备份。
        // 宁可当场说「太大了，先删点旧会话」，也不要让用户在恢复那天才发现。
        if (body.size.toLong() > BackupLimits.MAX_CHAT_TEXT_BYTES) {
            return@runCatchingCancellable ExportOutcome(
                failures = listOf(
                    BackupFailure(
                        path = fileName,
                        storage = SOURCE_STORAGE,
                        reason = BackupReason.EntryTooLarge(fileName, BackupLimits.MAX_CHAT_TEXT_BYTES),
                    ),
                ),
            )
        }
        val packed = gzip(body)
        ExportOutcome(
            listOf(
                BackupArtifact(
                    kind = kind,
                    entryId = ENTRY_ID,
                    fileName = fileName,
                    metaFileName = null,
                    sizeBytes = packed.size.toLong(),
                    // 校验和算的是**写到盘上的那份字节**（压缩后）：恢复时的 VerifyingInputStream
                    // 校验的也是它，算解压后的会每次都判成损坏。
                    sha256 = ByteArrayInputStream(packed).use { it.sha256Hex() },
                    metaJson = null,
                    openContent = { ByteArrayInputStream(packed) },
                ),
            ),
        )
    }

    override suspend fun restore(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
    ): Result<RestoreOutcome> = restoreWithMode(entry, metaJson, content, RestoreMode.MERGE)

    override suspend fun restoreWithMode(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
        mode: RestoreMode,
    ): Result<RestoreOutcome> = AiBackupCodec.restoreLock.withLock {
        restoreUnlocked(entry, metaJson, content, mode)
    }

    private suspend fun restoreUnlocked(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
        mode: RestoreMode,
    ): Result<RestoreOutcome> = runCatchingCancellable {
        // 生成中的那一轮结束时会写回当前会话；这时整表替换（尤其覆盖）会被半截快照盖回去。
        // 拒绝比「恢复了但少了最后几条」好，用户等几秒重试即可。执行前 [AiSessionStore] 还会
        // 再查一次：排队期间才开始的那一轮，只有那边看得见。
        if (AiChatActivity.isGenerating) {
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AiChatBusy)
        }
        // 聊天记录用单独的、更宽的上限（见 MAX_CHAT_TEXT_BYTES）：它和设置类不是一个量级。
        val text = content.readEntryText(entry.fileName, BackupLimits.MAX_CHAT_TEXT_BYTES)
        val archived = runCatching { AiBackupCodec.parseChat(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AiChatInvalid(error.message))
        }
        // 写回前快照本机会话/历史/当前会话；中途失败把已写部分尽量回滚，避免半完成状态。
        val local = read()
        if (mode == RestoreMode.OVERWRITE) {
            // 判空必须**前置**：先写再判的话，一旦判出「没内容可恢复」，history 与当前会话
            // 已经被改掉了，等于一边改一边说没改。
            if (archived.sessions.isEmpty() && archived.history == local.history) {
                return@runCatchingCancellable RestoreOutcome(false, BackupReason.NothingToRestore)
            }
            val result = AiSessionStore.applyRestore(archived.sessions, replace = true, attachments = archived.attachments)
            result.failedReason()?.let { reason ->
                rollbackChat(local)
                return@runCatchingCancellable RestoreOutcome(false, reason)
            }
            if (result.written == 0 && result.failed > 0) {
                // 归档里有会话、却一条都没写进去：磁盘写不进去，不是"没内容可恢复"。
                rollbackChat(local)
                return@runCatchingCancellable RestoreOutcome(false, BackupReason.RestoreWriteFailed(null))
            }
            // 覆盖连旧版 history 一起换：否则"恢复到这个快照"之后还留着一截本机后来的对话。
            runCatching {
                AiSettings.saveHistory(archived.history)
                switchActive(archived.activeSessionId)
            }.onFailure { error ->
                rollbackChat(local)
                return@runCatchingCancellable RestoreOutcome(
                    false,
                    BackupReason.RestoreWritePartial(result.written, 2, error.message),
                )
            }
            return@runCatchingCancellable RestoreOutcome(
                true,
                removed = result.removed,
                dropped = result.dropped,
            )
        }
        // 只写需要写的：本机没有的会话，或归档里更新的那一版。一条都不用写就别说「已恢复」。
        val sessions = AiBackupCodec.sessionsToWrite(archived.sessions, local.sessions)
        val history = AiBackupCodec.historyToWrite(archived.history, local.history)
        if (sessions.isEmpty() && history.isEmpty()) {
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.NothingToRestore)
        }
        val result = AiSessionStore.applyRestore(sessions, replace = false, attachments = archived.attachments)
        result.failedReason()?.let { reason ->
            rollbackChat(local)
            return@runCatchingCancellable RestoreOutcome(false, reason)
        }
        if (result.written == 0 && history.isEmpty()) {
            // 该写的都没写进去：这不是「没内容可恢复」，是磁盘写不进去。
            rollbackChat(local)
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.RestoreWriteFailed(null))
        }
        runCatching {
            if (history.isNotEmpty()) AiSettings.saveHistory(history)
            switchActive(archived.activeSessionId)
        }.onFailure { error ->
            rollbackChat(local)
            return@runCatchingCancellable RestoreOutcome(
                false,
                BackupReason.RestoreWritePartial(result.written, 2, error.message),
            )
        }
        RestoreOutcome(true, removed = result.removed, dropped = result.dropped)
    }

    /** 会话/历史/当前会话三样按快照写回；回滚本身的失败只记录，不再二次抛出。 */
    private suspend fun rollbackChat(snapshot: AiBackupCodec.ChatBundle) {
        runCatching {
            AiSessionStore.applyRestore(snapshot.sessions, replace = true, attachments = snapshot.attachments)
        }
        runCatching { AiSettings.saveHistory(snapshot.history) }
        snapshot.activeSessionId?.let { runCatching { AiSessionStore.setActiveId(it) } }
    }

    /** 队列那一侧的状态码：忙 / 卡住都不是「归档坏了」，各自有各自的文案。 */
    private fun SessionRestoreResult.failedReason(): BackupReason? = when (status) {
        SessionRestoreResult.Status.DONE -> null
        SessionRestoreResult.Status.BUSY -> BackupReason.AiChatBusy
        SessionRestoreResult.Status.STALLED -> BackupReason.RestoreStalled
    }

    /**
     * 当前会话跟着归档走，但只在这条会话确实存在时切换；本机原来指向的会话被覆盖删掉时
     * 把 active 清空，免得下次进助手拿着一个空 id 去 `load`。
     */
    private fun switchActive(archivedActive: String?) {
        if (!archivedActive.isNullOrBlank() && AiSessionStore.load(archivedActive) != null) {
            AiSessionStore.setActiveId(archivedActive)
            return
        }
        val current = AiSessionStore.activeId()
        if (current.isNotEmpty() && AiSessionStore.load(current) == null) {
            AiSessionStore.setActiveId("")
        }
    }

    /** 压成 gzip；归档名带 `.json.gz`，恢复侧按后缀解压。 */
    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    companion object {
        const val ENTRY_ID = "ai-chat"

        /** 源侧失败的 storage 标记：这类失败不属于任何一个后端，UI 不加"本机/云端"前缀。 */
        private const val SOURCE_STORAGE = "source"

        fun readLocal(): AiBackupCodec.ChatBundle = AiBackupCodec.ChatBundle(
            activeSessionId = AiSessionStore.activeId().ifBlank { null },
            sessions = AiSessionStore.list(),
            history = AiSettings.loadHistory(),
            // 附件（图片/文件 base64）与轮次按序号对齐，跟着会话一起备份，恢复后旧对话里的图和文件不会丢。
            attachments = AiSessionStore.exportAttachmentSnapshots(),
        )
    }
}
