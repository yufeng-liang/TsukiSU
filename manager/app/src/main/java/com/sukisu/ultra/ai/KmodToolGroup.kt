package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.net.Uri
import com.sukisu.ultra.ai.host.AiKernelModuleController

/**
 * 内核模块（kmod）工具组：安装松散 .ko、查看状态、修改加载方式、加载/卸载/删除。
 *
 * 权限：读走 MODULE_DATA，写走 MODULE_OPS；六个工具全部要 root，因为底层是 ksud kmod。
 * 确认卡：所有写操作 force；安装/删除不可撤销，allowRemember=false；加载/卸载可逆，
 * 但每次仍要用户看见具体模块名。
 */
internal object KmodToolGroup : AiToolGroup {

    private const val NO_SERVICE =
        "This manager build does not expose kernel module actions. Tell the user to update the manager app."

    private val methods = listOf("ksud", "system", "custom")
    private val bootStages = listOf("off", "post-fs-data", "service")

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "kmod_list",
            description = "List kernel modules managed by ksud: name, loaded state, load method, " +
                "boot stage, file presence, declared dependencies and parameters, plus modules " +
                "blocked by the running kernel. Read-only; it still needs root because the list " +
                "comes from ksud. Call it before any kernel module write.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "kmod_install",
            description = "Install a loose kernel module (.ko) or a zip archive containing one. " +
                "The file is copied into /data/adb/kmods and registered with ksud; loading it now " +
                "affects the running kernel immediately. The file picker is shown first, then the " +
                "user sees a confirmation. A module built for a different kernel version will be " +
                "rejected or fail to load, so check the kernel release first with kmod_list.",
            parameters = AiTools.objectSchema(
                "name" to AiTools.stringSchema(
                    "Optional module name; letters, digits and underscores only. Omit to use the " +
                        "name declared by the .ko or the file name.",
                ),
                "method" to AiTools.enumSchema(
                    "How ksud should load the module. Defaults to ksud.",
                    methods,
                ),
                "command" to AiTools.stringSchema(
                    "Command for method=custom. %s is replaced by the .ko path and %a by the parameters. " +
                        "This command runs as root at boot; do not chain extra commands with ; | & $() backticks " +
                        "redirects or newlines unless the user explicitly asked for it. The full command is " +
                        "shown on the confirmation card before anything is loaded.",
                ),
                "boot_stage" to AiTools.enumSchema(
                    "When the module loads during boot. Defaults to off.",
                    bootStages,
                ),
                "load_now" to AiTools.boolSchema(
                    "Load the module immediately after installing. Defaults to false.",
                ),
                "params" to AiTools.stringSchema(
                    "Load parameters passed to insmod, for example debug=1. Optional.",
                ),
            ),
        ),
        AiToolSpec(
            name = "kmod_update",
            description = "Change an installed kernel module: load method, custom command, load " +
                "parameters or boot stage. Does not change the .ko file. Set reload=true only when " +
                "the user wants the running kernel updated now; otherwise the change applies on the " +
                "next boot. Ask the user before calling this.",
            parameters = AiTools.objectSchema(
                "name" to AiTools.stringSchema("Module name exactly as shown by kmod_list."),
                "method" to AiTools.enumSchema(
                    "New load method. Omit to keep the current one.",
                    methods,
                ),
                "command" to AiTools.stringSchema(
                    "New custom command; only meaningful with method=custom. Omit to keep it. It runs as root " +
                        "at boot: avoid shell separators or substitution ($(), backticks, pipes, redirects, " +
                        "newlines) unless the user explicitly asked for it.",
                ),
                "params" to AiTools.stringSchema(
                    "New load parameters. Send an empty string to clear them; omit to keep them.",
                ),
                "boot_stage" to AiTools.enumSchema(
                    "New boot stage. Omit to keep the current one.",
                    bootStages,
                ),
                "reload" to AiTools.boolSchema(
                    "Unload and load the module again immediately after the update. Defaults to false.",
                ),
                required = listOf("name"),
            ),
        ),
        AiToolSpec(
            name = "kmod_load",
            description = "Load an installed kernel module into the running kernel now. The module " +
                "file must already be installed and its dependencies must be present. Ask the user " +
                "before calling this.",
            parameters = AiTools.objectSchema(
                "name" to AiTools.stringSchema("Module name exactly as shown by kmod_list."),
                required = listOf("name"),
            ),
        ),
        AiToolSpec(
            name = "kmod_unload",
            description = "Unload a kernel module from the running kernel without deleting its " +
                "file or manifest entry. Modules that depend on it may stop working. Ask the user " +
                "before calling this.",
            parameters = AiTools.objectSchema(
                "name" to AiTools.stringSchema("Module name exactly as shown by kmod_list."),
                required = listOf("name"),
            ),
        ),
        AiToolSpec(
            name = "kmod_remove",
            description = "Remove a kernel module. A module installed by this manager is unloaded " +
                "with its dependents, then its file and manifest entry are deleted; a module that " +
                "was loaded outside the manager is only unloaded. There is no undo. Ask the user " +
                "before calling this.",
            parameters = AiTools.objectSchema(
                "name" to AiTools.stringSchema("Module name exactly as shown by kmod_list."),
                required = listOf("name"),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "kmod_list" -> list(context)
        "kmod_install" -> install(context)
        "kmod_update" -> update(context)
        "kmod_load" -> load(context)
        "kmod_unload" -> unload(context)
        "kmod_remove" -> remove(context)
        else -> error("KmodToolGroup does not handle the tool " + context.name)
    }

    private suspend fun list(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_DATA)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        return service.list()
    }

    private suspend fun install(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        val name = context.args.string("name")?.trim()?.takeIf { it.isNotEmpty() }
        val method = context.args.string("method")?.trim()?.takeIf { it.isNotEmpty() }
        val command = context.args.string("command")?.trim()?.takeIf { it.isNotEmpty() }
        val bootStage = context.args.string("boot_stage")?.trim()?.takeIf { it.isNotEmpty() }
        val loadNow = context.args.boolean("load_now") ?: false
        val params = context.args.string("params")
        if (method != null && method !in methods) {
            return "Error: method must be one of " + methods.joinToString(", ") + "."
        }
        if (bootStage != null && bootStage !in bootStages) {
            return "Error: boot_stage must be one of " + bootStages.joinToString(", ") + "."
        }
        // 非 custom 方法跑的是内置固定流程，不接受自定义命令；命令只对 method=custom 有意义，
        // 与宿主 AiKernelModuleController 的校验口径对齐。method 缺省落 ksud。
        if (command != null && method != "custom") {
            return "Error: command is only accepted for method=custom; " +
                (method ?: "ksud") + " modules run the fixed built-in flow."
        }
        context.onProgress("Waiting for a kernel module file…")
        val uri = context.onPickFile(
            AiFilePickerMode.OPEN_FILE,
            aiContext.getString(R.string.ai_pick_file_title),
            "",
        ) ?: return "User cancelled the file picker."
        val fileName = Uri.decode(uri.lastPathSegment.orEmpty())
        // custom 命令要在确认卡上原样回显；引号外命中的 shell 元字符单独列风险，
        // 有风险时不允许把这次同意存下来复用。
        val customDanger = if (method == "custom") {
            AiKernelModuleController.customCommandDanger(command.orEmpty())
        } else {
            emptyList()
        }
        val detail = buildList {
            add("file: " + fileName.ifBlank { uri.toString() })
            if (name != null) add("name: " + name)
            add("method: " + (method ?: "ksud"))
            if (command != null) add("command: " + command)
            add("boot stage: " + (bootStage ?: "off"))
            add("load now: " + loadNow)
            add(aiContext.getString(R.string.ai_kmod_confirm_install))
            if (customDanger.isNotEmpty()) {
                add(aiContext.getString(R.string.ai_fix_tools_kmod_custom_warning, customDanger.joinToString(" ")))
            }
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_kmod_install),
            detail = detail,
            force = true,
            allowRemember = false,
            scope = "kmod_install:" + uri,
        )
        if (!approved) return context.denied()
        return service.install(uri, name, method, command, bootStage, loadNow, params)
    }

    private suspend fun update(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        val name = context.args.requiredString("name").trim()
        if (name.isEmpty()) return "Error: name is empty."
        val method = context.args.string("method")?.trim()?.takeIf { it.isNotEmpty() }
        val command = context.args.string("command")
        val params = context.args.string("params")
        val bootStage = context.args.string("boot_stage")?.trim()?.takeIf { it.isNotEmpty() }
        val reload = context.args.boolean("reload") ?: false
        if (method != null && method !in methods) {
            return "Error: method must be one of " + methods.joinToString(", ") + "."
        }
        if (bootStage != null && bootStage !in bootStages) {
            return "Error: boot_stage must be one of " + bootStages.joinToString(", ") + "."
        }
        // 非 custom 方法不接受命令：显式传了就报错。method 省略时沿用当前方法，工具层无从知道，
        // 交由宿主 AiKernelModuleController 校验（宿主在非 custom 时会清掉残留命令）。
        if (method != null && method != "custom" && command != null) {
            return "Error: command is only accepted for method=custom; $method modules run the fixed built-in flow."
        }
        // custom 命令原样回显；引号外的元字符列风险，有风险时不记住这次同意。
        val customDanger = if (method == "custom") {
            AiKernelModuleController.customCommandDanger(command.orEmpty())
        } else {
            emptyList()
        }
        val detail = buildList {
            add("module: " + name)
            if (method != null) add("method -> " + method)
            if (command != null) add("command -> " + command)
            if (params != null) add("params -> " + params)
            if (bootStage != null) add("boot stage -> " + bootStage)
            add("reload now: " + reload)
            add(aiContext.getString(R.string.ai_kmod_confirm_update))
            if (customDanger.isNotEmpty()) {
                add(aiContext.getString(R.string.ai_fix_tools_kmod_custom_warning, customDanger.joinToString(" ")))
            }
        }.joinToString("\n")
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_kmod_update),
            detail = detail,
            force = true,
            allowRemember = customDanger.isEmpty(),
            scope = "kmod_update:" + name,
        )
        if (!approved) return context.denied()
        return service.update(name, method, command, params, bootStage, reload)
    }

    private suspend fun load(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        val name = context.args.requiredString("name").trim()
        if (name.isEmpty()) return "Error: name is empty."
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_kmod_load),
            detail = "module: " + name + "\n" + aiContext.getString(R.string.ai_kmod_confirm_load),
            force = true,
            allowRemember = true,
            scope = "kmod_load:" + name,
        )
        if (!approved) return context.denied()
        return service.load(name)
    }

    private suspend fun unload(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        val name = context.args.requiredString("name").trim()
        if (name.isEmpty()) return "Error: name is empty."
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_kmod_unload),
            detail = "module: " + name + "\n" + aiContext.getString(R.string.ai_kmod_confirm_unload),
            force = true,
            allowRemember = true,
            scope = "kmod_unload:" + name,
        )
        if (!approved) return context.denied()
        return service.unload(name)
    }

    private suspend fun remove(context: AiToolContext): String {
        context.requireCapability(AiCapability.MODULE_OPS)
        context.requireRoot()
        val service = context.host.kernelModules ?: return NO_SERVICE
        val name = context.args.requiredString("name").trim()
        if (name.isEmpty()) return "Error: name is empty."
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_kmod_remove),
            detail = "module: " + name + "\n" + aiContext.getString(R.string.ai_kmod_confirm_remove),
            force = true,
            allowRemember = false,
            scope = "kmod_remove:" + name,
        )
        if (!approved) return context.denied()
        return service.remove(name)
    }
}
