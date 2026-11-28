package com.sukisu.ultra.ai.host

import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiPackageRenameService
import com.sukisu.ultra.core.pkgrename.InvalidPackageNameException
import com.sukisu.ultra.core.pkgrename.PackageNameUtils
import com.sukisu.ultra.core.pkgrename.PackageRenameCoordinator
import com.sukisu.ultra.core.pkgrename.RegistrationFailed
import com.sukisu.ultra.core.pkgrename.RenameJournal
import com.sukisu.ultra.ksuApp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 换包名的 AI 侧入口：把 [PackageRenameCoordinator] 的状态与结果翻译成模型能读的文本。
 *
 * 和 AiBackupController 同构：这一层只做三件事——校验参数、调数据层、拼事实。
 * 授权（能力开关、root、确认卡）在助手侧的 PackageRenameToolGroup 里做，这里不做拦截。
 *
 * 这一层为什么还要自己再校验一次包名：工具层的参数来自模型，模型可能把包名写成空串、
 * 带空格、写成受保护前缀，或者干脆写成当前包名。而 [PackageRenameCoordinator] 一旦开跑，
 * 就要重打包几十兆的 APK、走系统安装器、再等内核登记，中途没有回退路径。所以非法输入
 * 必须在进入流程之前挡掉，不能指望流程内部抛异常——那时产物已经清过、安装界面已经弹过。
 */
object AiPackageRenameController : AiPackageRenameService {

    /**
     * 换包名记录的文件名。
     *
     * RenameJournal 里的同名常量是 private 的，这里为了取「记录写入时间」复制了一份：
     * journal 只存包名与证书事实，不存时间戳，时间只能用文件 mtime 近似。
     * 数据层改名时要同步这里。
     */
    private const val JOURNAL_FILE_NAME = "pkgrename-pending.properties"

    /** 目标包名的合法性规则，原样回给模型，免得它凭空编一套规则去试错。 */
    private val LEGALITY: String = listOf(
        "Target package name rules:",
        "- at least two dot-separated segments, and only ASCII letters, digits, underscores and dots",
        "- must start with an ASCII letter; no leading dot, no trailing dot, no consecutive dots",
        "- shorter than 128 characters (the kernel keeps the name in a 128-byte field)",
        "- must not be the package name this app already runs under",
        "- must not already be installed on this device",
        "- must not use a reserved prefix: android, androidx, com.android, com.google, java, kotlin, com.sukisu",
        "- the kernel finds the manager by package name, so a name the installed app does not use",
        "  leaves the manager without kernel access",
    ).joinToString("\n")

    // ---------- 接口实现：每个方法都包在 IO 调度器里，异常折成一句话 ----------

