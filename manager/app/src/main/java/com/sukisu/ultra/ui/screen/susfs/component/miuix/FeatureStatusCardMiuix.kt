package com.sukisu.ultra.ui.screen.susfs.component.miuix

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.screen.susfs.util.EnabledFeature
import com.sukisu.ultra.ui.screen.susfs.util.SuSFSManager
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun FeatureStatusCardMiuix(
    feature: EnabledFeature,
    onRefresh: (() -> Unit)? = null,
    @SuppressLint("ModifierParameter") modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showLogConfigDialog by remember { mutableStateOf(false) }
    var logEnabled by remember { mutableStateOf(false) }

    val showLogConfigDialogState = remember { mutableStateOf(showLogConfigDialog) }

    LaunchedEffect(showLogConfigDialog) {
        showLogConfigDialogState.value = showLogConfigDialog
    }

        MiuixAnimatedOverlayDialog(
            surface = miuixGlassDialogSurface(),
            motion = miuixGlassDialogMotion(),
            show = showLogConfigDialogState.value,
            title = stringResource(R.string.susfs_log_config_title),
            onDismissRequest = {
                coroutineScope.launch { logEnabled = SuSFSManager.getEnableLogState() }
                showLogConfigDialog = false
            },
            content = { dismiss, dismissAfter ->
                // 左右留白只由 OverlayDialog 的 insideMargin（24dp）提供：
                // 这里再加 24dp 会让说明、开关、按钮一起缩到 60dp，比其他弹窗窄一圈。
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.susfs_log_config_description),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary
                    )

                    SwitchPreference(
                        title = stringResource(R.string.susfs_enable_log_label),
                        summary = "",
                        checked = logEnabled,
                        // 这一行夹在「说明文字 + 按钮」之间，横向内边距已经由外面的 24dp
                        // 统一给了；再叠默认的 16dp 会让开关比正文和按钮多缩进一截。
                        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 13.dp),
                        onCheckedChange = { checked -> logEnabled = checked }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                coroutineScope.launch { logEnabled = SuSFSManager.getEnableLogState() }
                                showLogConfigDialog = false
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.cancel)
                            )
                        }
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    if (SuSFSManager.setEnableLog(context, logEnabled)) {
                                        onRefresh?.invoke()
                                    }
                                    showLogConfigDialog = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = stringResource(R.string.susfs_apply)
                            )
                        }
                    }
                }
            }
        )

    val onCardClick: (() -> Unit)? = if (feature.canConfigure) {
        {
            coroutineScope.launch { logEnabled = SuSFSManager.getEnableLogState() }
            showLogConfigDialog = true
        }
    } else {
        null
    }

    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        showIndication = true,
        onClick = onCardClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = feature.name,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium
                )
                if (feature.canConfigure) {
                    Text(
                        text = stringResource(R.string.susfs_feature_configurable),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .squircleClip(8.dp)
                        .background(
                            when {
                                feature.isEnabled -> colorScheme.primaryContainer
                                else -> colorScheme.onSurfaceVariantSummary
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = feature.statusText,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            feature.isEnabled -> colorScheme.onPrimaryContainer
                            else -> colorScheme.onSurface
                        }
                    )
                }
            }
        }
    }
}
