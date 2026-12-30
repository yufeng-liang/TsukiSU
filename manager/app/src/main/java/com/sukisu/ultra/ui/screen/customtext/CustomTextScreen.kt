package com.sukisu.ultra.ui.screen.customtext

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import com.sukisu.ultra.ui.component.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CustomTextArg
import com.sukisu.ultra.ui.util.CustomTextGroup
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.customTextSummary
import com.sukisu.ultra.ui.util.joinTemplate
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.splitTemplate
import com.sukisu.ultra.ui.viewmodel.SettingsViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter


import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

@Composable
fun CustomTextScreen(
    viewModel: SettingsViewModel = viewModel(),
) {
    val navigator = LocalNavigator.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var editingKey by remember { mutableStateOf<CustomTextKey?>(null) }
    var editTextValue by remember { mutableStateOf("") }
    var showResetAllConfirm by remember { mutableStateOf(false) }

    val onStartEdit = { key: CustomTextKey ->
        editingKey = key
        editTextValue = uiState.customTexts[key.key].orEmpty()
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> {
            CustomTextScreenMiuix(
                customTexts = uiState.customTexts,
                onBack = { navigator.pop() },
                onItemClick = onStartEdit,
                onResetAll = { showResetAllConfirm = true },
            )
        }
        UiMode.Material -> {
            CustomTextScreenMaterial(
                customTexts = uiState.customTexts,
                onBack = { navigator.pop() },
                onItemClick = onStartEdit,
                onResetAll = { showResetAllConfirm = true },
            )
        }
    }

    var lastEditingKey by remember { mutableStateOf(editingKey) }
    if (editingKey != null) lastEditingKey = editingKey
    lastEditingKey?.let { key ->
        CustomTextEditDialog(
            show = editingKey != null,
            key = key,
            initialValue = editTextValue,
            onDismiss = { editingKey = null },
            onConfirm = { newVal ->
                viewModel.setCustomText(key.key, newVal)
                editingKey = null
            },
            onRestoreDefault = {
                viewModel.setCustomText(key.key, "")
                editingKey = null
            }
        )
    }

    ResetAllConfirmDialog(
        show = showResetAllConfirm,
        onConfirm = {
            viewModel.resetAllCustomTexts()
            showResetAllConfirm = false
        },
        onDismiss = { showResetAllConfirm = false },
    )
}