    override suspend fun status(): String = withContext(Dispatchers.IO) {
        try {
            renderStatus()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Failed to read the package rename state: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun rename(packageName: String): String = withContext(Dispatchers.IO) {
        try {
            performRename(packageName)
        } catch (error: CancellationException) {
            throw error
        } catch (error: InvalidPackageNameException) {
            // InvalidPackageNameException 的 message 是给界面看的中文（"包名不合法：…"），
            // 直接回给模型会让它把中文句子当事实复述。这里换成英文事实 + 规则表。
            "Error: " + packageName.trim() + " is not a valid package name.\n" + LEGALITY
        } catch (error: Exception) {
            "Package rename failed: " + (error.message ?: "unknown reason")
        }
    }

    // ---------- 只读：当前状态 ----------

    private fun renderStatus(): String {
        val context = ksuApp
        val current = context.packageName
        // 两种记录共用一个文件，同一时刻只会有一种：先看有没有未完成的待登记记录，
        // 再看有没有「已换完、等收尾」的完成记录。
        val pending = RenameJournal.read(context)
        val completed = RenameJournal.readCompleted(context)
        val recordTime = journalWrittenAt()

        return buildString {
            appendLine("Package rename status")
            appendLine("current package: " + current)

            if (pending != null) {
                // 有未完成记录：这是本域最该显式喊出来的状态。记录写下就代表
                // 「新包已经提交安装、内核还没登记」，进程随时可能被杀，中途重来会毁掉恢复入口。
                appendLine("state: A RENAME IS UNFINISHED OR WAS INTERRUPTED")
                appendLine("recorded new package: " + pending.newPackage)
                appendLine(
                    "recorded old package: " +
                        pending.oldPackage.ifBlank { "(not recorded)" },
                )
                appendLine("record written at: " + (recordTime ?: "unknown"))
                appendLine(
                    "warning: the new package has no kernel access until it is registered. Do not " +
                        "uninstall the old package, and do not start another rename: a new run would " +
                        "overwrite this record and orphan the package that is already installed.",
                )
                val visible = isVisible(pending.newPackage)
                val visibility = if (visible) {
                    "installed"
                } else {
                    "not visible to this app, which does not prove it is absent; only a root read " +
                        "of the package list can confirm that"
                }
                appendLine("package manager visibility of " + pending.newPackage + ": " + visibility)
                appendLine(
                    "next step: ask the user to open the rename screen and finish it there " +
                        "(retry registration, or revoke and give up).",
                )
            } else {
                appendLine("state: no rename in progress, no unfinished record")
            }

            if (completed != null) {
                appendLine(
                    "last finished rename: " +
                        completed.oldPackage.ifBlank { "(old package not recorded)" } +
                        " -> " + completed.newPackage,
                )
                appendLine("record written at: " + (recordTime ?: "unknown"))
                if (completed.newPackage == current) {
                    appendLine("this running app is the renamed one")
                } else {
                    appendLine(
                        "note: this running app is " + current + ", not the recorded new package; " +
                            "the record may belong to another copy of the manager.",
                    )
                }
                if (completed.oldPackage.isNotBlank() && isVisible(completed.oldPackage)) {
                    appendLine(
                        "the old package " + completed.oldPackage + " is still installed; while it " +
                            "is, the kernel may still treat it as the manager.",
                    )
                }
            } else {
                appendLine("last finished rename: none recorded")
            }

            appendLine(
                "note: the journal stores no timestamp, so the time above is when the record file " +
                    "was last written, not the exact moment the rename finished.",
            )
            appendLine(LEGALITY)
        }
    }

    // ---------- 写：执行改名 ----------

    private suspend fun performRename(rawName: String): String {
        val context = ksuApp
        val current = context.packageName
        val target = rawName.trim()

        if (target.isEmpty()) return "Error: the new package name is empty."
        if (target == current) {
            return "Error: " + target + " is the package this app already runs under."
        }
        if (!PackageNameUtils.isValid(target)) {
            // 与 PackageNameUtils.isValid 的规则一致，只报「不合法 + 规则」，不做半自动修补：
            // 内核侧同样按这套规则判，补出来的名字更容易出现「装上了却登记不上」。
            return "Error: " + target + " is not a valid package name.\n" + LEGALITY
        }

        // 已有未完成记录时拒绝：再跑一次会覆盖那条记录，之前装好的新包就永久成了孤儿，
        // 既没登记也没有恢复入口。这一步必须挡在流程之前，不能靠 coordinator 抛异常。
        val pending = RenameJournal.read(context)
        if (pending != null) {
            return "Error: a previous rename is unfinished: the new package " + pending.newPackage +
                " is installed or was being installed and is not registered with the kernel yet. " +
                "Finish or revoke it on the rename screen first; starting another rename now would " +
                "overwrite that record and orphan that package."
        }

        // 已安装冲突的早退检查。只能看到对本应用可见的包（清单里的 queries 白名单），
        // 所以查不到不等于没装；真正的兜底是安装器自己报 ALREADY_EXISTS。
        if (isVisible(target)) {
            return "Error: " + target + " is already installed on this device. Pick another name."
        }

        val coordinator = PackageRenameCoordinator(context)
        val outcome = try {
            coordinator.rename(target)
        } catch (error: RegistrationFailed) {
            // 最危险的中间态：新包已经装上，但内核没登记。必须和「整次失败」分开说，
            // 否则用户会按提示卸载旧包，最后两份都用不了。
            return buildString {
                appendLine("Package rename is half done: the new package is installed but NOT registered.")
                appendLine("new package: " + error.newPackage)
                appendLine(
                    context.getString(
                        R.string.pkg_rename_register_failed_after_install,
                        error.newPackage,
                    ),
                )
                appendLine(
                    "Do not uninstall the old package. Ask the user to open the rename screen and " +
                        "use Retry registration; if that keeps failing, use Revoke and give up there.",
                )
            }
        }

        return buildString {
            appendLine("Package rename finished.")
            appendLine("old package: " + outcome.oldPackage)
            appendLine("new package: " + outcome.newPackage)
            if (outcome.dynamicManagerEnabledByUs) {
                appendLine(
                    "the global dynamic manager switch was turned on by this rename; it can be " +
                        "turned off again on the dynamic managers page.",
                )
            }
            appendLine(context.getString(R.string.pkg_rename_done_body, outcome.oldPackage))
            appendLine(context.getString(R.string.pkg_rename_data_warning))
            appendLine(
                "Tell the user the launcher icon and app name changed, that the new app needs root " +
                    "permission granted again, and that the old package can be uninstalled once the " +
                    "new one can use kernel features.",
            )
        }
    }

    // ---------- 小工具 ----------

    /**
     * 记录文件的写入时间。
     *
     * journal 不存时间戳，所以「上一次改名的时间」只能用 mtime 近似：待登记记录写在提交安装
     * 之前，完成记录写在登记成功之后，误差在几十秒到几分钟量级，回给模型时会一并说明。
     */
    private fun journalWrittenAt(): String? {
        val file = File(ksuApp.filesDir, JOURNAL_FILE_NAME)
        if (!file.isFile) return null
        val millis = file.lastModified()
        if (millis <= 0L) return null
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))
    }

    /**
     * 这个包名是否对本应用可见。
     *
     * 只做尽力而为的判断：Android 11 起的包可见性让查询对白名单之外的应用一律抛
     * NameNotFoundException，所以「查不到」不能当成「没装」。真正的判定在
     * com.sukisu.ultra.ui.util.isPackageInstalled（读 packages.list，需要 root），
     * 那是界面侧恢复流程的事，只读状态不为此拉起 root shell。
     */
    private fun isVisible(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return runCatching { ksuApp.packageManager.getPackageInfo(packageName, 0) }.isSuccess
    }
}
