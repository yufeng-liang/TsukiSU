package com.sukisu.ultra.ai
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider as MaterialDivider
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

enum class AiPlusSheetPage { MAIN, MCP, ADD_MCP, ADD_MCP_IMPORT, ADD_MCP_FORM }

private fun AiPlusSheetPage.depth(): Int = when (this) {
    AiPlusSheetPage.MAIN -> 0
    AiPlusSheetPage.MCP -> 1
    AiPlusSheetPage.ADD_MCP -> 2
    AiPlusSheetPage.ADD_MCP_IMPORT, AiPlusSheetPage.ADD_MCP_FORM -> 3
}

/** 每个页面对应的 sheet 标题。 */
internal fun AiPlusSheetPage.titleRes(): Int = when (this) {
    AiPlusSheetPage.MAIN -> R.string.ai_plus_sheet_title
    AiPlusSheetPage.MCP -> R.string.ai_plus_mcp_title
    AiPlusSheetPage.ADD_MCP -> R.string.ai_mcp_add
    AiPlusSheetPage.ADD_MCP_IMPORT -> R.string.ai_mcp_import_title
    AiPlusSheetPage.ADD_MCP_FORM -> R.string.ai_mcp_add_form
}

/** 返回上一步而不是直接退回 MCP 列表；MAIN 返回 null 表示关闭 sheet。 */
internal fun AiPlusSheetPage.previousPage(): AiPlusSheetPage? = when (this) {
    AiPlusSheetPage.ADD_MCP_IMPORT, AiPlusSheetPage.ADD_MCP_FORM -> AiPlusSheetPage.ADD_MCP
    AiPlusSheetPage.ADD_MCP -> AiPlusSheetPage.MCP
    AiPlusSheetPage.MCP -> AiPlusSheetPage.MAIN
    AiPlusSheetPage.MAIN -> null
}

/** 当前服务器里用户实际启用的工具数（拉取到的工具减去被关掉的工具）。 */
private fun AiMcpServer.enabledToolCount(): Int = tools.count { tool -> tool.name !in disabledTools }

