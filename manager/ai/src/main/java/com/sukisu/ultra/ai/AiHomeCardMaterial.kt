package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.ai.R
import com.sukisu.ultra.ai.api.AiHomeCardBounds
import kotlinx.coroutines.launch

/**
 * Compact home entry point. The card only shows the live status and the session title;
 * every setting lives in the chat screen.
 */
@Composable
fun AiHomeCardMaterial(onOpenChat: () -> Unit) {
    val model = rememberAiChatViewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    val config = state.config
    val haptics = rememberAiHaptics()

    val status = when {
        !config.enabled -> stringResource(R.string.ai_status_disabled)
        !config.isConfigured -> stringResource(R.string.ai_status_not_configured)
        state.pendingApproval != null -> stringResource(R.string.ai_status_waiting_approval)
        state.pendingQuestion != null -> stringResource(R.string.ai_status_waiting_choice)
        state.isSending -> stringResource(R.string.ai_status_working)
        state.messages.lastOrNull()?.role == AiMessageRole.ERROR ->
            stringResource(R.string.ai_status_error)
        else -> stringResource(
            R.string.ai_status_ready,
            state.sessionTitle.ifBlank { stringResource(R.string.ai_session_untitled) },
        )
    }
    val rootView = LocalView.current
    AiTonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                // 记录卡片矩形，供 Container Transform 过渡从这张卡片展开页面。
                AiHomeCardBounds.update(
                    rect = coordinates.boundsInRoot(),
                    rootWidth = rootView.width.toFloat(),
                    rootHeight = rootView.height.toFloat(),
                )
            },
        // 与首页「超级用户」等统计卡同底色（surfaceBright），避免 AI 卡比其它卡深一档。
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptics.tap()
                    onOpenChat()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AiAvatarImage(size = 42.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_assistant_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    // 整行按钮太占地方，右侧小圆箭头表示「进入」，点击整卡即可。
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.ai_open_chat),
                            modifier = Modifier
                                .padding(5.dp)
                                .size(28.dp),
                        )
                    }
                }
            }

        }
    }
}

