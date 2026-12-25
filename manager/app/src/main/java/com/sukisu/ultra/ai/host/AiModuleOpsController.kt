package com.sukisu.ultra.ai.host

import com.sukisu.ultra.Natives
import com.sukisu.ultra.ai.api.AiModuleOpsService
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.ui.util.runModuleAction
import com.sukisu.ultra.ui.util.toggleModule
import com.sukisu.ultra.ui.util.uninstallModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * 模块写操作域的宿主实现：把 ksud 的模块动作包成 [AiModuleOpsService]。
 *
 * 这一层刻意写得很薄，原因有三个：
 *  1) 模块写操作没有 Repository 层，真正的命令在 ui/util/KsuCli.kt 的顶层函数里
 *     （toggleModule / uninstallModule / runModuleAction），而且它们只返回 Boolean，
 *     ksud 的错误文本拿不到 —— 所以失败只能报「失败」，不能替 ksud 编原因；
 *  2) 读侧（模块列表、更新检查）走 ModuleRepositoryImpl，而 checkUpdate 内部把「无网、
 *     updateJson 拉取失败、已是最新、模块被禁用或标记移除」统统折成空结果，
 *     所以输出里必须写明「空结果不等于已是最新」，否则模型会替用户下结论；
 *  3) 能力开关、root 门槛、确认卡都在 ai 模块的 ModuleOpsToolGroup 里做完了，
 *     这里只负责执行，并把结果整理成模型能读的英文正文。
 */
object AiModuleOpsController : AiModuleOpsService {

    /** 一次调用最多检查多少个模块，避免把 5 秒超时叠加成几分钟的卡死。 */
    private const val MAX_UPDATE_CHECKS = 20

    /** 单个模块更新检查的上限：网络慢或仓库不响应时不要拖住整个工具调用。 */
    private const val UPDATE_TIMEOUT_MS = 5_000L

    private const val STDOUT_LIMIT = 12_000
    private const val STDERR_LIMIT = 6_000
    private const val CHANGELOG_LIMIT = 200

    /** 与 AiModuleController 保持一致：安全模式下一律不许动模块。 */
    /** 同一句被启用/禁用/卸载/执行脚本共用，所以不能只说「安装」。 */
    private const val SAFE_MODE_MESSAGE = "Module changes are disabled in safe mode."

    /** 按累计字符上限追加一行；单行超长时截断并停止累积，避免一行就突破上限。 */
    private fun appendCapped(target: StringBuilder, line: String, limit: Int) {
        if (target.length >= limit) return
        val remaining = limit - target.length
        target.appendLine(if (line.length > remaining) line.take(remaining) else line)
    }

    // ---------- 只读：详情 ----------

