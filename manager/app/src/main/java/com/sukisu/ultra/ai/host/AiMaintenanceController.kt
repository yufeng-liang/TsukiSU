package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.api.AiMaintenanceService
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.kernelmodules.KernelModulesParser
import com.sukisu.ultra.ui.screen.kernelmodules.MAX_BLOCK_MODULES_LEN
import com.sukisu.ultra.ui.screen.kernelmodules.readKernelModulesSnapshot
import com.sukisu.ultra.ui.screen.settings.tools.isSelinuxPermissive
import com.sukisu.ultra.ui.screen.settings.tools.setSelinuxPermissive as applySelinuxMode
import com.sukisu.ultra.ui.util.SulogFile
import com.sukisu.ultra.ui.util.cleanSulogFile
import com.sukisu.ultra.ui.util.deleteSulogFile
import com.sukisu.ultra.ui.util.formatFileSize
import com.sukisu.ultra.ui.util.getBugreportFile
import com.sukisu.ultra.ui.util.listSulogFiles
import com.sukisu.ultra.ui.util.readSulogFile
import com.topjohnwu.superuser.io.SuFile
import com.topjohnwu.superuser.io.SuFileInputStream
import com.topjohnwu.superuser.io.SuFileOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 维护与诊断域的宿主实现。
 *
 * 这一层只做三件事：校验入参、调用既有数据层、把结果拼成一段事实文本。
 * 能力开关、root 检查与确认卡都在 ai 侧 MaintenanceToolGroup 里做，这里不重复授权。
 *
 * 返回给模型的文本统一用英文（与既有 Controller 一致）；代码注释用中文。
 * 日志内容以外的任何数据（令牌、密码、原始 JSON）都不外泄。
 */
object AiMaintenanceController : AiMaintenanceService {

    /** 与 SulogHelper 内部常量同口径：读日志时最多保留最后 1000 行。 */
    private const val SULOG_MAX_LINES = 1000

    /** 单次返回的日志正文上限，与模块 action 的 STDOUT_LIMIT 同口径；日志单行可以很长，只按行数截不住。 */
    private const val SULOG_MAX_CHARS = 12_000

    /** 状态里最多列出的日志文件数。每列一个文件都要付一次 root shell 往返，所以压到 10 个。 */
    private const val STATUS_MAX_FILES = 10

    /** 内核模块黑名单的真实来源：ramdisk 里 cpio 条目 ksu_config（空白分隔的 token 串）。 */
    private const val KSU_CONFIG_PATH = "/ksu_config"

    /** 写入前的备份，和原文件同目录。 */
    private const val KSU_CONFIG_BACKUP_PATH = "/ksu_config.bak"

    /** ksu_config 里黑名单条目的前缀，写入格式为 block_modules=a,b。 */
    private const val BLOCK_MODULES_KEY = "block_modules="

    override suspend fun status(): String = ioCall("Failed to read the maintenance status") {
        renderStatus()
    }

    override suspend fun readSuLog(file: String, lines: Int): String =
        ioCall("Failed to read the SU log") {
            val target = resolveSulogFile(file)
                ?: return@ioCall unknownFile(file)
            val limit = lines.coerceIn(1, SULOG_MAX_LINES)
            // readSulogFile 内部只保留最后 1000 行，这里再按调用方要求的行数截断。
            val all = readSulogFile(target.path)
            val selected = if (all.size > limit) all.takeLast(limit) else all
            // 按行收完再按字符闸门截断：sulog 单行里带 cmdline/args，一行就可能上万字符。
            val body = StringBuilder()
            var truncated = false
            for (line in selected) {
                if (body.length >= SULOG_MAX_CHARS) {
                    truncated = true
                    break
                }
                val remaining = SULOG_MAX_CHARS - body.length
                body.appendLine(if (line.length > remaining) line.take(remaining) else line)
                if (line.length > remaining) {
                    truncated = true
                    break
                }
            }
            buildString {
                appendLine("SU log file: " + target.name)
                appendLine("Lines returned: " + selected.size)
                if (all.size > limit) {
                    appendLine("Note: only the last " + limit + " of " + all.size + " retained lines are shown.")
                }
                if (all.size >= SULOG_MAX_LINES) {
                    appendLine("Note: the log reader keeps at most the last " + SULOG_MAX_LINES + " lines of a file.")
                }
                if (truncated) {
                    appendLine(
                        "Note: the output was cut at " + SULOG_MAX_CHARS + " characters. Ask for fewer lines" +
                            " or read a smaller file if you need the rest.",
                    )
                }
                appendLine("---")
                append(body)
            }
        }

