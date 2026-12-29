package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.material.ExpressiveDialog
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * 「这一步没被接受，你得知道为什么」——一次只显示一条，点「知道了」才关。
 *
 * 为什么不用 Toast：这些文案里有**两个模块 id** 或**两个版本号**要对照着看，
 * 而 Toast 在窄屏上会被系统截断，且 3.5 秒后自己就走了 —— 用户既看不全，也来不及
 * 记下来该去哪改。对话框把同一句话放在一个不会被截的容器里，并且**必须由用户
 * 确认才消失**，用户可以在看清之前一直留着它。
 *
 * 只做单按钮：这不是「确认/取消」的选择题，包已经判为不合格，没有第二条路可走。
 */
@Composable
internal fun ModuleUploadNoticeDialog(
    show: Boolean = true,
    notice: UploadNotice?,
    onDismiss: () -> Unit,
) {
    var lastNotice by remember { mutableStateOf(notice) }
    if (notice != null) lastNotice = notice
    val activeNotice = notice ?: lastNotice ?: return
    val ok = stringResource(R.string.module_upload_notice_ok)
    val haptic = LocalHapticFeedback.current
    val confirm: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onDismiss()
    }
    when (LocalUiMode.current) {
        UiMode.Material -> if (show && notice != null) ExpressiveDialog(
            onDismissRequest = onDismiss,
            title = { Text(activeNotice.title) },
            text = { Text(activeNotice.body) },
            confirmButton = {
                TextButton(onClick = confirm) { Text(ok) }
            },
        )

        UiMode.Miuix -> MiuixAnimatedOverlayDialog(
            show = show && notice != null,
            surface = miuixGlassDialogSurface(),
            motion = miuixGlassDialogMotion(),
            title = activeNotice.title,
            onDismissRequest = onDismiss,
        ) { dismiss, dismissAfter ->
            // 横向留白交给 OverlayDialog 默认的 24dp insideMargin，不再叠一层 24dp（否则 48dp）。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MiuixText(
                    text = activeNotice.body,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                MiuixTextButton(
                    text = ok,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        dismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
