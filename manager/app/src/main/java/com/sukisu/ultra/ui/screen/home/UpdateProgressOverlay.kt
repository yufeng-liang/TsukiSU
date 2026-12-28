package com.sukisu.ultra.ui.screen.home

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.miuix.AppCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏悬浮进度胶囊。下载、校验、安装阶段显示进度；失败或等待系统确认时
 * 保留横幅并提供「安装」重试与关闭按钮。
 */
@Composable
fun UpdateProgressOverlay(modifier: Modifier = Modifier) {
    val progress by ManagerUpdateController.progress.collectAsStateWithLifecycle()
    RevealAnimatedVisibility(
        visible = progress?.let { it.isRunning || it.canInstallManually } == true,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier,
    ) {
        val current = progress ?: return@RevealAnimatedVisibility
        when (LocalUiMode.current) {
            UiMode.Material -> MaterialUpdateProgressPill(current)
            UiMode.Miuix -> MiuixUpdateProgressPill(current)
        }
    }
}

@Composable
private fun MaterialUpdateProgressPill(progress: UpdateProgress) {
    val percent = progress.percent
    val animatedProgress by animateFloatAsState(
        targetValue = (percent ?: 0) / 100f,
        label = "ManagerUpdateOverlayProgress",
    )
    Surface(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (progress.stage == UpdateStage.FAILED) {
                        Icons.Default.Error
                    } else {
                        Icons.Default.Download
                    },
                    contentDescription = null,
                    tint = if (progress.stage == UpdateStage.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = updateProgressTitle(progress),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    updateProgressDetail(progress)?.let { detail ->
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                when {
                    progress.canInstallManually -> {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { ManagerUpdateController.retryInstall() }) {
                            Text(stringResource(R.string.install))
                        }
                    }

                    progress.isRunning && percent != null -> {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (progress.canDismiss) {
                    IconButton(onClick = { ManagerUpdateController.dismiss() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (progress.isRunning) {
                if (percent != null) {
                    LinearWavyProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                } else {
                    LinearWavyProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixUpdateProgressPill(progress: UpdateProgress) {
    val percent = progress.percent
    val animatedProgress by animateFloatAsState(
        targetValue = (percent ?: 0) / 100f,
        label = "ManagerUpdateOverlayProgressMiuix",
    )
    val colors = MiuixTheme.colorScheme
    AppCard(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(24.dp)),
        cornerRadius = 24.dp,
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiuixIcon(
                    painter = rememberSymbolPainter(
                        if (progress.stage == UpdateStage.FAILED) {
                            MiuixIcons.Symbol.Error1
                        } else {
                            MiuixIcons.Symbol.Download
                        }
                    ),
                    contentDescription = null,
                    tint = if (progress.stage == UpdateStage.FAILED) {
                        colors.error
                    } else {
                        colors.primary
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MiuixText(
                        text = updateProgressTitle(progress),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceContainer,
                    )
                    updateProgressDetail(progress)?.let { detail ->
                        MiuixText(
                            text = detail,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                when {
                    progress.canInstallManually -> {
                        Spacer(Modifier.width(8.dp))
                        MiuixTextButton(
                            text = stringResource(R.string.install),
                            onClick = { ManagerUpdateController.retryInstall() },
                            colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                        )
                    }

                    progress.isRunning && percent != null -> {
                        Spacer(Modifier.width(10.dp))
                        MiuixText(
                            text = "$percent%",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                    }
                }
                if (progress.canDismiss) {
                    MiuixIconButton(onClick = { ManagerUpdateController.dismiss() }) {
                        MiuixIcon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = stringResource(R.string.close),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (progress.isRunning) {
                if (percent != null) {
                    MiuixLinearProgressIndicator(
                        progress = animatedProgress,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                } else {
                    MiuixLinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                }
            }
        }
    }
}