    override suspend fun cleanSuLog(file: String): String =
        ioCall("Failed to clean the SU log") {
            val target = resolveSulogFile(file)
                ?: return@ioCall unknownFile(file)
            if (cleanSulogFile(target.path)) {
                "Cleared SU log file " + target.name + "."
            } else {
                "Error: the system refused to clear " + target.name + "."
            }
        }

    override suspend fun deleteSuLog(file: String): String =
        ioCall("Failed to delete the SU log") {
            val target = resolveSulogFile(file)
                ?: return@ioCall unknownFile(file)
            if (deleteSulogFile(target.path)) {
                "Deleted SU log file " + target.name + "."
            } else {
                "Error: the system refused to delete " + target.name + "."
            }
        }

    override suspend fun setSuLogEnabled(enabled: Boolean): String =
        ioCall("Failed to change the SU log setting") {
            val repo = SettingsRepositoryImpl()
            if (!repo.setSulogEnabled(enabled)) {
                return@ioCall "Error: the root manager rejected the SU log change."
            }
            // 与设置页一致：改完立刻 feature save，否则重启后被持久值覆盖。
            repo.execKsudFeatureSave()
            val now = readSulogEnabled(repo)
            buildString {
                appendLine("SU logging is now " + (if (enabled) "enabled" else "disabled") + ".")
                appendLine("Reported state after saving: " + now)
            }
        }

    override suspend fun setSelinuxPermissive(permissive: Boolean): String =
        ioCall("Failed to change the SELinux mode") {
            val before = if (isSelinuxPermissive()) "permissive" else "enforcing"
            if (!applySelinuxMode(permissive)) {
                return@ioCall "Error: failed to run setenforce; SELinux is still " + before + "."
            }
            val after = if (isSelinuxPermissive()) "permissive" else "enforcing"
            "SELinux mode: " + before + " -> " + after + "."
        }

    override suspend fun exportBugreport(): String =
        ioCall("Failed to export the bugreport") {
            val context = ksuApp
            val archive = getBugreportFile(context)
            if (!archive.isFile) {
                return@ioCall "Error: the bugreport archive was not created."
            }
            // getBugreportFile 打包完就把 cacheDir/bugreport 删掉了，这里再去 listFiles 必然是空的，
            // 以前那句 "Collected files: 0" 是假事实，模型会以为收集失败。只报归档本身。
            buildString {
                appendLine("Bugreport archive: " + archive.absolutePath)
                appendLine("Archive size: " + formatFileSize(archive.length()))
                appendLine("The archive is stored in the manager cache directory and is not cleaned up" +
                    " automatically; the user can delete it after sharing.")
                appendLine("Tell the user the path instead of the content.")
            }
        }

    override suspend fun kernelBlocklist(): String =
        ioCall("Failed to read the kernel module blocklist") {
            val snapshot = readSnapshotOrNull()
                ?: return@ioCall "Error: cannot read the kernel module state on this device."
            buildString {
                appendLine("Kernel module blocklist")
                appendLine("Configured entries: " + snapshot.configuredNames.size)
                snapshot.configuredNames.forEach { name -> appendLine("  " + name) }
                appendLine("Config line: " + snapshot.paramsConfigLine.ifBlank { "(none)" })
                appendLine("Config source: " + snapshot.paramsSource)
                appendLine("Config too long: " + snapshot.paramsTooLong)
                appendLine("Active blocklist: " + joinOrNone(snapshot.activeNames))
                appendLine("Device blocklist: " + joinOrNone(snapshot.deviceBlocklistNames))
                appendLine("Suggested modules: " + joinOrNone(snapshot.suggestedNames))
                appendLine("Currently loaded modules: " + snapshot.currentlyLoadedCount)
                if (snapshot.affectedBootModules > 0) {
                    appendLine("Warning: " + snapshot.affectedBootModules + " configured modules are needed by the boot process.")
                }
            }
        }

