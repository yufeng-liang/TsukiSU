package com.sukisu.ultra.ui.screen.flash

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adb
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.BackupRepository
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.util.BackupNotifier
import com.sukisu.ultra.data.repository.isAutoDeleteModuleZipEnabled
import com.sukisu.ultra.data.repository.isKeepModuleZipEnabled
import com.sukisu.ultra.ui.util.FlashResult
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.downloadBoot
import com.sukisu.ultra.ui.util.flashModule
import com.sukisu.ultra.ui.util.installBoot
import com.sukisu.ultra.ui.util.installKpmKernelModule
import com.sukisu.ultra.ui.util.patchKpmBoot
import com.sukisu.ultra.ui.util.removeKpmKernelModule
import com.sukisu.ultra.ui.util.restoreBoot
import com.sukisu.ultra.ui.util.uninstallPermanently
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.navigation3.deleteExternalZipCache
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

enum class FlashingStatus {
    FLASHING,
    SUCCESS,
    FAILED
}

enum class UninstallType(val icon: ImageVector, val title: Int, val message: Int) {
    TEMPORARY(
        Icons.Rounded.RemoveModerator,
        R.string.settings_uninstall_temporary,
        R.string.settings_uninstall_temporary_message
    ),
    PERMANENT(
        Icons.Rounded.DeleteForever,
        R.string.settings_uninstall_permanent,
        R.string.settings_uninstall_permanent_message
    ),
    RESTORE_STOCK_IMAGE(
        Icons.Rounded.RestartAlt,
        R.string.settings_restore_stock_image,
        R.string.settings_restore_stock_image_message
    ),
    NONE(Icons.Rounded.Adb, 0, 0)
}

@Parcelize
sealed class FlashIt : Parcelable {
    @Parcelize
    data class FlashBoot(
        val boot: Uri? = null,
        val lkm: LkmSelection,
        val ota: Boolean,
        val partition: String? = null,
        val allowShell: Boolean = false,
        val enableAdb: Boolean = false,
        val backup: Boolean = false,
        val blockModules: String = "",
        val spoofRelease: String = "",
        val spoofVersion: String = "",
        val kpmEnabled: Boolean = false,
        val kpmUndo: Boolean = false,
        val kpmBoot: Uri? = null,
        /** 来自主页「内嵌 LKM 有可用更新」横幅的一键更新：成功后主动弹窗询问是否立即重启。 */
        val oneClickLkmUpdate: Boolean = false,
    ) : FlashIt()

    @Parcelize
    data class DownloadBoot(
        val url: String,
        val partition: String,
        val lkm: LkmSelection,
        val allowShell: Boolean = false,
        val enableAdb: Boolean = false,
        val backup: Boolean = false,
        val blockModules: String = "",
        val spoofRelease: String = "",
        val spoofVersion: String = "",
        val kpmEnabled: Boolean = false,
        val kpmUndo: Boolean = false,
        val kpmBoot: Uri? = null,
    ) : FlashIt()

    @Parcelize
    data class PatchKpmBoot(val boot: Uri? = null, val undo: Boolean = false) : FlashIt()

    @Parcelize
    data class InstallKpmModule(
        val module: Uri? = null,
        val persist: Boolean = true,
    ) : FlashIt()

    @Parcelize
    data object RemoveKpmModule : FlashIt()

    @Parcelize
    data class FlashModules(
        val uris: List<Uri>,
        val fromExternalIntent: Boolean = false,
        /**
         * 来源（模块商店）声明的模块 id；非空时安装前会核对 zip 内 module.prop 的 id，
         * 不一致直接拒绝，防止索引/下载链被换包后装到另一个模块（或覆盖已装的同名 id）上。
         * 仅单包安装时透传给 [flashModule]；其它入口（外部 Intent、本地选包、恢复）保持 null。
         */
        val expectedModuleId: String? = null,
    ) : FlashIt()

    @Parcelize
    data object FlashRestore : FlashIt()

    @Parcelize
    data object FlashUninstall : FlashIt()
}

