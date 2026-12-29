package com.sukisu.ultra.ui.kernelFlash.component

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * 槽位选择对话框组件
 * 用于Kernel刷写时选择目标槽位
 */
@Composable
fun SlotSelectionDialogMiuix(
    show: Boolean,
    onDismiss: () -> Unit,
    onSlotSelected: (String) -> Unit
) {
    var currentSlot by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedSlot by remember { mutableStateOf<String?>(null) }
    val showDialog = remember { mutableStateOf(show) }
    val operationFailedString = stringResource(R.string.operation_failed)

    LaunchedEffect(show) {
        showDialog.value = show
        if (show) {
            try {
                currentSlot = withContext(Dispatchers.IO) { getCurrentSlot() }
                // 设置默认选择为当前槽位
                selectedSlot = when (currentSlot) {
                    "a" -> "a"
                    "b" -> "b"
                    else -> null
                }
                errorMessage = null
            } catch (_: Exception) {
                errorMessage = operationFailedString
                currentSlot = null
            }
        }
    }

    MiuixAnimatedOverlayDialog(
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        show = showDialog.value,
        // 标题、说明、行和按钮都自带 24dp 横向内边距，这里让 insideMargin 水平为 0，
        // 合计 12+24 = 36dp；用默认 24dp 会变成 60dp。
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = {
            showDialog.value = false
            onDismiss()
        },
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
            ) {
                // 标题
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    text = stringResource(id = R.string.select_slot_title),
                    fontSize = MiuixTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = colorScheme.onSurface
                )

                // 当前槽位或错误信息
                if (errorMessage != null) {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        text = errorMessage ?: stringResource(R.string.operation_failed),
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        color = colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        text = stringResource(
                            id = R.string.current_slot,
                            currentSlot?.uppercase() ?: stringResource(R.string.not_supported)
                        ),
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        color = colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center
                    )
                    // 当前活动槽位提示：取不到槽位时不展示，避免拼出空槽位名
                    currentSlot?.let { slot ->
                        Text(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            text = stringResource(
                                id = R.string.select_slot_active_hint,
                                "_$slot"
                            ),
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // 描述文本
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    text = stringResource(id = R.string.select_slot_description),
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    color = colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center
                )

                // 刷非活动槽位的后果说明
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    text = stringResource(id = R.string.select_slot_inactive_warning),
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    color = colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 槽位选项
                val slotOptions = listOf(
                    SlotOption(
                        slot = "a",
                        titleText = stringResource(id = R.string.slot_a),
                        icon = Icons.Rounded.SdStorage
                    ),
                    SlotOption(
                        slot = "b",
                        titleText = stringResource(id = R.string.slot_b),
                        icon = Icons.Rounded.SdStorage
                    )
                )

                slotOptions.forEach { option ->
                    ArrowPreference(
                        title = option.titleText,
                        startAction = {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                tint = if (selectedSlot == option.slot) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.onSurfaceVariantSummary
                                }
                            )
                        },
                        onClick = {
                            selectedSlot = option.slot
                        },
                        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 按钮行
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = {
                            dismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = stringResource(android.R.string.ok),
                        onClick = {
                            showDialog.value = false
                            selectedSlot?.let { onSlotSelected(it) }
                        },
                        enabled = selectedSlot != null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    )
}

