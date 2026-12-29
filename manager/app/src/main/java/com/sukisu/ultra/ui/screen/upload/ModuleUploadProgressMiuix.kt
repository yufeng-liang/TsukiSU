/*
 * Copyright (C) 2025 SukiSU Ultra
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.ProgressItem
import com.sukisu.ultra.ui.util.ProgressNodeState
import com.sukisu.ultra.ui.util.ProgressStage
import com.sukisu.ultra.ui.util.ProgressVersion
import com.sukisu.ultra.ui.util.allowsStoreLink
import com.sukisu.ultra.ui.util.formatProgressTime
import com.sukisu.ultra.ui.util.nodeTimeAt
import com.sukisu.ultra.ui.util.nodeStateOf
import com.sukisu.ultra.ui.component.miuix.appCardGlassRim
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** 进度弹层的高度上限：与来源管理对话框同一个尺度，四步 × 几版之后就滚。 */
private val MaxProgressDialogHeight = 420.dp

/**
 * 竖排四步进度条（Miuix）。
 *
 * 与 Material 版同一份判据（[nodeStateOf]），只换配色与字号：Miuix 没有现成的
 * Stepper 控件，圆点与连线都是 Box + background 画的 —— 四步的语义比控件形状更重要。
 */
@Composable
internal fun UploadProgressStepsMiuix(
    item: ProgressItem?,
    modifier: Modifier = Modifier,
) {
    val labels = listOf(
        stringResource(R.string.module_upload_progress_step_submitted),
        stringResource(R.string.module_upload_progress_step_reviewing),
        stringResource(R.string.module_upload_progress_step_merged),
        stringResource(R.string.module_upload_progress_step_published),
    )
    val rejectedLabel = stringResource(R.string.module_upload_progress_step_rejected)
    // Miuix 没有 outlineVariant：没到的格统一用 outline 压到半透明，观感与 Material 的
    // 浅灰一致，又不必猜一个不存在的色板字段。
    val upcoming = colorScheme.outline.copy(alpha = 0.45f)

    Column(modifier = modifier) {
        labels.forEachIndexed { index, label ->
            val node = item.nodeStateOf(index)
            val isLast = index == labels.lastIndex
            val text = if (node == ProgressNodeState.FAILED) rejectedLabel else label
            val contentColor = when (node) {
                ProgressNodeState.CURRENT -> colorScheme.primary
                ProgressNodeState.FAILED -> colorScheme.error
                ProgressNodeState.DONE -> colorScheme.onSurfaceVariantSummary
                ProgressNodeState.UPCOMING -> upcoming
            }
            val dotColor = when (node) {
                ProgressNodeState.CURRENT -> colorScheme.primary
                ProgressNodeState.FAILED -> colorScheme.error
                ProgressNodeState.DONE -> colorScheme.onSurfaceVariantSummary
                ProgressNodeState.UPCOMING -> upcoming
            }
            val lineColor =
                if (node == ProgressNodeState.DONE || node == ProgressNodeState.CURRENT) {
                    colorScheme.onSurfaceVariantSummary
                } else {
                    colorScheme.outline.copy(alpha = 0.3f)
                }

            Row(verticalAlignment = Alignment.Top) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(if (node == ProgressNodeState.CURRENT || node == ProgressNodeState.FAILED) 10.dp else 7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    if (!isLast) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .height(20.dp)
                                .background(lineColor),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = if (node == ProgressNodeState.CURRENT || node == ProgressNodeState.FAILED) {
                        FontWeight.Medium
                    } else {
                        FontWeight(400)
                    },
                    color = contentColor,
                    modifier = Modifier.padding(top = 1.dp, bottom = if (isLast) 0.dp else 10.dp),
                )
                // 节点时间靠右：worker 没给的格子不画，宁缺勿凑。
                val timeText = formatProgressTime(item.nodeTimeAt(index) ?: 0L)
                if (timeText != null) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = timeText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = contentColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        val reason = item?.reason
        if (item?.stage == ProgressStage.REJECTED && !reason.isNullOrBlank()) {
            Text(
                text = reason,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.error,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, top = 6.dp),
            )
        }
        if (item?.unverified == true) {
            Text(
                text = stringResource(R.string.module_upload_progress_unverified),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 24.dp, top = 6.dp),
            )
        }
    }
}

