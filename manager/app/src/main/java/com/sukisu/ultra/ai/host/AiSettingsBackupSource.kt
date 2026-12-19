package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiMcpSettings
import com.sukisu.ultra.ai.AiSearchSettings
import com.sukisu.ultra.ai.AiSettings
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
import java.io.InputStream
import java.time.Instant

/**
 * AI 助手设置的备份源：模型与供应商、能力开关、MCP 服务器、联网搜索配置。
 *
 * 这些数据存在 `ai_assistant` / `ai_mcp` / `ai_search` 三个 prefs 里，而后两个是加密的，
 * 直接拷 prefs 没有意义——只能走 [AiSettings] / [AiMcpSettings] / [AiSearchSettings] 的读写
 * 接口。也正因为走了接口，这份归档与 AI 库的内部实现解耦：prefs 名字变了、密文换了算法，
 * 备份照样能读能写。
 *
 * 密钥默认不进归档（见 [AiBackupSecrets]）；恢复时归档里的空值一律用本机现值回填，
 * 免得从另一台设备恢复设置时把本机填好的 key 清掉。
 */
class AiSettingsBackupSource(
    private val read: () -> AiBackupCodec.SettingsBundle = { readLocal() },
    private val write: (AiBackupCodec.SettingsBundle) -> Unit = { writeLocal(it) },
    private val includeSecrets: () -> Boolean = { AiBackupSecrets.includeSecrets() },
    private val clock: () -> Instant = { Instant.now() },
    /**
     * 只有明确确认“用归档提示词覆盖本机提示词”的调用方才返回 true；默认 false，
     * 避免恢复时静默改掉用户本机的 system prompt。
     */
    private val allowSystemPromptOverride: () -> Boolean = { false },
) : BackupSource {

    override val kind: BackupKind = BackupKind.AI_SETTINGS

    override suspend fun export(
        selected: Set<String>?,
        onPacking: (PackingProgress) -> Unit,
    ): Result<ExportOutcome> = runCatchingCancellable {
        // selected 对这份源没有意义（没有可勾的条目），忽略——与 repo/设置源同一约定。
        val bundle = read()
        onPacking(PackingProgress(1, 1))
        val fileName = ArchiveNaming.aiSettingsArchiveName(ArchiveNaming.timestamp(clock()))
        val json = AiBackupCodec.renderSettings(bundle, includeSecrets()).toByteArray(Charsets.UTF_8)
        // 导出前先看体积：恢复侧按 MAX_ENTRY_TEXT_BYTES 读取，自己产出一份恢复不回来的归档
        // 等于没备份。宁可当场说太大，也不要让用户到恢复那天才发现（与聊天源同一预检口径）。
        if (json.size.toLong() > BackupLimits.MAX_ENTRY_TEXT_BYTES) {
            return@runCatchingCancellable ExportOutcome(
                failures = listOf(
                    BackupFailure(
                        path = fileName,
                        storage = SOURCE_STORAGE,
                        reason = BackupReason.EntryTooLarge(fileName, BackupLimits.MAX_ENTRY_TEXT_BYTES),
                    ),
                ),
            )
        }
        ExportOutcome(
            listOf(
                BackupArtifact(
                    kind = kind,
                    entryId = ENTRY_ID,
                    fileName = fileName,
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
        val text = content.readEntryText(entry.fileName)
        val parsed = runCatching { AiBackupCodec.parseSettingsWithAudit(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AiSettingsInvalid(error.message))
        }
        val local = read()
        // 写回前先清洗归档：通不过端点/MCP 校验的条目被跳过并记录原因，不原样落本机；
        // 归档带来的新 MCP 服务器默认关闭，等用户核对后再手动启用；敏感请求头过滤掉，
        // 本机已有提示词时归档提示词默认不覆盖（除非调用方明确确认）。
        val allowPromptOverride = allowSystemPromptOverride()
        val sanitized = AiBackupCodec.sanitizeForRestore(parsed.bundle, local, allowPromptOverride)
        // 两种方式都从本机回填被脱敏掉的密钥：恢复设置的目的是换设备继续用，不是让用户重填一遍。
        // 覆盖只多做一件事——归档里没有的 provider / MCP / 搜索键不再保留。
        val merged = when (mode) {
            RestoreMode.OVERWRITE -> AiBackupCodec.overwriteSettings(
                archive = sanitized.bundle,
                local = local,
                allowSystemPromptOverride = allowPromptOverride,
            )
            RestoreMode.MERGE -> AiBackupCodec.mergeSettings(
                archive = sanitized.bundle,
                local = local,
                allowSystemPromptOverride = allowPromptOverride,
            )
        }
        // 写回前快照本机现值；任一步失败按整块回滚已写部分，避免停在半完成状态。
        val snapshot = read()
        runCatching { write(merged) }.onFailure { error ->
            rollbackLocal(snapshot)
            return@runCatchingCancellable RestoreOutcome(
                false,
                BackupReason.RestoreWritePartial(
                    appliedFiles = 0,
                    failedFiles = 3,
                    external = error.message ?: "AI settings restore partially failed",
                ),
            )
        }
        if (mode == RestoreMode.OVERWRITE) {
            RestoreOutcome(true, removed = removedCount(local, merged))
        } else {
            RestoreOutcome(true)
        }
    }

    /** 把快照里的三块配置原样写回，尽力恢复；回滚本身的失败只记录，不再二次抛出。 */
    private fun rollbackLocal(snapshot: AiBackupCodec.SettingsBundle) {
        // 走注入的 write，而不是直接调全局 AiSettings/AiMcp/AiSearch：这样测试替身下的
        // 失败回滚也能被验证，生产环境 write 默认就是 writeLocal（三块一起写回）。
        runCatching { write(snapshot) }
    }

    /** 覆盖真正删掉了多少条本机内容：和**覆盖后的结果**比，不跟归档比。 */
    private fun removedCount(
        local: AiBackupCodec.SettingsBundle,
        merged: AiBackupCodec.SettingsBundle,
    ): Int {
        val providers = local.config.providers.count { current ->
            merged.config.providers.none { it.id == current.id }
        }
        val servers = local.servers.count { current ->
            merged.servers.none { it.id == current.id }
        }
        val searchKeys = local.search.keys.keys.count { key -> key !in merged.search.keys }
        return providers + servers + searchKeys
    }

    companion object {
        const val ENTRY_ID = "ai-settings"

        /** 源侧失败的 storage 标记：这类失败不属于任何一个后端，UI 不加"本机/云端"前缀。 */
        private const val SOURCE_STORAGE = "source"

        fun readLocal(): AiBackupCodec.SettingsBundle = AiBackupCodec.SettingsBundle(
            config = AiSettings.load(),
            servers = AiMcpSettings.list(),
            search = AiSearchSettings.load(),
        )

        /**
         * 写回本机。顺序有意：先模型/供应商，再 MCP，最后搜索。
         *
         * 三者互不依赖，但 [AiSettings.save] 会触发配置迁移（把旧的单供应商字段折进
         * `providers`），所以它必须先把 config 落定，后面两个接口读到的才是同一次恢复的状态。
         */
        fun writeLocal(bundle: AiBackupCodec.SettingsBundle) {
            AiSettings.save(bundle.config)
            AiMcpSettings.save(bundle.servers)
            AiSearchSettings.save(bundle.search)
        }
    }
}
