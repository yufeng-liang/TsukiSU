package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 维护与诊断工具组：SU 日志、SELinux 模式、诊断报告、内核模块黑名单。
 *
 * 授权顺序固定为「能力开关 → root → 确认卡」：
 * 只读工具不弹确认卡；写工具一律 force = true，因为这里每一项都会真的改动设备状态。
 * 具体的数据层调用都在宿主侧 AiMaintenanceController，这里只做参数校验与确认卡拼装。
 */
internal object MaintenanceToolGroup : AiToolGroup {

    private const val NO_SERVICE =
        "This manager build does not expose maintenance actions. Tell the user to update the manager app."

    /** 与数据层同口径：单次最多读 1000 行。 */
    private const val MAX_LOG_LINES = 1000

    /** 与 app 侧 MAX_BLOCK_MODULES_LEN 同口径（ai 模块不能依赖 app，所以这里各写一份）。 */
    private const val MAX_BLOCK_MODULES_LEN = 255

    /** 与 app 侧 KernelModulesParser 同口径：合法名字只允许字母、数字与下划线。 */
    private val SAFE_MODULE_NAME = Regex("^[A-Za-z0-9_]{1,64}$")

    /**
     * 把用户/模型给的模块名规范成真正会写进 ksu_config 的形式：去目录、去 .ko、横线换下划线。
     * 必须在弹卡前做完，否则卡片显示 foo-bar.ko、落盘却是 foo_bar，用户批准的不是同一份东西。
     */
    private fun canonicalName(raw: String): String {
        var name = raw.trim()
        val slash = name.lastIndexOfAny(charArrayOf('/', '\\'))
        if (slash >= 0) name = name.substring(slash + 1)
        if (name.endsWith(".ko")) name = name.dropLast(3)
        return name.replace('-', '_')
    }

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "maintenance_status",
            description = "Read the maintenance state of the device: whether SU logging is enabled, the SU log" +
                " files with size and modification time, the current SELinux mode, and the configured kernel" +
                " module blocklist. Read-only; call this before any other maintenance tool.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "maintenance_read_sulog",
            description = "Read the tail of one SU log file. The file name must be one returned by" +
                " maintenance_status. At most 1000 lines are returned; older lines are truncated.",
            parameters = AiTools.objectSchema(
                "file" to AiTools.stringSchema(
                    "SU log file name exactly as listed by maintenance_status, for example sulog-2025-01-01.log.",
                ),
                "lines" to buildJsonObject {
                    put("type", "integer")
                    put("description", "How many trailing lines to return, 1 to 1000. Defaults to 200.")
                },
                required = listOf("file"),
            ),
        ),
        AiToolSpec(
            name = "maintenance_clean_sulog",
            description = "Clear all lines of one SU log file while keeping the file itself. The cleared lines" +
                " cannot be recovered.",
            parameters = AiTools.objectSchema(
                "file" to AiTools.stringSchema("SU log file name exactly as listed by maintenance_status."),
                required = listOf("file"),
            ),
        ),
        AiToolSpec(
            name = "maintenance_delete_sulog",
            description = "Delete one SU log file permanently. The deleted file cannot be recovered.",
            parameters = AiTools.objectSchema(
                "file" to AiTools.stringSchema("SU log file name exactly as listed by maintenance_status."),
                required = listOf("file"),
            ),
        ),
        AiToolSpec(
            name = "maintenance_set_sulog_enabled",
            description = "Turn SU logging on or off. The setting is persisted so it survives a reboot.",
            parameters = AiTools.objectSchema(
                "enabled" to AiTools.boolSchema("true to record SU events, false to stop recording them."),
                required = listOf("enabled"),
            ),
        ),
        AiToolSpec(
            name = "maintenance_set_selinux",
            description = "Switch SELinux between permissive and enforcing at runtime. Turning it off lowers" +
                " system security and is meant for debugging only.",
            parameters = AiTools.objectSchema(
                "permissive" to AiTools.boolSchema("true for permissive, false for enforcing."),
                required = listOf("permissive"),
            ),
        ),
        AiToolSpec(
            name = "maintenance_export_bugreport",
            description = "Collect a diagnostic archive (logs, props, mounts, module state and more) and return" +
                " its path and file list. It runs many root commands and can take a long time.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "maintenance_kernel_blocklist",
            description = "Read the kernel module blocklist: the configured names, the active list, the" +
                " device blocklist and how many configured modules the boot process needs. Read-only.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "maintenance_set_kernel_blocklist",
            description = "Replace the kernel module blocklist with the given module names. An empty list" +
                " clears it. Blocking a module the boot process needs can leave the device unbootable.",
            parameters = AiTools.objectSchema(
                "modules" to AiTools.stringArraySchema(
                    "Module names to block, for example oplus_secure_guard. Names may omit the .ko suffix" +
                        " and use dashes. An empty array clears the blocklist.",
                ),
                required = listOf("modules"),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "maintenance_status" -> status(context)
        "maintenance_read_sulog" -> readSuLog(context)
        "maintenance_clean_sulog" -> cleanSuLog(context)
        "maintenance_delete_sulog" -> deleteSuLog(context)
        "maintenance_set_sulog_enabled" -> setSuLogEnabled(context)
        "maintenance_set_selinux" -> setSelinux(context)
        "maintenance_export_bugreport" -> exportBugreport(context)
        "maintenance_kernel_blocklist" -> kernelBlocklist(context)
        "maintenance_set_kernel_blocklist" -> setKernelBlocklist(context)
        else -> error("MaintenanceToolGroup does not handle the tool " + context.name)
    }

    private suspend fun status(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        return service.status()
    }

    private suspend fun readSuLog(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val file = context.args.requiredString("file").trim()
        if (file.isEmpty()) return "Error: file is empty."
        val lines = (context.args.int("lines") ?: 200).coerceIn(1, MAX_LOG_LINES)
        return service.readSuLog(file, lines)
    }

    private suspend fun cleanSuLog(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val file = context.args.requiredString("file").trim()
        if (file.isEmpty()) return "Error: file is empty."
        val detail = buildList {
            add("file: " + file)
            add("action: clear every recorded line, keep the file itself")
            add(aiContext.getString(R.string.ai_risk_body_maintenance_write))
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_clean_sulog),
            detail = detail,
            force = true,
            scope = "maintenance_clean_sulog:" + file,
        )
        if (!approved) return context.denied()
        return service.cleanSuLog(file)
    }

    private suspend fun deleteSuLog(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val file = context.args.requiredString("file").trim()
        if (file.isEmpty()) return "Error: file is empty."
        val detail = buildList {
            add("file: " + file)
            add("action: delete the file permanently, it cannot be recovered")
            add(aiContext.getString(R.string.ai_risk_body_maintenance_write))
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_delete_sulog),
            detail = detail,
            force = true,
            scope = "maintenance_delete_sulog:" + file,
        )
        if (!approved) return context.denied()
        return service.deleteSuLog(file)
    }

    private suspend fun setSuLogEnabled(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val enabled = context.args.boolean("enabled")
            ?: return "Error: enabled must be true or false."
        val target = if (enabled) "on" else "off"
        val detail = buildList {
            add("su logging: " + target)
            if (!enabled) {
                add("No SU event is recorded while logging is off, so anything that happens in the meantime " +
                    "is lost for good; there is no backfill after it is turned back on.")
            }
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_sulog_switch),
            detail = detail,
            force = true,
            scope = "maintenance_set_sulog_enabled:" + enabled,
        )
        if (!approved) return context.denied()
        return service.setSuLogEnabled(enabled)
    }

    private suspend fun setSelinux(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val permissive = context.args.boolean("permissive")
            ?: return "Error: permissive must be true or false."
        val target = if (permissive) "permissive" else "enforcing"
        val detail = buildList {
            add("target mode: " + target)
            // 只有切到 permissive 才是降低安全性；切回 enforcing 时挂这条警告是噪音。
            if (permissive) {
                add(aiContext.getString(R.string.ai_maintenance_selinux_warning))
            }
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_selinux),
            detail = detail,
            force = true,
            scope = "maintenance_set_selinux:" + permissive,
        )
        if (!approved) return context.denied()
        return service.setSelinuxPermissive(permissive)
    }

    private suspend fun exportBugreport(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val detail = buildList {
            add(aiContext.getString(R.string.ai_maintenance_bugreport_detail))
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_bugreport),
            detail = detail,
            force = true,
            scope = "maintenance_export_bugreport",
        )
        if (!approved) return context.denied()
        // 打包是长任务：先给界面一句进度提示，避免等待期间卡片上什么都不动。
        // 宿主侧 exportBugreport 目前没有阶段回调，分段进度待宿主 SPI 补充后再透传。
        context.onProgress(aiContext.getString(R.string.ai_maintenance_bugreport_progress))
        return service.exportBugreport()
    }

    private suspend fun kernelBlocklist(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        return service.kernelBlocklist()
    }

    private suspend fun setKernelBlocklist(context: AiToolContext): String {
        context.requireCapability(AiCapability.MAINTENANCE)
        context.requireRoot()
        val service = context.host.maintenance ?: return NO_SERVICE
        val modules = context.args.stringList("modules")
            ?: return "Error: modules must be an array of module names."
        // 先规范成真正会落盘的名字，再做合法性校验：非法名在弹卡前就返回，不让用户确认一份做不到的改动。
        val names = modules.map { name -> canonicalName(name) }
            .filter { name -> name.isNotEmpty() }
            .distinct()
            .sorted()
        val invalid = names.filterNot { name -> SAFE_MODULE_NAME.matches(name) }
        if (invalid.isNotEmpty()) {
            return "Error: invalid module names " + invalid.joinToString(", ") +
                ". A name must be 1-64 characters of a-z, A-Z, 0-9 or _."
        }
        val joined = names.joinToString(",")
        if (joined.length > MAX_BLOCK_MODULES_LEN) {
            return "Error: the blocklist would be " + joined.length + " bytes, above the " +
                MAX_BLOCK_MODULES_LEN + " byte limit. Block fewer modules."
        }
        val detail = buildList {
            add("action: replace the whole blocklist, not add to it")
            if (names.isEmpty()) {
                add("new blocklist: (empty, no module is blocked)")
            } else {
                add("new blocklist (" + names.size + " modules):")
                names.forEach { name -> add("  - " + name) }
            }
            add("Only the running copy of ksu_config is rewritten. The boot image is not patched, so this" +
                " takes effect only after the boot image is patched again, and the running copy is lost on reboot.")
            add(aiContext.getString(R.string.ai_maintenance_blocklist_warning))
            add(aiContext.getString(R.string.ai_risk_body_maintenance_write))
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_maintenance_blocklist),
            detail = detail,
            force = true,
            allowRemember = false,
            scope = "maintenance_set_kernel_blocklist:" + names.joinToString(","),
        )
        if (!approved) return context.denied()
        return service.setKernelBlocklist(names)
    }
}