/**
 * 进度下面那枚「打开商店」（Miuix），只在已收录时出现。
 *
 * 不再画「打开 PR」：结果弹窗顶部已经展示可点击的 PR 链接，卡片里再放一枚同功能按钮
 * 既重复又占地方。上传记录页的进度弹层没有那条链接，那里的 PR 按钮保留。
 */
@Composable
internal fun UploadProgressActionsMiuix(
    item: ProgressItem?,
    onOpenStore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!item.allowsStoreLink()) return
    val haptic = LocalHapticFeedback.current
    // 不用 weight 均分：Miuix TextButton 只接受纯文本、没有 maxLines，列宽被均分变窄时
    // 「打开商店 / Open store」会从字中间折行。FlowRow 让按钮按文字自然宽度排。
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(
            text = stringResource(R.string.module_upload_progress_open_store),
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onOpenStore()
            },
        )
    }
}

/**
 * 上传记录页的进度弹层（Miuix）。
 *
 * 用 OverlayDialog 而不是另起一屏：进度是「看一眼就走」的补充信息，
 * 把它塞进路由会让返回键的语义从「回记录」变成「回进度」。
 */
@Composable
internal fun UploadProgressDialogMiuix(
    show: Boolean = true,
    versions: List<ProgressVersion>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpenPr: (String) -> Unit,
    onOpenStore: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        // 不传 title：库签名是 title: String? = null，为 null 时压根不画标题行（传 "" 才会画一行空标题）。
        // 标题行自绘在内容顶部，「标题 + 右边转圈」才能同一行，也不会有空标题行白占 24dp。
        onDismissRequest = onDismiss,
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .heightIn(max = MaxProgressDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 标题行：水平居中，加载中在标题右边转圈。
                // 标题自己居中，转圈浮在标题右侧（Box 的宽度就是标题宽度），
                // 这样转圈出现/消失都不会推动标题的水平位置。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        Text(
                            text = stringResource(R.string.module_upload_progress_title),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface,
                        )
                        if (loading) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .offset(x = 24.dp),
                            ) {
                                CircularProgressIndicator(progress = null, size = 16.dp, strokeWidth = 2.dp)
                            }
                        }
                    }
                }
                if (error != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = error,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.module_upload_progress_retry),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onRetry()
                            },
                        )
                    }
                }
                if (versions.isEmpty() && !loading) {
                    Text(
                        text = stringResource(R.string.module_upload_progress_unavailable),
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                versions.forEach { version ->
                    // 每版一张卡：版本标题带圆点强调，进度与动作收进同一块，几版并排也不糊。
                    Card(modifier = Modifier.fillMaxWidth().appCardGlassRim()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 圆点加 4dp 首缩：中心落在步骤条圆点列的中轴（列宽 14dp 的中点）上。
                                Box(
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.primary),
                                )
                                Text(
                                    modifier = Modifier.padding(start = 7.dp),
                                    text = stringResource(
                                        R.string.module_upload_progress_version,
                                        version.id,
                                        version.versionCode,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                )
                            }
                            UploadProgressStepsMiuix(item = version.progress)
                        }
                    }
                }
                // 收录动作与关闭同一行：PR / 商店按钮取最近一版（onOpenStore 本来就不带版本）。
                // 左侧放收录动作（放不下时在自身区域内换行），「关闭」固定在行尾右对齐。
                // 横向留白直接沿用 OverlayDialog 自带的 24dp insideMargin，与正文卡片、其他弹窗
                // 的按钮对齐；不要在这里再叠 padding，否则按钮会比卡片还窄一圈。
                val actions = versions.firstOrNull()?.progress
                val prUrl = actions?.prUrl
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (prUrl != null) {
                            TextButton(
                                text = stringResource(R.string.module_upload_open_pr),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onOpenPr(prUrl)
                                },
                            )
                        }
                        if (actions.allowsStoreLink()) {
                            TextButton(
                                text = stringResource(R.string.module_upload_progress_open_store),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onOpenStore()
                                },
                            )
                        }
                    }
                    TextButton(
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                        text = stringResource(R.string.close),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            dismiss()
                        },
                    )
                }
            }
        },
    )
}
