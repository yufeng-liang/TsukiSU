package com.sukisu.ultra.ai
import com.sukisu.ultra.R

/**
 * Runs a shell code block the user explicitly confirmed. This is intentionally
 * manual-only: the model never invokes it through a tool, the setting is off by
 * default, and every tap opens a confirmation dialog first.
 *
 * The command executes through [AiHost.executeRootShell]; the library only
 * normalizes model-formatted transcripts and formats the result.
 */
object AiCodeExecutor {

    private const val MAX_COMMAND_LENGTH = 8_000
    private const val MAX_OUTPUT_LENGTH = 20_000
    private const val TIMEOUT_MS = 60_000L

    /**
     * 运行命令块。只做长度、闸门与能力复核；真正的进程创建在宿主侧实现。
     *
     * 判定顺序（每一步都在 [AiAssistant.requireHost] 取宿主、[AiHost.executeRootShell]
     * 起进程之前完成；任一步拒绝都直接返回可读提示，不会进入进程分支）：
     * 1. 空 / 超长沿用既有校验；
     * 2. 反作弊关键词：与 run_shell 共用同一条 [AiCommandGate.isAntiCheatRequest]；
     * 3. 闸门分级：复用同一个 [AiCommandGate.classify]，BLOCKED 直接拒；
     * 4. root 能力复核：助手设置未放行 root 就拒，不静默降级成普通用户态；
     * 5. 全部通过后才交宿主执行。
     *
     * 逐次确认语义：本入口只能由用户在 UI 上点代码块「运行」进入（模型无法经工具调用），
     * 点击前已有一张确认弹窗展示命令预览；NEEDS_APPROVAL 这一档由那张弹窗承担逐次确认。
     * 确认回调通道挂在 AiTools.execute 链路上，本文件拿不到，因此这里不再二次借回调。
     */
    suspend fun run(command: String): String {
        val prepared = prepare(command)
        if (prepared.isBlank()) return aiContext.getString(R.string.ai_code_empty)
        if (prepared.length > MAX_COMMAND_LENGTH) {
            return aiContext.getString(R.string.ai_code_too_long)
        }

        // 反作弊：被诱导绕过检测时直接拦掉。关键词表只维护在闸门里，这里不复制一份。
        if (AiCommandGate.isAntiCheatRequest(prepared)) {
            return aiContext.getString(R.string.ai_shell_denied)
        }

        // 闸门分级：与 run_shell 复用同一份规则，先判定、后起进程；判定逻辑只写在闸门一处。
        val verdict = AiCommandGate.classify(prepared)
        if (verdict.decision == AiCommandDecision.BLOCKED) {
            return buildString {
                append(aiContext.getString(R.string.ai_shell_denied))
                val reasonLine = verdict.reason.trim()
                if (reasonLine.isNotEmpty()) append("\n").append(reasonLine)
            }
        }

        // 能力复核：代码块同样是 root shell。root 开关没开就拒绝并给可读提示，
        // 不具备能力时不降级执行，也不把命令静默跑成普通用户态。
        // 说明：本次请求单独授予的 root（VM 侧内存标记）不在本文件可见范围内；
        // 这里只复核持久化设置，属于偏保守的 fail-safe 口径。
        val config = AiSettings.load()
        if (!config.allowRootAccess) {
            return aiContext.getString(R.string.ai_capability_root) +
                "\n" + aiContext.getString(R.string.ai_capability_hint)
        }

        val result = AiAssistant.requireHost().executeRootShell(prepared)
        if (result.timedOut) {
            return aiContext.getString(R.string.ai_code_timeout, (TIMEOUT_MS / 1000).toInt())
        }
        val text = buildString {
            if (result.output.isNotEmpty()) append(result.output.trimEnd())
            if (isNotEmpty()) append("\n")
            append("[exit ${result.exitCode}]")
        }
        return if (text.length > MAX_OUTPUT_LENGTH) {
            text.take(MAX_OUTPUT_LENGTH) + "\n…"
        } else {
            text
        }
    }

    /**
     * Models often render terminal transcripts with a leading `$ `. Strip it only
     * when every command line uses that prompt, so `$HOME` and similar variables
     * are left untouched.
     */
    internal fun prepare(code: String): String {
        val trimmed = code.trim().trim('\n')
        if (trimmed.isEmpty()) return ""
        if (trimmed.indexOf('\u0000') >= 0) return ""
        val lines = trimmed.lines()
        val commands = lines.filter { line ->
            line.isNotBlank() && !line.trimStart().startsWith("#")
        }
        if (commands.isEmpty() || commands.any { !it.trimStart().startsWith("$ ") }) {
            return trimmed
        }
        return lines.joinToString("\n") { line ->
            val leading = line.takeWhile { it == ' ' || it == '\t' }
            val body = line.removePrefix(leading)
            if (body.startsWith("$ ")) leading + body.removePrefix("$ ") else line
        }
    }
}
