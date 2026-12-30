package com.sukisu.ultra.ai

import androidx.compose.animation.animateContentSize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R

/**
 * ask_user 问答面板（Material 主题）。
 *
 * 顶部左侧是标题，右侧是「跳过」纯文字按钮（[AiUserQuestion.allowDismiss] 为 true 时）和圆形主色提交按钮（打勾）：
 * 只有全部题目都答完且未在提交 / 已提交时才可点击；点选项不会自动提交或关闭面板，
 * 单选 / 多选 / 多题 / 自定义输入都统一由右上角打勾提交。
 * 短选项自适应多列；长选项独占一行，右侧展开 / 收起图标与选择区分开，展开后不会误触选择。
 */
@Composable
fun AiQuestionPanelMaterial(
    question: AiUserQuestion,
    submitting: Boolean = false,
    onSubmit: (AiQuestionAnswer?) -> Unit,
) {
    val haptics = rememberAiHaptics()
    // 草稿与展开态按问题实例隔离：新一轮弹出的新实例不残留旧状态。
    var draft by remember(question) { mutableStateOf(AiQuestionAnswering.Draft()) }
    var expandedOptions by remember(question) { mutableStateOf(emptySet<String>()) }
    var expandedCustom by remember(question) { mutableStateOf(emptySet<String>()) }
    var submitted by remember(question) { mutableStateOf(false) }

    val canSubmit = AiQuestionAnswering.isSubmitEnabled(draft, question, submitting, submitted)
    val locked = submitting || submitted

    fun submitIfComplete() {
        if (!canSubmit) return
        val answer = AiQuestionAnswering.toAnswerIfComplete(draft, question) ?: return
        submitted = true
        onSubmit(answer)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.ai_question_title),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (submitting) {
                        Text(
                            text = stringResource(R.string.ai_question_submitting),
                            modifier = Modifier.padding(start = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (question.allowDismiss) {
                    Text(
                        text = stringResource(R.string.ai_question_skip),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !locked, role = Role.Button) {
                                haptics.tap()
                                onSubmit(null)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (locked) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSubmit) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            },
                        )
                        .clickable(enabled = canSubmit, role = Role.Button) {
                            haptics.tap()
                            submitIfComplete()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.ai_question_submit),
                        modifier = Modifier.size(20.dp),
                        tint = if (canSubmit) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                    )
                }
            }

            question.prompts.forEach { prompt ->
                Text(
                    text = prompt.question,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    prompt.options.forEach { option ->
                        val selected = option in draft.selected[prompt.id].orEmpty()
                        val long = AiQuestionAnswering.isLongOption(option)
                        val key = prompt.id + "\u0000" + option
                        AiQuestionOptionChipMaterial(
                            option = option,
                            selected = selected,
                            multiple = prompt.multiple,
                            long = long,
                            expanded = key in expandedOptions,
                            enabled = !locked,
                            onToggle = {
                                haptics.tap()
                                draft = AiQuestionAnswering.toggleOption(draft, prompt, option)
                            },
                            onExpandToggle = {
                                haptics.tap()
                                expandedOptions = if (key in expandedOptions) {
                                    expandedOptions - key
                                } else {
                                    expandedOptions + key
                                }
                            },
                        )
                    }
                }

                if (prompt.allowCustom) {
                    val customExpanded = prompt.id in expandedCustom
                    AiQuestionCustomInputMaterial(
                        value = draft.custom[prompt.id].orEmpty(),
                        expanded = customExpanded,
                        enabled = !locked,
                        onValueChange = { value ->
                            draft = AiQuestionAnswering.setCustom(draft, prompt.id, value)
                        },
                        onExpandToggle = {
                            haptics.tap()
                            expandedCustom = if (customExpanded) {
                                expandedCustom - prompt.id
                            } else {
                                expandedCustom + prompt.id
                            }
                        },
                        )
                }
            }
        }
    }
}

@Composable
private fun AiQuestionOptionChipMaterial(
    option: String,
    selected: Boolean,
    multiple: Boolean,
    long: Boolean,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onExpandToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    // 卡片/输入框对齐诊断与帮助页的白色 surfaceBright；选中 chip 保持 primary 实心主色。
    val background = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceBright
    }
    val border = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val container = Modifier
        .then(if (long) Modifier.fillMaxWidth() else Modifier)
        .clip(shape)
        .background(background)
        .border(1.dp, border, shape)

    val role = if (multiple) Role.Checkbox else Role.RadioButton

    if (!long) {
        Box(
            modifier = container
                .clickable(enabled = enabled, role = role, onClick = onToggle)
                .semantics { this.selected = selected }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = option,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Row(
            modifier = container.animateContentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = enabled, role = role, onClick = onToggle)
                    .semantics { this.selected = selected }
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Text(
                    text = option,
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onExpandToggle,
                enabled = enabled,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = textColor,
                )
            }
        }
    }
}

@Composable
private fun AiQuestionCustomInputMaterial(
    value: String,
    expanded: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onExpandToggle: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceBright,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .then(if (expanded) Modifier.heightIn(min = 96.dp, max = 152.dp) else Modifier.height(44.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 4.dp),
            verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = !expanded,
                maxLines = if (expanded) 6 else 1,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.weight(1f).padding(vertical = if (expanded) 10.dp else 0.dp),
                decorationBox = { innerTextField ->
                    if (value.isBlank()) {
                        Text(
                            text = stringResource(R.string.ai_question_custom_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                },
            )
            IconButton(
                onClick = onExpandToggle,
                enabled = enabled,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}