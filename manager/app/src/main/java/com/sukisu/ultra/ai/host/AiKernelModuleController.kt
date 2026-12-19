package com.sukisu.ultra.ai.host

import android.net.Uri
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ai.AiCommandDecision
import com.sukisu.ultra.ai.AiCommandGate
import com.sukisu.ultra.ai.api.AiKernelModuleService
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.kernelmodules.KernelModuleInstallerRepository
import com.sukisu.ultra.ui.screen.kernelmodules.KmodBootStage
import com.sukisu.ultra.ui.screen.kernelmodules.KmodEntry
import com.sukisu.ultra.ui.screen.kernelmodules.KmodInstallRequest
import com.sukisu.ultra.ui.screen.kernelmodules.KmodLoadMethod
import com.sukisu.ultra.ui.screen.kernelmodules.KmodOperationResult
import com.sukisu.ultra.ui.screen.kernelmodules.canonicalKmodName
import com.sukisu.ultra.ui.screen.kernelmodules.kmodFileName
import com.sukisu.ultra.ui.screen.kernelmodules.kmodNameFromFileName
import com.sukisu.ultra.ui.screen.kernelmodules.isSafeKmodName
import com.sukisu.ultra.ui.util.KoProbeResult
import com.sukisu.ultra.ui.util.KoStageResult
import com.sukisu.ultra.ui.util.extractKoArchiveCandidate
import com.sukisu.ultra.ui.util.getFileName
import com.sukisu.ultra.ui.util.probeKoModule
import com.sukisu.ultra.ui.util.readKoArchiveParams
import com.sukisu.ultra.ui.util.scanKoArchive
import com.sukisu.ultra.ui.util.stagePickedKoFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 内核模块域的宿主实现：把 [KernelModuleInstallerRepository] 的 ksud kmod 操作整理成模型可读文本。
 *
 * 所有命令都走 root shell；能力开关、root 门槛与确认卡由 ai 模块的 KmodToolGroup 负责，
 * 这一层只执行并返回事实，不替模型判断“应该安装什么”。
 */
object AiKernelModuleController : AiKernelModuleService {

    private const val SAFE_MODE_MESSAGE = "Kernel module changes are disabled in safe mode."
    private const val OUTPUT_LIMIT = 14_000

    override suspend fun list(): String = withContext(Dispatchers.IO) {
        try {
            val snapshot = KernelModuleInstallerRepository().snapshot()
            buildString {
                appendLine("Kernel release: " + snapshot.kernelRelease.ifBlank { "unknown" })
                appendLine("ksud: " + (snapshot.ksudPath ?: "unavailable"))
                if (!snapshot.manifestReadable) {
                    appendLine(
                        "Warning: the kernel module manifest could not be read; ksud ignores " +
                            "existing entries until it is repaired.",
                    )
                }
                if (!snapshot.depAvailable) {
                    appendLine("Warning: modules.dep was not found; dependency chains may be incomplete.")
                }
                appendLine("Managed kernel modules: " + snapshot.manifest.modules.size)
                if (snapshot.manifest.modules.isEmpty()) {
                    appendLine("(none installed by this manager)")
                } else {
                    snapshot.manifest.modules.forEach { entry ->
                        append("- ").append(entry.name)
                        append(if (entry.name in snapshot.loaded) ": loaded" else ": not loaded")
                        append(", method=").append(entry.method.id)
                        append(", boot=").append(entry.bootStage.id)
                        append(", file=")
                        append(if (entry.name in snapshot.files) "present" else "missing")
                        if (entry.depends.isNotEmpty()) {
                            append(", depends=").append(entry.depends.joinToString(","))
                        }
                        if (entry.softdep.isNotEmpty()) {
                            append(", softdep=").append(entry.softdep.joinToString(","))
                        }
                        if (entry.params.isNotBlank()) {
                            append(", params=").append(entry.params)
                        }
                        appendLine()
                    }
                }
                if (snapshot.blocked.isNotEmpty()) {
                    appendLine("Blocked by the kernel: " + snapshot.blocked.joinToString(", "))
                }
                val managed = snapshot.manifest.modules.map { it.name }.toSet()
                val unmanaged = snapshot.loaded.keys
                    .filter { it !in managed && it !in setOf("kernelsu", "kpm") }
                if (unmanaged.isNotEmpty()) {
                    appendLine("Loaded but not managed here: " + unmanaged.sorted().joinToString(", "))
                }
            }.take(OUTPUT_LIMIT)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read kernel module state: " + describe(error)
        }
    }

