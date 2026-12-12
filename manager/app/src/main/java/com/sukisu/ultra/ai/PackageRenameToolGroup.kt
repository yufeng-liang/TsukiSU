package com.sukisu.ultra.ai
import com.sukisu.ultra.R

/**
 * 换包名工具组：把 [AiPackageRenameService] 的两个动作暴露成模型工具。
 *
 * 这一层只做「助手侧」的三件事，具体动作全部在宿主侧的 AiPackageRenameController 里：
 *  1) 能力开关（PACKAGE_RENAME）——没开就抛权限卡片，别让模型硬试；
 *  2) root 门槛——换包名要重打包 APK、走系统安装器、读 packages.list 登记，没有 root 根本走不完；
 *  3) 确认卡——改名不可逆（旧包名不会自己回来），所以每次都要 force 确认。
 *
 * 为什么这里还要 allowRemember = false：确认卡的「记住」是为了省掉重复的同类授权，
 * 而换包名每次的目标包名、证书、安装结果都不同，一次失败的代价是管理器从桌面消失、
 * 只能靠 adb 救回来。所以就算 force 已经绕过「免确认」设置，也不允许把这次同意存下来
 * 复用（和 run_shell 的做法一致）。
 */
internal object PackageRenameToolGroup : AiToolGroup {

    /** 宿主没有挂载换包名服务时的统一回话，提示模型别自己编流程。 */
    private const val NO_SERVICE =
        "This manager build does not expose package rename. Tell the user to update the manager app."

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "package_rename_status",
            description = "Read the package rename state: the current package name, whether a " +
                "rename is unfinished or was interrupted, the last finished rename, and the rules " +
                "a target package name must satisfy. Read-only, no arguments.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "package_rename",
            description = "Rename the manager package. This rebuilds and reinstalls the manager " +
                "under a new package name and registers it with the kernel, so the launcher icon " +
                "changes, root must be granted again, and a failure can make the manager disappear " +
                "from the launcher. Always call package_rename_status first and confirm the target " +
                "with the user before calling this.",
            parameters = AiTools.objectSchema(
                "package_name" to AiTools.stringSchema(
                    "Target package name, for example com.example.manager. At least two " +
                        "dot-separated segments, ASCII letters, digits and underscores only, must " +
                        "start with a letter, must not be installed already, and must not use a " +
                        "reserved prefix such as android, androidx, com.android, com.google, java, " +
                        "kotlin or com.sukisu.",
                ),
                required = listOf("package_name"),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "package_rename_status" -> status(context)
        "package_rename" -> rename(context)
        else -> error("PackageRenameToolGroup does not handle the tool " + context.name)
    }

    // ---------- 只读：状态 ----------

    private suspend fun status(context: AiToolContext): String {
        // 只读也要过能力开关：状态里带包名与恢复建议，属于换包名这个功能域的信息。
        context.requireCapability(AiCapability.PACKAGE_RENAME)
        val service = context.host.packageRename ?: return NO_SERVICE
        return service.status()
    }

    // ---------- 写：执行改名 ----------

    private suspend fun rename(context: AiToolContext): String {
        context.requireCapability(AiCapability.PACKAGE_RENAME)
        context.requireRoot()

        val service = context.host.packageRename ?: return NO_SERVICE
        val target = context.args.requiredString("package_name").trim()
        if (target.isEmpty()) return "Error: package_name is empty."
        val current = context.host.context.packageName
        if (target == current) {
            return "Error: " + target + " is the package this app already runs under."
        }
        // 弹卡前先做一次纯语法预检：改名卡是不可逆的高危确认，让用户为
        // 「com.example..app」这种一眼不合法的名字点一次同意，等于白吓一次。
        // 这里只挡语法（段数/字符集/长度/保留前缀），真实规则仍以 Controller 里的
        // PackageNameUtils.isValid 为准——那一份和内核 package_valid() 对齐，这一份只求早退。
        packageNameProblem(target)?.let { return "Error: " + it }

        // 确认卡要让人看清「从什么改到什么」和「改坏了会怎样」，所以逐条列，不压成一行。
        // 前两行是机器事实（包名），后面三条是用户可见后果，走字符串资源以便翻译。
        val detail = buildList {
            add("current package: " + current)
            add("new package: " + target)
            add(aiContext.getString(R.string.ai_pkg_rename_consequence_icon))
            add(aiContext.getString(R.string.ai_pkg_rename_consequence_root))
            add(aiContext.getString(R.string.ai_pkg_rename_consequence_recover))
        }.joinToString("\n")

        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_package_rename),
            detail = detail,
            // 写操作一律 force：不依赖「免确认」设置。
            force = true,
            // 换包名不可逆且每次目标不同，不允许记住这次同意。
            allowRemember = false,
            // scope 锁目标包名：换了目标就是另一次高危动作，得重新问。
            scope = "package_rename:" + target,
        )
        if (!approved) return context.denied()

        // 真正的合法性校验、未完成记录拦截、安装冲突拦截都在 Controller 里再做一遍：
        // 参数来自模型，这里挡不住所有情况，而且流程一旦开跑就没有回退路径。
        // 改名要重打包、装包、等内核登记，全程可能几分钟；把阶段透给宿主，
        // 免得模型以为调用卡死而重试。
        return service.rename(target)
    }

    /**
     * 纯语法预检，只用来「别为一眼不合法的名字弹高危卡」。
     *
     * 刻意与 PackageNameUtils.isValid 保持同一套规则（那份对齐内核 package_valid()），
     * 但不依赖它：那是 app 模块的 internal object，ai 模块看不到，而且这一层只需要
     * 「值不值得弹卡」这一个判断，不需要承担权威校验的职责。
     *
     * @return 问题描述（英文，直接回给模型）；合法则返回 null
     */
    private fun packageNameProblem(name: String): String? {
        if (name.length >= 128) {
            return name + " is too long: the kernel keeps the package name in a 128-byte field."
        }
        if (name.toByteArray(Charsets.UTF_8).size >= 128) {
            return name + " is too long when encoded: the kernel counts bytes, not characters."
        }
        if (!name[0].isAsciiLetter()) {
            return name + " must start with an ASCII letter."
        }
        val bad = name.firstOrNull { c ->
            !(c.isAsciiLetter() || c in '0'..'9' || c == '_' || c == '.')
        }
        if (bad != null) {
            return name + " contains '" + bad + "'; only ASCII letters, digits, underscores and dots are allowed."
        }
        if (!name.contains('.')) return name + " needs at least two dot-separated segments."
        if (name.startsWith(".") || name.endsWith(".") || name.contains("..")) {
            return name + " has an empty segment: no leading dot, no trailing dot, no consecutive dots."
        }
        val reserved = listOf(
            "android",
            "androidx",
            "com.android",
            "com.google",
            "java",
            "kotlin",
            "com.sukisu",
        )
        val clash = reserved.firstOrNull { name == it || name.startsWith(it + ".") }
        if (clash != null) return name + " uses the reserved prefix '" + clash + "'."
        return null
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
}
