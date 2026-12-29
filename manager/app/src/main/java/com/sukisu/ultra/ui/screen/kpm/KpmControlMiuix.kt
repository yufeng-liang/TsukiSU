package com.sukisu.ultra.ui.screen.kpm

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton


import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
import kotlin.math.roundToInt

import top.yukonga.miuix.kmp.preference.SliderPreference
/**
 * Miuix control surface for a KPM module. Mirrors the MD3E dialog: command
 * pills, generated argument controls, a live preview, help, and the execution
 * output plus kernel log.
 */
@Composable
internal fun KpmMiuixControlDialog(
    input: InputDialogState,
    busy: Boolean,
    actions: KpmActions,
) {
    var lastInput by remember { mutableStateOf(input) }
    if (input.visible) lastInput = input
    KpmMiuixControlDialogContent(
        input = lastInput,
        show = input.visible,
        busy = busy,
        actions = actions,
    )
}

@Composable
private fun KpmMiuixControlDialogContent(
    input: InputDialogState,
    show: Boolean,
    busy: Boolean,
    actions: KpmActions,
) {
    val context = LocalContext.current
    var rawMode by rememberSaveable(input.moduleId) { mutableStateOf(false) }
    // 用户写的原始参数：只有他自己在原始模式里改才变，打开弹窗绝不回写
    var rawArgs by rememberSaveable(input.moduleId) { mutableStateOf(input.args) }
    LaunchedEffect(show) {
        if (show) {
            rawMode = false
            rawArgs = input.args
        }
    }
    val commands = input.commands
    val commandsAvailable = commands.isNotEmpty()
    val selectedCommand = commands.find { it.name == input.selectedCommand }
    // Prefer the command the module was saved with so opening the dialog does
    // not silently replace stored arguments with another command's defaults.
    val initialCommand = remember(commands, input.args) {
        val stored = kpmFirstArgumentToken(input.args)
        commands.find { it.name == stored }
            ?: commands.find { command ->
                stored != null && parseKpmControlTemplate(command).variants.any { it.command == stored }
            }
            ?: commands.firstOrNull()
    }
    val template = remember(selectedCommand) { selectedCommand?.let(::parseKpmControlTemplate) }
    val form = remember(input.moduleId, input.selectedCommand, template) {
        template?.let {
            // 只有仍停留在初始命令时才用保存的原始参数；手动切到别的命令必须
            // 用空种子，否则会把上一命令的参数当成残留 token 卡住新表单。
            val seed = if (input.selectedCommand == initialCommand?.name) rawArgs else ""
            KpmControlFormState(it, seed)
        }
    }
    val showRaw = rawMode || (!commandsAvailable && input.commandsLoaded)
    // 有参数放不进表单时不允许用表单执行，否则会把改写的命令发出去
    val unparsed = form != null && form.hasUnparsed
    val composed = when {
        showRaw -> rawArgs
        unparsed -> null
        else -> form?.compose()
    }
    val canRun = !busy && !input.isExecuting && (showRaw || composed != null)
    val switchMode: (Boolean) -> Unit = { toRaw ->
        if (toRaw && !rawMode) {
            rawArgs = form?.composeWithPending() ?: rawArgs
            rawMode = true
        } else if (!toRaw && rawMode) {
            form?.load(rawArgs)
            rawMode = false
            if (input.selectedCommand == null && initialCommand != null) {
                actions.onSelectCommand(initialCommand.name)
            }
        }
    }

    LaunchedEffect(commandsAvailable, rawMode, initialCommand) {
        if (show && !rawMode && commandsAvailable && input.selectedCommand == null) {
            initialCommand?.let { actions.onSelectCommand(it.name) }
        }
    }
    // 只有用户真的改过表单才把组装结果同步出去；打开弹窗不改写原始参数
    LaunchedEffect(composed, showRaw, form?.edited) {
        if (show && !showRaw && form != null && form.edited) {
            composed?.let { args ->
                rawArgs = args
                actions.onInputArgsChange(args)
            }
        }
    }

    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.kpm_control),
        summary = input.moduleId.orEmpty(),
        onDismissRequest = { if (!input.isExecuting) actions.onHideInputDialog() },
        insideMargin = DpSize(0.dp, 24.dp),
        dismissEnabled = !input.isExecuting,
        content = { dismiss, dismissAfter ->
            Column(modifier = Modifier.heightIn(max = 620.dp).imePadding()) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (input.description.isNotBlank()) {
                        Text(
                            input.description,
                            style = textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (commandsAvailable) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpmMiuixChip(
                                text = stringResource(R.string.kpm_control_visual),
                                selected = !showRaw,
                                enabled = !input.isExecuting,
                                onClick = { switchMode(false) },
                            )
                            KpmMiuixChip(
                                text = stringResource(R.string.kpm_control_raw),
                                selected = showRaw,
                                enabled = !input.isExecuting,
                                onClick = { switchMode(true) },
                            )
                        }
                    }

                    if (showRaw) {
                        AppFloatingTextField(
                            glass = true,
                            value = rawArgs,
                            onValueChange = {
                                rawArgs = it
                                actions.onInputArgsChange(it)
                            },
                            label = stringResource(R.string.kpm_args),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !input.isExecuting,
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                        )
                        if (!commandsAvailable && input.commandsLoaded) {
                            Text(
                                stringResource(R.string.kpm_commands_empty),
                                style = textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        if (input.isLoadingCommands) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LinearProgressIndicator(Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.kpm_commands_loading),
                                    style = textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        } else if (commandsAvailable) {
                            Text(
                                stringResource(R.string.kpm_commands_title),
                                style = textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                commands.forEach { command ->
                                    KpmMiuixChip(
                                        text = command.name,
                                        selected = command.name == input.selectedCommand,
                                        enabled = !input.isExecuting,
                                        onClick = {
                                            // 手动切命令后不再沿用上一命令的参数，避免 pendingTokens 残留锁死执行。
                                            rawArgs = ""
                                            actions.onSelectCommand(command.name)
                                        },
                                    )
                                }
                            }
                            selectedCommand?.let { command ->
                                AppCard(insideMargin = PaddingValues(14.dp), glassRim = false) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            command.usage.ifBlank { command.name },
                                            style = MiuixTheme.textStyles.footnote1,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurface,
                                        )
                                        if (command.help.isNotBlank()) {
                                            Text(
                                                command.help,
                                                style = textStyles.footnote1,
                                                color = colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (form == null) {
                            if (input.commandsLoaded) {
                                Text(
                                    stringResource(R.string.kpm_control_select_command),
                                    style = textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        } else {
                            key(input.selectedCommand) {
                                KpmMiuixVisualArgs(form, enabled = !input.isExecuting && !busy)
                            }
                            KpmMiuixArgumentPreview(
                                args = form.composeWithPending(),
                                onCopy = { args -> copyMiuixKpmText(context, args) },
                            )
                            if (form.hasUnparsed) {
                                // 有参数放不进表单：列出残留 token，并禁止用表单执行
                                AppCard(insideMargin = PaddingValues(14.dp), glassRim = false) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            stringResource(R.string.kpm_control_incomplete),
                                            style = textStyles.footnote1,
                                            color = colorScheme.error,
                                        )
                                        Text(
                                            form.pendingTokens.joinToString(" ") { renderKpmArgument(it) },
                                            style = MiuixTheme.textStyles.footnote1,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = stringResource(R.string.kpm_show_help),
                            onClick = actions.onLoadHelp,
                            enabled = !input.isLoadingHelp && !input.isExecuting,
                            minWidth = 0.dp,
                            minHeight = 0.dp,
                            cornerRadius = 100.dp,
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        )
                        if (input.isLoadingHelp) {
                            LinearProgressIndicator(Modifier.weight(1f))
                        }
                    }
                    if (input.helpLoaded) {
                        KpmMiuixCodeCard(
                            text = input.helpText.ifBlank { stringResource(R.string.kpm_help_empty) },
                            context = context,
                        )
                    }

                    if (input.isExecuting) {
                        AppCard(insideMargin = PaddingValues(16.dp), glassRim = false) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(24.dp))
                                Text(
                                    stringResource(R.string.kpm_control_running),
                                    color = colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    input.exitCode?.let { code ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (code == 0) Icons.Rounded.CheckCircle
                                else Icons.Rounded.Error,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (code == 0) miuixSuccessColor() else colorScheme.error,
                            )
                            Text(
                                text = stringResource(
                                    if (code == 0) R.string.kpm_control_success
                                    else R.string.kpm_control_failed,
                                ),
                                style = textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.config_exit_code, code),
                                style = textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    input.error?.let { error ->
                        AppCard(
                            insideMargin = PaddingValues(14.dp),
                            glassRim = false,
                        ) {
                            Text(
                                text = error,
                                style = textStyles.footnote1,
                                color = colorScheme.error,
                            )
                        }
                    }
                    if (input.output.isNotBlank()) {
                        Text(
                            stringResource(R.string.kpm_output),
                            style = textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        KpmMiuixCodeCard(input.output, context)
                    }
                    if (input.logLines.isNotEmpty()) {
                        Text(
                            stringResource(R.string.kpm_kernel_log),
                            style = textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        KpmMiuixCodeCard(
                            text = input.logLines.joinToString("\n"),
                            context = context,
                            copyLabel = R.string.kpm_control_copy_result,
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp),
                    thickness = 0.5.dp,
                    color = colorScheme.outline.copy(alpha = 0.3f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassDialogButtonOrFallback(
                        text = stringResource(R.string.cancel),
                        onClick = dismiss,
                        enabled = !input.isExecuting,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    )
                    GlassDialogButtonOrFallback(
                        text = stringResource(R.string.kpm_control_run),
                        onClick = {
                            // composed 已经处理好原始模式与无法解析的情况
                            val args = composed
                            if (args != null) {
                                actions.onInputArgsChange(args)
                                actions.onExecuteControl(args)
                            }
                        },
                        enabled = canRun,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    )
                }
            }
        },
    )
}

@Composable
private fun KpmMiuixChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        minWidth = 0.dp,
        minHeight = 0.dp,
        cornerRadius = 100.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        colors = if (selected) {
            ButtonDefaults.textButtonColorsPrimary()
        } else {
            ButtonDefaults.textButtonColors()
        },
    )
}

@Composable
private fun KpmMiuixVisualArgs(form: KpmControlFormState, enabled: Boolean) {
    val variants = form.template.variants
    val literals = form.fields
        .filter { it.kind == KpmControlKind.LITERAL }
        .map { it.literal }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (variants.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.kpm_control_form),
                    style = textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    variants.forEachIndexed { index, variant ->
                        KpmMiuixChip(
                            text = variant.label,
                            selected = index == form.variantIndex,
                            enabled = enabled,
                            onClick = { form.selectVariant(index) },
                        )
                    }
                }
            }
        }
        if (literals.isNotEmpty() && variants.size == 1) {
            Text(
                stringResource(R.string.kpm_control_fixed, literals.joinToString(" ")),
                style = textStyles.footnote1,
                fontFamily = FontFamily.Monospace,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        form.fields.forEachIndexed { index, field ->
            when (field.kind) {
                KpmControlKind.LITERAL -> Unit
                KpmControlKind.TEXT -> KpmMiuixFieldGate(form, index, field, enabled) {
                    if (field.varargs) {
                        KpmMiuixVarargFields(form, index, field, enabled)
                    } else {
                        KpmMiuixTextField(
                            label = field.label,
                            value = form.value(index).text,
                            onValueChange = { form.updateText(index, it) },
                            enabled = enabled,
                        )
                    }
                }
                KpmControlKind.NUMBER -> KpmMiuixFieldGate(form, index, field, enabled) {
                    if (field.varargs) {
                        KpmMiuixVarargFields(form, index, field, enabled)
                    } else if (field.range != null) {
                        KpmMiuixRangeField(
                            label = field.label,
                            range = field.range,
                            value = form.value(index).text,
                            onValueChange = { form.updateText(index, it) },
                            enabled = enabled,
                        )
                    } else {
                        KpmMiuixTextField(
                            label = field.label,
                            value = form.value(index).text,
                            onValueChange = { form.updateText(index, it) },
                            enabled = enabled,
                            numeric = true,
                        )
                    }
                }
                KpmControlKind.CHOICE -> KpmMiuixFieldGate(form, index, field, enabled) {
                    KpmMiuixChoiceField(
                        label = field.label,
                        options = field.options,
                        selected = form.value(index).choice,
                        onSelected = { form.updateChoice(index, it) },
                        enabled = enabled,
                    )
                }
                KpmControlKind.TOGGLE -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            field.flag.ifBlank { field.label },
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.kpm_control_optional),
                            style = textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Switch(
                        checked = form.value(index).checked,
                        onCheckedChange = { form.updateChecked(index, it) },
                        enabled = enabled,
                    )
                }
                KpmControlKind.FLAG_VALUE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (field.optional) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    field.flag.ifBlank { field.label },
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = form.value(index).checked,
                                    onCheckedChange = { form.updateChecked(index, it) },
                                    enabled = enabled,
                                )
                            }
                        } else {
                            Text(
                                field.flag.ifBlank { field.label },
                                fontFamily = FontFamily.Monospace,
                                color = colorScheme.onSurface,
                            )
                        }
                        if (!field.optional || form.value(index).checked) {
                            when {
                                field.options.isNotEmpty() -> KpmMiuixChoiceField(
                                    label = field.valueLabel,
                                    options = field.options,
                                    selected = form.value(index).choice,
                                    onSelected = { form.updateChoice(index, it) },
                                    enabled = enabled,
                                )
                                field.range != null -> KpmMiuixRangeField(
                                    label = field.valueLabel,
                                    range = field.range,
                                    value = form.value(index).text,
                                    onValueChange = { form.updateText(index, it) },
                                    enabled = enabled,
                                )
                                else -> KpmMiuixTextField(
                                    label = field.valueLabel,
                                    value = form.value(index).text,
                                    onValueChange = { form.updateText(index, it) },
                                    enabled = enabled,
                                    numeric = field.numeric,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpmMiuixFieldGate(
    form: KpmControlFormState,
    index: Int,
    field: KpmControlField,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val value = form.value(index)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (field.optional) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.kpm_control_include),
                    color = colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = value.checked,
                    onCheckedChange = { form.updateChecked(index, it) },
                    enabled = enabled,
                )
            }
        }
        if (!field.optional || value.checked) content()
    }
}

@Composable
private fun KpmMiuixTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    numeric: Boolean = false,
) {
    AppFloatingTextField(
        glass = true,
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = label,
        singleLine = true,
        keyboardOptions = if (numeric) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
    )
}

