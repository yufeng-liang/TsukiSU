package com.sukisu.ultra.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun AiQuestionPanelMiuix(
    question: AiUserQuestion,
    onAnswer: (String?) -> Unit,
) {
    val haptics = rememberAiHaptics()
    var custom by remember(question.question, question.options) { mutableStateOf("") }
    val shadowShape = RoundedCornerShape(20.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 悬浮层级：卡片自己带阴影与描边，而不是借用输入区的底。
            .shadow(12.dp, shadowShape, clip = false)
            .squircleSurface(color = colorScheme.surfaceContainerHigh, cornerRadius = 20.dp)
            .squircleBorder(
                width = 1.dp,
                color = colorScheme.outline.copy(alpha = 0.45f),
                cornerRadius = 20.dp,
            )
            .heightIn(max = 280.dp)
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
            IconButton(
                onClick = {
                    haptics.tap()
                    onAnswer(null)
                },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_question_dismiss),
                    modifier = Modifier.size(16.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Text(
            text = question.question,
            style = MiuixTheme.textStyles.body1,
            color = colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            question.options.forEach { option ->
                // 选项做成 chip 观感：squircle 圆角 + 细描边，按下时换底色与描边色，
                // 与 Material 侧 SuggestionChip 的形态、反馈保持一致。
                val interaction = remember(option) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .squircleBackground(
                            color = if (pressed) {
                                colorScheme.primaryContainer
                            } else {
                                colorScheme.surfaceContainerHighest
                            },
                            cornerRadius = 10.dp,
                        )
                        .squircleBorder(
                            width = 1.dp,
                            color = if (pressed) {
                                colorScheme.primary
                            } else {
                                colorScheme.outline.copy(alpha = 0.45f)
                            },
                            cornerRadius = 10.dp,
                        )
                        .clickable(
                            interactionSource = interaction,
                            // 涟漪是方角、会被 squircle 边缘切出来，按下态配色即反馈。
                            indication = null,
                        ) {
                            haptics.tap()
                            onAnswer(option)
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = option,
                        style = MiuixTheme.textStyles.body2,
                        color = if (pressed) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSurface
                        },
                    )
                }
            }
        }
        if (question.allowCustom) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 单行紧凑输入：与 Material 版一致，避免自定义回答撑高整张卡。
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
                        value = custom,
                        onValueChange = { custom = it },
                        singleLine = true,
                        textStyle = MiuixTheme.textStyles.body1.copy(color = colorScheme.onSurface),
                        cursorBrush = SolidColor(colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { innerTextField ->
                            if (custom.isEmpty()) {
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
                Spacer(Modifier.width(8.dp))
                TextButton(
                    text = stringResource(R.string.ai_question_send),
                    onClick = {
                        haptics.tap()
                        val answer = custom.trim()
                        if (answer.isNotEmpty()) onAnswer(answer)
                    },
                    enabled = custom.isNotBlank(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