    override suspend fun setKernelBlocklist(modules: List<String>): String =
        ioCall("Failed to write the kernel module blocklist") {
            // 名字先规范化（去目录、去 .ko、- 换 _），再按数据层的合法性规则过滤。
            val normalized = modules
                .mapNotNull { raw -> KernelModulesParser.canonicalName(raw) }
                .distinct()
                .sorted()
            val invalid = normalized.filterNot { name -> KernelModulesParser.isSafeConfigName(name) }
            if (invalid.isNotEmpty()) {
                return@ioCall "Error: invalid module names " + invalid.joinToString(", ") +
                    ". A name must be 1-64 characters of a-z, A-Z, 0-9 or _."
            }
            val joined = normalized.joinToString(",")
            if (joined.length > MAX_BLOCK_MODULES_LEN) {
                return@ioCall "Error: the blocklist would be " + joined.length + " bytes, above the " +
                    MAX_BLOCK_MODULES_LEN + " byte limit. Block fewer modules."
            }

            val configFile = SuFile(KSU_CONFIG_PATH)
            if (!configFile.isFile) {
                return@ioCall "Error: " + KSU_CONFIG_PATH + " does not exist on this device. The running boot image" +
                    " was patched without a ksu_config entry (for example boot-patch v2 stores it inside the" +
                    " kernel capsule), so the blocklist can only be changed by re-patching the boot image."
            }
            val original = readSuText(configFile)
                ?: return@ioCall "Error: cannot read " + KSU_CONFIG_PATH + "."

            // token 原样保留（含引号），只替换 block_modules= 那一条，避免破坏其它条目。
            val tokens = splitConfigTokens(original)
            val kept = tokens.filterNot { token -> tokenValue(token).startsWith(BLOCK_MODULES_KEY) }
            val updated = if (normalized.isEmpty()) kept else kept + (BLOCK_MODULES_KEY + joined)
            val updatedText = updated.joinToString(" ")

            if (!writeSuText(SuFile(KSU_CONFIG_BACKUP_PATH), original)) {
                return@ioCall "Error: cannot write the backup file " + KSU_CONFIG_BACKUP_PATH + "; nothing was changed."
            }
            if (!writeSuText(configFile, updatedText)) {
                return@ioCall "Error: cannot write " + KSU_CONFIG_PATH + ". The original content is kept in " +
                    KSU_CONFIG_BACKUP_PATH + "."
            }

            // 写回后复读验证，确认落盘的正是我们要的那串名字。
            val verifiedText = readSuText(configFile)
            val verifiedTokens = verifiedText?.let { text -> splitConfigTokens(text) }.orEmpty()
            val verifiedNames = verifiedTokens
                .firstOrNull { token -> tokenValue(token).startsWith(BLOCK_MODULES_KEY) }
                .let { token -> tokenValue(token.orEmpty()).removePrefix(BLOCK_MODULES_KEY) }
                .split(",")
                .filter { name -> name.isNotBlank() }
                .sorted()
            if (verifiedNames != normalized) {
                // 复读不一致说明落盘内容已经是坏的，必须当场把原文写回去，否则坏内容会一直留到下次开机。
                val rolledBack = writeSuText(configFile, original) && readSuText(configFile) == original
                return@ioCall "Error: verification failed after writing. Expected [" +
                    normalized.joinToString(",") + "] but read back [" + verifiedNames.joinToString(",") + "]. " +
                    if (rolledBack) {
                        "The previous content was written back, so the file is unchanged."
                    } else {
                        "Writing the previous content back also failed; the original is in " +
                            KSU_CONFIG_BACKUP_PATH + " and the boot image should be patched again."
                    }
            }

            buildString {
                appendLine("Kernel module blocklist updated.")
                appendLine("Config file: " + KSU_CONFIG_PATH)
                appendLine("Backup: " + KSU_CONFIG_BACKUP_PATH)
                appendLine("Entries: " + (if (normalized.isEmpty()) "(cleared)" else normalized.size.toString()))
                normalized.forEach { name -> appendLine("  " + name) }
                appendLine("Config line: " + BLOCK_MODULES_KEY + joined)
                appendLine("Bytes used: " + joined.length + " / " + MAX_BLOCK_MODULES_LEN)
                appendLine("Only the running copy of ksu_config was changed. It does not rewrite the boot image," +
                    " so the change is lost on the next reboot unless the boot image is patched again.")
                appendLine("Blocking a module that the boot process needs can leave the device unbootable.")
            }
        }