    override suspend fun detail(moduleId: String): String = withContext(Dispatchers.IO) {
        try {
            val module = loadModule(moduleId)
            buildString {
                appendLine("module: " + module.id)
                appendLine("name: " + module.name)
                appendLine("author: " + module.author.ifBlank { "unknown" })
                appendLine("version: " + module.version.ifBlank { "unknown" } + " (" + module.versionCode + ")")
                appendLine("enabled: " + module.enabled)
                appendLine("pending_update: " + module.update)
                appendLine("pending_removal: " + module.remove)
                appendLine("metamodule: " + module.metamodule)
                appendLine("zygisk: " + module.zygisk)
                appendLine("action_script: " + module.hasActionScript)
                appendLine("webui: " + module.hasWebUi)
                appendLine("preinit: " + module.preinit.ifBlank { "none" })
                appendLine("zygisk_provider: " + module.zygiskProvider)
                appendLine("zygisk_running: " + module.zygiskRunning)
                appendLine("update_json: " + if (module.updateJson.isBlank()) "none" else "present")
                val description = module.description.trim()
                if (description.isNotEmpty()) {
                    appendLine("description: " + description.take(500))
                }
                if (module.remove) {
                    appendLine(
                        "note: this module is already marked for removal; it stays listed and active " +
                            "until the device reboots."
                    )
                }
                if (!module.enabled) {
                    appendLine("note: the module is disabled, so its action script cannot run and it does not load at boot.")
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read module \"" + moduleId.trim() + "\": " + describe(error)
        }
    }

    // ---------- 写：启用 / 禁用 ----------

    override suspend fun setEnabled(moduleId: String, enabled: Boolean): String =
        withContext(Dispatchers.IO) {
            try {
                check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
                val module = loadModule(moduleId)
                if (module.enabled == enabled) {
                    return@withContext "Module \"" + module.id + "\" is already " + stateWord(enabled) +
                        ". Nothing changed."
                }
                val ok = toggleModule(module.id, enabled)
                if (!ok) {
                    return@withContext "Failed to " + verbWord(enabled) + " module \"" + module.id +
                        "\". ksud returned a failure status and the manager gets no error text from it, " +
                        "so the cause is unknown and the module state is unchanged as far as the manager " +
                        "can tell. Do not guess a reason; ask the user to check the Modules page or the " +
                        "module log."
                }
                "Module \"" + module.id + "\" is now " + stateWord(enabled) +
                    ". Reboot the device for the change to take effect: modules are loaded at boot, " +
                    "so nothing about the running system changes before the reboot."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                "Error: could not " + verbWord(enabled) + " module \"" + moduleId.trim() + "\": " +
                    describe(error)
            }
        }

    // ---------- 写：卸载 ----------

    override suspend fun uninstall(moduleId: String): String = withContext(Dispatchers.IO) {
        try {
            check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
            val module = loadModule(moduleId)
            val ok = uninstallModule(module.id)
            if (!ok) {
                return@withContext "Failed to remove module \"" + module.id + "\". ksud returned a " +
                    "failure status and the manager gets no error text from it, so the cause is " +
                    "unknown. Do not guess a reason; ask the user to check the Modules page."
            }
            buildString {
                append("Uninstall of \"").append(module.id).append("\" was accepted.")
                append(
                    " ksud only marks the module for removal: its files stay on disk until the next " +
                        "boot, so until the user reboots the module is still listed and still active. " +
                        "Tell the user to reboot to actually remove it."
                )
                if (module.metamodule) {
                    append(
                        " This is a metamodule: other modules load through it, so removing it " +
                            "affects every module that depends on it."
                    )
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not remove module \"" + moduleId.trim() + "\": " + describe(error)
        }
    }

    // ---------- 写：执行 action 脚本 ----------

    override suspend fun runAction(moduleId: String): String = withContext(Dispatchers.IO) {
        try {
            check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
            val module = loadModule(moduleId)
            if (!module.hasActionScript) {
                return@withContext "Module \"" + module.id + "\" ships no action script, so there " +
                    "is nothing to run. Do not retry."
            }
            // 与界面一致：未启用、待更新、待移除的模块不执行 action。
            if (!module.enabled || module.update || module.remove) {
                val reason = when {
                    module.remove -> "it is marked for removal"
                    module.update -> "it is waiting for an update to be installed"
                    else -> "it is disabled"
                }
                return@withContext "Module \"" + module.id + "\" cannot run its action script now: " +
                    reason + ". Enable it first (and reboot if the state just changed), then retry."
            }
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val ok = runModuleAction(
                moduleId = module.id,
                // 单行可能极长，只按累计长度判断会让一行就突破上限，所以逐行再截一次。
                onStdout = { line -> appendCapped(stdout, line, STDOUT_LIMIT) },
                onStderr = { line -> appendCapped(stderr, line, STDERR_LIMIT) },
            )
            val stdoutText = stdout.toString()
            val stderrText = stderr.toString()
            buildString {
                append("Action script of \"").append(module.id).append("\" ")
                append(if (ok) "reported success." else "reported failure.")
                append(
                    " The manager only gets a success flag from ksud, so a success here means the " +
                        "script exited without error, not that what it did is what the user wanted."
                )
                if (stdoutText.isNotBlank()) {
                    append("\n\nstdout:\n").append(stdoutText.trim())
                    if (stdout.length >= STDOUT_LIMIT) append("\n[stdout truncated at ").append(STDOUT_LIMIT).append(" characters]")
                } else {
                    append("\n\nstdout: (empty)")
                }
                if (stderrText.isNotBlank()) {
                    append("\n\nstderr:\n").append(stderrText.trim())
                    if (stderr.length >= STDERR_LIMIT) append("\n[stderr truncated at ").append(STDERR_LIMIT).append(" characters]")
                } else {
                    append("\n\nstderr: (empty)")
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not run the action script of \"" + moduleId.trim() + "\": " + describe(error)
        }
    }

    // ---------- 只读：检查更新 ----------

    override suspend fun checkUpdates(): String = withContext(Dispatchers.IO) {
        try {
            val repo = ModuleRepositoryImpl()
            val modules = repo.getModules().getOrThrow()
            if (modules.isEmpty()) {
                return@withContext "No modules are installed, so there is nothing to check."
            }
            // 只有带 updateJson 且没被标记移除的模块才谈得上「检查更新」。
            val checkable = modules.filter { it.updateJson.isNotBlank() && !it.remove }
            val withoutSource = modules.size - checkable.size
            val batch = checkable.take(MAX_UPDATE_CHECKS)
            val skipped = checkable.size - batch.size
            buildString {
                appendLine(
                    "Update check over " + batch.size + " of " + modules.size + " installed module(s)."
                )
                if (withoutSource > 0) {
                    appendLine(
                        withoutSource.toString() + " module(s) skipped: no update JSON, or already " +
                            "marked for removal."
                    )
                }
                if (skipped > 0) {
                    appendLine(
                        skipped.toString() + " module(s) not checked: this call stops after " +
                            MAX_UPDATE_CHECKS + " modules."
                    )
                }
                batch.forEach { module ->
                    val info = withTimeoutOrNull(UPDATE_TIMEOUT_MS.milliseconds) {
                        repo.checkUpdate(module).getOrNull()
                    }
                    append("- ").append(module.id)
                    append(" current ").append(module.version.ifBlank { "unknown" })
                    append(" (").append(module.versionCode).append(")")
                    when {
                        info == null ->
                            append(": did not finish within " + (UPDATE_TIMEOUT_MS / 1000) + " s, status unknown.")
                        info.version.isBlank() ->
                            append(": no update reported.")
                        else -> {
                            append(": update available ").append(info.version)
                            append(" (").append(info.versionCode).append(")")
                            val changelog = info.changelog.trim().replace("\r", "")
                            if (changelog.isNotEmpty()) {
                                append(" | changelog: ").append(
                                    changelog.take(CHANGELOG_LIMIT).replace("\n", " ")
                                )
                                if (changelog.length > CHANGELOG_LIMIT) append("...")
                            }
                        }
                    }
                    appendLine()
                }
                appendLine()
                append(
                    "Read \"no update reported\" carefully: the update check also returns an empty " +
                        "result when there is no network, when the module update JSON cannot be " +
                        "fetched, and when the module is disabled or already marked for removal. The " +
                        "manager cannot tell an empty result apart from a failed one, so never tell " +
                        "the user a module is up to date on the strength of this output alone."
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not check module updates: " + describe(error)
        }
    }

    // ---------- 内部工具 ----------

    /** 按 id 取模块；id 空或没装都直接报错，免得把 ksud 的命令打到一个不存在的模块上。 */
    private suspend fun loadModule(moduleId: String): Module {
        val id = moduleId.trim()
        require(id.isNotEmpty()) { "module_id is empty." }
        val modules = ModuleRepositoryImpl().getModules().getOrThrow()
        return modules.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("module \"" + id + "\" is not installed.")
    }

    private fun stateWord(enabled: Boolean): String = if (enabled) "enabled" else "disabled"

    private fun verbWord(enabled: Boolean): String = if (enabled) "enable" else "disable"

    /** 异常折成一句话：优先 message，没有就用类名，绝不把 stack trace 丢给模型。 */
    private fun describe(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}
