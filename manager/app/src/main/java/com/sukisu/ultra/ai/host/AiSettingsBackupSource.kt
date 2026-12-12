package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiMcpSettings
import com.sukisu.ultra.ai.AiSearchSettings
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.data.backup.ArchiveNaming
import com.sukisu.ultra.data.backup.BackupArtifact
import com.sukisu.ultra.data.backup.BackupEntry
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupReason
import com.sukisu.ultra.data.backup.BackupSource
import com.sukisu.ultra.data.backup.ExportOutcome
import com.sukisu.ultra.data.backup.PackingProgress
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.data.backup.RestoreOutcome
import com.sukisu.ultra.data.backup.readEntryText
import com.sukisu.ultra.data.backup.runCatchingCancellable
import com.sukisu.ultra.data.backup.sha256Hex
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
) : BackupSource {

    override val kind: BackupKind = BackupKind.AI_SETTINGS

    override suspend fun export(
        selected: Set<String>?,
        onPacking: (PackingProgress) -> Unit,
    ): Result<ExportOutcome> = runCatchingCancellable {
        // selected 对这份源没有意义（没有可勾的条目），忽略——与 repo/设置源同一约定。
        val bundle = read()
        onPacking(PackingProgress(1, 1))
        val json = AiBackupCodec.renderSettings(bundle, includeSecrets()).toByteArray(Charsets.UTF_8)
        ExportOutcome(
            listOf(
                BackupArtifact(
                    kind = kind,
                    entryId = ENTRY_ID,
                    fileName = ArchiveNaming.aiSettingsArchiveName(ArchiveNaming.timestamp(clock())),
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
    ): Result<RestoreOutcome> = runCatchingCancellable {
        val text = content.readEntryText(entry.fileName)
        val archived = runCatching { AiBackupCodec.parseSettings(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AiSettingsInvalid(error.message))
        }
        val local = read()
        // 两种方式都从本机回填被脱敏掉的密钥：恢复设置的目的是换设备继续用，不是让用户重填一遍。
        // 覆盖只多做一件事——归档里没有的 provider / MCP / 搜索键不再保留。
        if (mode == RestoreMode.OVERWRITE) {
            // 先算出「覆盖之后会是什么」，再拿它和本机现值比：报数必须等于真实删除数。
            // 以前是拿归档和本机比，可归档里没有搜索键时 mergeSecrets 会原样保留本机那批，
            // 于是一个都没删却报「删了 N 项」。
            val merged = AiBackupCodec.overwriteSettings(archive = archived, local = local)
            write(merged)
            RestoreOutcome(true, removed = removedCount(local, merged))
        } else {
            write(AiBackupCodec.mergeSettings(archive = archived, local = local))
            RestoreOutcome(true)
        }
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