    /** 统一包一层 IO 线程与异常折句：取消原样抛，其它异常折成一句英文错误文本。 */
    private suspend fun ioCall(failure: String, block: suspend () -> String): String =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failure + ": " + (error.message ?: "unknown reason")
            }
        }

    private suspend fun renderStatus(): String {
        val repo = SettingsRepositoryImpl()
        val files = listSulogFiles()
        val snapshot = readSnapshotOrNull()
        // buildString 的 lambda 不是 suspend，suspend 调用必须先算好再拼。
        val sulogEnabled = readSulogEnabled(repo)
        return buildString {
            appendLine("Maintenance status")
            appendLine("SU log enabled: " + sulogEnabled)
            appendLine("SU log files: " + files.size)
            files.take(STATUS_MAX_FILES).forEach { file -> appendLine("  " + describeSulogFile(file)) }
            if (files.size > STATUS_MAX_FILES) {
                appendLine("  ... " + (files.size - STATUS_MAX_FILES) + " more files")
            }
            appendLine("SELinux mode: " + (if (isSelinuxPermissive()) "permissive" else "enforcing"))
            if (snapshot == null) {
                appendLine("Kernel module blocklist: unavailable (cannot read the kernel module state)")
            } else {
                appendLine("Kernel module blocklist entries: " + snapshot.configuredNames.size)
                snapshot.configuredNames.forEach { name -> appendLine("  " + name) }
                if (snapshot.paramsTooLong) {
                    appendLine("  warning: the configured list is longer than " + MAX_BLOCK_MODULES_LEN + " bytes")
                }
                if (snapshot.affectedBootModules > 0) {
                    appendLine("  warning: " + snapshot.affectedBootModules + " blocked modules are needed by the boot process")
                }
            }
        }
    }

    /** 日志文件一行事实：名字、大小、修改时间。 */
    private fun describeSulogFile(file: SulogFile): String {
        val suFile = SuFile(file.path)
        val size = try {
            suFile.length()
        } catch (error: Exception) {
            0L
        }
        val modified = try {
            suFile.lastModified()
        } catch (error: Exception) {
            0L
        }
        return file.name + " | " + formatFileSize(size) + " | " + formatTime(modified)
    }

    /**
     * 只接受 listSulogFiles() 里出现过的文件名，天然挡掉 ../ 之类的路径穿越。
     */
    private fun resolveSulogFile(name: String): SulogFile? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return listSulogFiles().firstOrNull { file -> file.name == trimmed }
    }

    private fun unknownFile(name: String): String =
        "Error: no SU log file named " + name.trim() + ". Call maintenance_status to list the available files."

    /** 与设置页同口径：forced 时读运行值，否则读持久值。 */
    private suspend fun readSulogEnabled(repo: SettingsRepositoryImpl): String {
        val status = repo.getSulogStatus()
        if (status == "unsupported") return "unsupported"
        val value = if (status == "forced") repo.getSulogValue() else repo.getSulogPersistValue()
        return when (value) {
            1L -> "yes"
            0L -> "no"
            else -> "unknown"
        }
    }

    private suspend fun readSnapshotOrNull() = try {
        readKernelModulesSnapshot()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }

    private fun joinOrNone(names: List<String>): String =
        if (names.isEmpty()) "(none)" else names.joinToString(", ")

    private fun formatTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "-"
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(epochMillis))
    }

    private fun readSuText(file: SuFile): String? = try {
        if (!file.isFile) {
            null
        } else {
            SuFileInputStream.open(file).use { input -> input.readBytes().toString(Charsets.UTF_8) }
        }
    } catch (error: Exception) {
        null
    }

    private fun writeSuText(file: SuFile, text: String): Boolean = try {
        SuFileOutputStream.open(file, false).use { output -> output.write(text.toByteArray(Charsets.UTF_8)) }
        true
    } catch (error: Exception) {
        false
    }

    /**
     * 按 userspace/ksud 的 split_config_tokens 同语义切分：引号内空白不切、引号内反斜杠转义下一个字符。
     * 这里返回的是原始 token（保留引号），写回时原样拼回去，避免破坏其它条目的引号。
     */
    private fun splitConfigTokens(input: String): List<String> {
        val tokens = ArrayList<String>()
        val length = input.length
        var index = 0
        while (index < length) {
            while (index < length && input[index].isWhitespace()) index++
            if (index >= length) break
            val start = index
            var quoted = false
            while (index < length) {
                val char = input[index]
                if (quoted) {
                    if (char == '\\' && index + 1 < length) {
                        index += 2
                        continue
                    }
                    if (char == '"') quoted = false
                    index++
                } else {
                    if (char == '"') {
                        quoted = true
                        index++
                        continue
                    }
                    if (char.isWhitespace()) break
                    index++
                }
            }
            tokens.add(input.substring(start, index))
        }
        return tokens
    }

    /** 去掉 token 外层引号后的值，用于判断与比较。 */
    private fun tokenValue(token: String): String = token.trim('"')
}