@Composable
internal fun AiConfigEditorMaterial(
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    testState: AiTestState,
    onTest: () -> Unit,
    fetchingModels: Boolean = false,
    onFetchModels: (Boolean) -> Unit = {},
    // 从聊天页快捷条或助手工具跳进来时，把锚点挂到对应分组上并描一圈边。
    focusCard: Modifier = Modifier,
    focusSearch: Modifier = Modifier,
    focusReadScope: Modifier = Modifier,
    focusWriteScope: Modifier = Modifier,
    focusBehavior: Modifier = Modifier,
    focusMcp: Modifier = Modifier,
    highlight: AiSettingsTarget? = null,
    onOpenMcpServerDetail: (String) -> Unit = {},
) {
    var showKey by remember { mutableStateOf(false) }
    var pendingRiskKind by remember { mutableStateOf<AiRiskKind?>(null) }
    var pendingRiskPhrase by remember { mutableStateOf<String?>(null) }
    var pendingRiskAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val haptics = rememberAiHaptics()
    fun requestRisk(kind: AiRiskKind, phrase: String? = null, action: () -> Unit) {
        pendingRiskKind = kind
        pendingRiskPhrase = phrase
        pendingRiskAction = action
    }
    val currentProvider = AiSettings.activeProvider(draft)
    val defaultProviderName = stringResource(R.string.ai_provider_default)
    var showProviderEditor by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<AiProvider?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detected = if (draft.resolvedEndpoint().isNotBlank()) draft.effectiveFormat() else null

    /** 按 id 删除提供商；删掉当前项时回落到第一个剩下的，并同步它的推理档位。 */
    fun deleteProvider(id: String) {
        val remaining = removeProvider(draft.providers, id)
        if (remaining.size == draft.providers.size) return
        if (currentProvider?.id == id) {
            val next = fallbackProvider(remaining, null) ?: return
            val nextModel = next.models.firstOrNull { it.id == next.modelId }
                ?: next.models.firstOrNull()
            onDraftChange(
                draft.copy(
                    providers = remaining,
                    currentProviderId = next.id,
                    currentModelId = next.modelId.ifBlank { nextModel?.id.orEmpty() },
                    thinkingMode = next.thinkingMode,
                ),
            )
        } else {
            onDraftChange(draft.copy(providers = remaining))
        }
    }
    fun saveProvider(updated: AiProvider) {
        val providers = upsertProvider(draft.providers, updated)
        onDraftChange(
            draft.copy(
                providers = providers,
                currentProviderId = updated.id,
                currentModelId = updated.modelId.ifBlank {
                    updated.models.firstOrNull()?.id.orEmpty()
                },
            ),
        )
    }

    val providerModels = currentProvider?.models.orEmpty()
    val textModels = providerModels.filterNot { it.looksLikeImageModel() }
    val imageModels = providerModels.filter { it.looksLikeImageModel() }
    val selectedModel = AiSettings.activeModel(draft)

    fun selectModel(model: AiModelInfo) {
        val provider = currentProvider
        // 切换模型时把推理档位重置为默认 AUTO，避免旧模型的高档位残留到新模型请求里。
        val nextThinking = AiThinkingMode.AUTO
        if (provider != null && draft.providers.any { it.id == provider.id }) {
            onDraftChange(
                draft.copy(
                    providers = draft.providers.map {
                        if (it.id == provider.id) {
                            it.copy(modelId = model.id, thinkingMode = nextThinking)
                        } else {
                            it
                        }
                    },
                    currentModelId = model.id,
                    thinkingMode = nextThinking,
                ),
            )
        } else {
            onDraftChange(
                draft.copy(model = model.id, currentModelId = model.id, thinkingMode = nextThinking),
            )
        }
    }

    /** 手填的模型 ID 直接落库，不要求它出现在拉取回来的列表里。 */
    fun applyModelId(id: String) {
        val provider = currentProvider
        if (provider != null && draft.providers.any { it.id == provider.id }) {
            onDraftChange(
                draft.copy(
                    providers = draft.providers.map {
                        if (it.id == provider.id) it.copy(modelId = id) else it
                    },
                    currentModelId = id,
                ),
            )
        } else {
            onDraftChange(draft.copy(model = id, currentModelId = id))
        }
    }
    // 配好地址与 Key 后自动拉一次模型目录；已有目录就不重复请求。
    LaunchedEffect(currentProvider?.id, currentProvider?.endpoint, currentProvider?.apiKey) {
        val provider = currentProvider ?: return@LaunchedEffect
        if (provider.models.isEmpty() &&
            provider.endpoint.isNotBlank() &&
            (
                provider.apiKey.isNotBlank() ||
                    provider.format == AiProviderFormat.OLLAMA ||
                    provider.looksLikeLocalEndpoint()
                )
        ) {
            onFetchModels(false)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ① 启用助手：卡片内容自带标题行，不再叠一层分组标题
        SettingsSection {
            AiToggleRow(
                title = stringResource(R.string.ai_master_switch),
                summary = stringResource(R.string.ai_master_switch_summary),
                checked = draft.enabled,
                onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
            )
        }


        // ② AI 提供商：头部一行放切换/新增/删除，下面依次是名称、格式、地址、密钥、模型、图片模型、推理强度、提示、快速模型与测试
        SettingsSection(
            title = stringResource(R.string.ai_provider_group),
            titleTrailing = draft.providers.size.toString(),
            subtitle = stringResource(R.string.ai_connection_trust),
            contentSpacing = 8.dp,
            modifier = focusCard,
            highlighted = highlight == AiSettingsTarget.Model,
        ) {
            // 提供商平铺成行：一眼看到全部，点一下就切换，编辑与删除就地放在行内。
            draft.providers.forEach { provider ->
                AiProviderRowMaterial(
                    provider = provider,
                    selected = provider.id == currentProvider?.id,
                    canDelete = draft.providers.size > 1,
                    onClick = {
                        val modelId = provider.modelId.ifBlank {
                            provider.models.firstOrNull()?.id.orEmpty()
                        }
                        val model = provider.models.firstOrNull { it.id == modelId }
                            ?: provider.models.firstOrNull()
                        onDraftChange(
                            draft.copy(
                                currentProviderId = provider.id,
                                currentModelId = modelId,
                                thinkingMode = AiThinkingMode.AUTO,
                            ),
                        )
                    },
                    onEdit = {
                        editingProvider = provider
                        showProviderEditor = true
                    },
                    onDelete = { deleteProvider(provider.id) },
                )
            }
            OutlinedButton(
                onClick = {
                    haptics.tap()
                    editingProvider = null
                    showProviderEditor = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.ai_provider_add),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            // 主模型：候选就是「获取模型」拉到的目录，选中后记在当前供应商上。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiDropdownField(
                    label = stringResource(R.string.ai_main_model) + stringResource(R.string.ai_field_required),
                    selectedLabel = selectedModel?.let { it.name.ifBlank { it.id } }
                        ?: stringResource(R.string.ai_model_not_selected),
                    // 只列文本模型，避免把生图模型设成聊天主模型。
                    options = textModels.map { it.name.ifBlank { it.id } },
                    onSelect = { index ->
                        textModels.getOrNull(index)?.let { selectModel(it) }
                    },
                    // 展开走缓存；手动刷新按钮才强制请求。
                    onExpand = { onFetchModels(false) },
                    onManualEntry = { id -> applyModelId(id) },
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        haptics.tap()
                        onFetchModels(true)
                    },
                    enabled = !fetchingModels,
                ) {
                    if (fetchingModels) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = stringResource(R.string.ai_fetch_models),
                        )
                    }
                }
            }

            // 快速模型也放在提供商分组里：属于模型配置，单独占一张卡太浪费空间。
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 2.dp),
            )
            AiDropdownField(
                label = stringResource(R.string.ai_title_model) + stringResource(R.string.ai_field_optional),
                selectedLabel = draft.fastModel.ifBlank {
                    stringResource(R.string.ai_title_model_follow_main)
                },
                options = listOf(stringResource(R.string.ai_title_model_follow_main)) +
                    textModels.map { it.name.ifBlank { it.id } },
                onSelect = { index ->
                    val picked = textModels.getOrNull(index - 1)
                    onDraftChange(draft.copy(fastModel = picked?.id.orEmpty()))
                },
                onExpand = { onFetchModels(false) },
                modifier = Modifier.fillMaxWidth(),
            )
            // 测试连接收成紧凑按钮：说明放左边，按钮靠右。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.ai_provider_test_hint,
                        currentProvider?.name ?: defaultProviderName,
                        selectedModel?.let { it.name.ifBlank { it.id } }
                            ?: stringResource(R.string.ai_model_not_selected),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        haptics.tap()
                        onTest()
                    },
                    enabled = !testState.testing,
                    modifier = Modifier.widthIn(max = 220.dp),
                    colors = when {
                        testState.message != null && testState.success -> ButtonDefaults.buttonColors(
                            containerColor = AiTestSuccessContainer,
                            contentColor = AiTestSuccessContent,
                        )
                        testState.message != null -> ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                        else -> ButtonDefaults.buttonColors()
                    },
                ) {
                    when {
                        testState.testing -> {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 6.dp).size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(stringResource(R.string.ai_testing))
                        }
                        // 结果直接替换按钮文字：不再在下方多占一块结果卡。
                        testState.message != null -> Text(
                            text = testState.message,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        else -> Text(stringResource(R.string.ai_test_connection))
                    }
                }
            }

            // 生图模型与高级 API 模式紧跟测试连接，和 Miuix 同区：模型之外的额外能力放在一起
            AiDropdownField(
                label = stringResource(R.string.ai_image_model) + stringResource(R.string.ai_field_optional),
                selectedLabel = draft.imageModel.ifBlank {
                    stringResource(R.string.ai_image_model_none)
                },
                options = listOf(stringResource(R.string.ai_image_model_none)) +
                    imageModels.map { it.name.ifBlank { it.id } },
                onSelect = { index ->
                    val picked = imageModels.getOrNull(index - 1)
                    onDraftChange(draft.copy(imageModel = picked?.id.orEmpty()))
                },
                onExpand = { onFetchModels(false) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.ai_image_model_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
                AiToggleRow(
                    title = stringResource(R.string.ai_advanced_mode),
                    summary = stringResource(R.string.ai_advanced_mode_summary),
                    checked = draft.advancedMode,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            onDraftChange(draft.copy(advancedMode = false))
                        } else {
                            requestRisk(AiRiskKind.ADVANCED_API, "ADVANCED") {
                                onDraftChange(draft.copy(advancedMode = true))
                            }
                        }
                    },
                )
                if (draft.advancedMode) {
                    Text(
                        text = stringResource(R.string.ai_advanced_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedTextField(
                        value = draft.advancedOptionsJson,
                        onValueChange = { onDraftChange(draft.copy(advancedOptionsJson = it)) },
                        label = { Text(stringResource(R.string.ai_advanced_options)) },
                        placeholder = { Text(stringResource(R.string.ai_advanced_options_hint)) },
                        minLines = 4,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val validationError = remember(draft.advancedOptionsJson) {
                        if (draft.advancedOptionsJson.isBlank()) {
                            null
                        } else {
                            AiAdvancedOptions.parse(draft.advancedOptionsJson).exceptionOrNull()
                        }
                    }
                    if (validationError != null) {
                        Text(
                            text = stringResource(
                                R.string.ai_advanced_options_invalid,
                                validationError.message ?: validationError.javaClass.simpleName,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = stringResource(R.string.ai_advanced_options_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                haptics.tap()
                                onDraftChange(
                                    draft.copy(advancedOptionsJson = AiAdvancedOptions.exampleJson())
                                )
                            },
                        ) {
                            Text(stringResource(R.string.ai_advanced_fill_example))
                        }
                        TextButton(
                            onClick = {
                                haptics.tap()
                                onDraftChange(draft.copy(advancedOptionsJson = ""))
                            },
                        ) {
                            Text(stringResource(R.string.ai_advanced_reset))
                        }
                    }
                }
        }


        // ③ 联网搜索：服务商单选与 Key
        SettingsSection(
            title = stringResource(R.string.ai_search_section),
            subtitle = stringResource(R.string.ai_search_section_summary),
            modifier = focusSearch,
            highlighted = highlight == AiSettingsTarget.Search,
        ) {
            AiSearchSettingsSection()
        }

        // ④ MCP 服务器：服务器列表与新增
        SettingsSection(
            title = stringResource(R.string.ai_mcp_section),
            modifier = focusMcp,
            highlighted = highlight == AiSettingsTarget.Mcp,
        ) {
            AiMcpSettingsSection(onOpenDetail = onOpenMcpServerDetail)
        }

        // ⑤ 自定义指令：独立成组，改指令不用在连接配置里翻
        SettingsSection(
            title = stringResource(R.string.ai_system_prompt) + stringResource(R.string.ai_field_optional),
            subtitle = stringResource(R.string.ai_system_prompt_help),
        ) {
            Text(
                text = stringResource(R.string.ai_system_prompt_presets),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiSystemPromptPreset.entries.forEach { preset ->
                    val presetText = stringResource(preset.textRes)
                    FilterChip(
                        selected = hasPromptPreset(draft.systemPrompt, presetText),
                        onClick = {
                            haptics.tap()
                            onDraftChange(
                                draft.copy(
                                    systemPrompt = togglePromptPreset(draft.systemPrompt, presetText),
                                ),
                            )
                        },
                        label = { Text(stringResource(preset.labelRes)) },
                    )
                }
            }
            // 清除与放大都收进输入框内部，和 Miuix 一致：框外不再单独占一行。
            var promptExpanded by remember { mutableStateOf(false) }
            val promptHint = stringResource(R.string.ai_system_prompt_hint)
            val clearLabel = stringResource(R.string.ai_system_prompt_clear)
            OutlinedTextField(
                value = draft.systemPrompt,
                onValueChange = { onDraftChange(draft.copy(systemPrompt = it)) },
                label = { Text(stringResource(R.string.ai_system_prompt)) },
                placeholder = { Text(promptHint) },
                minLines = 2,
                maxLines = 6,
                shape = MaterialTheme.shapes.large,
                trailingIcon = {
                    // 图标贴输入框右下角，不占正文行宽。
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.Bottom,
                        horizontalAlignment = Alignment.End,
                    ) {
                        if (draft.systemPrompt.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    onDraftChange(draft.copy(systemPrompt = ""))
                                },
                                modifier = Modifier.semantics { contentDescription = clearLabel },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = clearLabel,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                promptExpanded = true
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = stringResource(R.string.ai_system_prompt_expand),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = promptHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (promptExpanded) {
                AlertDialog(
                    onDismissRequest = { promptExpanded = false },
                    title = { Text(stringResource(R.string.ai_system_prompt)) },
                    text = {
                        OutlinedTextField(
                            value = draft.systemPrompt,
                            onValueChange = { onDraftChange(draft.copy(systemPrompt = it)) },
                            placeholder = { Text(promptHint) },
                            minLines = 8,
                            maxLines = 12,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                haptics.tap()
                                promptExpanded = false
                            },
                        ) {
                            Text(stringResource(R.string.ai_done))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                haptics.tap()
                                onDraftChange(draft.copy(systemPrompt = ""))
                            },
                            enabled = draft.systemPrompt.isNotBlank(),
                        ) {
                            Text(clearLabel)
                        }
                    },
                )
            }
        }

        // ⑤ 访问范围
        SettingsSection(
            title = stringResource(R.string.ai_scope_section),
            subtitle = stringResource(R.string.ai_scope_summary),
            modifier = focusReadScope,
            highlighted = highlight == AiSettingsTarget.ReadScope,
        ) {
            // 开关列表与顺序全部来自能力登记表，新增能力不用再改这里。
            AiCapabilityRegistry.section(AiCapabilitySection.SCOPE).forEach { spec ->
                AiCapabilityToggleRow(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
            }
        }


        // ⑥ 超级用户控制
        SettingsSection(
            title = stringResource(R.string.ai_superuser_section),
            subtitle = stringResource(R.string.ai_superuser_section_summary),
        ) {
            AiCapabilityRegistry.section(AiCapabilitySection.SUPERUSER).forEach { spec ->
                AiCapabilityToggleRow(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
            }
        }


        // ⑦ 写入权限
        SettingsSection(
            title = stringResource(R.string.ai_write_section),
            modifier = focusWriteScope,
            highlighted = highlight == AiSettingsTarget.WriteScope,
        ) {
            AiCapabilityRegistry.section(AiCapabilitySection.WRITE).forEach { spec ->
                AiCapabilityToggleRow(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
                // 主题写入与扩展写入各有特性子集，开关打开后就地展开。
                when (spec.capability) {
                    AiCapability.THEME -> if (draft.allowThemeWrite) {
                        AiThemeFeatureChips(
                            selected = draft.themeWriteFeatures,
                            onToggle = { feature, enabled ->
                                val updated = draft.themeWriteFeatures.toMutableSet()
                                if (enabled) updated += feature.id else updated -= feature.id
                                onDraftChange(draft.copy(themeWriteFeatures = updated))
                            },
                        )
                    }
                    AiCapability.EXTENSIONS -> if (draft.allowExtensionWrite) {
                        AiExtensionFeatureChips(
                            selected = draft.extensionWriteFeatures,
                            onToggle = { feature, enabled ->
                                val updated = draft.extensionWriteFeatures.toMutableSet()
                                if (enabled) updated += feature.id else updated -= feature.id
                                onDraftChange(draft.copy(extensionWriteFeatures = updated))
                            },
                        )
                    }
                    else -> Unit
                }
            }
            AiToggleRow(
                title = stringResource(R.string.ai_confirm_actions),
                summary = stringResource(R.string.ai_confirm_actions_summary),
                checked = draft.requireConfirmation,
                onCheckedChange = { onDraftChange(draft.copy(requireConfirmation = it)) },
            )
        }


        // ⑧ 行为
        SettingsSection(
            title = stringResource(R.string.ai_behavior_section),
            modifier = focusBehavior,
            highlighted = highlight == AiSettingsTarget.Behavior,
        ) {
            AiToggleRow(
                title = stringResource(R.string.ai_include_context),
                summary = stringResource(R.string.ai_include_context_summary),
                checked = draft.includeContext,
                onCheckedChange = { onDraftChange(draft.copy(includeContext = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_streaming),
                summary = stringResource(R.string.ai_streaming_summary),
                checked = draft.streaming,
                onCheckedChange = { onDraftChange(draft.copy(streaming = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_tool_calling),
                summary = stringResource(R.string.ai_tool_calling_summary),
                checked = draft.toolCalling,
                onCheckedChange = { onDraftChange(draft.copy(toolCalling = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_allow_code_execution),
                summary = stringResource(R.string.ai_allow_code_execution_summary),
                checked = draft.allowCodeExecution,
                onCheckedChange = { enabled ->
                    if (!enabled) {
                        onDraftChange(draft.copy(allowCodeExecution = false))
                    } else {
                        requestRisk(AiRiskKind.CODE_EXECUTION) {
                            onDraftChange(draft.copy(allowCodeExecution = true))
                        }
                    }
                },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_keep_history),
                summary = stringResource(R.string.ai_keep_history_summary),
                checked = draft.keepHistory,
                onCheckedChange = { onDraftChange(draft.copy(keepHistory = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_continue_asking),
                summary = stringResource(R.string.ai_continue_asking_summary),
                checked = draft.continueAsking,
                onCheckedChange = { onDraftChange(draft.copy(continueAsking = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_show_thinking_content),
                summary = stringResource(R.string.ai_show_thinking_content_summary),
                checked = draft.showThinkingContent,
                onCheckedChange = { onDraftChange(draft.copy(showThinkingContent = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_auto_close_thinking),
                summary = stringResource(R.string.ai_auto_close_thinking_summary),
                checked = draft.autoCloseThinking,
                onCheckedChange = { onDraftChange(draft.copy(autoCloseThinking = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_show_token_usage),
                summary = stringResource(R.string.ai_show_token_usage_summary),
                checked = draft.showTokenUsage,
                onCheckedChange = { onDraftChange(draft.copy(showTokenUsage = it)) },
            )
            AiToggleRow(
                title = stringResource(R.string.ai_enable_auto_scroll),
                summary = stringResource(R.string.ai_enable_auto_scroll_summary),
                checked = draft.enableAutoScroll,
                onCheckedChange = { onDraftChange(draft.copy(enableAutoScroll = it)) },
            )
        }





    }

    if (showProviderEditor) {
        AiProviderEditDialog(
            provider = editingProvider,
            suggestedName = nextProviderName(
                draft.providers,
                stringResource(R.string.ai_provider_default_name),
            ),
            onDismiss = { showProviderEditor = false },
            onConfirm = { provider ->
                saveProvider(provider)
                showProviderEditor = false
            },
            onDelete = { provider ->
                deleteProvider(provider.id)
                showProviderEditor = false
            },
        )
    }

    pendingRiskKind?.let { kind ->
        AiRiskDialogMaterial(
            kind = kind,
            phrase = pendingRiskPhrase,
            onConfirm = {
                pendingRiskAction?.invoke()
                pendingRiskKind = null
                pendingRiskPhrase = null
                pendingRiskAction = null
            },
            onDismiss = {
                pendingRiskKind = null
                pendingRiskPhrase = null
                pendingRiskAction = null
            },
        )
    }
}

/** 分组卡片圆角。 */
private val SettingsCardShape = RoundedCornerShape(20.dp)

/**
 * 设置页分组卡片：统一的圆角、内边距与标题样式，替代原先靠分隔线堆叠的长列表。
 *
 * @param title 分组标题；为 null 时不画标题区（用于内容自带标题行的分组，避免标题重复）
 * @param subtitle 可选的补充说明，使用弱化色
 * @param content 分组内容，内部统一按 12dp 垂直间距排布
 */
@Composable
private fun SettingsSection(
    title: String? = null,
    titleTrailing: String? = null,
    subtitle: String? = null,
    contentSpacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .aiFocusRing(highlighted, SettingsCardShape, MaterialTheme.colorScheme.primary),
        shape = SettingsCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        // 设置页用无阴影、无描边的平面卡片，和 Miuix 外壳的观感保持一致。
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            if (title != null || subtitle != null) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (title != null) {
                        // 分组标题只靠字号和主色区分层级，不再加左侧色条。
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (titleTrailing != null) {
                                Text(
                                    text = titleTrailing,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            content()
        }
    }
}

/**
 * 只读下拉框：用于设置项里的枚举选择（接口格式、思考强度），比一排 chip 更省空间。
 */
@Composable
internal fun AiDropdownField(
    label: String,
    selectedLabel: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onExpand: (() -> Unit)? = null,
    onManualEntry: ((String) -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptics = rememberAiHaptics()
    // 展开时顺手刷新一次候选：用户点开下拉，就是想要最新的模型列表。
    LaunchedEffect(expanded) {
        if (expanded) onExpand?.invoke()
    }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        haptics.tap()
                        expanded = false
                        onSelect(index)
                    },
                )
            }
            if (onManualEntry != null) {
                // 拉取失败或列表里没有想要的模型时，允许直接手填 ID。
                var manual by remember(expanded) { mutableStateOf("") }
                OutlinedTextField(
                    value = manual,
                    onValueChange = { manual = it },
                    label = { Text(stringResource(R.string.ai_model_id_manual)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
                TextButton(
                    onClick = {
                        haptics.tap()
                        val id = manual.trim()
                        if (id.isNotEmpty()) {
                            expanded = false
                            onManualEntry(id)
                        }
                    },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(stringResource(R.string.ai_provider_save))
                }
            }
        }
    }
}

@Composable
private fun AiThemeFeatureChips(
    selected: Set<String>,
    onToggle: (AiThemeFeature, Boolean) -> Unit,
) {
    val haptics = rememberAiHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ai_theme_features),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiThemeFeature.entries.forEach { feature ->
                FilterChip(
                    selected = feature.id in selected,
                    onClick = {
                        haptics.tap()
                        onToggle(feature, feature.id !in selected)
                    },
                    label = { Text(stringResource(feature.labelRes)) },
                )
            }
        }
    }
}

@Composable
private fun AiExtensionFeatureChips(
    selected: Set<String>,
    onToggle: (AiExtensionFeature, Boolean) -> Unit,
) {
    val haptics = rememberAiHaptics()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ai_extension_features),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiExtensionFeature.entries.forEach { feature ->
                FilterChip(
                    selected = feature.id in selected,
                    onClick = {
                        haptics.tap()
                        onToggle(feature, feature.id !in selected)
                    },
                    label = { Text(stringResource(feature.labelRes)) },
                )
            }
        }
    }
}

@Composable
/**
 * 登记表驱动的一行开关：标题、副标题、当前值、风险确认、级联写入全部来自
 * [AiCapabilityRegistry]。主页卡不再逐个手写开关，新增能力只需登记一次。
 */
private fun AiCapabilityToggleRow(
    spec: AiCapabilitySpec,
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    requestRisk: (AiRiskKind, String?, () -> Unit) -> Unit,
) {
    val checked = spec.read(draft)
    AiToggleRow(
        title = stringResource(spec.labelRes),
        summary = stringResource(spec.summaryRes),
        checked = checked,
        onCheckedChange = { enabled ->
            val apply = { onDraftChange(spec.write(draft, enabled)) }
            val risk = spec.risk
            // 关闭一律直接生效（撤回不需要再确认）；开启时高风险能力先让用户看风险正文。
            if (!enabled || risk == null) apply() else requestRisk(risk, null, apply)
        },
    )
}

@Composable
private fun AiToggleRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AiExpressiveSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun AiThinkingMode.titleEffortLabelRes(): Int = when (this) {
    AiThinkingMode.AUTO -> R.string.ai_title_effort_auto
    AiThinkingMode.OFF -> R.string.ai_title_effort_off
    AiThinkingMode.LOW -> R.string.ai_title_effort_low
    AiThinkingMode.MEDIUM -> R.string.ai_title_effort_medium
    AiThinkingMode.HIGH -> R.string.ai_title_effort_high
}

/** 粗略识别「可生图」的模型：只看模型 id/展示名里的关键词，文本模型不会命中。 */
internal fun AiModelInfo.looksLikeImageModel(): Boolean {
    val key = (id + " " + name).lowercase()
    return listOf(
        "dall-e", "dalle", "gpt-image", "image-preview", "flux", "stable-diffusion", "sdxl",
        "imagen", "seedream", "cogview", "kolors", "qwen-image", "wanx", "midjourney",
        "ideogram", "recraft", "seededit",
    ).any { key.contains(it) }
}

/** 判断供应商地址是否指向本机/局域网，无 Key 的 Ollama 也应允许自动拉模型目录。 */
internal fun AiProvider.looksLikeLocalEndpoint(): Boolean {
    val raw = endpoint.trim()
    if (raw.isEmpty()) return false
    val withScheme = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
        raw
    } else {
        "http://$raw"
    }
    val host = runCatching { java.net.URI(withScheme).host }.getOrNull()
        ?.lowercase()
        ?: return false
    if (host == "localhost" || host == "127.0.0.1" || host == "::1") return true
    val parts = host.split('.').mapNotNull { it.toIntOrNull() }
    if (parts.size != 4) return false
    return parts[0] == 10 ||
        (parts[0] == 192 && parts[1] == 168) ||
        (parts[0] == 172 && parts[1] in 16..31)
}

/** 推理强度滑杆：档位随模型能力变化，每跨一档给一次轻触感。 */
@Composable
private fun ReasoningEffortSection(
    model: AiModelInfo?,
    selected: AiThinkingMode,
    onSelect: (AiThinkingMode) -> Unit,
) {
    val modes = model.supportedReasoningModes()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(R.string.ai_main_effort_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 档位校验必须放在空档位分支之前：模型明确不支持推理时要把历史残留的档位清回 AUTO。
        LaunchedEffect(model?.id) {
            if (modes.isEmpty()) {
                if (selected != AiThinkingMode.AUTO) onSelect(AiThinkingMode.AUTO)
            } else if (selected !in modes) {
                val nearest = modes.minByOrNull { kotlin.math.abs(it.ordinal - selected.ordinal) }
                nearest?.let(onSelect)
            }
        }
        if (modes.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_reasoning_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val haptic = LocalHapticFeedback.current
        val index = modes.indexOf(selected).takeIf { it >= 0 } ?: 0
        Slider(
            value = index.toFloat(),
            onValueChange = { value ->
                val target = value.roundToInt().coerceIn(0, modes.lastIndex)
                if (modes[target] != selected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(modes[target])
                }
            },
            valueRange = 0f..modes.lastIndex.toFloat(),
            steps = (modes.size - 2).coerceAtLeast(0),
        )
        // Slider 的轨道两端各内缩一个 thumb 半径（M3 默认 10dp），刻度圆点也按这个范围均分；
        // 这里用同样的几何把每个文字的中心放到对应刻度圆点上（等宽单元格会把首尾拉偏）。
        Layout(
            content = {
                modes.forEach { mode ->
                    Text(
                        text = stringResource(mode.labelRes()),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mode == selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val width = constraints.maxWidth
            val pad = 10.dp.roundToPx()
            val step = if (placeables.size > 1) {
                (width - pad * 2).toFloat() / (placeables.size - 1)
            } else {
                0f
            }
            val height = placeables.maxOfOrNull { it.height } ?: 0
            layout(width, height) {
                placeables.forEachIndexed { index, placeable ->
                    val centerX = pad + step * index
                    placeable.place(
                        x = (centerX - placeable.width / 2f).roundToInt()
                            .coerceIn(0, (width - placeable.width).coerceAtLeast(0)),
                        y = 0,
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.ai_thinking_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 提供商平铺行：当前项用 tonal 底色 + 对勾，编辑与删除就地放在行内。
 * 点整行切换提供商，点文字按钮才进编辑，避免误触。
 */
@Composable
private fun AiProviderRowMaterial(
    provider: AiProvider,
    selected: Boolean,
    canDelete: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(container)
            .clickable {
                haptics.select()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = provider.name.ifBlank { provider.id },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = provider.endpoint.ifBlank { provider.format.name },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        TextButton(
            onClick = {
                haptics.tap()
                onEdit()
            },
        ) {
            Text(stringResource(R.string.ai_provider_edit))
        }
        if (canDelete) {
            IconButton(
                onClick = {
                    haptics.tap()
                    onDelete()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.ai_provider_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
