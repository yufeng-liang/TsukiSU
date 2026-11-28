package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiSessionStore
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.data.backup.ArchiveNaming
import com.sukisu.ultra.data.backup.BackupArtifact
import com.sukisu.ultra.data.backup.BackupEntry
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupReason
import com.sukisu.ultra.data.backup.BackupSource
import com.sukisu.ultra.data.backup.ExportOutcome
import com.sukisu.ultra.data.backup.PackingProgress
import com.sukisu.ultra.data.backup.RestoreOutcome
import com.sukisu.ultra.data.backup.runCatchingCancellable
import com.sukisu.ultra.data.backup.sha256Hex
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.Instant

/**
 * AI 聊天记录的备份源：会话列表（标题 + 轮次）+ 旧的单会话历史 + 当前选中会话。
 *
 * 恢复走**合并**而不是替换：会话按 id 合并、`updatedAt` 大者胜。用户往往在两台设备上
 * 各聊过一些，整批替换会把其中一边的记录抹掉；而按 id 合并最多是同一会话取较新的版本。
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
        val json = AiBackupCodec.renderChat(bundle).toByteArray(Charsets.UTF_8)
        ExportOutcome(
            listOf(
                BackupArtifact(
                    kind = kind,
                    entryId = ENTRY_ID,
                    fileName = ArchiveNaming.aiChatArchiveName(ArchiveNaming.timestamp(clock())),
                    metaFileName = null,
                    sizeBytes = json.size.toLong(),
                    sha256 = ByteArrayInputStream(json).use { it.sha256Hex() },
                    metaJson = null,
                    openContent = { ByteArrayInputStream(json) },
                ),
            ),
        )
    }

    override suspend fun restore(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
    ): Result<RestoreOutcome> = runCatchingCancellable {
        val text = content.use { it.readBytes().toString(Charsets.UTF_8) }
        val archived = runCatching { AiBackupCodec.parseChat(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AiChatInvalid(error.message))
        }
        val local = read()
        // 只写需要写的：本机没有的会话，或归档里更新的那一版。
        val sessions = AiBackupCodec.sessionsToWrite(archived.sessions, local.sessions)
        val history = AiBackupCodec.historyToWrite(archived.history, local.history)
        // 一条都不用写就别说「已恢复」：本机每个会话都比归档新时，用户打开助手什么都没变，
        // 却收到一句成功，只会怀疑备份坏了。
        if (sessions.isEmpty() && history.isEmpty()) {
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.NothingToRestore)
        }
        sessions.forEach { AiSessionStore.save(it) }
        if (history.isNotEmpty()) AiSettings.saveHistory(history)
        // 当前会话只在归档里确实存在时切换：否则恢复完聊天列表是空的，界面一片空白。
        val active = archived.activeSessionId
        if (!active.isNullOrBlank() && AiSessionStore.load(active) != null) {
            AiSessionStore.setActiveId(active)
        }
        RestoreOutcome(true)
    }

    companion object {
        const val ENTRY_ID = "ai-chat"

        fun readLocal(): AiBackupCodec.ChatBundle = AiBackupCodec.ChatBundle(
            activeSessionId = AiSessionStore.activeId().ifBlank { null },
            sessions = AiSessionStore.list(),
            history = AiSettings.loadHistory(),
        )
    }
}
