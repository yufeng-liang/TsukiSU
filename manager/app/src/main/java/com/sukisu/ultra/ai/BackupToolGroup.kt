package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.net.Uri
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 备份与恢复域的八个工具。
 *
 * 从 [AiTools] 的 when 里整块搬出来，行为逐字保持不变：
 * - 四个写工具（run/restore/delete/import）一律 force 弹确认卡，scope 锁到具体条目或批次；
 * - restore 不带 entry_id 时只回清单、不弹卡；
 * - overview / list / cloud 只读，cloud 连 root 都不要；
 * - 本机后端（local）的读、写、删都走 root shell；模块与分区快照即使只写云端也要 root 读源，
 *   其余「云端 + 纯应用私有数据（settings / repo / ai_settings / ai_chat）」不需要 root。
 */
internal object BackupToolGroup : AiToolGroup {

    private val kinds = AiTools.BACKUP_KINDS
    private val origins = AiTools.BACKUP_ORIGINS

    private const val NO_SERVICE =
        "This manager build does not expose backup and restore. Tell the user to update the manager app."

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "backup_run",
            description = "Pack this device's module archives, partition snapshots, repository source " +
                "configuration, manager settings, AI assistant settings and AI chat history into a backup. " +
                "It can be written locally or to the configured cloud (WebDAV). kinds defaults to every kind this " +
                "build actually has a source for (the AI ones are skipped when the assistant is not included); " +
                "origins defaults to local only; modules limits the module kind to the listed module ids and " +
                "empty means every module. Always shows a confirmation card.",
            parameters = AiTools.objectSchema(
                "kinds" to AiTools.stringArraySchema(
                    "Kinds to back up: module, partition, repo, settings, ai_settings, ai_chat. Omit to do every available kind.",
                    kinds,
                ),
                "origins" to AiTools.stringArraySchema(
                    "Where to write: local or cloud. Omit to write locally only.",
                    origins,
                ),
                "modules" to AiTools.stringArraySchema(
                    "Optional module ids to back up; empty or omitted means every installed module.",
                ),
            ),
        ),
        AiToolSpec(
            name = "backup_restore",
            description = "Restore one existing backup entry. mode picks how the archive treats what is " +
                "already on this device: merge (compatible, default) writes only what the archive adds or " +
                "updates and keeps items that exist only locally; overwrite makes the archive the whole " +
                "state and deletes local-only items (for chat history beyond the 1000-session limit the " +
                "oldest are dropped; partition snapshots ignore the mode). The confirmation card always " +
                "starts with the restore mode and what it does, then shows the gate facts for that kind: " +
                "the entry name, size and sha256, and for a partition snapshot the snapshot partition size " +
                "against the current partition and the snapshot kernel release against the running kernel; " +
                "for a module archive the module identity and whether it was disabled at backup time. A KMI " +
                "mismatch is shown, not refused, so the user decides. Without entry_id this returns that " +
                "side's entry list and shows no card; ask the user which entry to restore first.",
            parameters = AiTools.objectSchema(
                "origin" to AiTools.enumSchema("Where the entry lives.", origins),
                "kind" to AiTools.enumSchema("Which kind the entry belongs to.", kinds),
                "entry_id" to AiTools.stringSchema(
                    "Entry id from the list. Omit to get the list of that origin and kind first.",
                ),
                "mode" to AiTools.enumSchema(
                    "How to treat what is already on this device: merge (compatible; keep local-only " +
                        "items) or overwrite (the archive becomes the whole state, local-only items are " +
                        "deleted). Omit for merge.",
                    listOf("merge", "overwrite"),
                ),
                required = listOf("origin", "kind"),
            ),
        ),
        AiToolSpec(
            name = "backup_delete",
            description = "Permanently delete backup entries from one origin and kind. This cannot be undone; " +
                "call it only when the user clearly asked to delete those entries.",
            parameters = AiTools.objectSchema(
                "origin" to AiTools.enumSchema("Where the entries live.", origins),
                "kind" to AiTools.enumSchema("Which kind the entries belong to.", kinds),
                "entry_ids" to AiTools.stringArraySchema("Entry ids to delete."),
                required = listOf("origin", "kind", "entry_ids"),
            ),
        ),
        AiToolSpec(
            name = "backup_import",
            description = "Import a backup archive the user picks with the system file picker into the local " +
                "backup list. The archive name carries its own kind, so the reported kind may differ from " +
                "the one passed in. Shows a confirmation card after the file is chosen.",
            parameters = AiTools.objectSchema(
                "kind" to AiTools.enumSchema(
                    "Expected kind of the archive: module, partition, repo, settings, ai_settings, ai_chat. Used only when the file name " +
                        "does not identify it.",
                    kinds,
                ),
                required = listOf("kind"),
            ),
        ),
        AiToolSpec(
            name = "backup_overview",
            description = "Read-only overview of backup and restore: whether the cloud side is " +
                "configured, the running kernel release and how many entries each kind has on each " +
                "side. The six kinds are module, partition, repo, settings, ai_settings and ai_chat, but " +
                "a build without the assistant has no source for the last two, so they are left out of the " +
                "output entirely instead of reporting an error; the '- Kinds:' line says which kinds this " +
                "build actually has. Call it before backup_run when you need to know what already exists. " +
                "Shows no confirmation card.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "backup_list",
            description = "List the backup entries of one side and one kind, with name, size, time " +
                "and hash. Read-only and shows no confirmation card. origin defaults to local, " +
                "kind defaults to module.",
            parameters = AiTools.objectSchema(
                "origin" to AiTools.enumSchema("Where to list. Omit to list this device.", origins),
                "kind" to AiTools.enumSchema("Which kind to list. Omit to list module archives.", kinds),
            ),
        ),
        AiToolSpec(
            name = "backup_auto",
            description = "Read or change the automatic backup switches: back up after a module " +
                "install, write to this device, write to the cloud. Omit all three arguments to only " +
                "read the switches and the last automatic run; that shows no confirmation card. " +
                "Passing any of them changes the settings and always shows a confirmation card. " +
                "These switches only ever cover module archives and the repository source config: " +
                "partitions, the manager settings and the AI data are never backed up automatically.",
            parameters = AiTools.objectSchema(
                "after_install" to AiTools.boolSchema("Back up automatically after a module install."),
                "local" to AiTools.boolSchema("Let the automatic backup write to this device."),
                "cloud" to AiTools.boolSchema("Let the automatic backup write to the cloud."),
            ),
        ),
        AiToolSpec(
            name = "backup_cloud",
            description = "Read the cloud backup configuration: whether it is on, the server address " +
                "masked to scheme and host, the remote directory and whether credentials are stored. " +
                "Read-only and shows no confirmation card. It never writes credentials: tell the user " +
                "to change the address, account or app password in Settings > Backup and restore.",
            parameters = AiTools.objectSchema(),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "backup_run" -> runBackup(context)
        "backup_restore" -> runRestore(context)
        "backup_delete" -> runDelete(context)
        "backup_import" -> runImport(context)
        "backup_overview" -> runOverview(context)
        "backup_list" -> runList(context)
        "backup_auto" -> runAuto(context)
        "backup_cloud" -> runCloud(context)
        else -> error("BackupToolGroup does not handle the tool " + context.name)
    }

    private suspend fun runBackup(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        // root 不在入口无条件要：按下面算出的 needsRoot 决定，云端 + 纯应用私有数据的批次不碰 root。
        // 只有「压根没传」才走默认（六类全做，只写本机；没有源的 kind 由服务侧过滤并说明）。传了却含非法值就直接报错：
        // 以前是先 filter 掉非法项再 ifEmpty 回落，等于把写错的 kinds 悄悄放大成三类全做、
        // 写错的 origins 悄悄变成只写本机，用户看不出自己传错了。
        val rawKinds = context.args.stringList("kinds").orEmpty()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        val unknownKinds = rawKinds.filter { it !in kinds }.distinct()
        if (unknownKinds.isNotEmpty()) {
            return "Error: unknown kinds " + unknownKinds.joinToString(", ") +
                ". Supported: " + kinds.joinToString(", ") + "."
        }
        val selectedKinds = rawKinds.distinct().ifEmpty { kinds }
        val rawOrigins = context.args.stringList("origins").orEmpty()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        val unknownOrigins = rawOrigins.filter { it !in origins }.distinct()
        if (unknownOrigins.isNotEmpty()) {
            return "Error: unknown origins " + unknownOrigins.joinToString(", ") +
                ". Supported: " + origins.joinToString(", ") + "."
        }
        val selectedOrigins = rawOrigins.distinct().ifEmpty { listOf("local") }
        // 只有真正需要 root 的批次才要 root：本机后端写入走 root shell（LocalBackupStorage 用 ShellRootFiles），
        // 模块与分区快照即便只写云端也要用 root 读源（SuFile / dd 直读块设备）。其余「云端 + 纯应用私有
        // 数据（settings / repo / ai_settings / ai_chat）」不碰 root，就不该向用户要 root 授权。
        val needsRoot = "local" in selectedOrigins || selectedKinds.any { it == "module" || it == "partition" }
        if (needsRoot) context.requireRoot()
        val modules = context.args.stringList("modules").orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val detail = buildList {
            add("kinds=" + selectedKinds.joinToString(","))
            add("origins=" + selectedOrigins.joinToString(","))
            // 列 id 而不是数量：用户要在卡上核对自己勾的是哪几个模块
            if (modules.isNotEmpty()) add("modules=" + modules.take(8).joinToString(",") +
                if (modules.size > 8) " (+" + (modules.size - 8) + " more)" else "")
            if ("partition" in selectedKinds && "cloud" in selectedOrigins) {
                add("partition snapshots can be very large; uploading them to the cloud may take a long time")
            }
        }.joinToString(", ")
        // force = true：工具 spec 承诺「总是弹确认卡」，用户关掉逐次确认也照弹。
        if (!context.confirm(
                aiContext.getString(R.string.ai_approval_backup_run),
                detail,
                force = true,
                // scope 锁到这一批 kinds/origins：否则用户点一次「始终允许」就等于给任意批次开了常驻授权。
                scope = "backup_run:" + selectedKinds.joinToString(",") + "/" + selectedOrigins.joinToString(","),
            )
        ) {
            return context.denied()
        }
        // onProgress 是宿主回调的「正在做什么」，接到工具执行的可见提示上；
        // 备份可能传很久，没有进度用户会以为卡死。
        return service.backup(selectedKinds, selectedOrigins, modules, context.onProgress)
    }

    private suspend fun runRestore(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        val origin = context.args.requiredString("origin").trim().lowercase()
        val kind = context.args.requiredString("kind").trim().lowercase()
        if (origin !in origins) {
            return "Error: origin must be one of " + origins.joinToString(", ") + "."
        }
        if (kind !in kinds) {
            return "Error: kind must be one of " + kinds.joinToString(", ") + "."
        }
        // root 按需：本机条目读归档走 root shell（LocalBackupStorage → rootFiles）；模块/分区恢复的
        // 源安装（ksud）与 dd 直读块设备也走 root。云端 + 纯应用私有数据（settings/repo/ai_settings/
        // ai_chat）的下载与私有目录写不碰 root，就不向用户要 root 授权，口径与 backup_run 一致。
        val needsRoot = origin == "local" || kind == "module" || kind == "partition"
        if (needsRoot) context.requireRoot()
        val entryId = context.args.string("entry_id")?.trim().orEmpty()
        // 恢复方式：默认兼容（只加不删）。模型可以显式要覆盖，但覆盖也必须弹卡——
        // 下面 confirm 的 force=true 对两种模式一视同仁，不存在「覆盖模式跳过确认」的捷径。
        val mode = context.args.string("mode")?.trim()?.lowercase().orEmpty().ifEmpty { "merge" }
        if (mode != "merge" && mode != "overwrite") {
            return "Error: mode must be merge or overwrite."
        }
        if (entryId.isEmpty()) {
            // 没给条目就先给清单，让模型去问用户选哪一条；这一步不弹确认卡。
            return "No entry_id was given. Ask the user which entry to restore, " +
                "then call backup_restore again with entry_id.\n\n" +
                service.list(origin, kind)
        }
        // 恢复前先取闸门事实：分区尺寸与内核 KMI 的差异要原样摆到确认卡上，
        // 不一致也照样把两个版本号给用户看，由用户自己决定，不在这里硬拒。
        val facts = service.inspect(origin, kind, entryId, mode)
        val modeLine = if (mode == "overwrite") {
            "Restore mode: overwrite — the archive becomes the whole state; items that exist only on this device are deleted."
        } else {
            "Restore mode: compatible — only what the archive adds or updates is written; items that exist only on this device are kept."
        }
        // force = true：spec 承诺「总是弹确认卡」；scope 把授权锁到这一条条目 + 这个模式，
        // 用户点「本次请求始终允许」也只对这一条生效，换一条或换一种模式都要重新点。
        if (!context.confirm(
                aiContext.getString(R.string.ai_approval_backup_restore).orEmpty(),
                modeLine + "\n" + facts,
                force = true,
                scope = "backup_restore:" + origin + "/" + kind + "#" + entryId + "/" + mode,
            )
        ) {
            return context.denied()
        }
        // 闸门事实以前只进确认卡，模型看不到；恢复完把事实和结果一起回给模型，
        // 它才能按提示词要求把分区尺寸 / 内核 KMI 差异摆给用户。
        val restored = service.restore(origin, kind, entryId, mode, context.onProgress)
        return "Restore mode: " + mode + "\nRestore gate facts (shown to the user):\n" + facts +
            "\n\n" + restored
    }

    private suspend fun runDelete(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        val origin = context.args.requiredString("origin").trim().lowercase()
        val kind = context.args.requiredString("kind").trim().lowercase()
        if (origin !in origins) {
            return "Error: origin must be one of " + origins.joinToString(", ") + "."
        }
        if (kind !in kinds) {
            return "Error: kind must be one of " + kinds.joinToString(", ") + "."
        }
        // 删除只碰存储后端：本机后端走 root shell（LocalBackupStorage → rootFiles.delete），
        // 云端 WebDAV 删除是 HTTP 调用、不碰 root；所以只在本机一侧要 root。
        if (origin == "local") context.requireRoot()
        val entryIds = context.args.stringList("entry_ids").orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (entryIds.isEmpty()) {
            return "Error: entry_ids is required. List that origin and kind first, then pass the ids to delete."
        }
        val detail = buildString {
            append(origin)
            append(" / ")
            append(kind)
            append(": ")
            // 卡上要能核对自己删的是哪几条：列到 20 条，再多给数量（每条截断，长度可控）
            append(entryIds.take(20).joinToString(", ") { it.take(120) })
            if (entryIds.size > 20) {
                append(", and ")
                append(entryIds.size - 20)
                append(" more")
            }
        }
        // force = true：spec 承诺「总是弹确认卡」；scope 把授权锁到这批 entry_ids，
        // 否则用户点「本次请求始终允许」后本轮任意 ids 都能删。
        if (!context.confirm(
                aiContext.getString(R.string.ai_approval_backup_delete),
                detail,
                force = true,
                scope = "backup_delete:" + origin + "/" + kind + "#" +
                    entryIds.sorted().joinToString(","),
            )
        ) {
            return context.denied()
        }
        return service.delete(origin, kind, entryIds, context.onProgress)
    }

    private suspend fun runImport(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        // 导入无论哪种类别都收编进本机后端：归档经 root shell 复制进 staging 再改本机索引，
        // 不经过云端（WebDAV），所以这里无条件要 root，类别无关。
        context.requireRoot()
        val kind = context.args.requiredString("kind").trim().lowercase()
        if (kind !in kinds) {
            return "Error: kind must be one of " + kinds.joinToString(", ") + "."
        }
        // 导入要先拿到用户选的文件，选完再弹确认卡；归档名里带的类别优先于传入的 kind。
        context.onProgress("Waiting for a backup archive…")
        val uri = context.onPickFile(
            AiFilePickerMode.OPEN_FILE,
            aiContext.getString(R.string.ai_pick_file_title),
            "",
        ) ?: return "User cancelled the file picker."
        val detail = buildList {
            add("kind=" + kind)
            // lastPathSegment 是 URL 编码过的（中文名会变成 %E6%8B%93%E5%B1%95），先解码再展示
            add("file=" + Uri.decode(uri.lastPathSegment.orEmpty()))
        }.joinToString(", ")
        // force = true：spec 承诺「总是弹确认卡」，用户关掉逐次确认也照弹。
        if (!context.confirm(
                aiContext.getString(R.string.ai_approval_backup_import),
                detail,
                force = true,
                // 导入会往本机写归档文件，风险与删除同级：scope 锁到这一次选中的文件。
                scope = "backup_import:" + uri,
            )
        ) {
            return context.denied()
        }
        return service.importSaf(uri, kind, context.onProgress)
    }

    private suspend fun runOverview(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        // 概览要数本机那一侧的条目，读本机走 root shell，所以和别的备份工具一样要 root。
        context.requireRoot()
        return service.overview()
    }

    private suspend fun runList(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        val origin = context.args.string("origin")?.trim()?.lowercase() ?: "local"
        if (origin !in origins) {
            return "Error: origin must be one of " + origins.joinToString(", ") + "."
        }
        val kind = context.args.string("kind")?.trim()?.lowercase() ?: "module"
        if (kind !in kinds) {
            return "Error: kind must be one of " + kinds.joinToString(", ") + "."
        }
        // 只列举本机那一侧才需要 root（root shell 读目录）；云端走 WebDAV，不碰 root。
        if (origin == "local") context.requireRoot()
        return service.list(origin, kind)
    }

    private suspend fun runAuto(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        // 给了值却解析不出来要报错，不能像 boolean() 那样悄悄当没给：
        // 那会让用户以为开关改了，实际一个都没动，还会静默走成只读路径。
        val flagKeys = listOf("after_install", "local", "cloud")
        val badFlags = flagKeys.filter { key ->
            val element = context.args[key] ?: return@filter false
            // 对象/数组不是布尔形态：JsonPrimitive 之外的结构直接判畸形，不能静默当未传。
            if (element !is JsonPrimitive) return@filter true
            val text = element.contentOrNull?.trim().orEmpty()
            text.isNotEmpty() && context.args.boolean(key) == null
        }
        if (badFlags.isNotEmpty()) {
            return "Error: " + badFlags.joinToString(", ") + " must be true or false."
        }
        val afterInstall = context.args.boolean("after_install")
        val local = context.args.boolean("local")
        val cloud = context.args.boolean("cloud")
        if (afterInstall == null && local == null && cloud == null) {
            // 三个都省略＝只读：只回当前开关与最近一次记录，不弹确认卡。
            return service.autoStatus()
        }
        val detail = buildList {
            afterInstall?.let { add("after_install=" + if (it) "on" else "off") }
            local?.let { add("local=" + if (it) "on" else "off") }
            cloud?.let { add("cloud=" + if (it) "on" else "off") }
        }.joinToString(", ")
        // force = true：spec 承诺「只要给值就弹确认卡」，用户关掉逐次确认也照弹。
        if (!context.confirm(
                aiContext.getString(R.string.ai_approval_backup_auto),
                detail,
                force = true,
                // scope 锁到这次改的那几个开关：换个开关组合要重新确认。
                scope = "backup_auto:" + detail,
            )
        ) {
            return context.denied()
        }
        return service.autoConfigure(afterInstall, local, cloud)
    }

    private suspend fun runCloud(context: AiToolContext): String {
        val service = context.host.backup ?: return NO_SERVICE
        context.requireCapability(AiCapability.BACKUP)
        // 只读且不要 root：读的是本机设置，不碰 root shell，也不改任何凭据。
        return service.cloudStatus()
    }
}