/** 变长参数：一个字段给出多个可增删的输入框。 */
@Composable
private fun KpmMiuixVarargFields(
    form: KpmControlFormState,
    index: Int,
    field: KpmControlField,
    enabled: Boolean,
) {
    val count = form.varargCount(index)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { slot ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    KpmMiuixTextField(
                        label = field.label,
                        value = form.varargValue(index, slot),
                        onValueChange = { form.updateVararg(index, slot, it) },
                        enabled = enabled,
                        numeric = field.numeric,
                    )
                }
                if (count > 1) {
                    IconButton(
                        onClick = { form.removeVararg(index, slot) },
                        enabled = enabled,
                        minHeight = 36.dp,
                        minWidth = 36.dp,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                            contentDescription = stringResource(R.string.delete),
                            modifier = Modifier.size(18.dp),
                            tint = colorScheme.error,
                        )
                    }
                }
            }
        }
        TextButton(
            text = stringResource(R.string.add),
            onClick = { form.addVararg(index) },
            enabled = enabled,
            minWidth = 0.dp,
            minHeight = 0.dp,
            cornerRadius = 100.dp,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun KpmMiuixChoiceField(
    label: String,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit,
    enabled: Boolean,
) {
    val effective = selected.ifBlank { options.firstOrNull().orEmpty() }
    // 严格校验：不认识的取值不再额外造一个 chip，直接标出来
    val invalid = selected.isNotBlank() && options.isNotEmpty() && selected !in options
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        if (invalid) {
            Text(
                selected,
                style = MiuixTheme.textStyles.footnote1,
                fontFamily = FontFamily.Monospace,
                color = colorScheme.error,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                KpmMiuixChip(
                    text = option,
                    selected = option == effective,
                    enabled = enabled,
                    onClick = { onSelected(option) },
                )
            }
        }
    }
}

