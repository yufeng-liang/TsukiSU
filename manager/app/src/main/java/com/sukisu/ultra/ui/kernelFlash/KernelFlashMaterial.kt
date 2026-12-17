package com.sukisu.ultra.ui.kernelFlash

import com.sukisu.ultra.ui.component.material.TopBarActionIcon
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.Surface
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material.icons.filled.Save
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.sukisu.ultra.ui.component.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.KeyEventBlocker
import com.sukisu.ultra.ui.kernelFlash.state.FlashState
import kotlinx.coroutines.delay

/** 静默超过这个时长还没新输出，就把步骤文案换成「等待安装脚本输出」，避免看起来卡死。 */
private const val WAITING_THRESHOLD_MS = 30_000L

@Composable
fun KernelFlashMaterial(
    state: FlashState,
    actions: KernelFlashActions,
    logText: String,
    kpmPatchEnabled: Boolean,
    kpmUndoPatch: Boolean,
    interrupted: Boolean,
    onCancel: () -> Unit,
) {
    val scrollState = rememberScrollState()

    // 返回统一交给 KernelFlashScreen 的 NavigationBackHandler + 宿主 NavDisplay：
    // 这里再挂 activity 的 BackHandler 会吞掉系统返回，预测性返回的预览动画就没了。
    KeyEventBlocker {
        it.key == Key.VolumeDown || it.key == Key.VolumeUp
    }

    ExpressiveScaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            when {
                                state.error.isNotEmpty() -> R.string.flash_failed
                                state.isCanceled -> R.string.cancel
                                state.isCompleted -> R.string.flash_success
                                else -> R.string.kernel_flashing
                            }
                        )
                    )
                },
                navigationIcon = {
                    TopBarBackButton(onClick = actions.onBack)
                },
                actions = {
                    // 刷写进行中才给取消入口；取消只停本次任务，不回退已写入的内容。
                    if (state.isFlashing) {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
                        }
                    }
                    IconButton(
                        onClick = { actions.onSaveLog(logText) }
                    ) {
                        TopBarActionIcon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = stringResource(id = R.string.save_log)
                        )
                    }
                },
                colors = expressiveTopAppBarColors()
            )
        },
        floatingActionButton = {
            if (state.isCompleted) {
                SmallExtendedFloatingActionButton(
                    onClick = actions.onReboot,
                    icon = { Icon(Icons.Filled.Refresh, null) },
                    text = { Text(stringResource(id = R.string.reboot)) },
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 上次刷写被中断的醒目提示：Material 分支用错误色卡片呈现；
            // 本次任务一旦进入进行中 / 结束态，旧中断提示就不再显示。
            if (interrupted && !state.isFlashing && !state.isCompleted &&
                !state.isCanceled && state.error.isEmpty()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = stringResource(R.string.kernel_flash_interrupted),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            FlashProgressIndicatorMaterial(state, kpmPatchEnabled, kpmUndoPatch)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(modifier = Modifier.verticalScroll(scrollState)) {
                    LaunchedEffect(logText) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                    Text(
                        modifier = Modifier.padding(16.dp),
                        text = logText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun FlashProgressIndicatorMaterial(
    flashState: FlashState,
    kpmPatchEnabled: Boolean,
    kpmUndoPatch: Boolean
) {
    val failed = flashState.error.isNotEmpty()
    val containerColor = when {
        failed -> MaterialTheme.colorScheme.errorContainer
        flashState.isCompleted -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceBright
    }
    val contentColor = MaterialTheme.colorScheme.contentColorFor(containerColor)

    val progress = animateFloatAsState(
        targetValue = flashState.progress.coerceIn(0f, 1f),
        label = "FlashProgress"
    )

    // 静默超时轮询：每秒刷新一次时间戳，超过阈值后步骤文案切换为等待提示。
    var ticker by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(flashState.isFlashing, flashState.lastOutputAt) {
        while (true) {
            delay(1_000)
            ticker = System.currentTimeMillis()
        }
    }
    val waiting = flashState.isFlashing && flashState.lastOutputAt > 0 &&
        ticker - flashState.lastOutputAt >= WAITING_THRESHOLD_MS
    val waitingText = stringResource(R.string.kernel_flash_progress_waiting)
    val stepText = if (waiting) waitingText else flashState.currentStep

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        failed -> stringResource(R.string.flash_failed)
                        flashState.isCanceled -> stringResource(R.string.cancel)
                        flashState.isCompleted -> stringResource(R.string.flash_success)
                        else -> stringResource(R.string.flashing)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                )

                when {
                    failed -> Icon(imageVector = Icons.Default.Error, contentDescription = null)
                    flashState.isCompleted -> Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null)
                }
            }

            if (kpmPatchEnabled || kpmUndoPatch) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (kpmUndoPatch) stringResource(R.string.kpm_undo_patch_mode)
                    else stringResource(R.string.kpm_patch_mode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.75f)
                )
            }

            // 刷写期间的勿断电提示条：非阻塞，随进度卡一起展示。
            if (flashState.isFlashing) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.kernel_flash_keep_awake_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.75f)
                )
            }

            if (stepText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stepText,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = contentColor.copy(alpha = 0.75f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LinearWavyProgressIndicator(
                progress = { progress.value },
                modifier = Modifier.fillMaxWidth(),
                color = if (flashState.isCompleted) contentColor else MaterialTheme.colorScheme.primary,
                trackColor = contentColor.copy(alpha = 0.2f)
            )

            if (flashState.error.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = flashState.error,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.error,
                            MaterialTheme.shapes.small
                        )
                        .padding(12.dp)
                )
            }
        }
    }
}
