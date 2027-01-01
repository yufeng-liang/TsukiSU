package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Slider
import androidx.compose.runtime.LaunchedEffect
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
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
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.material.primaryFilterChipColors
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
    val ambientActive = rememberAmbientResumedActive()

    val status = when {
        !config.enabled -> stringResource(R.string.ai_status_disabled)
        !config.isConfigured -> stringResource(R.string.ai_status_not_configured)
        state.pendingApproval != null -> stringResource(R.string.ai_status_waiting_approval)
        state.pendingCapability != null -> stringResource(R.string.ai_status_waiting_approval)
        state.pendingQuestion != null -> stringResource(R.string.ai_status_waiting_choice)
        state.isSending -> stringResource(R.string.ai_status_working)
        state.messages.lastOrNull()?.role == AiMessageRole.ERROR ->
            stringResource(R.string.ai_status_error)
        else -> stringResource(
            R.string.ai_status_ready,
            state.sessionTitle.ifBlank { stringResource(R.string.ai_session_untitled) },
        )
    }
    AiTonalCard(
        modifier = Modifier
            .fillMaxWidth(),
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
                AiAvatarImage(size = 42.dp, ambient = true, ambientActive = ambientActive)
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
                    // 与设置页 ArrowPreference 行尾一致的箭头，点击整卡即可进入。
                    AiPreferenceArrowMaterial()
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
    // 列表行删除与编辑弹窗删除共用同一个二次确认状态，避免误触直接清空配置。
    var providerPendingDelete by remember { mutableStateOf<AiProvider?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val detected = if (draft.resolvedEndpoint().isNotBlank()) draft.effectiveFormat() else null

    /** 按 id 删除提供商；回落到剩余第一个、删空时清旧字段的规则统一走共享层。 */
    fun deleteProvider(id: String) {
        val updated = removeProviderFromConfig(draft, id)
        if (updated != draft) onDraftChange(updated)
    }
    fun saveProvider(updated: AiProvider) {
        val providers = upsertProvider(draft.providers, updated)
        // 与 Miuix 口径一致：只有新增提供商、或被编辑的本来就是当前提供商时才切为当前；
        // 编辑另一个已有提供商不应抢走当前选择（与删除非当前提供商不动当前项的对称规则）。
        val becomesCurrent = !draft.providers.any { it.id == updated.id } ||
            updated.id == currentProvider?.id
        if (becomesCurrent) {
            onDraftChange(
                draft.copy(
                    providers = providers,
                    currentProviderId = updated.id,
                    currentModelId = updated.modelId.ifBlank {
                        updated.models.firstOrNull()?.id.orEmpty()
                    },
                ),
            )
        } else {
            onDraftChange(draft.copy(providers = providers))
        }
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
        // 手填也是一次切换模型：与 [selectModel] 一致，把推理档位重置为默认 AUTO，避免旧档位残留。
        val nextThinking = AiThinkingMode.AUTO
        if (provider != null && draft.providers.any { it.id == provider.id }) {
            onDraftChange(
                draft.copy(
                    providers = draft.providers.map {
                        if (it.id == provider.id) it.copy(modelId = id, thinkingMode = nextThinking) else it
                    },
                    currentModelId = id,
                    thinkingMode = nextThinking,
                ),
            )
        } else {
            onDraftChange(draft.copy(model = id, currentModelId = id, thinkingMode = nextThinking))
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


        // ② AI 提供商：头部一行放切换/新增/删除，下面依次是主模型、测试连接、推理强度、快速模型、生图模型与高级选项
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
                    onDelete = { providerPendingDelete = provider },
                )
            }
            OutlinedButton(
                onClick = {
                    haptics.tap()
                    editingProvider = null
                    showProviderEditor = true
                },
                modifier = Modifier.fillMaxWidth(),
                shape = SettingsCardShape,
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
            // 展开时自动拉取，加载态直接显示在下拉框里，不再单独放云朵下载按钮。
            AiDropdownField(
                label = stringResource(R.string.ai_main_model) + stringResource(R.string.ai_field_required),
                selectedLabel = selectedModel?.displayLabel()
                    ?: stringResource(R.string.ai_model_not_selected),
                // 只列文本模型，避免把生图模型设成聊天主模型。
                options = textModels.map { it.displayLabel() },
                onSelect = { index ->
                    textModels.getOrNull(index)?.let { selectModel(it) }
                },
                onExpand = { onFetchModels(false) },
                onManualEntry = { id -> applyModelId(id) },
                loading = fetchingModels,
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
                        selectedModel?.displayLabel()?.localizedModelLabel()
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
                            contentColor = androidx.compose.ui.graphics.Color.White,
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

            // 推理强度：与 Miuix 顺序一致，放在测试连接之后、快速模型之前。
            ReasoningEffortSection(
                selected = draft.thinkingMode,
                supported = AiSettings.activeModel(draft)?.supportedReasoningModes()
                    ?: AiThinkingMode.entries.toList(),
                onSelect = { onDraftChange(draft.copy(thinkingMode = it)) },
            )

            // 快速模型也放在提供商分组里：属于模型配置，单独占一张卡太浪费空间。
            // 用途直接写进标题括号里，M3 会把整句落在输入框上边框处。
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 2.dp),
            )
            AiDropdownField(
                label = stringResource(R.string.ai_title_model_with_usage),
                selectedLabel = draft.fastModel.ifBlank {
                    stringResource(R.string.ai_title_model_follow_main)
                },
                options = listOf(stringResource(R.string.ai_title_model_follow_main)) +
                    textModels.map { it.displayLabel() },
                onSelect = { index ->
                    val picked = textModels.getOrNull(index - 1)
                    onDraftChange(draft.copy(fastModel = picked?.id.orEmpty()))
                },
                onManualEntry = { id -> onDraftChange(draft.copy(fastModel = id)) },
                onExpand = { onFetchModels(false) },
                modifier = Modifier.fillMaxWidth(),
            )
            // 标题生成默认关闭推理：标题模型不参与推理强度选择，这里把规则讲清楚。
            Text(
                text = stringResource(R.string.ai_title_model_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 生图模型与高级 API 模式紧跟快速模型：模型之外的额外能力放在一起
            AiDropdownField(
                label = stringResource(R.string.ai_image_model) + stringResource(R.string.ai_field_optional),
                selectedLabel = draft.imageModel.ifBlank {
                    stringResource(R.string.ai_image_model_none)
                },
                options = listOf(stringResource(R.string.ai_image_model_none)) +
                    imageModels.map { it.displayLabel() },
                onSelect = { index ->
                    val picked = imageModels.getOrNull(index - 1)
                    onDraftChange(draft.copy(imageModel = picked?.id.orEmpty()))
                },
                onManualEntry = { id -> onDraftChange(draft.copy(imageModel = id)) },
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
                    AppFloatingTextField(
                        value = draft.advancedOptionsJson,
                        onValueChange = { onDraftChange(draft.copy(advancedOptionsJson = it)) },
                        label = stringResource(R.string.ai_advanced_options),
                        singleLine = false,
                        minLines = 4,
                        maxLines = 10,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        supportingText = if (draft.advancedOptionsJson.isBlank()) {
                            { Text(stringResource(R.string.ai_advanced_options_hint)) }
                        } else {
                            null
                        },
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
                        colors = primaryFilterChipColors(),
                    )
                }
            }
            // 清除与放大都收进输入框内部，和 Miuix 一致：框外不再单独占一行。
            var promptExpanded by remember { mutableStateOf(false) }
            val promptHint = stringResource(R.string.ai_system_prompt_hint)
            val clearLabel = stringResource(R.string.ai_system_prompt_clear)
            Box(modifier = Modifier.fillMaxWidth()) {
                AppFloatingTextField(
                    value = draft.systemPrompt,
                    onValueChange = { onDraftChange(draft.copy(systemPrompt = it)) },
                    label = stringResource(R.string.ai_system_prompt),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 6,
                    trailingIcon = {
                        // 只为正文预留右侧宽度；图标由外层 Box 贴底右对齐，避免 trailingIcon 槽位强制居中。
                        Spacer(Modifier.width(96.dp))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (draft.systemPrompt.isNotBlank()) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onDraftChange(draft.copy(systemPrompt = ""))
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .semantics { contentDescription = clearLabel },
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
                        modifier = Modifier.size(40.dp),
                    ) {
                        AiExpandInputIcon(
                            contentDescription = stringResource(R.string.ai_system_prompt_expand),
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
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
                        AppFloatingTextField(
                            value = draft.systemPrompt,
                            onValueChange = { onDraftChange(draft.copy(systemPrompt = it)) },
                            label = stringResource(R.string.ai_system_prompt),
                            singleLine = false,
                            minLines = 8,
                            maxLines = 12,
                            supportingText = { Text(promptHint) },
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

        // ⑤ 行为偏好：放在权限控制之前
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
            // 发送后滚动：置顶我的消息 / 跟随回复，替代旧的自动滚动开关。
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column {
                    Text(
                        text = stringResource(R.string.ai_chat_scroll_mode),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.ai_chat_scroll_mode_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AiChoiceCapsule(
                    options = listOf(
                        AiCapsuleOption(AiChatScrollMode.PIN_MESSAGE, stringResource(R.string.ai_chat_scroll_mode_pin)),
                        AiCapsuleOption(AiChatScrollMode.FOLLOW_REPLY, stringResource(R.string.ai_chat_scroll_mode_follow)),
                    ),
                    selected = draft.chatScrollMode,
                    onSelect = { onDraftChange(draft.copy(chatScrollMode = it)) },
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedIndicatorColor = MaterialTheme.colorScheme.primary,
                ) { option, isSelected ->
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // ⑥ 权限控制：访问范围的开关直接挂在卡片标题下，超级用户控制、写入权限各自成节，
        // 子分组之间用分隔线区分，不再各自占一张分组卡片。
        SettingsSection(
            title = stringResource(R.string.ai_permissions_section),
            modifier = focusReadScope,
            highlighted = highlight == AiSettingsTarget.ReadScope ||
                highlight == AiSettingsTarget.WriteScope,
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

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 2.dp),
            )

            PermissionSubsectionHeader(
                title = stringResource(R.string.ai_superuser_section),
            )
            AiCapabilityRegistry.section(AiCapabilitySection.SUPERUSER).forEach { spec ->
                AiCapabilityToggleRow(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 2.dp),
            )

            Column(
                modifier = focusWriteScope,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PermissionSubsectionHeader(
                    title = stringResource(R.string.ai_write_section),
                )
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
        }





    }

    if (showProviderEditor) {
        AiProviderEditDialogMaterial(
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

    providerPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { providerPendingDelete = null },
            title = { Text(stringResource(R.string.ai_provider_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.ai_provider_delete_message,
                        pending.name.ifBlank { defaultProviderName },
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.tap()
                        deleteProvider(pending.id)
                        providerPendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.ai_delete_message_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    haptics.tap()
                    providerPendingDelete = null
                }) {
                    Text(stringResource(android.R.string.cancel))
                }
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

/** 权限控制大卡内部的小标题，比分组标题低一级，避免看起来像又开了一张卡。 */
@Composable
private fun PermissionSubsectionHeader(
    title: String,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** 设置页分组卡片与组内子卡片统一使用的圆角。 */
internal val SettingsCardShape = RoundedCornerShape(20.dp)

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
            containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ) {
                                    Text(titleTrailing)
                                }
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
    loading: Boolean = false,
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
        AppFloatingTextField(
            value = selectedLabel.localizedModelLabel(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = label,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (loading) {
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.ai_fetching_models),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    },
                    onClick = {},
                    enabled = false,
                )
            }
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option.localizedModelLabel()) },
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
                AppFloatingTextField(
                    value = manual,
                    onValueChange = { manual = it },
                    label = stringResource(R.string.ai_model_id_manual),
                    singleLine = true,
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
                    colors = primaryFilterChipColors(),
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
                    colors = primaryFilterChipColors(),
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

/** 推理强度：与 Miuix 一致，固定五档「自动 / 关闭 / 低 / 中 / 高」。 */
@Composable
private fun ReasoningEffortSection(
    selected: AiThinkingMode,
    supported: List<AiThinkingMode>,
    onSelect: (AiThinkingMode) -> Unit,
) {
    val haptics = rememberAiHaptics()
    val alwaysOn = setOf(AiThinkingMode.AUTO, AiThinkingMode.OFF)
    val hasUnsupported = AiThinkingMode.entries.any { it !in alwaysOn && it !in supported }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.ai_main_effort_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AiChoiceCapsule(
            options = AiThinkingMode.entries.map { mode ->
                AiCapsuleOption(
                    value = mode,
                    label = stringResource(mode.labelRes()),
                    enabled = mode in alwaysOn || mode in supported,
                )
            },
            selected = selected,
            onSelect = {
                haptics.tap()
                onSelect(it)
            },
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            selectedIndicatorColor = MaterialTheme.colorScheme.primary,
        ) { option, isSelected ->
            Text(
                text = option.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    !option.enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.ai_thinking_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasUnsupported) {
            Text(
                text = stringResource(R.string.ai_thinking_unsupported_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    // 与诊断与帮助页卡片一致使用白色 surfaceBright 底；选中态用主色描边与对勾区分。
    val container = MaterialTheme.colorScheme.surfaceBright
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary, SettingsCardShape)
                } else {
                    Modifier
                },
            )
            .clip(SettingsCardShape)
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
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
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
