package com.sukisu.ultra.ai
import com.sukisu.ultra.R

/**
 * 模块写操作工具组：把 [AiModuleOpsService] 的五个动作暴露成模型工具。
 *
 * 分工和换包名工具组一致 —— 这一层只做助手侧的三件事，具体命令全在宿主侧的
 * AiModuleOpsController 里：
 *  1) 能力开关：读详情/查更新走 MODULE_DATA，启用、禁用、卸载、执行脚本走 MODULE_OPS，
 *     没开就抛权限卡片，别让模型硬试；
 *  2) root 门槛：五个工具全都要 root —— 读详情与查更新也走 ModuleRepositoryImpl.getModules()，
 *     底层是 root shell，没有 root 时会退化成 sh 拿到空输出，模型看到的是解析错误而不是权限卡；
 *  3) 确认卡：写操作一律 force（不依赖「免确认」设置）。
 *
 * 为什么卸载与执行脚本还要 allowRemember = false：确认卡的「记住」是为了省掉重复的同类授权，
 * 但卸载会把模块从系统里拿掉、脚本内容不可预知且以 root 执行，一次误点没有撤销路径，
 * 所以就算 force 已经绕过免确认设置，也不允许把这次同意存下来复用。
 *
 * 启用/禁用保留 allowRemember（默认 true）：它可逆，用户连续调几个模块的开关是常见操作。
 */
internal object ModuleOpsToolGroup : AiToolGroup {