fun flashModulesSequentially(
    uris: List<Uri>,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit,
    deleteInstalledZips: Boolean = false,
    expectedModuleId: String? = null,
): FlashResult {
    var needsReboot = false
    var successCount = 0
    // 期望模块 id 只在单包安装时有意义（多包批量来自本地选择/外部 Intent，不携带索引元数据）。
    val singleExpectedId = expectedModuleId?.takeIf { uris.size == 1 }
    // 失败项保留「文件名/模块名 + 失败原因」，避免单条失败被后面的汇总吞掉。
    val failedItems = mutableListOf<Pair<String, String>>()
    try {
        for (uri in uris) {
            // 用 uri 的最后一段当展示名；内容 URI 取不到文件名时退回 uri 串本身，保证有东西可列。
            val label = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: uri.toString()
            flashModule(
                uri,
                onStdout,
                onStderr,
                deleteSourceOnSuccess = deleteInstalledZips,
                archiveSource = isKeepModuleZipEnabled(),
                expectedModuleId = singleExpectedId,
            ).apply {
                needsReboot = needsReboot || showReboot
                if (code == 0) {
                    successCount++
                } else {
                    // 单条失败不再中断整批：继续把后面的模块装完，最后按「成功 N / 失败 M」汇总。
                    failedItems.add(label to err)
                }
            }
        }
    } finally {
        uris.forEach { deleteExternalZipCache(ksuApp, it) }
    }
    // 有失败项时把部分成功汇总写进输出：失败项逐条列出名称与原因，失败原因不吞掉。
    if (failedItems.isNotEmpty()) {
        val failedNames = failedItems.joinToString("\n") { (name, reason) ->
            val detail = reason.takeIf { it.isNotBlank() } ?: ""
            if (detail.isEmpty()) name else "$name: $detail"
        }
        val summary = ksuApp.getString(R.string.install_modules_partial_summary, successCount, failedItems.size) +
            "\n" + ksuApp.getString(R.string.install_modules_failed_items, failedNames)
        onStdout("\n$summary\n")
        return FlashResult(1, summary, needsReboot)
    }
    // 全部安装成功（code == 0）：按设置触发一次自动备份。备份要跑 zip/tar 打包与网络上传，
    // 因此丢到应用级作用域里，既不阻塞刷入流程，也不会因为刷入页面的离开而被取消。
    // 用 ksuApp.appScope 而不是临时 CoroutineScope：同样是「活得比页面久」，
    // 但失败统一归到一个可追踪的作用域，不再每次新建一个没人持有的 Job。
    ksuApp.appScope.launch {
        val record = BackupRepository().autoBackupAfterInstall() ?: return@launch
        // 失败要主动说一声：跑完时用户早已离开这个页面，而"以为有备份其实没有"正是这套功能
        // 最糟的失败模式。成功不打扰。结果本身已经落盘，备份页那条「上次自动备份」才是底账。
        BackupNotifier().notifyIfNeeded(record)
    }
    return FlashResult(0, "", needsReboot)
}

fun flashIt(
    flashIt: FlashIt,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): FlashResult {
    return when (flashIt) {
        is FlashIt.FlashBoot -> installBoot(
            flashIt.boot,
            flashIt.lkm,
            flashIt.ota,
            flashIt.partition,
            flashIt.allowShell,
            flashIt.enableAdb,
            flashIt.backup,
            flashIt.blockModules,
            flashIt.spoofRelease,
            flashIt.spoofVersion,
            onStdout,
            onStderr,
            kpmEnabled = flashIt.kpmEnabled,
            kpmUndo = flashIt.kpmUndo,
            kpmBoot = flashIt.kpmBoot,
        )

        is FlashIt.DownloadBoot -> downloadBoot(
            flashIt.url,
            flashIt.partition,
            flashIt.lkm,
            flashIt.allowShell,
            flashIt.enableAdb,
            flashIt.backup,
            flashIt.blockModules,
            flashIt.spoofRelease,
            flashIt.spoofVersion,
            onStdout,
            onStderr,
            kpmEnabled = flashIt.kpmEnabled,
            kpmUndo = flashIt.kpmUndo,
            kpmBoot = flashIt.kpmBoot,
        )

        is FlashIt.FlashModules -> {
            flashModulesSequentially(
                uris = flashIt.uris,
                onStdout = onStdout,
                onStderr = onStderr,
                deleteInstalledZips = isAutoDeleteModuleZipEnabled() && !flashIt.fromExternalIntent,
                expectedModuleId = flashIt.expectedModuleId,
            )
        }

        is FlashIt.PatchKpmBoot -> patchKpmBoot(flashIt.boot, onStdout, onStderr, undo = flashIt.undo)
        is FlashIt.InstallKpmModule ->
            installKpmKernelModule(flashIt.module, flashIt.persist, onStdout, onStderr)
        FlashIt.RemoveKpmModule -> removeKpmKernelModule(onStdout, onStderr)
        FlashIt.FlashRestore -> restoreBoot(onStdout, onStderr)
        FlashIt.FlashUninstall -> uninstallPermanently(onStdout, onStderr)
    }
}