private fun plusPageTransition(initial: AiPlusSheetPage, target: AiPlusSheetPage): ContentTransform {
    val initialDepth = initial.depth()
    val targetDepth = target.depth()
    if (initialDepth == targetDepth) {
        return fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
    }
    val forward = targetDepth > initialDepth
    return (
        slideInHorizontally(animationSpec = tween(240)) { width -> if (forward) width else -width } +
            fadeIn(animationSpec = tween(180))
    ).togetherWith(
        slideOutHorizontally(animationSpec = tween(240)) { width -> if (forward) -width else width } +
            fadeOut(animationSpec = tween(140))
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiPlusSheetMaterialContent(
    page: AiPlusSheetPage,
    servers: List<AiMcpServer>,
    selectedIds: Set<String>,
    onPageChange: (AiPlusSheetPage) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPickMedia: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onToggleMcp: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onAddMcp: (AiMcpServer) -> Unit,
    onDismiss: () -> Unit,
    imageInputSupport: AiImageInputSupport = AiImageInputSupport.Unknown,
    imageInputChecking: Boolean = false,
    modifier: Modifier = Modifier,
) {
    MaterialSheetBackHandler(
        onBack = {
            if (page == AiPlusSheetPage.MAIN) {
                onDismiss()
            } else {
                page.previousPage()?.let(onPageChange)
            }
        },
    ) {
        var addPrefill by remember { mutableStateOf<AiMcpServer?>(null) }
        Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .stableNavigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { plusPageTransition(initialState, targetState) },
            label = "ai_plus_material_page",
        ) { currentPage ->
            if (currentPage == AiPlusSheetPage.MAIN) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val imageStatusText = when {
                        imageInputChecking -> stringResource(R.string.ai_plus_image_checking)
                        imageInputSupport == AiImageInputSupport.Unsupported ->
                            stringResource(R.string.ai_plus_image_unsupported)
                        imageInputSupport == AiImageInputSupport.Unknown ->
                            stringResource(R.string.ai_plus_image_unknown)
                        else -> null
                    }
                    val imageStatusColor = if (imageInputChecking) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiPlusMaterialTile(
                            label = stringResource(R.string.ai_plus_pick_image),
                            icon = R.drawable.ai_ic_plus_image,
                            modifier = Modifier.weight(1f),
                            enabled = imageInputSupport == AiImageInputSupport.Supported,
                            onClick = onPickImage,
                        )
                        AiPlusMaterialTile(
                            label = stringResource(R.string.ai_plus_pick_file),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickFile,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiPlusMaterialTile(
                            label = stringResource(R.string.ai_plus_pick_media),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickMedia,
                        )
                        AiPlusMaterialTile(
                            label = stringResource(R.string.ai_plus_pick_document),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickDocument,
                        )
                    }
                    if (imageStatusText != null) {
                        MaterialText(
                            text = imageStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = imageStatusColor,
                        )
                    }
                    MaterialDivider()
                    Surface(
                        onClick = { onPageChange(AiPlusSheetPage.MCP) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MaterialIcon(
                                painter = painterResource(R.drawable.ai_ic_plus_mcp),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                MaterialText(text = stringResource(R.string.ai_plus_mcp), style = MaterialTheme.typography.bodyLarge)
                                MaterialText(
                                    text = stringResource(R.string.ai_plus_mcp_count, selectedIds.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else if (
                currentPage == AiPlusSheetPage.ADD_MCP ||
                currentPage == AiPlusSheetPage.ADD_MCP_IMPORT ||
                currentPage == AiPlusSheetPage.ADD_MCP_FORM
            ) {
                AiPlusAddMcpMaterial(
                    page = currentPage,
                    prefill = addPrefill,
                    onPrefillChange = { addPrefill = it },
                    onNavigate = onPageChange,
                    onSave = onAddMcp,
                    onDone = { onPageChange(AiPlusSheetPage.MCP) },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // MCP 列表顶部放「添加 MCP」：直接在当前 sheet 内进添加向导，不用跳设置页。
                    Surface(
                        onClick = { onPageChange(AiPlusSheetPage.ADD_MCP) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MaterialText(
                                text = "+ " + stringResource(R.string.ai_mcp_add),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (servers.isEmpty()) {
                        MaterialText(
                            text = stringResource(R.string.ai_plus_mcp_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        androidx.compose.material3.TextButton(onClick = onOpenSettings) {
                            MaterialText(text = stringResource(R.string.ai_plus_mcp_open_settings))
                        }
                    } else {
                        servers.forEach { server ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceBright,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        MaterialText(text = server.name, style = MaterialTheme.typography.bodyLarge)
                                        MaterialText(
                                            text = stringResource(R.string.ai_mcp_enabled_tools_count, server.enabledToolCount()),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    MaterialSwitch(
                                        checked = server.id in selectedIds,
                                        onCheckedChange = { checked -> onToggleMcp(server.id, checked) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun AiPlusMaterialTile(
    label: String,
    icon: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 88.dp),
        shape = RoundedCornerShape(28.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MaterialIcon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            )
            MaterialText(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun AiPlusSheetMiuixContent(
    page: AiPlusSheetPage,
    servers: List<AiMcpServer>,
    selectedIds: Set<String>,
    onPageChange: (AiPlusSheetPage) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPickMedia: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onToggleMcp: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onAddMcp: (AiMcpServer) -> Unit,
    onDismiss: () -> Unit,
    imageInputSupport: AiImageInputSupport = AiImageInputSupport.Unknown,
    imageInputChecking: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // 弹层在独立窗口里，主页时父级聊天页收不到返回事件，必须由内容层负责关闭。
    // 用 overlay 优先级压过 GlassBottomSheet 自己的返回处理器。
    OverlayNavigationBackHandler(
        onBack = {
            android.util.Log.d("AiNavBack", "miuix overlay back page=$page")
            val previous = page.previousPage()
            if (previous != null) onPageChange(previous) else onDismiss()
        },
    ) {
    var addPrefill by remember { mutableStateOf<AiMcpServer?>(null) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .stableNavigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { plusPageTransition(initialState, targetState) },
            label = "ai_plus_miuix_page",
        ) { currentPage ->
            if (currentPage == AiPlusSheetPage.MAIN) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val imageStatusText = when {
                        imageInputChecking -> stringResource(R.string.ai_plus_image_checking)
                        imageInputSupport == AiImageInputSupport.Unsupported ->
                            stringResource(R.string.ai_plus_image_unsupported)
                        imageInputSupport == AiImageInputSupport.Unknown ->
                            stringResource(R.string.ai_plus_image_unknown)
                        else -> null
                    }
                    val imageStatusColor = if (imageInputChecking) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        MiuixTheme.colorScheme.error
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiPlusMiuixTile(
                            label = stringResource(R.string.ai_plus_pick_image),
                            icon = R.drawable.ai_ic_plus_image,
                            modifier = Modifier.weight(1f),
                            enabled = imageInputSupport == AiImageInputSupport.Supported,
                            onClick = onPickImage,
                        )
                        AiPlusMiuixTile(
                            label = stringResource(R.string.ai_plus_pick_file),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickFile,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiPlusMiuixTile(
                            label = stringResource(R.string.ai_plus_pick_media),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickMedia,
                        )
                        AiPlusMiuixTile(
                            label = stringResource(R.string.ai_plus_pick_document),
                            icon = R.drawable.ai_ic_plus_file,
                            modifier = Modifier.weight(1f),
                            onClick = onPickDocument,
                        )
                    }
                    if (imageStatusText != null) {
                        MiuixText(
                            text = imageStatusText,
                            color = imageStatusColor,
                        )
                    }
                    MiuixDivider()
                    AiPlusCard(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
                        pressFeedbackType = PressFeedbackType.Sink,
                        showIndication = true,
                        onClick = { onPageChange(AiPlusSheetPage.MCP) },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MiuixIcon(
                                painter = painterResource(R.drawable.ai_ic_plus_mcp),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MiuixTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                MiuixText(text = stringResource(R.string.ai_plus_mcp), color = MiuixTheme.colorScheme.onSurface)
                                MiuixText(
                                    text = stringResource(R.string.ai_plus_mcp_count, selectedIds.size),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            } else if (
                currentPage == AiPlusSheetPage.ADD_MCP ||
                currentPage == AiPlusSheetPage.ADD_MCP_IMPORT ||
                currentPage == AiPlusSheetPage.ADD_MCP_FORM
            ) {
                AiPlusAddMcpMiuix(
                    page = currentPage,
                    prefill = addPrefill,
                    onPrefillChange = { addPrefill = it },
                    onNavigate = onPageChange,
                    onSave = onAddMcp,
                    onDone = { onPageChange(AiPlusSheetPage.MCP) },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // MCP 列表顶部放「添加 MCP」：直接在当前 sheet 内进添加向导，不用跳设置页。
                    AiPlusCard(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
                        pressFeedbackType = PressFeedbackType.Sink,
                        showIndication = true,
                        onClick = { onPageChange(AiPlusSheetPage.ADD_MCP) },
                    ) {
                        MiuixText(text = "+ " + stringResource(R.string.ai_mcp_add), color = MiuixTheme.colorScheme.primary)
                    }
                    if (servers.isEmpty()) {
                        MiuixText(
                            text = stringResource(R.string.ai_plus_mcp_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        top.yukonga.miuix.kmp.basic.TextButton(
                            text = stringResource(R.string.ai_plus_mcp_open_settings),
                            onClick = onOpenSettings,
                        )
                    } else {
                        servers.forEach { server ->
                            AiPlusCard(
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                colors = CardDefaults.defaultColors(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        MiuixText(text = server.name)
                                        MiuixText(
                                            text = stringResource(R.string.ai_mcp_enabled_tools_count, server.enabledToolCount()),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    MiuixSwitch(
                                        checked = server.id in selectedIds,
                                        onCheckedChange = { checked -> onToggleMcp(server.id, checked) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun AiPlusMiuixTile(
    label: String,
    icon: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    AiPlusCard(
        modifier = modifier.heightIn(min = 88.dp).alpha(if (enabled) 1f else 0.38f),
        cornerRadius = 24.dp,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surface),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        onClick = if (enabled) onClick else null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiuixIcon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
            MiuixText(text = label, color = MiuixTheme.colorScheme.onSurface)
        }
    }
}

/** 玻璃 BottomSheet 内使用官方 GlassCard 的浅色填充；普通档仍用实色 Card。 */
@Composable
internal fun AiPlusCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    colors: CardColors = CardDefaults.defaultColors(),
    pressFeedbackType: PressFeedbackType = PressFeedbackType.None,
    showIndication: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (aiGlassSurfaceBackdrop() != null) {
        GlassCard(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = GlassCardDefaults.colors(),
            pressFeedbackType = pressFeedbackType,
            showIndication = showIndication,
            onClick = onClick,
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = colors,
            pressFeedbackType = pressFeedbackType,
            showIndication = showIndication,
            onClick = onClick,
            content = content,
        )
    }
}