    /** 宿主没有挂载模块操作服务时的统一回话，提示模型别自己编流程。 */
    private const val NO_SERVICE =
        "This manager build does not expose module actions. Tell the user to update the manager app."

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "module_ops_detail",
            description = "Read one installed module: id, name, author, version and version code, " +
                "enabled state, whether an update or a removal is pending, metamodule and Zygisk " +
                "flags, whether it ships an action script or a WebUI, its preinit state and its " +
                "description. Read-only: it changes nothing, but it still needs root access because " +
                "the module list is read through a root shell. Call it before any module write so " +
                "you know the current state instead of assuming it.",
            parameters = AiTools.objectSchema(
                "module_id" to AiTools.stringSchema(
                    "Module id exactly as listed by the installed modules tool, for example " +
                        "zygisk_lsposed. It is the directory name under the module root, not the " +
                        "display name.",
                ),
                required = listOf("module_id"),
            ),
        ),
        AiToolSpec(
            name = "module_ops_set_enabled",
            description = "Enable or disable an installed module. This runs ksud as root and only " +
                "changes the state stored on disk: modules are loaded at boot, so nothing about " +
                "the running system changes until the user reboots. Tell the user a reboot is " +
                "needed. Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "module_id" to AiTools.stringSchema(
                    "Module id exactly as listed by the installed modules tool.",
                ),
                "enabled" to AiTools.boolSchema(
                    "true to enable the module, false to disable it.",
                ),
                required = listOf("module_id", "enabled"),
            ),
        ),
        AiToolSpec(
            name = "module_ops_uninstall",
            description = "Remove an installed module. ksud only marks it for removal: the files " +
                "stay on disk and the module keeps loading until the device reboots, so always " +
                "tell the user to reboot to actually remove it. Removing a metamodule breaks the " +
                "modules that load through it. Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "module_id" to AiTools.stringSchema(
                    "Module id exactly as listed by the installed modules tool.",
                ),
                required = listOf("module_id"),
            ),
        ),
        AiToolSpec(
            name = "module_ops_run_action",
            description = "Run the action script a module ships (the same script the Modules page " +
                "runs). The script runs as root with the global mount namespace, its content is " +
                "not known to the manager, and the manager only learns whether it exited " +
                "successfully. Only works for an enabled module that is not waiting for an update " +
                "or a removal. Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "module_id" to AiTools.stringSchema(
                    "Module id exactly as listed by the installed modules tool.",
                ),
                required = listOf("module_id"),
            ),
        ),
        AiToolSpec(
            name = "module_ops_check_updates",
            description = "Check installed modules for available updates by fetching each " +
                "module update JSON. Read-only but still needs root access (the module list is " +
                "read through a root shell), no arguments. At most 20 modules are checked per call " +
                "and each check gives up after 5 seconds. An empty result can also mean the fetch " +
                "failed or the device is offline, so never claim a module is up to date from this " +
                "output alone.",
            parameters = AiTools.objectSchema(),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "module_ops_detail" -> detail(context)
        "module_ops_set_enabled" -> setEnabled(context)
        "module_ops_uninstall" -> uninstall(context)
        "module_ops_run_action" -> runAction(context)
        "module_ops_check_updates" -> checkUpdates(context)
        else -> error("ModuleOpsToolGroup does not handle the tool " + context.name)
    }

    // ---------- 只读 ----------

    private suspend fun detail(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_DATA)
        context.requireRoot()
        val service = context.host.moduleOps ?: return NO_SERVICE
        return service.detail(context.args.requiredString("module_id").trim())
    }

    private suspend fun checkUpdates(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_DATA)
        context.requireRoot()
        val service = context.host.moduleOps ?: return NO_SERVICE
        return service.checkUpdates()
    }

    // ---------- 写 ----------

    private suspend fun setEnabled(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.moduleOps ?: return NO_SERVICE
        val moduleId = context.args.requiredString("module_id").trim()
        if (moduleId.isEmpty()) return "Error: module_id is empty."
        val enabled = context.args.requiredBoolean("enabled")

        val detail = buildList {
            add("module: " + moduleId)
            add("change: " + (if (enabled) "enable" else "disable"))
            add(aiContext.getString(R.string.ai_module_confirm_boot_required))
            add(aiContext.getString(R.string.ai_module_confirm_disabled_no_action))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(
                if (enabled) R.string.ai_approval_module_enable else R.string.ai_approval_module_disable,
            ),
            detail = detail,
            // 写操作一律 force：不依赖「免确认」设置。
            force = true,
            // 启用/禁用可逆，允许用户记住这次同意。
            allowRemember = true,
            // scope 必须带上目标状态：只锁模块 id 的话，用户批准过一次「启用 foo」，
            // 同一会话里方向相反的「禁用 foo」会被静默放行。
            scope = "module_set_enabled:" + moduleId + ":" + enabled,
        )
        if (!approved) return context.denied()
        return service.setEnabled(moduleId, enabled)
    }

    private suspend fun uninstall(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.moduleOps ?: return NO_SERVICE
        val moduleId = context.args.requiredString("module_id").trim()
        if (moduleId.isEmpty()) return "Error: module_id is empty."

        val detail = buildList {
            add("module: " + moduleId)
            add(aiContext.getString(R.string.ai_module_confirm_uninstall_pending))
            // 文案本身写成条件句：宿主只回渲染好的文本，工具层拿不到 metamodule 标志，
            // 与其猜，不如让这句话在非 metamodule 上读起来也只是「如果……则……」。
            add(aiContext.getString(R.string.ai_module_confirm_uninstall_metamodule))
            add(aiContext.getString(R.string.ai_module_confirm_uninstall_no_undo))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_module_uninstall),
            detail = detail,
            force = true,
            // 卸载不可撤销且会牵连依赖它的模块，不允许记住这次同意。
            allowRemember = false,
            scope = "module_uninstall:" + moduleId,
        )
        if (!approved) return context.denied()
        return service.uninstall(moduleId)
    }

    private suspend fun runAction(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.moduleOps ?: return NO_SERVICE
        val moduleId = context.args.requiredString("module_id").trim()
        if (moduleId.isEmpty()) return "Error: module_id is empty."

        val detail = buildList {
            add("module: " + moduleId)
            add(aiContext.getString(R.string.ai_module_confirm_action_root_global))
            add(aiContext.getString(R.string.ai_module_confirm_action_unknown))
            add(aiContext.getString(R.string.ai_module_confirm_action_exit_only))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_module_action),
            detail = detail,
            force = true,
            // 脚本内容不可预知，不允许记住这次同意。
            allowRemember = false,
            scope = "module_run_action:" + moduleId,
        )
        if (!approved) return context.denied()
        return service.runAction(moduleId)
    }
}
