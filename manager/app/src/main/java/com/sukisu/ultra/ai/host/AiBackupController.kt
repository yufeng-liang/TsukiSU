package com.sukisu.ultra.ai.host

import android.net.Uri
import com.sukisu.ultra.ai.api.AiBackupService
import com.sukisu.ultra.data.backup.AutoBackupOutcome
import com.sukisu.ultra.data.backup.AutoBackupRecord
import com.sukisu.ultra.data.backup.BackupEntry
import com.sukisu.ultra.data.backup.BackupFailure
import com.sukisu.ultra.data.backup.BackupKind
import com.sukisu.ultra.data.backup.BackupLimits
import com.sukisu.ultra.data.backup.BackupOrigin
import com.sukisu.ultra.data.backup.BackupReason
import com.sukisu.ultra.data.backup.BackupRepository
import com.sukisu.ultra.data.backup.BackupRunResult
import com.sukisu.ultra.data.backup.KernelKmi
import com.sukisu.ultra.data.backup.LocalBackupStorage
import com.sukisu.ultra.data.backup.PackingProgress
import com.sukisu.ultra.data.backup.PartitionInfo
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.data.backup.ShellPartitionIo
import com.sukisu.ultra.data.backup.TransferProgress
import com.sukisu.ultra.data.backup.WebDavBackupStorage
import com.sukisu.ultra.data.backup.reasonOf
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.AiAdvancedOptions
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.data.repository.SettingsRepository
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.BackupText
import com.sukisu.ultra.ui.util.formatFileSize
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 备份与恢复的 AI 侧入口：把 [BackupRepository] 的结果翻译成模型能读的文本。
 *
 * 和 [AiColumnController] 同构：这一层只做三件事——解析参数、调数据层、拼中文事实。
 * 授权（确认卡、能力开关）在助手侧的 AiTools 里做，这里不做拦截；恢复的闸门事实
 * （分区尺寸、KMI 差异）照实写出来交给用户自己决定，不在这一层硬拒。
 *
 * 失败原因复用 [BackupText] 的既有文案：那边是「结构化原因 → 资源 id + 参数」的唯一出口，
 * 这里用应用上下文把它渲染成一句话，避免第二套人话和第一套说法打架。
 */
object AiBackupController : AiBackupService {

    // ---------- 接口实现：每个方法都包在 IO 调度器里，异常折成一句话 ----------

