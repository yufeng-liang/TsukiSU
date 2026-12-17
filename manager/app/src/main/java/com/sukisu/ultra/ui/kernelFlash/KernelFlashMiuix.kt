package com.sukisu.ultra.ui.kernelFlash

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.KeyEventBlocker
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.kernelFlash.state.FlashState
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.component.miuix.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import com.sukisu.ultra.ui.component.miuix.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop


import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlinx.coroutines.delay

/** 静默超过这个时长还没新输出，就把步骤文案换成「等待安装脚本输出」，避免看起来卡死。 */
private const val WAITING_THRESHOLD_MS = 30_000L

@Composable
fun KernelFlashMiuix(
    state: FlashState,
    actions: KernelFlashActions,
    logText: String,
    kpmPatchEnabled: Boolean,
    kpmUndoPatch: Boolean,
    interrupted: Boolean,
    onCancel: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    // 返回统一交给 KernelFlashScreen 的 NavigationBackHandler + 宿主 NavDisplay：
    // 这里再挂 activity 的 BackHandler 会吞掉系统返回，预测性返回的预览动画就没了。
    KeyEventBlocker {
        it.key == Key.VolumeDown || it.key == Key.VolumeUp
    }

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                SmallTopAppBar(
                    title = stringResource(
                        when {
                            state.error.isNotEmpty() -> R.string.flash_failed
                            state.isCanceled -> R.string.cancel
                            state.isCompleted -> R.string.flash_success
                            else -> R.string.kernel_flashing
                        }
                    ),
                    color = barColor,
                    navigationIcon = {
                        IconButton(
                            modifier = Modifier.padding(start = 16.dp),
                            onClick = actions.onBack
                        ) {
                            val layoutDirection = LocalLayoutDirection.current
                            Icon(
                                modifier = Modifier.graphicsLayer {
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground
                            )
                        }
                    },
                    actions = {
                        // 刷写进行中才给取消入口；取消只停本次任务，不回退已写入的内容。
                        if (state.isFlashing) {
                            IconButton(
                                modifier = Modifier.padding(end = 8.dp),
                                onClick = onCancel,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                    contentDescription = stringResource(R.string.cancel),
                                    tint = colorScheme.onBackground,
                                )
                            }
                        }
                        IconButton(
                            modifier = Modifier.padding(end = 16.dp),
                            onClick = { actions.onSaveLog(logText) }
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                contentDescription = stringResource(id = R.string.save_log),
                                tint = colorScheme.onBackground
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (state.isCompleted) {
                FloatingActionButton(
                    backdrop = backdrop,
                    onClick = actions.onReboot,
                    modifier = Modifier.padding(bottom = 20.dp, end = 20.dp)
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                        contentDescription = stringResource(id = R.string.reboot)
                    )
                }
            }
        },
        popupHost = { }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                .fillMaxSize()
                .padding(innerPadding)
                .scrollEndHaptic(),
        ) {
            // 上次刷写被中断的醒目提示：Miuix 分支用卡片 + 错误色文字呈现；
            // 本次任务一旦进入进行中 / 结束态，旧中断提示就不再显示。
            if (interrupted && !state.isFlashing && !state.isCompleted &&
                !state.isCanceled && state.error.isEmpty()
            ) {
                AppCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.kernel_flash_interrupted),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.error,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            FlashProgressIndicatorMiuix(state, kpmPatchEnabled, kpmUndoPatch)
            AppCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                Box(modifier = Modifier.verticalScroll(scrollState)) {
                    LaunchedEffect(logText) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                    Text(
                        modifier = Modifier.padding(16.dp),
                        text = logText,
                        style = MiuixTheme.textStyles.footnote1,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun FlashProgressIndicatorMiuix(
    flashState: FlashState,
    kpmPatchEnabled: Boolean,
    kpmUndoPatch: Boolean
) {
    val statusColor = when {
        flashState.error.isNotEmpty() -> colorScheme.error
        flashState.isCompleted -> miuixSuccessColor()
        else -> colorScheme.primary
    }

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

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        flashState.error.isNotEmpty() -> stringResource(R.string.flash_failed)
                        flashState.isCanceled -> stringResource(R.string.cancel)
                        flashState.isCompleted -> stringResource(R.string.flash_success)
                        else -> stringResource(R.string.flashing)
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor
                )

                when {
                    flashState.error.isNotEmpty() -> {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Error1),
                            contentDescription = null,
                            tint = colorScheme.error
                        )
                    }
                    flashState.isCompleted -> {
                        Icon(
                            // 刷写完成同样要「圈里打勾」，Miuix 的 Ok 丢掉了外圈，这里用 Material。
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = miuixSuccessColor()
                        )
                    }
                }
            }

            if (kpmPatchEnabled || kpmUndoPatch) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (kpmUndoPatch) stringResource(R.string.kpm_undo_patch_mode)
                    else stringResource(R.string.kpm_patch_mode),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary
                )
            }

            // 刷写期间的勿断电提示条：非阻塞，随进度卡一起展示。
            if (flashState.isFlashing) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.kernel_flash_keep_awake_notice),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary
                )
            }

            if (stepText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stepText,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = progress.value,
                modifier = Modifier.fillMaxWidth()
            )

            if (flashState.error.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = flashState.error,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.errorContainer)
                        .padding(12.dp)
                )
            }
        }
    }
}
