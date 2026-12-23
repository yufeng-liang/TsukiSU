package com.sukisu.ultra.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * ask_user 问答面板（MIUIX 主题）。规则与 Material 版一致：
 * 多道题纵向滚动，单选 / 多选 chip + 可选自定义输入，全部答完才可提交；
 * [submitting] 时禁用并显示提交中状态；allowDismiss 为 true 时点关闭通过 onSubmit(null) 回传。
 */
@Composable
fun AiQuestionPanelMiuix(
    question: AiUserQuestion,
    submitting: Boolean = false,
    onSubmit: (AiQuestionAnswer?) -> Unit,
) {
    val haptics = rememberAiHaptics()
    // 草稿按问题实例隔离：question 数据类相等才保留，新一轮弹出的新实例不残留旧草稿。
    var draft by remember(question) { mutableStateOf(AiQuestionAnswering.Draft()) }

    val complete = AiQuestionAnswering.toAnswerIfComplete(draft, question) != null
    val shadowShape = RoundedCornerShape(20.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, shadowShape, clip = false)
            .squircleSurface(color = colorScheme.surfaceContainerHigh, cornerRadius = 20.dp)
            .squircleBorder(
                width = 1.dp,
                color = colorScheme.outline.copy(alpha = 0.45f),
                cornerRadius = 20.dp,
            )
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.ai_question_title),
                modifier = Modifier.padding(start = 8.dp).weight(1f),
                style = MiuixTheme.textStyles.title4,
                color = colorScheme.primary,
            )
            if (question.allowDismiss) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onSubmit(null)
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ai_question_dismiss),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        question.prompts.forEach { prompt ->
            Text(
                text = prompt.question,
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onSurface,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                prompt.options.forEach { option ->
                    val selected = option in draft.selected[prompt.id].orEmpty()
                    val interaction = remember(option) { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    Box(
                        modifier = Modifier
                            .squircleBackground(
                                color = if (selected || pressed) {
                                    colorScheme.primaryContainer
                                } else {
                                    colorScheme.surfaceContainerHighest
                                },
                                cornerRadius = 10.dp,
                            )
                            .squircleBorder(
                                width = 1.dp,
                                color = if (selected || pressed) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.outline.copy(alpha = 0.45f)
                                },
                                cornerRadius = 10.dp,
                            )
                            .clickable(
                                interactionSource = interaction,
                                // 涟漪是方角、会被 squircle 边缘切出来，按下 / 选中态配色即反馈。
                                indication = null,
                            ) {
                                haptics.tap()
                                draft = AiQuestionAnswering.toggleOption(draft, prompt, option)
                            }
                            .semantics {
                                role = Role.Checkbox
                                this.selected = selected
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = option,
                            style = MiuixTheme.textStyles.body2,
                            color = if (selected || pressed) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (prompt.allowCustom) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .squircleSurface(color = colorScheme.surfaceContainerHighest, cornerRadius = 16.dp)
                            .squircleBorder(
                                width = 1.dp,
                                color = colorScheme.outline.copy(alpha = 0.35f),
                                cornerRadius = 16.dp,
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = draft.custom[prompt.id].orEmpty(),
                            onValueChange = { value ->
                                draft = AiQuestionAnswering.setCustom(draft, prompt.id, value)
                            },
                            singleLine = true,
                            textStyle = MiuixTheme.textStyles.body1.copy(color = colorScheme.onSurface),
                            cursorBrush = SolidColor(colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { innerTextField ->
                                if (draft.custom[prompt.id].isNullOrBlank()) {
                                    Text(
                                        text = stringResource(R.string.ai_question_custom_hint),
                                        style = MiuixTheme.textStyles.body1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                innerTextField()
                            },
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            Button(
                onClick = {
                    haptics.tap()
                    onSubmit(AiQuestionAnswering.toAnswerIfComplete(draft, question))
                },
                enabled = complete && !submitting,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = if (submitting) stringResource(R.string.ai_question_submitting) else stringResource(R.string.ai_question_send),
                )
            }
        }
    }
}