    override suspend fun overview(): String = withContext(Dispatchers.IO) {
        try {
            renderOverview()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read the backup overview: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun list(origin: String, kind: String): String = withContext(Dispatchers.IO) {
        try {
            renderList(origin, kind)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not list the backup entries: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun inspect(
        origin: String,
        kind: String,
        entryId: String,
        mode: String,
    ): String =
        withContext(Dispatchers.IO) {
            try {
                renderInspect(origin, kind, entryId, parseMode(mode), modeNote(mode))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                "Error: could not inspect the backup entry: " + (error.message ?: "unknown reason")
            }
        }

    override suspend fun backup(
        kinds: List<String>,
        origins: List<String>,
        selected: List<String>,
        onProgress: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
            renderBackup(kinds, origins, selected, onProgress)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: the backup failed: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun restore(
        origin: String,
        kind: String,
        entryId: String,
        mode: String,
        onProgress: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
            renderRestore(origin, kind, entryId, parseMode(mode), onProgress, modeNote(mode))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: the restore failed: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun delete(
        origin: String,
        kind: String,
        entryIds: List<String>,
        onProgress: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
            renderDelete(origin, kind, entryIds, onProgress)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not delete the backup entry: " + (error.message ?: "unknown reason")
            }
        }

    override suspend fun importSaf(
        uri: Uri,
        kind: String,
        onProgress: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        try {
            renderImport(uri, kind, onProgress)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not import the backup archive: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun autoStatus(): String = withContext(Dispatchers.IO) {
        try {
            renderAutoStatus()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read the automatic backup settings: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun autoConfigure(
        afterInstall: Boolean?,
        local: Boolean?,
        cloud: Boolean?,
    ): String = withContext(Dispatchers.IO) {
        try {
            renderAutoConfigure(afterInstall, local, cloud)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not change the automatic backup settings: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun cloudStatus(): String = withContext(Dispatchers.IO) {
        try {
            renderCloudStatus()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read the cloud backup configuration: " + (error.message ?: "unknown reason")
        }
    }

    // ---------- 各方法的具体渲染 ----------

    /** 概览：云端是否配置、当前内核、两侧各类（见 KIND_ORDER）各有多少条。 */
    private suspend fun renderOverview(): String {
        val repository = BackupRepository()
        val cloud = repository.cloudConfigured()
        val kernel = repository.currentKernelRelease()
        // AI 两类只在装了 AI 库的构建里存在；没装就索性不列，否则每行都报 could not read 像出错。
        val availableKinds = repository.availableKinds()
        return buildString {
            appendLine("Backup and restore overview:")
            appendLine(
                "- Cloud: " + if (cloud) "configured (both the local and the cloud side can be read and written)" else "not configured (only the local side is usable)",
            )
            appendLine("- Current kernel: " + (kernel ?: "unavailable (root shell is not usable or uname -r failed)"))
            appendLine("- Kinds: " + KIND_ORDER.filter { it in availableKinds }.joinToString(", ") { it.wireName })
            appendLine()
            appendLine("Entry counts:")
            ORIGIN_ORDER.forEach { origin ->
                appendLine("## " + originLabel(origin) + " (" + originValue(origin) + ")")
                if (origin == BackupOrigin.CLOUD && !cloud) {
                    appendLine("- Cloud is not configured, so no entries can be read.")
                } else {
                    KIND_ORDER.filter { it in availableKinds }.forEach { kind ->
                        repository.list(origin, kind).fold(
                            onSuccess = { entries ->
                                appendLine(
                                    "- " + kindLabel(kind) + " (" + kind.wireName + "): " +
                                        entries.size + " entries",
                                )
                            },
                            onFailure = { error ->
                                appendLine(
                                    "- " + kindLabel(kind) + " (" + kind.wireName + "): could not read, " +
                                        failureText(error),
                                )
                            },
                        )
                    }
                }
            }
        }.trimEnd()
    }

    /** 条目清单：entryId、文件名、大小、创建时间、sha256 前 12 位，外加类别专属信息。 */
    private suspend fun renderList(rawOrigin: String, rawKind: String): String {
        val origin = parseOrigin(rawOrigin)
            ?: return "Unknown origin '" + rawOrigin + "'. Supported: " + SUPPORTED_ORIGINS + "."
        val kind = parseKind(rawKind)
            ?: return "Unknown kind '" + rawKind + "'. Supported: " + SUPPORTED_KINDS + "."
        val repository = BackupRepository()
        val entries = repository.list(origin, kind).getOrElse { error ->
            return "Could not read the " + originLabel(origin) + " " + kindLabel(kind) + ": " + failureText(error) + "."
        }
        if (entries.isEmpty()) {
            return originLabel(origin) + ": no " + kindLabel(kind) + " (" + kind.wireName + ") entries on this side."
        }
        val shown = entries.take(MAX_LIST_ENTRIES)
        return buildString {
            appendLine(
                originLabel(origin) + " | " + kindLabel(kind) + " (" + kind.wireName + "): " +
                    entries.size + " entries",
            )
            // entryId 不唯一：分区快照的 entryId 是分区名、仓库源配置固定 "repo-config"，同一个对象
            // 备份多次就是多条同名条目（list 按 createdAt 降序）。所以要提前说清第二列的文件名才是唯一键。
            appendLine("(a partition or repository source configuration can have several entries with the same entryId; to pick one specific entry, use the file name in the second column)")
            shown.forEachIndexed { index, entry ->
                append("- ")
                append(clamp(entry.entryId, NAME_CHARS))
                append(" | ")
                append(clamp(entry.fileName, NAME_CHARS))
                append(" | ")
                append(formatFileSize(entry.sizeBytes))
                append(" | ")
                append(clamp(entry.createdAt, NAME_CHARS))
                append(" | sha256 ")
                append(shortHash(entry.sha256))
                append(entryExtra(repository, origin, kind, entry, index))
                appendLine()
            }
            if (entries.size > shown.size) {
                append("Plus " + (entries.size - shown.size) + " more entries are not listed.")
            }
        }.trimEnd()
    }

    /**
     * 列表里每条后面的类别专属字段。
     *
     * 云端每读一份边车 meta 都是一次 WebDAV 下载，20 条全展开会把这个工具变成慢查询，
     * 所以云端只展开前 [CLOUD_META_READS] 条，其余明确标出「未展开」，而不是假装没有这项信息。
     */
    private suspend fun entryExtra(
        repository: BackupRepository,
        origin: BackupOrigin,
        kind: BackupKind,
        entry: BackupEntry,
        index: Int,
    ): String {
        // 说清「为什么没有」而不只报结果：云端每读一份 meta 都是一次 WebDAV 下载，20 条全展开会把
        // 这个工具变成慢查询，所以只展开前 [CLOUD_META_READS] 条，其余指向 backup_restore 的恢复前核对。
        if (origin == BackupOrigin.CLOUD && index >= CLOUD_META_READS) {
            return " | (the cloud side only expands sidecar info for the first " + CLOUD_META_READS + " entries; to see this entry's details, point backup_restore at it, the pre-restore check info comes first)"
        }
        return when (kind) {
            BackupKind.PARTITION -> {
                val meta = repository.readPartitionMeta(origin, entry)
                if (meta == null) {
                    " | partition name unknown (meta cannot be read)"
                } else {
                    " | partition " + meta.partition + " | kernel " + (meta.kernelRelease ?: "unknown")
                }
            }
            BackupKind.MODULE -> {
                val meta = repository.readMeta(origin, entry)
                if (meta == null) {
                    // 和分区快照那一支对称：读不出就说读不出，不要用空串假装这条没有这项信息。
                    " | module info cannot be read (meta is missing)"
                } else {
                    " | " + clamp(meta.name, NAME_CHARS) + " " + clamp(meta.versionName, NAME_CHARS)
                }
            }
            // AI 两类没有边车 meta，事实就在正文里：读一次小 JSON 就能说清「带不带 Key、几个会话」。
            BackupKind.AI_SETTINGS -> {
                val parsed = runCatching { AiBackupCodec.parseSettingsWithMeta(repository.readEntryText(origin, entry).orEmpty()) }.getOrNull()
                if (parsed == null) {
                    " | content cannot be read"
                } else {
                    " | " + parsed.bundle.config.providers.size + " provider(s), " + parsed.bundle.servers.size +
                        " MCP server(s), " + (if (parsed.hasSecrets) "includes API keys" else "no API keys")
                }
            }
            BackupKind.AI_CHAT -> {
                // 查看路径与恢复路径共用聊天上限（MAX_CHAT_TEXT_BYTES）：大聊天归档不能在列表/巡检
                // 路径被默认 32 MiB 上限误判成「读不出/解析失败」。
                val parsed = runCatching {
                    AiBackupCodec.parseChat(repository.readEntryText(origin, entry, BackupLimits.MAX_CHAT_TEXT_BYTES).orEmpty())
                }.getOrNull()
                if (parsed == null) " | content cannot be read" else " | " + parsed.sessions.size + " session(s)"
            }
            else -> ""
        }
    }

    /** 恢复前的闸门事实：这是本任务的重点，宁可写长也要把「能不能恢复」的依据摆全。 */
    private suspend fun renderInspect(
        rawOrigin: String,
        rawKind: String,
        rawEntryId: String,
        mode: RestoreMode,
        modeNote: String? = null,
    ): String {
        val origin = parseOrigin(rawOrigin)
            ?: return "Unknown origin '" + rawOrigin + "'. Supported: " + SUPPORTED_ORIGINS + "."
        val kind = parseKind(rawKind)
            ?: return "Unknown kind '" + rawKind + "'. Supported: " + SUPPORTED_KINDS + "."
        val repository = BackupRepository()
        val entries = repository.list(origin, kind).getOrElse { error ->
            return "Could not read the " + originLabel(origin) + " " + kindLabel(kind) + ": " + failureText(error) + "."
        }
        val hits = matches(entries, rawEntryId)
        val entry = hits.firstOrNull()
            ?: return "In the " + originLabel(origin) + " " + kindLabel(kind) + ", no entry named '" +
                clamp(rawEntryId, NAME_CHARS) + "' was found; use backup_list to see which entries exist."
        val ambiguous = ambiguityNote(hits)
        return buildString {
            appendLine("Pre-restore check: " + originLabel(origin) + " | " + kindLabel(kind))
            ambiguous?.let { appendLine("- " + it) }
            appendLine("- Entry: " + clamp(entry.entryId, NAME_CHARS))
            appendLine("- File: " + clamp(entry.fileName, NAME_CHARS))
            appendLine("- Size: " + formatFileSize(entry.sizeBytes) + " (" + entry.sizeBytes + " bytes)")
            appendLine("- sha256: " + entry.sha256)
            appendLine("- Created: " + clamp(entry.createdAt, NAME_CHARS))
            // 恢复方式先写：它决定「这一下会不会删掉本机的东西」，比分区尺寸更能左右用户决定。
            appendLine(modeLine(kind, mode))
            // 传了一个认不出的 mode 时别静默当兼容：模型会照着"compatible"告诉用户，而用户
            // 以为自己要的是覆盖。说清"没认出、按兼容处理"。
            modeNote?.let { appendLine(it) }
            when (kind) {
                BackupKind.PARTITION -> appendLine(partitionFacts(repository, origin, entry))
                BackupKind.MODULE -> appendLine(moduleFacts(repository, origin, entry))
                BackupKind.AI_SETTINGS -> aiSettingsFacts(repository, origin, entry).forEach { appendLine(it) }
                BackupKind.AI_CHAT -> aiChatFacts(repository, origin, entry).forEach { appendLine(it) }
                // 仓库源与 APP 设置的后果已经由 modeLine 说全，没有额外要探测的东西。
                BackupKind.REPO_CONFIG, BackupKind.APP_SETTINGS, BackupKind.BOOT -> Unit
            }
        }.trimEnd()
    }

    /**
     * 「这一下会怎么覆盖本机」——按类别 × 模式各写一句。
     *
     * 这段文字直接进助手的确认卡，措辞要能让人判断后果，而不是复述按钮名：用户是看着它
     * 决定点不点「确认」的。分区没有模式（两种都一样按校验结果刷回），也必须写出来，
     * 否则界面上有选项、卡片里没提，会让人以为助手漏了什么。
     */
    private fun modeLine(kind: BackupKind, mode: RestoreMode): String {
        val overwrite = mode == RestoreMode.OVERWRITE
        return when (kind) {
            BackupKind.MODULE -> if (overwrite) {
                "- Restore mode: overwrite. The module is reinstalled even when this device already has the same or a newer version, and its enabled/disabled state is taken from the archive. Modules that exist only on this device are not deleted — overwrite applies to this one module."
            } else {
                "- Restore mode: compatible. The module is installed only when this device does not have it, or has an older version. When this device already has the same version, nothing is reinstalled; if the archive records a different enabled/disabled state, only that state is synced. A newer local copy is left completely untouched. Other modules are not affected."
            }

            BackupKind.PARTITION ->
                "- Restore mode: not applicable. A partition snapshot is always flashed as-is after the size and KMI checks; the two restore modes make no difference here."

            BackupKind.REPO_CONFIG -> if (overwrite) {
                "- Restore mode: overwrite. The repository source list is replaced by the archive's list; sources that exist only on this device are removed."
            } else {
                "- Restore mode: compatible. Sources are merged by URL, the archive's copy wins when a URL appears on both sides, and sources that exist only on this device are kept."
            }

            BackupKind.APP_SETTINGS -> if (overwrite) {
                "- Restore mode: overwrite. Restorable keys that exist only on this device are removed, then the archive's keys are written. Passwords, backup destinations and device-specific theme access are never touched."
            } else {
                "- Restore mode: compatible. Only the keys present in the archive are written; keys that exist only on this device stay untouched."
            }

            BackupKind.AI_SETTINGS -> if (overwrite) {
                "- Restore mode: overwrite. Providers, MCP servers and search settings are replaced by the archive's; a provider that still exists keeps its local API key when the archive has none. AI permissions (root, module ops, settings writes, ...) always stay as they are on this device."
            } else {
                "- Restore mode: compatible. Providers, MCP servers and search settings are merged by id; an empty API key keeps the current local key. AI permissions (root, module ops, settings writes, ...) always stay as they are on this device."
            }

            BackupKind.AI_CHAT -> if (overwrite) {
                "- Restore mode: overwrite. The archive's session list becomes the whole list: sessions that exist only on this device are deleted, and the legacy history is replaced too. Beyond the 1000-session limit the oldest sessions are dropped."
            } else {
                "- Restore mode: compatible. Sessions are merged by id and the newer updatedAt wins; sessions that exist only on this device are kept. Beyond the 1000-session limit the oldest sessions are dropped."
            }

            BackupKind.BOOT ->
                "- This is an archive of the retired legacy boot image; this version cannot restore it."
        }
    }

    /** 把模型传来的 mode 字符串转成枚举；认不出来按兼容处理（保守的一边）。 */
    internal fun parseMode(raw: String): RestoreMode = RestoreMode.parse(raw) ?: RestoreMode.MERGE

    /**
     * 传了一个认不出的 mode 时的说明。
     *
     * 静默退化成兼容是"不会误删"的方向，但会让模型照着"compatible"对用户描述一场它以为的
     * 覆盖恢复。宁可多一句话，让模型去跟用户确认到底要哪种。
     */
    private fun modeNote(raw: String): String? = if (RestoreMode.parse(raw) == null) {
        "- Unrecognised restore mode '" + clamp(raw, NAME_CHARS) +
            "'; compatible mode is used instead. Confirm with the user which mode they want before restoring."
    } else {
        null
    }

    /**
     * AI 设置归档的事实：主端点、每个供应商端点、每个 MCP 地址、systemPrompt 预览，
     * 以及被校验跳过的非法条目。恢复确认页必须能对着地址逐条核对，而不是只给数量。
     */
    private suspend fun aiSettingsFacts(
        repository: BackupRepository,
        origin: BackupOrigin,
        entry: BackupEntry,
    ): List<String> {
        val text = repository.readEntryText(origin, entry)
            ?: return listOf("- The archive body cannot be read, so the content cannot be checked; confirm where it came from before restoring.")
        // 本机现有提示词决定归档提示词会不会被应用：读不到本机设置时按“已有”保守处理，
        // 宁可告诉用户不会覆盖，也不要让确认页承诺一个实际不会发生的覆盖。
        val localPrompt = localPromptForConfirmation { AiSettings.load().systemPrompt }
        // 本机现有 MCP / 供应商快照随对照传入：确认页按「已有 / 新增」判断禁用标记，避免把本机
        // 已存在、恢复后会保留启用状态的服务器误提示成「恢复后禁用」（与真实恢复口径一致）。
        val local = runCatching { AiSettingsBackupSource.readLocal() }
            .getOrElse { AiBackupCodec.SettingsBundle() }
        return aiSettingsFactsFrom(text, localPrompt, local)
    }

    /**
     * 读取本机提示词失败时返回一个非空哨兵，让 [aiSettingsFactsFrom] 走“本机已有提示词、覆盖被阻止”
     * 的保守分支，而不是误报“本机没有提示词，归档提示词将被应用”。
     */
    internal fun localPromptForConfirmation(load: () -> String): String =
        runCatching(load).getOrElse { LOCAL_PROMPT_READ_FAILED_SENTINEL }

    /**
     * 纯函数形式的 AI 设置确认页事实（供单测直接验证，不依赖文件/网络）。
     *
     * 确认卡必须把三件会改变行为的东西摊开给用户：归档里的端点（主端点 / 供应商 /
     * MCP URL）、自定义请求头名字（值不显示，敏感头只显示“已跳过”）、以及提示词覆盖
     * 到底会不会发生。用户没点确认之前工具层不会调用 restore。
     */
    internal fun aiSettingsFactsFrom(
        text: String,
        localPrompt: String,
        local: AiBackupCodec.SettingsBundle = AiBackupCodec.SettingsBundle(),
    ): List<String> {
        val parsed = runCatching { AiBackupCodec.parseSettingsWithAudit(text, local = local) }.getOrNull()
            ?: return listOf("- The archive body cannot be parsed, so a restore would be refused.")
        val bundle = parsed.bundle
        val facts = mutableListOf<String>()
        facts += "- Archive content: " + bundle.config.providers.size + " provider(s), " +
            bundle.servers.size + " MCP server(s)."
        if (bundle.config.endpoint.isNotBlank()) {
            facts += "- Main endpoint: " + clamp(bundle.config.endpoint, NAME_CHARS)
        }
        bundle.config.providers.forEach { provider ->
            facts += "- Provider: " + clamp(provider.name.ifBlank { provider.id }, 40) +
                " | endpoint: " + clamp(provider.endpoint, NAME_CHARS)
        }
        bundle.servers.forEach { server ->
            val disabledNote = if (!server.enabled) " (disabled by the archive; verify it before enabling)" else ""
            // 归档 MCP 头已被 sanitize 清空；被跳过的头名只通过 skip 清单展示，这里不再重复输出。
            facts += "- MCP server: " + clamp(server.name.ifBlank { server.id }, 40) +
                " | URL: " + clamp(server.url, NAME_CHARS) + disabledNote
        }
        val advancedHeaderNames = AiAdvancedOptions.headerNames(bundle.config.advancedOptionsJson)
        if (advancedHeaderNames.isNotEmpty()) {
            facts += "- Advanced option request headers: " +
                clamp(advancedHeaderNames.joinToString(", "), NAME_CHARS) +
                " (values hidden; sent to the main endpoint above)"
        }
        val archivePrompt = bundle.config.systemPrompt
        when {
            archivePrompt.isNotBlank() && localPrompt.isNotBlank() && archivePrompt != localPrompt -> {
                facts += "- System prompt preview: " + clamp(archivePrompt, SYSTEM_PROMPT_CHARS)
                facts += "- System prompt override: BLOCKED — this device already has a custom system prompt; " +
                    "the archive prompt will NOT replace it automatically. Copy it manually if you want to use it."
            }
            archivePrompt.isNotBlank() -> {
                facts += "- System prompt preview: " + clamp(archivePrompt, SYSTEM_PROMPT_CHARS)
                facts += "- System prompt: this device has no custom prompt; the archive prompt will be applied."
            }
            localPrompt.isNotBlank() -> {
                facts += "- System prompt: the archive has none; this device's custom system prompt is kept."
            }
        }
        if (parsed.skips.isNotEmpty()) {
            facts += "- Entries skipped (they are not written back to this device):"
            parsed.skips.forEach { skip ->
                facts += "  - " + skip.kind + " " + clamp(skip.label, 40) + ": " + skip.reason
            }
        }
        // 供应商模型没有逐供应商开关字段：归档带来的供应商只能靠用户核对端点与模型后再用。
        if (bundle.config.providers.isNotEmpty()) {
            facts += "- Providers brought by this archive have no per-provider enable switch; check their endpoints and models before restoring."
        }
        // 带 Key 的归档会覆盖本机 Key，不带则保留本机 Key：这两句话决定用户点不点恢复。
        facts += if (parsed.hasSecrets) {
            "- This archive contains API keys: restoring replaces the keys on this device with the archive's."
        } else {
            "- This archive has no API keys: the keys already on this device are kept."
        }
        return facts
    }

    /** AI 聊天归档的事实：会话数、旧格式轮次数，以及敏感内容提示。 */
    private suspend fun aiChatFacts(
        repository: BackupRepository,
        origin: BackupOrigin,
        entry: BackupEntry,
    ): List<String> {
        val text = repository.readEntryText(origin, entry, BackupLimits.MAX_CHAT_TEXT_BYTES)
            ?: return listOf("- The archive body cannot be read, so the content cannot be checked; confirm where it came from before restoring.")
        val parsed = runCatching { AiBackupCodec.parseChat(text) }.getOrNull()
            ?: return listOf("- The archive body cannot be parsed, so a restore would be refused.")
        return listOf(
            "- Archive content: " + parsed.sessions.size + " session(s), " + parsed.history.size + " legacy turn(s).",
            // 聊天记录是完整对话原文：用户可能粘过密码、地址、会话令牌等敏感信息，确认前必须点明。
            "- " + ksuApp.getString(R.string.ai_fix_backup_chat_archive_warning),
        )
    }

    /** 分区快照的闸门事实：分区尺寸比对 + KMI 比对。 */
    private suspend fun partitionFacts(
        repository: BackupRepository,
        origin: BackupOrigin,
        entry: BackupEntry,
    ): String {
        val meta = repository.readPartitionMeta(origin, entry)
        if (meta == null) {
            return "- The sidecar metadata (meta) of this partition snapshot cannot be read, so the partition name and size cannot be checked; confirm where this snapshot came from before restoring."
        }
        val currentKernel = repository.currentKernelRelease()
        val partitions = currentPartitions()
        return buildString {
            appendLine("- Partition: " + meta.partition + " (source device " + clamp(meta.sourceDevice, NAME_CHARS) + ")")
            appendLine(
                "- Partition size in the snapshot: " + formatFileSize(meta.partitionSizeBytes) + " (" +
                    meta.partitionSizeBytes + " bytes)",
            )
            val live = partitions.firstOrNull { samePartition(it.name, meta.partition) }
            if (partitions.isEmpty()) {
                // 空列表 = root shell 不可用 / 读不到分区表，不是「设备上没有这个分区」。
                // 把「读不到」说成「没有」会让人以为快照来自别的设备，必须分开说。
                appendLine("- Could not get the current partition list (root shell is not usable), so the size cannot be checked.")
            } else if (live == null) {
                appendLine(
                    "- This partition was not found on the current device (existing: " + partitionNames(partitions) +
                        "); it may be a different device or a different slot.",
                )
            } else if (live.sizeBytes == meta.partitionSizeBytes) {
                appendLine(
                    "- Current partition size: " + formatFileSize(live.sizeBytes) + " (" + live.sizeBytes +
                        " bytes), which matches the snapshot.",
                )
            } else {
                appendLine(
                    "- Current partition size: " + formatFileSize(live.sizeBytes) + " (" + live.sizeBytes +
                        " bytes), which does not match the snapshot (snapshot " + meta.partitionSizeBytes + " bytes, current " +
                        live.sizeBytes + " bytes).",
                )
            }
            appendLine("- Kernel at snapshot time: " + (meta.kernelRelease ?: "not recorded (old snapshot or an imported archive)"))
            appendLine("- Current kernel: " + (currentKernel ?: "unavailable"))
            when (KernelKmi.changed(meta.kernelRelease, currentKernel)) {
                true -> appendLine(
                    "- KMI mismatch: the snapshot comes from another kernel generation, so flashing it back will most likely not boot. This is a warning, not a hard refusal: " +
                        "if the user confirms they want it, go ahead; the person at the confirmation card decides.",
                )
                false -> appendLine("- KMI matches: same kernel generation, so the restore has low compatibility risk.")
                null -> appendLine("- KMI cannot be judged (one side's version string does not match the androidN-gen shape); treat it as an ordinary restore.")
            }
            appendLine("- The restore writes the block device directly and takes effect only after a reboot.")
        }.trimEnd()
    }

    /** 模块归档的闸门事实：模块身份、是否 metamodule、备份时是否被禁用、来源设备。 */
    private suspend fun moduleFacts(
        repository: BackupRepository,
        origin: BackupOrigin,
        entry: BackupEntry,
    ): String {
        val meta = repository.readMeta(origin, entry)
            ?: return "- The sidecar metadata (meta) of this module cannot be read, so the module name and version are unavailable; confirm where this archive came from before restoring."
        return buildString {
            appendLine("- Module: " + clamp(meta.name, NAME_CHARS))
            appendLine(
                "- Version: " + clamp(meta.versionName, NAME_CHARS) + " (versionCode " + meta.versionCode + ")",
            )
            appendLine("- Author: " + clamp(meta.author, NAME_CHARS))
            appendLine("- metamodule: " + (if (meta.metamodule) "yes" else "no"))
            appendLine("- Disabled at backup time: " + (if (meta.disabled) "yes (it will be installed back in the disabled state)" else "no"))
            appendLine("- Source device: " + clamp(meta.sourceDevice, NAME_CHARS))
            appendLine("- It will be installed back as the module in the archive, and takes effect only after a reboot.")
        }.trimEnd()
    }

    /**
     * 执行备份：按类别逐个调数据层，按来源聚合成「写入 / 跳过 / 失败」。
     *
     * [onProgress] 在每个阶段回调一句中文进度（收集清单 → 写入本机 → 写入云端 → 收尾）；
     * 数据层的 TransferProgress 是按块回调的，经 [progressKey] 去重后才往上抛，避免刷屏。
     */
    private suspend fun renderBackup(
        rawKinds: List<String>,
        rawOrigins: List<String>,
        selected: List<String>,
        onProgress: (String) -> Unit,
    ): String {
        val unknownKinds = rawKinds.filter { parseKind(it) == null }
        val kinds = rawKinds.mapNotNull { parseKind(it) }.distinct()
        val unknownOrigins = rawOrigins.filter { parseOrigin(it) == null }
        if (kinds.isEmpty()) {
            // 早退也要带上已经算出来的「不认识」清单，否则用户只能猜是哪个写法没被认出来。
            return "No recognizable kind (" + rawKinds.joinToString(", ") + "). Supported: " + SUPPORTED_KINDS +
                "." + ignoredNote(unknownKinds, unknownOrigins)
        }
        var origins = rawOrigins.mapNotNull { parseOrigin(it) }.distinct()
        val originNote = if (rawOrigins.isEmpty()) {
            origins = listOf(BackupOrigin.LOCAL)
            "No origin given, treating it as local."
        } else {
            null
        }
        if (origins.isEmpty()) {
            return "No recognizable origin (" + rawOrigins.joinToString(", ") + "). Supported: " + SUPPORTED_ORIGINS +
                "." + ignoredNote(unknownKinds, unknownOrigins)
        }
        val repository = BackupRepository()
        // 没有源的 kind 别硬跑：引擎会为它产出一条「这一类没有来源」的失败记录，用户看到「备份失败 2 项」
        // 却不知道原因只是这个构建没装 AI 助手。界面早就不画这两行了，AI 工具这边同一条规矩。
        val availableKinds = repository.availableKinds()
        val runnableKinds = kinds.filter { it in availableKinds }
        val unavailableKinds = kinds.filterNot { it in availableKinds }
        if (runnableKinds.isEmpty()) {
            return "No backup was started: " + unavailableKinds.joinToString(", ") { kindLabel(it) } +
                " has no backup source in this build (the AI assistant is not included)."
        }
        val cloud = repository.cloudConfigured()
        val askedCloud = origins.contains(BackupOrigin.CLOUD)
        val selection = selected.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            .takeIf { it.isNotEmpty() }
        // 阶段切换无条件发一句；同文件同百分比只在变化时发，长任务照样看得到在动。
        var lastProgressKey: String? = null
        val stage: (String) -> Unit = { text ->
            lastProgressKey = null
            onProgress(text)
        }
        val reportTransfer: (TransferProgress) -> Unit = { progress ->
            val key = progressKey(progress)
            if (key != lastProgressKey) {
                lastProgressKey = key
                onProgress(transferText(progress))
            }
        }
        // 打包阶段的进度单独报：从点下到第一个字节写出去之间，源要把每个模块读出来打成 zip、算 sha256，
        // 这一段没有字节数可报，不报的话长任务看起来像卡死。finished 时补一句「开始写入」。
        val reportPacking: (PackingProgress) -> Unit = { progress ->
            val text = if (progress.finished) {
                "Packing finished, starting to write..."
            } else {
                "Packing archive " + (progress.index + 1) + "/" + progress.total + "..."
            }
            if (text != lastProgressKey) {
                lastProgressKey = text
                onProgress(text)
            }
        }
        return buildString {
            appendLine("Backup result:")
            originNote?.let { appendLine("- " + it) }
            if (unavailableKinds.isNotEmpty()) {
                appendLine(
                    "- Skipped " + unavailableKinds.joinToString(", ") { kindLabel(it) } +
                        ": no backup source in this build (the AI assistant is not included).",
                )
            }
            if (unknownKinds.isNotEmpty()) {
                appendLine("- Ignored unknown kinds: " + unknownKinds.joinToString(", "))
            }
            if (unknownOrigins.isNotEmpty()) {
                appendLine("- Ignored unknown origins: " + unknownOrigins.joinToString(", "))
            }
            if (askedCloud && !cloud) {
                appendLine("- Cloud is not configured, so nothing was written to the cloud this time.")
            }
            if (selection != null) {
                appendLine("- Only the " + selection.size + " selected entries: " + selection.joinToString(", "))
            }
            runnableKinds.forEach { kind ->
                stage("Collecting the " + kindLabel(kind) + " list...")
                appendLine()
                appendLine("## " + kindLabel(kind) + " (" + kind.wireName + ")")
                // selected 装的是「模块 id」，只有模块归档认它。分区快照那边拿 selected 去比分区名
                // （PartitionSnapshotSource.kt:44 的 all.filter { it.name in selected }），仓库源配置
                // 则完全忽略 selected（RepoConfigBackupSource.kt:39）。所以只有 MODULE 透传选择，
                // 其余两类传 null = 全部——否则 kinds=[module,partition] 时分区侧会被静默过滤成 0 条，
                // 用户会以为设备上没有分区。
                val perKindSelection = if (kind == BackupKind.MODULE) selection else null
                if (kind == BackupKind.AI_CHAT) {
                    appendLine("- " + ksuApp.getString(R.string.ai_fix_backup_chat_archive_warning))
                }
                val results = try {
                    repository.backup(
                        origins = origins,
                        kind = kind,
                        selected = perKindSelection,
                        onProgress = reportTransfer,
                        onPacking = reportPacking,
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    appendLine("- Backup failed: " + failureText(error))
                    null
                }
                if (results != null) {
                    if (results.isEmpty()) {
                        appendLine("- There was nothing to back up for this kind this time.")
                    } else {
                        results.forEach { (resultOrigin, result) ->
                            appendRunResult(resultOrigin, result)
                        }
                    }
                }
            }
            stage("Backup finished, summarizing the result...")
        }.trimEnd()
    }

    /** 一个（来源 × 类别）的结果块。 */
    private fun StringBuilder.appendRunResult(origin: BackupOrigin, result: BackupRunResult) {
        appendLine(
            "- " + originLabel(origin) + ": " + result.written.size + " written, " +
                result.skipped.size + " skipped, " + result.failures.size + " failed",
        )
        if (result.written.isEmpty() && result.skipped.isEmpty() && result.failures.isEmpty()) {
            appendLine("  (nothing to back up for this kind on this side)")
        }
        result.failures.take(MAX_FAILURES).forEach { failure ->
            appendLine("  - " + failureLine(failure))
        }
        if (result.failures.size > MAX_FAILURES) {
            appendLine("  - and " + (result.failures.size - MAX_FAILURES) + " more failures are not listed")
        }
        result.written.take(MAX_NAMES).forEach { name ->
            appendLine("  + written " + clamp(name, NAME_CHARS))
        }
        if (result.written.size > MAX_NAMES) {
            appendLine("  + and " + (result.written.size - MAX_NAMES) + " more written entries are not listed")
        }
    }

    /** 执行恢复：先定位条目，再调数据层，最后说清要不要重启。 */
    private suspend fun renderRestore(
        rawOrigin: String,
        rawKind: String,
        rawEntryId: String,
        mode: RestoreMode,
        onProgress: (String) -> Unit,
        modeNote: String? = null,
    ): String {
        val origin = parseOrigin(rawOrigin)
            ?: return "Unknown origin '" + rawOrigin + "'. Supported: " + SUPPORTED_ORIGINS + "."
        val kind = parseKind(rawKind)
            ?: return "Unknown kind '" + rawKind + "'. Supported: " + SUPPORTED_KINDS + "."
        onProgress("Reading the " + originLabel(origin) + " " + kindLabel(kind) + " list...")
        val repository = BackupRepository()
        val entries = repository.list(origin, kind).getOrElse { error ->
            return "Could not read the " + originLabel(origin) + " " + kindLabel(kind) + ": " + failureText(error) + "."
        }
        val hits = matches(entries, rawEntryId)
        val entry = hits.firstOrNull()
            ?: return "In the " + originLabel(origin) + " " + kindLabel(kind) + ", no entry named '" +
                clamp(rawEntryId, NAME_CHARS) + "' was found; use backup_list to see which entries exist."
        onProgress("Restoring the " + kindLabel(kind) + ": " + clamp(entry.entryId, NAME_CHARS))
        val outcome = repository.restore(origin, entry, mode).getOrElse { error ->
            return "Restore failed: " + failureText(error) + "."
        }
        onProgress("Restore finished, assembling the result...")
        // 显式列出每一类，不用 else 兜底：BOOT 早已停用，把它归进「仓库源配置不需要重启」是错的；
        // 以后再加 kind 时编译器也会在这里提醒补一句。
        val rebootHint = when (kind) {
            BackupKind.MODULE, BackupKind.PARTITION -> " Module and partition restores take effect only after a reboot."
            BackupKind.REPO_CONFIG -> " Restoring the repository source configuration needs no reboot."
            BackupKind.APP_SETTINGS, BackupKind.AI_SETTINGS, BackupKind.AI_CHAT ->
                " Settings restores need no reboot; reopen the manager to see the change."
            BackupKind.BOOT -> " This kind is retired, so the restore makes no changes."
        }
        // 命中多条时先说清「取的是哪一条」，否则模型会以为自己动的是另一份同名归档。
        val ambiguousLine = listOfNotNull(modeNote, ambiguityNote(hits)?.let { it + "." })
            .joinToString(" ")
        if (outcome.success) {
            val modeName = if (mode == RestoreMode.OVERWRITE) "overwrite" else "compatible"
            if (outcome.skipped) {
                // 兼容模式下「本机已是最新」：什么都没装，说成 Restored 会让模型告诉用户设备变了。
                return ambiguousLine + "Skipped: " + clamp(entry.entryId, NAME_CHARS) + " (" +
                    originLabel(origin) + " | " + kindLabel(kind) + ", " + modeName + " mode). " +
                    "This device already has the same or a newer version, so nothing was installed and the " +
                    "enabled/disabled state was left as it is."
            }
            val details = buildString {
                if (outcome.removed > 0) {
                    append(" Removed " + outcome.removed + " local item(s) that the archive did not contain.")
                }
                if (outcome.dropped > 0) {
                    append(" " + outcome.dropped + " session(s) could not be stored because the 1000-session limit is full.")
                }
                if (outcome.typeMismatch > 0) {
                    append(" " + outcome.typeMismatch + " setting(s) kept this device's value because their type changed since the backup was made.")
                }
            }
            return ambiguousLine + "Restored: " + clamp(entry.entryId, NAME_CHARS) + " (" +
                originLabel(origin) + " | " + kindLabel(kind) + ", " + modeName + " mode)." + details + rebootHint
        }
        val reason = outcome.reason
        // 统一走本文件的 reasonText：它自带 try/catch 与长度裁剪，ksuApp 未初始化时也不会把
        // 「其实已经恢复完、只是收尾报错」的原因渲染成空串。
        val why = if (reason == null) "the data layer gave no reason" else reasonText(reason)
        return ambiguousLine + "Restore did not succeed: " + clamp(entry.entryId, NAME_CHARS) + ": " + why + "."
    }

    /** 删除归档：逐条定位，找不到的条目名单独列出来，不静默丢掉。 */
    private suspend fun renderDelete(
        rawOrigin: String,
        rawKind: String,
        rawEntryIds: List<String>,
        onProgress: (String) -> Unit,
    ): String {
        val origin = parseOrigin(rawOrigin)
            ?: return "Unknown origin '" + rawOrigin + "'. Supported: " + SUPPORTED_ORIGINS + "."
        val kind = parseKind(rawKind)
            ?: return "Unknown kind '" + rawKind + "'. Supported: " + SUPPORTED_KINDS + "."
        val ids = rawEntryIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (ids.isEmpty()) return "No entries to delete were given."
        val repository = BackupRepository()
        onProgress("Reading the " + originLabel(origin) + " " + kindLabel(kind) + " list...")
        val entries = repository.list(origin, kind).getOrElse { error ->
            return "Could not read the " + originLabel(origin) + " " + kindLabel(kind) + ": " + failureText(error) + "."
        }
        val targets = mutableListOf<BackupEntry>()
        val missing = mutableListOf<String>()
        val notes = mutableListOf<String>()
        ids.forEach { id ->
            val hits = matches(entries, id)
            val found = hits.firstOrNull()
            if (found == null) {
                missing += id
            } else if (targets.none { it.fileName == found.fileName }) {
                // 去重按 fileName 而不是 entryId：同一个分区/仓库源配置的多条归档 entryId 相同，
                // 按 entryId 去重会把用户真正想删的第二条悄悄丢掉。
                targets += found
                ambiguityNote(hits)?.let { notes += clamp(id, NAME_CHARS) + ": " + it }
            }
        }
        if (targets.isEmpty()) {
            return "In the " + originLabel(origin) + " " + kindLabel(kind) + ", no matching entries were found: " +
                missing.joinToString(", ") + "."
        }
        onProgress("Deleting " + targets.size + " archives...")
        val error = repository.delete(origin, targets).exceptionOrNull()
        onProgress("Delete finished, verifying the result...")
        // 删除报成功之后还要再核对一次：BackupEngine.kt:218-219 在索引里按 fileName 找不到目标时
        // 直接返回 Result.success，并发清理（另一端已经删掉同一份）就会变成「假成功」。
        // 二次校验本身失败就算了——不能因为核对不上，反过来把已经成功的删除报成失败。
        val stillThere =
            if (error == null) verifyDeleted(repository, origin, kind, targets) else emptyList()
        return buildString {
            if (error == null) {
                append(
                    "Deleted " + targets.size + " archives: " +
                        targets.joinToString(", ") { clamp(it.entryId, NAME_CHARS) },
                )
                if (stillThere.isNotEmpty()) {
                    append(
                        "; " + stillThere.size + " of them are still in the index after the delete and may have been changed concurrently: " +
                            stillThere.joinToString(", ") { clamp(it, NAME_CHARS) },
                    )
                }
            } else {
                append(
                    "Delete did not succeed: " + failureText(error) + " (" + targets.size + " in this batch)",
                )
            }
            notes.forEach { note ->
                appendLine()
                append("Note: " + note)
            }
            if (missing.isNotEmpty()) {
                appendLine()
                append("Not found, so left untouched: " + missing.joinToString(", ") { clamp(it, NAME_CHARS) })
            }
        }.trimEnd()
    }

    /** 导入 SAF 归档：重点是把「实际识别出的类别」说出来，它可能和传入的不同。 */
    private suspend fun renderImport(
        uri: Uri,
        rawKind: String,
        onProgress: (String) -> Unit,
    ): String {
        val requested = parseKind(rawKind)
            ?: return "Unknown kind '" + rawKind + "'. Supported: " + SUPPORTED_KINDS + "."
        onProgress("Importing the archive...")
        val actual = BackupRepository().importFromSaf(uri, requested).getOrElse { error ->
            return "Import failed: " + failureText(error) + "."
        }
        onProgress("The archive was imported, assembling the result...")
        val head = "Imported one archive; the actual kind is '" + kindLabel(actual) + " (" + actual.wireName + ")'"
        return if (actual == requested) {
            head + ", which matches the requested kind."
        } else {
            head + ", which differs from the requested '" + kindLabel(requested) + " (" + requested.wireName +
                ")'. The identity carried by the archive name wins; from now on, list and restore it under the actual kind."
        }
    }

    /**
     * 自动备份状态：三个开关 + 最近一次自动备份记录。
     *
     * 只读：不写任何设置。三个开关与「最近一次」是两件不同的事——开关说明以后会不会跑，
     * 记录说明上次到底跑成什么样；只报开关的话，用户不知道上次有没有真的备上。
     */
    private fun renderAutoStatus(): String {
        val store = backupSettings()
        val repository = BackupRepository()
        val cloudConfigured = repository.cloudConfigured()
        return buildString {
            appendLine("Automatic backup settings:")
            appendLine("- Back up automatically after module install: " + onOff(store.backupAutoAfterInstall))
            appendLine("- Automatic backup writes to local: " + onOff(store.backupAutoLocal))
            appendLine(
                "- Automatic backup writes to cloud: " + onOff(store.backupAutoCloud) +
                    if (cloudConfigured) "" else " (cloud is not configured, so cloud targets are skipped)",
            )
            appendLine()
            append(renderLastAuto(repository.lastAutoBackup()))
        }.trimEnd()
    }

    /**
     * 改自动备份的三个开关；null 表示这一项不动。
     *
     * 改完回读一遍 [renderAutoStatus]：用户看到的必须是设置里真实的当前值，而不是我们以为写进去的值。
     */
    private fun renderAutoConfigure(
        afterInstall: Boolean?,
        local: Boolean?,
        cloud: Boolean?,
    ): String {
        if (afterInstall == null && local == null && cloud == null) {
            // 一个都没给就是纯读取：按只读处理，一个字节都不写。
            return renderAutoStatus()
        }
        val store = backupSettings()
        val changes = buildList {
            afterInstall?.let { add("back up after module install -> " + onOff(it)) }
            local?.let { add("write to local -> " + onOff(it)) }
            cloud?.let { add("write to cloud -> " + onOff(it)) }
        }
        afterInstall?.let { store.backupAutoAfterInstall = it }
        local?.let { store.backupAutoLocal = it }
        cloud?.let { store.backupAutoCloud = it }
        val cloudConfigured = BackupRepository().cloudConfigured()
        return buildString {
            appendLine("Automatic backup settings updated: " + changes.joinToString("; "))
            if (cloud != null && cloud && !cloudConfigured) {
                appendLine("- Note: the cloud side is not set up yet (the switch is off or the WebDAV URL is empty), so automatic backup skips the cloud.")
            }
            appendLine()
            append(renderAutoStatus())
        }.trimEnd()
    }

    /**
     * 云端备份配置（只读）。
     *
     * 地址只留 scheme + host（+端口），凭据只回「已保存 / 未保存」：这段文本会进模型上下文，
     * 地址里常带账号、路径里常带令牌，原样打印等于把密钥写进对话。也不提供改凭据的工具。
     */
    private fun renderCloudStatus(): String {
        val store = backupSettings()
        val enabled = store.backupCloudEnabled
        val url = store.webDavUrl
        val credentialSaved = store.webDavUser.isNotBlank() || store.webDavPassword.isNotBlank()
        return buildString {
            appendLine("Cloud backup configuration (read-only):")
            appendLine("- Cloud backup switch: " + onOff(enabled))
            appendLine("- URL: " + maskWebDavUrl(url))
            appendLine("- Remote directory: " + remoteDirText(url))
            appendLine("- Credential: " + if (credentialSaved) "saved" else "not saved")
            appendLine(
                "- Actually usable: " +
                    if (enabled && url.isNotBlank()) "configured (both the local and the cloud side can be read and written)" else "not configured (only the local side is usable)",
            )
            appendLine()
            append("This item is read-only and is not changed here: to change the URL, account or app password, fill it in at Settings -> Backup and restore -> Cloud backup.")
            append("Passwords and tokens are not passed through the chat, so there is no tool for changing the credential.")
        }.trimEnd()
    }

    /** 最近一次自动备份记录；没跑过、或记录读不出来时说明清楚，不要留空白。 */
    private fun renderLastAuto(record: AutoBackupRecord?): String {
        if (record == null) {
            return "Last automatic backup: no record yet (it has never run, or the record cannot be read)."
        }
        return buildString {
            appendLine("Last automatic backup:")
            appendLine("- Time: " + formatEpoch(record.atEpochMs))
            appendLine("- Result: " + outcomeLabel(record.outcome))
            appendLine(
                "- " + record.writtenCount + " written, " + record.skippedCount +
                    " skipped, " + record.failures.size + " failed",
            )
            if (record.writtenCount == 0 && record.skippedCount > 0) {
                appendLine("- Writing 0 entries means 'nothing changed and there was nothing new to store'; it is not a failure.")
            }
            record.failures.take(MAX_FAILURES).forEach { failure ->
                appendLine("  - " + failureLine(failure))
            }
            if (record.failures.size > MAX_FAILURES) {
                appendLine("  - ...and " + (record.failures.size - MAX_FAILURES) + " more failures are not listed")
            }
        }.trimEnd()
    }

    // ---------- 参数解析与共用小工具 ----------

    /** origin 字符串 → 枚举；不认识返回 null，由调用方给一句可读的提示，不抛异常。 */
    internal fun parseOrigin(raw: String): BackupOrigin? = when (raw.trim().lowercase()) {
        "local", "local-side" -> BackupOrigin.LOCAL
        "cloud", "cloud-side" -> BackupOrigin.CLOUD
        else -> null
    }

    /**
     * kind 字符串 → 枚举；只认仍然可用的那些（BOOT 已停用，不在 [BackupKind.LIVE_KINDS] 里）。
     *
     * 英文 wireName 之外也认中文别名：parseOrigin 那边一直认「本机 / 云端」，类别这边只认英文，
     * 模型换个说法就会突然失效。两边容错程度要对齐，所以这里也补一套中文。
     */
    internal fun parseKind(raw: String): BackupKind? {
        val needle = raw.trim().lowercase()
        if (needle.isEmpty()) return null
        val aliased = when (needle) {
            "module", "module-archive" -> BackupKind.MODULE
            "partition", "partition-snapshot" -> BackupKind.PARTITION
            "repo", "repo-config", "repository-config" -> BackupKind.REPO_CONFIG
            "settings", "app-settings", "manager-settings" -> BackupKind.APP_SETTINGS
            "ai-settings", "ai_settings", "assistant-settings" -> BackupKind.AI_SETTINGS
            "ai-chat", "ai_chat", "chat-history" -> BackupKind.AI_CHAT
            else -> null
        }
        return aliased ?: BackupKind.LIVE_KINDS.firstOrNull { it.wireName == needle }
    }

    private fun originValue(origin: BackupOrigin): String = when (origin) {
        BackupOrigin.LOCAL -> "local"
        BackupOrigin.CLOUD -> "cloud"
    }

    private fun originLabel(origin: BackupOrigin): String = when (origin) {
        BackupOrigin.LOCAL -> "Local"
        BackupOrigin.CLOUD -> "Cloud"
    }

    /** 每个 kind 都要给出标签：BOOT 虽然停用，when 仍要穷尽，否则以后加 kind 会漏。 */
    private fun kindLabel(kind: BackupKind): String = when (kind) {
        BackupKind.MODULE -> "Module archive"
        BackupKind.PARTITION -> "Partition snapshot"
        BackupKind.REPO_CONFIG -> "Repository source configuration"
        BackupKind.APP_SETTINGS -> "Manager settings"
        BackupKind.AI_SETTINGS -> "AI assistant settings"
        BackupKind.AI_CHAT -> "AI chat history"
        BackupKind.BOOT -> "Legacy boot image (retired)"
    }

    /**
     * 找出所有命中 [rawEntryId] 的条目，三级回退顺序不变：entryId 精确 → fileName 精确 → entryId 忽略大小写。
     *
     * 为什么不能只取第一条：分区快照的 entryId 就是分区名（PartitionSnapshotSource.kt:78/:90），
     * 仓库源配置的 entryId 固定是 "repo-config"（RepoConfigBackupSource.kt:53/:84），而 list 按
     * createdAt 降序（BackupEngine.kt:204）——只取第一条等于「永远操作最新那条」，用户想动旧的那份
     * 却完全收不到提示。所以先拿到全部命中，由调用方决定要不要说明。
     *
     * 原来只返回一条的 findEntry 已被它取代，三处调用点全部迁过来，不再留一个会悄悄吞掉同名条目的入口。
     */
    private fun matches(entries: List<BackupEntry>, rawEntryId: String): List<BackupEntry> {
        val needle = rawEntryId.trim()
        if (needle.isEmpty()) return emptyList()
        val byId = entries.filter { it.entryId == needle }
        if (byId.isNotEmpty()) return byId
        val byFile = entries.filter { it.fileName == needle }
        if (byFile.isNotEmpty()) return byFile
        return entries.filter { it.entryId.equals(needle, ignoreCase = true) }
    }

    /** 命中唯一时返回 null；命中多条时给一句「取的是哪一条」，让模型知道还有别的同名条目。 */
    private fun ambiguityNote(hits: List<BackupEntry>): String? {
        if (hits.size <= 1) return null
        return "This id has " + hits.size + " entries with the same name; the newest one was taken (fileName=" +
            clamp(hits.first().fileName, NAME_CHARS) + "); to get another one, pass the file name"
    }

    /**
     * 删除后重新读一次索引，返回「还在索引里」的文件名。
     *
     * 数据层在索引里按 fileName 找不到目标时会返回成功（BackupEngine.kt:218-219），并发清理下
     * 这就是一次假成功；只有重新 list 一次才能把真实结果说出来。读失败就返回空列表——核对不上
     * 不该反过来把已经成功的删除报成失败。
     */
    private suspend fun verifyDeleted(
        repository: BackupRepository,
        origin: BackupOrigin,
        kind: BackupKind,
        targets: List<BackupEntry>,
    ): List<String> {
        val remaining = try {
            repository.list(origin, kind).getOrNull() ?: return emptyList()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return emptyList()
        }
        val names = targets.map { it.fileName }.toSet()
        return remaining.filter { it.fileName in names }.map { it.fileName }
    }

    /** 当前设备真实存在的分区（带槽位后缀）；root shell 不可用时返回空列表，不当失败处理。 */
    private suspend fun currentPartitions(): List<PartitionInfo> = try {
        ShellPartitionIo().snapshots()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        emptyList()
    }

    /** 同名或同槽位（boot_a 与 boot_b 视为同一个分区）都算找到。 */
    private fun samePartition(left: String, right: String): Boolean {
        val a = left.trim()
        val b = right.trim()
        return a.equals(b, ignoreCase = true) ||
            basePartition(a).equals(basePartition(b), ignoreCase = true)
    }

    internal fun basePartition(name: String): String =
        if (name.length > 2 && (name.endsWith("_a") || name.endsWith("_b"))) {
            name.dropLast(2)
        } else {
            name
        }

    private fun partitionNames(partitions: List<PartitionInfo>): String =
        if (partitions.isEmpty()) "partition list unavailable" else partitions.joinToString(", ") { it.name }

    internal fun shortHash(sha256: String): String = sha256.take(HASH_PREFIX)

    /** 结构化失败原因 → 一句话；优先复用 [BackupText] 的既有文案，渲染不出来才退回细节原文。 */
    private fun reasonText(reason: BackupReason): String {
        val rendered = try {
            BackupText.reason(ksuApp, reason)
        } catch (error: Exception) {
            null
        }
        if (!rendered.isNullOrBlank()) return clamp(rendered, REASON_CHARS)
        val detail = BackupText.detailOf(reason)
        return clamp(detail ?: reason.javaClass.simpleName, REASON_CHARS)
    }

    private fun failureText(error: Throwable): String = reasonText(reasonOf(error))

    /** 早退文案里追加「哪些写法没认出来」；两边都为空时返回空串，不额外加标点。 */
    private fun ignoredNote(unknownKinds: List<String>, unknownOrigins: List<String>): String =
        buildString {
            if (unknownKinds.isNotEmpty()) {
                append(" Ignored unknown kinds: " + unknownKinds.joinToString(", ") + ".")
            }
            if (unknownOrigins.isNotEmpty()) {
                append(" Ignored unknown origins: " + unknownOrigins.joinToString(", ") + ".")
            }
        }

    /**
     * 把不可信正文压成可控长度：去掉控制字符、把连续空白并成一个空格，再截断加省略号。
     *
     * 归档文件名、模块名、第三方报错都是外部内容，原样塞进上下文既可能撑爆长度，
     * 也可能用换行伪造出新的段落结构。
     */
    internal fun clamp(text: String, limit: Int): String {
        val flat = text.replace(Regex("[\\u0000-\\u001f\\u007f]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (flat.length <= limit) flat else flat.take(limit) + "..."
    }

    /**
     * 设置读写入口。数据层内部也是这么拿的（BackupRepository.kt:61），这里保持一致，
     * 不额外引 DI——备份工具是长尾功能，为它多一层注入不值得。
     */
    private fun backupSettings(): SettingsRepository = SettingsRepositoryImpl()

    internal fun onOff(value: Boolean): String = if (value) "on" else "off"

    /** 自动备份结果：OK 说清「全部成功」，PARTIAL 说清「有失败」，别让用户自己猜枚举名。 */
    private fun outcomeLabel(outcome: AutoBackupOutcome): String = when (outcome) {
        AutoBackupOutcome.OK -> "success"
        AutoBackupOutcome.PARTIAL -> "partly succeeded (some entries failed)"
        AutoBackupOutcome.FAILED -> "failed"
    }

    /** 毫秒时间戳 → 本机时区的可读时间；0 或异常值直接说「时间未知」，不打印 1970。 */
    internal fun formatEpoch(epochMs: Long): String {
        if (epochMs <= 0L) return "time unknown"
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
        } catch (error: Exception) {
            "time unknown"
        }
    }

    /**
     * WebDAV 地址脱敏：只留 scheme + host（+ 端口）。
     *
     * 这段文本会进模型上下文，而 WebDAV 地址常把账号写在 userInfo 里（user@host），路径里也常带
     * 一次性令牌；原样输出等于把凭据抄进对话。解析失败时只说「已填写」，绝不回显原文。
     */
    private fun maskWebDavUrl(url: String): String {
        if (url.isBlank()) return "not filled in"
        val parsed = try {
            URI(url.trim())
        } catch (error: Exception) {
            null
        }
        val host = parsed?.host
        if (parsed == null || host.isNullOrBlank()) return "filled in (the URL format could not be parsed)"
        val scheme = parsed.scheme?.lowercase() ?: "https"
        val port = if (parsed.port > 0) ":" + parsed.port else ""
        return scheme + "://" + host + port
    }

    /**
     * 远端目录：只回路径部分，丢掉 userInfo / query / fragment。
     *
     * 路径本身是用户自己要看的（决定备份落到哪），但账号和令牌不在路径里，所以只输出 path。
     */
    private fun remoteDirText(url: String): String {
        if (url.isBlank()) return "not filled in"
        val path = try {
            URI(url.trim()).path
        } catch (error: Exception) {
            null
        }
        if (path.isNullOrBlank()) return "/ (root directory)"
        return clamp(path, NAME_CHARS)
    }

    /** 存储后端 id → 用户能懂的一侧名字；未知后端原样回 id，不吞掉信息。 */
    private fun storageLabel(storage: String): String = when (storage) {
        LocalBackupStorage.ID -> "Local"
        WebDavBackupStorage.ID -> "Cloud"
        else -> clamp(storage, NAME_CHARS)
    }

    /**
     * 进度去重键：只有「换了文件 / 这一份传完了」才算新进展。
     *
     * 传输回调是按字节块刷的，逐块转成提示会把工具执行日志刷满；键里不含 sentBytes，
     * 同一份文件的中途回调自然被压掉，而开始与完成各留一句。
     */
    private fun progressKey(progress: TransferProgress): String =
        progress.storage + "|" + progress.fileIndex + "|" + progress.fileName + "|" +
            if (progress.totalBytes > 0L && progress.sentBytes >= progress.totalBytes) "done" else "run"

    /** 进度一句话：正在写入哪一侧、第几份、多大、到没到完成。 */
    private fun transferText(progress: TransferProgress): String {
        val side = storageLabel(progress.storage)
        val name = clamp(progress.fileName, NAME_CHARS)
        val index = if (progress.fileCount > 0) {
            " (" + (progress.fileIndex + 1) + "/" + progress.fileCount + ")"
        } else {
            ""
        }
        val done = progress.totalBytes > 0L && progress.sentBytes >= progress.totalBytes
        return if (done) {
            "Wrote " + side + ": " + name + index
        } else if (progress.totalBytes > 0L) {
            "Writing " + side + ": " + name + index + ", " +
                formatFileSize(progress.sentBytes) + "/" + formatFileSize(progress.totalBytes)
        } else {
            "Writing " + side + ": " + name + index
        }
    }

    /** 单条失败 → 一行；路径可能很长，先 clamp 再拼原因。 */
    private fun failureLine(failure: BackupFailure): String {
        val side = storageLabel(failure.storage)
        val path = clamp(failure.path, NAME_CHARS)
        return side + " | " + path + " | " + reasonText(failure.reason)
    }

    private val ORIGIN_ORDER = listOf(BackupOrigin.LOCAL, BackupOrigin.CLOUD)

    /** 展示顺序钉死：Set 的迭代顺序对模型不保证稳定，概览每次换序会让人以为数据变了。 */
    private val KIND_ORDER = listOf(
        BackupKind.MODULE,
        BackupKind.PARTITION,
        BackupKind.REPO_CONFIG,
        BackupKind.APP_SETTINGS,
        BackupKind.AI_SETTINGS,
        BackupKind.AI_CHAT,
    )

    private const val MAX_LIST_ENTRIES = 20
    private const val LOCAL_PROMPT_READ_FAILED_SENTINEL = "\u0000"
    private const val CLOUD_META_READS = 5
    private const val MAX_FAILURES = 8
    private const val MAX_NAMES = 8
    private const val HASH_PREFIX = 12
    private const val NAME_CHARS = 80
    private const val REASON_CHARS = 240
    private const val SYSTEM_PROMPT_CHARS = 160
    private const val SUPPORTED_ORIGINS = "local, cloud"
    private const val SUPPORTED_KINDS =
        "module, partition, repo, settings, ai_settings, ai_chat"
}
