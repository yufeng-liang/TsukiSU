package com.sukisu.ultra.ai

import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.animation.animateContentSize

import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * ask_user 问答面板（MIUIX 主题）。交互与 Material 版一致：
 * 顶部左侧是标题，右侧是「跳过」纯文字按钮（允许跳过时）和圆形主色提交按钮（打勾，答案完整且未锁定时可点）；
 * 点选项不会自动提交或关闭面板，单选 / 多选 / 多题 / 自定义输入都统一由打勾按钮提交。
 * 短选项多列排布；长选项独占一行带展开 / 收起；自定义输入独占一行并支持展开多行。
 */
@Composable
fun AiQuestionPanelMiuix(
    question: AiUserQuestion,
    submitting: Boolean = false,
    onSubmit: (AiQuestionAnswer?) -> Unit,
) {
    val haptics = rememberAiHaptics()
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
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.ai_question_title),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MiuixTheme.textStyles.title4,
                    color = colorScheme.primary,
                )
                if (submitting) {
                    Text(
                        text = stringResource(R.string.ai_question_submitting),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (question.allowDismiss) {
                Text(
                    text = stringResource(R.string.ai_question_skip),
                    modifier = Modifier
                        .squircleClip(8.dp)
                        .clickable(enabled = !locked, role = Role.Button) {
                            haptics.tap()
                            onSubmit(null)
                        }
                        .semantics {
                            role = Role.Button
                            if (locked) disabled()
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = if (locked) {
                        colorScheme.onSurfaceVariantSummary.copy(alpha = 0.38f)
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    },
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSubmit) {
                            colorScheme.primary
                        } else {
                            colorScheme.surfaceContainerHighest
                        },
                    )
                    .clickable(enabled = canSubmit, role = Role.Button) {
                        haptics.tap()
                        submitIfComplete()
                    }
                    .semantics {
                        role = Role.Button
                        if (!canSubmit) disabled()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.ai_question_submit),
                    modifier = Modifier.size(20.dp),
                    tint = if (canSubmit) {
                        colorScheme.onPrimary
                    } else {
                        colorScheme.onSurfaceVariantSummary.copy(alpha = 0.38f)
                    },
                )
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
                    val key = prompt.id + "\u0000" + option
                    AiQuestionOptionChipMiuix(
                        option = option,
                        selected = option in draft.selected[prompt.id].orEmpty(),
                        multiple = prompt.multiple,
                        long = AiQuestionAnswering.isLongOption(option),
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
                AiQuestionCustomInputMiuix(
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

@Composable
private fun AiQuestionOptionChipMiuix(
    option: String,
    selected: Boolean,
    multiple: Boolean,
    long: Boolean,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onExpandToggle: () -> Unit,
) {
    val textColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
    val background = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest
    val borderColor = if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.45f)
    val selectionRole = if (multiple) Role.Checkbox else Role.RadioButton

    if (!long) {
        val interaction = remember(option) { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        Box(
            modifier = Modifier
                .squircleBackground(
                    color = if (selected || pressed) colorScheme.primaryContainer else background,
                    cornerRadius = 10.dp,
                )
                .squircleBorder(
                    width = 1.dp,
                    color = if (selected || pressed) colorScheme.primary else borderColor,
                    cornerRadius = 10.dp,
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    // 涟漪是方角、会被 squircle 边缘切出来，按下 / 选中态配色即反馈。
                    indication = null,
                    onClick = onToggle,
                )
                .semantics {
                    role = selectionRole
                    this.selected = selected
                }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = option,
                style = MiuixTheme.textStyles.body2,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 用 squircleSurface（填充 + 裁剪）而不是纯 squircleBackground：
                // 选项区和右侧展开按钮的水波纹都要被裁进圆角矩形里。
                .squircleSurface(color = background, cornerRadius = 10.dp)
                .squircleBorder(width = 1.dp, color = borderColor, cornerRadius = 10.dp)
                .animateContentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        enabled = enabled,
                        role = selectionRole,
                        onClick = onToggle,
                    )
                    .semantics {
                        role = selectionRole
                        this.selected = selected
                    }
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Text(
                    text = option,
                    style = MiuixTheme.textStyles.body2,
                    color = textColor,
                    maxLines = if (expanded) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onExpandToggle,
                enabled = enabled,
                modifier = Modifier
                    .size(36.dp)
                    .semantics {
                        role = Role.Button
                        if (!enabled) disabled()
                    },
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                    ),
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun AiQuestionCustomInputMiuix(
    value: String,
    expanded: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onExpandToggle: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = colorScheme.surfaceContainerHighest, cornerRadius = 16.dp)
            .squircleBorder(
                width = 1.dp,
                color = colorScheme.outline.copy(alpha = 0.35f),
                cornerRadius = 16.dp,
            )
            .animateContentSize()
            .then(if (expanded) Modifier.heightIn(min = 96.dp, max = 152.dp) else Modifier.height(44.dp))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = !expanded,
            maxLines = if (expanded) 6 else 1,
            textStyle = MiuixTheme.textStyles.body1.copy(color = colorScheme.onSurface),
            cursorBrush = SolidColor(colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.weight(1f).padding(vertical = if (expanded) 10.dp else 0.dp),
            decorationBox = { innerTextField ->
                if (value.isBlank()) {
                    Text(
                        text = stringResource(R.string.ai_question_custom_hint),
                        style = MiuixTheme.textStyles.body1,
                        color = colorScheme.onSurfaceVariantSummary,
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
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}