@Composable
fun FlashEffect(
    flashIt: FlashIt,
    text: String,
    logContent: StringBuilder,
    onTextUpdate: (String) -> Unit,
    onShowRebootChange: (Boolean) -> Unit,
    onFlashingStatusChange: (FlashingStatus) -> Unit,
    enabled: Boolean = true,
    hasStarted: Boolean = false,
    onFlashStarted: () -> Unit = {},
) {
    val context = LocalContext.current
    LaunchedEffect(enabled) {
        if (!enabled || hasStarted || text.isNotEmpty()) {
            return@LaunchedEffect
        }
        onFlashStarted()
        var currentText = text
        val mainHandler = Handler(Looper.getMainLooper())
        withContext(Dispatchers.IO) {
            flashIt(flashIt, onStdout = {
                val tempText = "$it\n"
                if (tempText.startsWith("[H[J")) { // clear command
                    currentText = tempText.substring(6)
                } else {
                    currentText += tempText
                }
                mainHandler.post {
                    onTextUpdate(currentText)
                }
                synchronized(logContent) {
                    logContent.append(it).append("\n")
                }
            }, onStderr = {
                synchronized(logContent) {
                    logContent.append(it).append("\n")
                }
            }).apply {
                if (code != 0) {
                    currentText += context.getString(
                        R.string.mo_dl_flash_error_code, code, err
                    )
                    mainHandler.post {
                        onTextUpdate(currentText)
                    }
                }
                if (showReboot) {
                    currentText += "\n\n\n"
                    mainHandler.post {
                        onTextUpdate(currentText)
                        onShowRebootChange(true)
                    }
                }
                mainHandler.post {
                    onFlashingStatusChange(if (code == 0) FlashingStatus.SUCCESS else FlashingStatus.FAILED)
                }
            }
        }
    }
}

fun saveLog(
    logContent: StringBuilder,
    context: Context,
    scope: CoroutineScope,
    fallbackText: String = "",
    showMessage: (String) -> Unit
): () -> Unit {
    return {
        scope.launch {
            val content = synchronized(logContent) {
                if (logContent.isNotEmpty()) logContent.toString() else fallbackText
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val format = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.getDefault())
                    val date = format.format(Date())
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    dir.mkdirs()
                    val file = File(dir, "SukiSU_install_log_${date}.log")
                    file.writeText(content)
                    file
                }
            }
            result.fold(
                onSuccess = { file ->
                    showMessage(ksuApp.getString(R.string.mo_dl_log_saved_to, file.absolutePath))
                    // 保存成功后直接弹系统分享面板：用户点的是右上角分享按钮，
                    // 只提示一句「已保存到…」还得自己去文件管理器找日志，多一步。
                    shareLogFile(context, file)
                },
                onFailure = { e ->
                    showMessage(
                        ksuApp.getString(
                            R.string.mo_dl_log_save_failed,
                            e.message ?: e.javaClass.simpleName,
                        )
                    )
                }
            )
        }
    }
}

/**
 * 用系统分享面板分享已落盘的日志文件。
 *
 * FileProvider 的 `external-path` 在 filepaths.xml 里已覆盖 Download 目录；
 * 分享失败（没有可选应用等）只记日志、不打扰用户——日志本身已经保存成功。
 */
private fun shareLogFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            // clipData 带上 Uri，部分接收方只从 ClipData 取流并据此授予读权限。
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(share, context.getString(R.string.send_log))
        )
    }.onFailure { e ->
        android.util.Log.w("FlashUtils", "share log failed: ${e.message}")
    }
}

private const val JAILBREAK_WARNING_COUNTDOWN = 10

/**
 * 越狱刷写风险警告弹窗入口：按当前主题分发到 M3 / Miuix 两套实现，
 * 两套实现的倒计时时长、按钮文案与回调行为保持一致。
 */
@Composable
fun JailbreakFlashWarningDialog(
    show: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var countdown by remember { mutableIntStateOf(JAILBREAK_WARNING_COUNTDOWN) }

    LaunchedEffect(show) {
        if (show) {
            countdown = JAILBREAK_WARNING_COUNTDOWN
            while (countdown > 0) {
                delay(1000.milliseconds)
                countdown--
            }
        }
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> JailbreakFlashWarningDialogMiuix(show, countdown, onConfirm, onDismiss)
        UiMode.Material -> if (show) JailbreakFlashWarningDialogMaterial(countdown, onConfirm, onDismiss)
    }
}

/** M3 主题实现：沿用 material3 弹窗与按钮组件，不引用任何 miuix 组件。 */
@Composable
private fun JailbreakFlashWarningDialogMaterial(
    countdown: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(android.R.string.dialog_alert_title)) },
        text = {
            Text(
                stringResource(R.string.jailbreak_flash_warning),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = countdown == 0
            ) {
                Text(
                    if (countdown > 0)
                        stringResource(R.string.jailbreak_flash_warning_countdown, countdown)
                    else
                        stringResource(R.string.install_next)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

/** Miuix 主题实现：使用 miuix 官方 OverlayDialog 与文本按钮，不引用任何 M3 组件。 */
@Composable
private fun JailbreakFlashWarningDialogMiuix(
    show: Boolean,
    countdown: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    MiuixAnimatedOverlayDialog(
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(android.R.string.dialog_alert_title),
        onDismissRequest = onDismiss,
    ) { onDismiss, dismissAfter ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MiuixText(
                text = stringResource(R.string.jailbreak_flash_warning),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiuixTextButton(
                    text = stringResource(android.R.string.cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                MiuixTextButton(
                    text = if (countdown > 0)
                        stringResource(R.string.jailbreak_flash_warning_countdown, countdown)
                    else
                        stringResource(R.string.install_next),
                    onClick = { dismissAfter { onConfirm() } },
                    enabled = countdown == 0,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