@Composable
private fun CustomTextScreenMiuix(
    customTexts: Map<String, String>,
    onBack: () -> Unit,
    onItemClick: (CustomTextKey) -> Unit,
    onResetAll: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val groups = remember { CustomTextGroup.entries }
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    title = customText(CustomTextKey.PAGE_CUSTOM_TEXTS),
                    color = barColor,
                    navigationIcon = {
                        MiuixBackButton(onClick = onBack,
                            tint = colorScheme.onBackground,
                        )
                    },
                    actions = {
                        TopBarIconButton(onClick = onResetAll) {
                            MiuixIcon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                                contentDescription = stringResource(R.string.custom_text_restore_all),
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                var isFirstGroup = true
                groups.forEach { group ->
                    val itemsInGroup = CustomTextKey.entries.filter { it.group == group }
                    if (itemsInGroup.isNotEmpty()) {
                        val isFirst = isFirstGroup
                        isFirstGroup = false
                        item(key = "title-${group.name}") {
                            SmallTitle(
                                text = stringResource(group.titleRes),
                                modifier = Modifier.padding(top = if (isFirst) 12.dp else 16.dp),
                                insideMargin = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
                            )
                        }
                        item(key = "card-${group.name}") {
                            AppCard(modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    itemsInGroup.forEach { key ->
                                        ArrowPreference(
                                            title = stringResource(key.nameRes),
                                            summary = customTextSummary(key, customTexts[key.key]),
                                            onClick = { onItemClick(key) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "bottom-inset") {
                    Spacer(Modifier.height(WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() + 16.dp))
                }
            }
        }
    }
}

@Composable
private fun CustomTextScreenMaterial(
    customTexts: Map<String, String>,
    onBack: () -> Unit,
    onItemClick: (CustomTextKey) -> Unit,
    onResetAll: () -> Unit,
) {
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val groups = remember { CustomTextGroup.entries }

    ExpressiveScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopAppBar(
                title = { MaterialText(customText(CustomTextKey.PAGE_CUSTOM_TEXTS)) },
                navigationIcon = {
                    MiuixBackButton(onClick = onBack,
                    )
                },
                actions = {
                    TopBarIconButton(onClick = onResetAll) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.custom_text_restore_all),
                        )
                    }
                },
                colors = expressiveTopAppBarColors(
                    containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
                ),
                windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            groups.forEach { group ->
                val itemsInGroup = CustomTextKey.entries.filter { it.group == group }
                if (itemsInGroup.isNotEmpty()) {
                    item {
                        MaterialText(
                            text = stringResource(group.titleRes),
                            // 与 Miuix 的 SmallTitle / 备份页的 GroupTitle 同一层：
                            // 14sp、中性灰、在卡片左边缘基础上缩进 8dp。
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                        )
                        SegmentedColumn {
                            itemsInGroup.forEach { key ->
                                item(key = key.key) {
                                    SegmentedListItem(
                                        onClick = { onItemClick(key) },
                                        headlineContent = { MaterialText(stringResource(key.nameRes)) },
                                        supportingContent = {
                                            MaterialText(customTextSummary(key, customTexts[key.key]))
                                        },
                                        leadingContent = {
                                            IconTile(
                                                icon = Icons.Rounded.Edit,
                                                contentDescription = null,
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() + 16.dp))
            }
        }
    }
}

@Composable
private fun CustomTextEditDialog(
    show: Boolean = true,
    key: CustomTextKey,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onRestoreDefault: () -> Unit,
) {
    val defaultText = stringResource(key.defaultRes)
    val hasVariables = key.formatArgs.isNotEmpty()
    val defaultParts = remember(key, defaultText) { key.splitTemplate(defaultText) }
    var text by remember(key, initialValue) { mutableStateOf(initialValue) }
    var parts by remember(key, initialValue) {
        mutableStateOf(key.splitTemplate(initialValue.ifBlank { defaultText }))
    }
    LaunchedEffect(show, key, initialValue) {
        if (show) {
            text = initialValue
            parts = key.splitTemplate(initialValue.ifBlank { defaultText })
        }
    }

    // The variable itself is never edited: the app inserts it between the two text pieces.
    val assembled = when {
        !hasVariables -> text
        parts.all { it.isBlank() } || parts == defaultParts -> ""
        else -> key.joinTemplate(parts)
    }

    fun updatePart(index: Int, value: String) {
        parts = parts.toMutableList().also { it[index] = value }
    }

    val hintRes = if (hasVariables) R.string.custom_text_variable_hint else R.string.custom_text_edit_hint

    when (LocalUiMode.current) {
        UiMode.Miuix -> {
            MiuixAnimatedOverlayDialog(
                surface = miuixGlassDialogSurface(),
                motion = miuixGlassDialogMotion(),
                show = show,
                title = stringResource(R.string.custom_text_edit_title) + " - " + stringResource(key.nameRes),
                onDismissRequest = onDismiss,
                content = { dismiss, dismissAfter ->
                    // 左右留白交给 OverlayDialog 的 insideMargin（24dp），
                    // 这里再补一层会变成 60dp，和别的弹窗对不齐。
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (hasVariables) {
                            key.formatArgs.forEachIndexed { index, arg ->
                                AppFloatingTextField(
                                    glass = true,
                                    value = parts[index],
                                    onValueChange = { updatePart(index, it) },
                                    label = defaultParts[index],
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                MiuixVariableRow(arg = arg)
                            }
                            AppFloatingTextField(
                                glass = true,
                                value = parts.last(),
                                onValueChange = { updatePart(parts.lastIndex, it) },
                                label = defaultParts.last(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            AppFloatingTextField(
                                glass = true,
                                value = text,
                                onValueChange = { text = it },
                                label = defaultText,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            text = stringResource(hintRes),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.custom_text_restore_default),
                                onClick = { dismissAfter { onRestoreDefault() } },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.confirm),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { dismissAfter { onConfirm(assembled) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            )
        }
        UiMode.Material -> if (show) {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { MaterialText(stringResource(key.nameRes)) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (hasVariables) {
                            key.formatArgs.forEachIndexed { index, arg ->
                                AppFloatingTextField(
                                    value = parts[index],
                                    onValueChange = { updatePart(index, it) },
                                    label = stringResource(R.string.custom_text_part_before),
                                    singleLine = true,
                                    // 原 placeholder 仅在为空时显示默认片段，这里用条件
                                    // supportingText 等价保留，避免常驻提示干扰输入。
                                    supportingText = if (parts[index].isEmpty()) {
                                        { MaterialText(defaultParts[index]) }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                MaterialVariableRow(
                                    arg = arg,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                            AppFloatingTextField(
                                value = parts.last(),
                                onValueChange = { updatePart(parts.lastIndex, it) },
                                label = stringResource(R.string.custom_text_part_after),
                                singleLine = true,
                                supportingText = if (parts.last().isEmpty()) {
                                    { MaterialText(defaultParts.last()) }
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            AppFloatingTextField(
                                value = text,
                                onValueChange = { text = it },
                                label = defaultText,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        MaterialText(
                            text = stringResource(hintRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    MaterialTextButton(onClick = { onConfirm(assembled) }) {
                        MaterialText(stringResource(R.string.confirm))
                    }
                },
                dismissButton = {
                    Row {
                        MaterialTextButton(onClick = onRestoreDefault) {
                            MaterialText(stringResource(R.string.custom_text_restore_default))
                        }
                        MaterialTextButton(onClick = onDismiss) {
                            MaterialText(stringResource(R.string.cancel))
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun MiuixVariableRow(arg: CustomTextArg) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.custom_text_variable),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = stringResource(arg.labelRes),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSecondaryContainer,
            modifier = Modifier
                .squircleClip(8.dp)
                .background(colorScheme.secondaryContainer)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MaterialVariableRow(arg: CustomTextArg, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MaterialText(
            text = stringResource(R.string.custom_text_variable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .squircleClip(8.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            MaterialText(
                text = stringResource(arg.labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ResetAllConfirmDialog(
    show: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val confirmDialog = rememberConfirmDialog(onConfirm = onConfirm, onDismiss = onDismiss)
    val title = stringResource(R.string.custom_text_restore_all)
    val content = stringResource(R.string.custom_text_restore_all_confirm)
    LaunchedEffect(show) {
        if (show) {
            confirmDialog.showConfirm(
                title = title,
                content = content,
                destructive = true,
            )
        } else {
            confirmDialog.hide()
        }
    }
}