@Composable
private fun KpmMiuixRangeField(
    label: String,
    range: IntRange,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
) {
    val start = range.first.toFloat()
    val end = range.last.toFloat()
    val current = value.toFloatOrNull()?.coerceIn(start, end) ?: start
    SliderPreference(
        value = current,
        onValueChange = { onValueChange(it.roundToInt().toString()) },
        modifier = Modifier.fillMaxWidth(),
        title = label,
        endActions = {
            Text(
                text = current.roundToInt().toString(),
                fontFamily = FontFamily.Monospace,
                color = colorScheme.primary,
            )
        },
        bottomAction = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = range.first.toString(),
                    style = textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = range.last.toString(),
                    style = textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        },
        enabled = enabled,
        valueRange = start..end,
        insideMargin = PaddingValues(0.dp),
    )
}

@Composable
private fun KpmMiuixArgumentPreview(
    args: String?,
    onCopy: (String) -> Unit,
) {
    AppCard(insideMargin = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.kpm_control_preview),
                    style = textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    args ?: stringResource(R.string.kpm_control_incomplete),
                    style = MiuixTheme.textStyles.footnote1,
                    fontFamily = FontFamily.Monospace,
                    color = if (args == null) colorScheme.error else colorScheme.onSurface,
                )
            }
            if (args != null) {
                IconButton(
                    onClick = { onCopy(args) },
                    minHeight = 36.dp,
                    minWidth = 36.dp,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                        contentDescription = stringResource(R.string.module_info_copy),
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun KpmMiuixCodeCard(
    text: String,
    context: Context,
    copyLabel: Int = R.string.module_info_copy,
) {
    AppCard(insideMargin = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(
                    text,
                    style = MiuixTheme.textStyles.footnote1,
                    fontFamily = FontFamily.Monospace,
                    color = colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = { copyMiuixKpmText(context, text) },
                minHeight = 36.dp,
                minWidth = 36.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                    contentDescription = stringResource(copyLabel),
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.primary,
                )
            }
        }
    }
}

@Suppress("UsePropertyAccessSyntax")
private fun copyMiuixKpmText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("kpm", text))
}