    override suspend fun install(
        uri: Uri,
        name: String?,
        method: String?,
        command: String?,
        bootStage: String?,
        loadNow: Boolean,
        params: String?,
    ): String = withContext(Dispatchers.IO) {
        try {
            check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
            val displayName = uri.getFileName(ksuApp) ?: "module.ko"
            val staged = stagePickedKoFile(ksuApp, uri, displayName)
            val archive = (staged as? KoStageResult.Ok)?.takeIf { it.isZip }?.file
            var moduleFile: File? = null
            try {
                stagedFailure(staged)?.let { return@withContext it }
                val picked = staged as KoStageResult.Ok
                var probe: KoProbeResult
                var fileName = displayName
                var archiveParams = ""

                if (picked.isZip) {
                    val snapshot = KernelModuleInstallerRepository().snapshot()
                    val candidates = scanKoArchive(picked.file, snapshot.kernelRelease)
                    if (candidates.isEmpty()) {
                        return@withContext("Error: no usable .ko was found in the archive.")
                    }
                    val requested = name?.trim()?.takeIf { it.isNotEmpty() }
                    val chosen = requested?.let { raw ->
                        candidates.firstOrNull {
                            canonicalKmodName(it.fileName) == canonicalKmodName(raw) ||
                                canonicalKmodName(it.info.name) == canonicalKmodName(raw)
                        }
                    } ?: candidates.firstOrNull { it.matches } ?: candidates.first()
                    val extracted = extractKoArchiveCandidate(ksuApp, picked.file, chosen.path)
                        ?: return@withContext("Error: the selected .ko could not be extracted from the archive.")
                    moduleFile = extracted
                    probe = KoProbeResult(info = chosen.info)
                    fileName = chosen.fileName
                    archiveParams = readKoArchiveParams(picked.file, chosen)
                } else {
                    moduleFile = picked.file
                    probe = probeKoModule(picked.file)
                }

                val info = probe.info ?: return@withContext("Error: the selected file is not a usable kernel module (" +
                    (probe.failure?.name ?: "unknown") + ").")
                val moduleName = when {
                    !name.isNullOrBlank() -> canonicalKmodName(name)
                        ?: return@withContext("Error: \"" + name + "\" is not a valid module name.")
                    !info.name.isNullOrBlank() -> canonicalKmodName(info.name)
                        ?: kmodNameFromFileName(fileName)
                    else -> kmodNameFromFileName(fileName)
                }
                if (!isSafeKmodName(moduleName)) {
                    return@withContext("Error: invalid module name: " + moduleName)
                }
                val selectedMethod = parseMethod(method)
                    ?: return@withContext("Error: method must be ksud, system or custom.")
                // 非 custom 方法跑的是内置固定流程，不接受自定义命令；custom 才走命令校验。
                commandMethodError(selectedMethod, command.orEmpty())?.let {
                    return@withContext("Error: $it")
                }
                val safeCommand = command.orEmpty().trim()
                if (selectedMethod == KmodLoadMethod.CUSTOM) {
                    blockedCommandReason(safeCommand)?.let { reason ->
                        return@withContext("Error: refusing to install the module: $reason")
                    }
                    if (safeCommand.isBlank()) {
                        return@withContext("Error: a custom load method needs a command.")
                    }
                }
                val selectedBootStage = parseBootStage(bootStage)
                    ?: return@withContext("Error: boot_stage must be off, post-fs-data or service.")
                val entry = KmodEntry(
                    name = moduleName,
                    file = kmodFileName(moduleName),
                    vermagic = info.vermagic.orEmpty(),
                    depends = info.depends,
                    softdep = info.softdep,
                    method = selectedMethod,
                    command = safeCommand,
                    params = params?.trim().orEmpty().ifBlank { archiveParams },
                    bootStage = selectedBootStage,
                )
                val result = KernelModuleInstallerRepository().install(
                    KmodInstallRequest(moduleFile, entry, loadNow),
                )
                resultText("Installed kernel module \"$moduleName\"", result)
            } finally {
                archive?.delete()
                moduleFile?.delete()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not install the kernel module: " + describe(error)
        }
    }

    override suspend fun update(
        name: String,
        method: String?,
        command: String?,
        params: String?,
        bootStage: String?,
        reload: Boolean,
    ): String = withContext(Dispatchers.IO) {
        try {
            check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
            val repository = KernelModuleInstallerRepository()
            val id = canonicalKmodName(name)
                ?: return@withContext("Error: invalid module name: " + name)
            val current = repository.snapshot().manifest.modules.firstOrNull { it.name == id }
                ?: return@withContext("Error: kernel module \"$id\" is not installed.")
            val nextMethod = if (method == null) {
                current.method
            } else {
                parseMethod(method)
                    ?: return@withContext("Error: method must be ksud, system or custom.")
            }
            // 非 custom 方法不接受命令：显式传了就报错；从 custom 切走时清掉残留命令。
            commandMethodError(nextMethod, command.orEmpty())?.let {
                return@withContext("Error: $it")
            }
            val nextCommand = when {
                nextMethod == KmodLoadMethod.CUSTOM -> command?.trim() ?: current.command
                else -> ""
            }
            if (nextMethod == KmodLoadMethod.CUSTOM && nextCommand.isBlank()) {
                return@withContext("Error: a custom load method needs a command.")
            }
            if (nextMethod == KmodLoadMethod.CUSTOM) {
                blockedCommandReason(nextCommand)?.let { reason ->
                    return@withContext("Error: refusing to update the module: $reason")
                }
            }
            val nextBootStage = if (bootStage == null) {
                current.bootStage
            } else {
                parseBootStage(bootStage)
                    ?: return@withContext("Error: boot_stage must be off, post-fs-data or service.")
            }
            val updated = current.copy(
                method = nextMethod,
                command = nextCommand,
                params = params?.trim() ?: current.params,
                bootStage = nextBootStage,
            )
            val result = repository.updateModule(updated, reload)
            resultText("Updated kernel module \"$id\"", result)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not update the kernel module: " + describe(error)
        }
    }

    override suspend fun load(name: String): String = withContext(Dispatchers.IO) {
        mutate(name, "load") { repository, id -> repository.loadModule(id) }
    }

    override suspend fun unload(name: String): String = withContext(Dispatchers.IO) {
        mutate(name, "unload") { repository, id -> repository.unloadModule(id) }
    }

    override suspend fun remove(name: String): String = withContext(Dispatchers.IO) {
        try {
            check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
            val repository = KernelModuleInstallerRepository()
            val id = canonicalKmodName(name)
                ?: return@withContext "Error: invalid module name: " + name
            val managed = repository.snapshot().manifest.modules.any { it.name == id }
            val result = repository.removeModule(id, managed)
            resultText(
                if (managed) "Removed kernel module \"$id\"" else "Unloaded unmanaged kernel module \"$id\"",
                result,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not remove the kernel module: " + describe(error)
        }
    }

    private suspend fun mutate(
        name: String,
        action: String,
        block: suspend (KernelModuleInstallerRepository, String) -> KmodOperationResult,
    ): String = try {
        check(!Natives.isSafeMode) { SAFE_MODE_MESSAGE }
        val id = canonicalKmodName(name) ?: return "Error: invalid module name: " + name
        val result = block(KernelModuleInstallerRepository(), id)
        resultText(action.replaceFirstChar { it.uppercase() } + "ed kernel module \"$id\"", result)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        "Error: could not " + action + " the kernel module: " + describe(error)
    }

    private fun resultText(action: String, result: KmodOperationResult): String = buildString {
        append(action)
        if (result.ok) {
            append(": ok.")
        } else {
            append(": failed")
            result.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
            append(".")
        }
        if (result.ok && result.message != null && result.message.isNotBlank()) {
            append(" ").append(result.message)
        }
        if (result.rebootRequired) {
            append(" Reboot is required before the change takes effect.")
        }
        if (result.ok && !result.rebootRequired) {
            append(" The running kernel is unchanged until the module is loaded or the device reboots.")
        }
    }

    private fun stagedFailure(staged: KoStageResult): String? = when (staged) {
        KoStageResult.TooLarge -> "Error: the selected file is too large to be a kernel module."
        KoStageResult.Unreadable -> "Error: the selected file could not be read."
        is KoStageResult.Ok -> null
    }

    private fun parseMethod(raw: String?): KmodLoadMethod? {
        val value = raw?.trim()?.lowercase()
        if (value.isNullOrEmpty()) return KmodLoadMethod.KSUD
        return KmodLoadMethod.entries.firstOrNull { it.id == value }
    }

    private fun parseBootStage(raw: String?): KmodBootStage? {
        val value = raw?.trim()?.lowercase()
        if (value.isNullOrEmpty()) return KmodBootStage.OFF
        return KmodBootStage.entries.firstOrNull { it.id == value }
    }

    /**
     * 复用 [AiCommandGate] 的规则表：只硬拦截 BLOCKED（`rm -rf /`、`dd` 写块设备等）；
     * READ_ONLY / NEEDS_APPROVAL 不在此拦，交给确认卡与 KMOD_GATE 审批流，避免误伤正常
     * 模块脚本（echo/insmod/mkdir/cp 等）。返回拦截原因；null 表示命令通过。
     */
    internal fun blockedCommandReason(command: String): String? {
        val verdict = AiCommandGate.classify(command)
        return if (verdict.decision == AiCommandDecision.BLOCKED) {
            verdict.reason.ifBlank { "Command blocked by the built-in command gate." }
        } else null
    }

    /** 非 custom 加载方法不接受自定义命令：返回错误文案；null 表示通过。 */
    private fun commandMethodError(method: KmodLoadMethod, command: String): String? {
        if (method == KmodLoadMethod.CUSTOM || command.isBlank()) return null
        return "command is only accepted for method=custom; ${method.id} modules run the fixed built-in flow."
    }

    private fun describe(error: Exception): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName

    /**
     * 识别 custom 命令里未被引号包住的 shell 元字符。
     *
     * 执行链（只读排查，未改动 ai 目录之外的文件）：工具层 → 本控制器 →
     * [KernelModuleInstallerRepository] 把命令作为 `--command` 参数交给 ksud；
     * 管理器这一侧按 argv 加引号隔离，不直接拼 shell。命令最终由 ksud 守护进程在开机时
     * 解释执行，`%s`（.ko 路径）与 `%a`（参数）的替换发生在 ksud 内部，本仓库看不到。
     *
     * 所以这里只做提示、不做拦截：返回在引号外命中的元字符记号（空列表＝未发现分隔/替换）。
     * 真正的脚本拼装与替换安全性要在 ksud 侧确认；AI 确认卡据此给出显著风险说明。
     */
    internal fun customCommandDanger(command: String): List<String> {
        val found = mutableSetOf<String>()
        var inSingle = false
        var inDouble = false
        var prev = ' '
        command.forEach { ch ->
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                !inSingle && !inDouble -> when (ch) {
                    ';' -> found += ";"
                    '|' -> if (prev != '|') found += "|"
                    '&' -> if (prev != '&') found += "&"
                    '(' -> if (prev == '$') found += "$("
                    '`' -> found += "`"
                    '>' -> found += ">"
                    '<' -> found += "<"
                    '\n' -> found += "newline"
                }
            }
            prev = ch
        }
        return found.toList()
    }
}
