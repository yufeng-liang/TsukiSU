package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.RepoSource
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text



import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

private val MaxSourcesDialogHeight = 460.dp

@Composable
fun ManageSourcesDialogMiuix(
    show: Boolean,
    onDismissRequest: () -> Unit,
    state: ModuleRepoUiState,
    actions: ModuleRepoActions,
) {
    var urlInput by rememberSaveable { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<RepoSource?>(null) }
    var editingSource by remember { mutableStateOf<RepoSource?>(null) }
    // 只有真的新增成功才清空输入框：失败时用户填的内容必须留在原处，否则他要重新敲一遍。
    // key 用「最后新增成功的地址」而不是源的数量——数量变化表达不了「这一次成功」，删掉一个已有源
    // 同样会改变数量，会凭空清掉用户正在输入的内容。已处理的地址记在 handledAddedUrl 里，这样对话框
    // 关掉再打开（effect 重新进入组合）不会又清一次；effect 挂在 show 之下，关掉即停止。
    val lastAddedSourceUrl = state.lastAddedSourceUrl
    var handledAddedUrl by remember { mutableStateOf<String?>(null) }
    if (show) {
        LaunchedEffect(lastAddedSourceUrl) {
            if (lastAddedSourceUrl != null && lastAddedSourceUrl != handledAddedUrl) {
                handledAddedUrl = lastAddedSourceUrl
                urlInput = ""
            }
        }
    }
    val deleteConfirmTitle = stringResource(R.string.module_repo_source_delete_confirm)
    // 弹窗一打开就刷新候选源模块数：静态清单只是快照，实时数字回来前先显示快照，回来后自动替换。
    LaunchedEffect(show) {
        if (show) actions.onRefreshCandidateCounts()
    }
    val deleteDialog = rememberConfirmDialog(onConfirm = {
        pendingDelete?.let { actions.onRemoveSource(it.id) }
        pendingDelete = null
    })

    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.module_repo_manage_sources),
        onDismissRequest = onDismissRequest,
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .heightIn(max = MaxSourcesDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.sources.isEmpty()) {
                    Text(
                        text = stringResource(R.string.module_repo_sources_empty),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                state.sources.forEach { source ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingSource = source },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = source.name,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = source.enabled,
                                onCheckedChange = { actions.onSetSourceEnabled(source.id, it) },
                                modifier = Modifier.padding(start = 8.dp),
                            )
                            IconButton(
                                onClick = {
                                    pendingDelete = source
                                    deleteDialog.showConfirm(title = deleteConfirmTitle, content = source.name, destructive = true)
                                },
                                modifier = Modifier.padding(start = 4.dp),
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                    contentDescription = stringResource(R.string.delete),
                                    tint = colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        // The address takes the full width below the name and may wrap, so a long
                        // index path stays readable instead of being cut off right after the host.
                        Text(
                            text = source.url,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp),
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        thickness = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = 0.5f),
                    )
                }

                // 酷安社区模块源被删掉了：它的种子只在首次读列表时种一次，删掉不会自己长回来，
                // 所以在这里留一个显式的恢复入口。恢复出来仍是关闭状态——开不开由商店页的
                // 入口卡（说明 + 两次确认）决定，这里只负责把源摆回列表。
                if (coolapkCommunitySource(state.sources) == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { actions.onRestoreCoolapkSource() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.module_repo_coolapk_restore),
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.module_repo_coolapk_restore_summary),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = stringResource(R.string.module_repo_coolapk_restore),
                            tint = colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(20.dp),
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        thickness = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = 0.5f),
                    )
                }

                if (state.candidates.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.module_repo_candidates),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                    )
                    state.candidates.forEach { candidate ->
                        val adding = candidate.url == state.addingSourceUrl
                        val addable = !candidate.isAdded && !state.isAddingSource
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = addable) {
                                    actions.onAddSource(candidate.url, candidate.name)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.name,
                                    style = MiuixTheme.textStyles.body1,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.module_repo_candidate_modules,
                                        candidate.moduleCount,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Text(
                                text = when {
                                    candidate.isAdded ->
                                        stringResource(R.string.module_repo_candidate_added)

                                    adding -> stringResource(R.string.module_repo_source_adding)
                                    else -> stringResource(R.string.module_repo_candidate_add)
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = if (addable) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        thickness = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = 0.5f),
                    )
                }

                AppFloatingTextField(
                    glass = true,
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = stringResource(R.string.module_repo_source_url_label),
                    singleLine = true,
                )
                GlassDialogButtonOrFallback(
                    text = if (state.isAddingSource) {
                        stringResource(R.string.module_repo_source_adding)
                    } else {
                        stringResource(R.string.module_repo_add_source)
                    },
                    // 清空输入框交给「新增成功」驱动，失败时保留用户填的内容。
                    onClick = {
                        actions.onAddSource(urlInput, null)
                    },
                    enabled = urlInput.isNotBlank() && !state.isAddingSource,
                    modifier = Modifier.fillMaxWidth(),
                    role = GlassDialogButtonRole.Primary,
                )
            }
        }
    )

    var lastEditingSource by remember { mutableStateOf(editingSource) }
    if (editingSource != null) lastEditingSource = editingSource
    lastEditingSource?.let { source ->
        RenameSourceDialogMiuix(
            show = editingSource != null,
            source = source,
            onDismissRequest = { editingSource = null },
            onConfirm = { name ->
                actions.onRenameSource(source.id, name)
                editingSource = null
            },
        )
    }
}

@Composable
private fun RenameSourceDialogMiuix(
    show: Boolean = true,
    source: RepoSource,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var nameInput by rememberSaveable { mutableStateOf(source.name) }
    LaunchedEffect(show, source.id) {
        if (show) nameInput = source.name
    }
    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.module_repo_rename_source),
        onDismissRequest = onDismissRequest,
        content = { onDismissRequest, dismissAfter ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppFloatingTextField(
                    glass = true,
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = stringResource(R.string.module_repo_source_name),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButtonOrFallback(
                        text = stringResource(android.R.string.cancel),
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    )
                    GlassDialogButtonOrFallback(
                        text = stringResource(android.R.string.ok),
                        onClick = { dismissAfter { onConfirm(nameInput) } },
                        enabled = nameInput.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    )
                }
            }
        }
    )
}
