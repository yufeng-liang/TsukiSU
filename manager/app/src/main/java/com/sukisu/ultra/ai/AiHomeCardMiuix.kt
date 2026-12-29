package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import com.sukisu.ultra.ai.api.AiSettingsTarget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

@Composable
fun AiHomeCardMiuix(onOpenChat: () -> Unit) {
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
    AiAppCard(
        modifier = Modifier
            .fillMaxWidth(),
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
                        style = MiuixTheme.textStyles.headline1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = status,
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        size = 18.dp,
                        strokeWidth = 2.dp,
                    )
                } else {
                    // 与设置页 ArrowPreference 行尾一致的箭头，点击整卡即可进入。
                    AiPreferenceArrowMiuix()
                }
            }

        }
    }
}

@Composable
internal fun AiConfigEditorMiuix(
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    testState: AiTestState,
    onTest: () -> Unit,
    fetchingModels: Boolean = false,
    onFetchModels: (Boolean) -> Unit = {},
    // 联网搜索与 MCP 分组插在「连接」之后、「自定义指令」之前，由设置页从外部传入。
    beforeSystemPrompt: @Composable () -> Unit = {},
    // 从聊天页快捷条或助手工具跳进来时，把锚点挂到对应分组卡上并描一圈边。
    focusCard: Modifier = Modifier,
    focusReadScope: Modifier = Modifier,
    focusWriteScope: Modifier = Modifier,
    focusBehavior: Modifier = Modifier,
    highlight: AiSettingsTarget? = null,
) {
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
    // 新增商家一律带序号：提供商 1、提供商 2……
    val providerNameTemplate = stringResource(R.string.ai_provider_default_name)
    var providerPendingDelete by remember { mutableStateOf<AiProvider?>(null) }
    var editingProvider by remember { mutableStateOf<AiProvider?>(null) }
    var showProviderEditor by remember { mutableStateOf(false) }
    var pickerTarget by remember { mutableStateOf<MiuixModelPickerTarget?>(null) }
    val providerModels = currentProvider?.models.orEmpty()
    // 生图模型的能力标记写在模型元数据里，这里只按标记分池，不猜名字。
    val textModels = providerModels.filterNot { it.looksLikeImageModel() }
    val imageModels = providerModels.filter { it.looksLikeImageModel() }
    val selectedModel = AiSettings.activeModel(draft)
    // 模板文案要在组合里取，回调里不能再调 stringResource。
    val presetTexts = AiSystemPromptPreset.entries.map { stringResource(it.textRes) }

    /** 选定模型：同时写提供商与全局字段，并把推理档位重置为默认，避免旧档位残留到新模型。 */
    fun selectModel(model: AiModelInfo) {
        val provider = currentProvider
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

    /** 名称优先显示人类可读的名字，手填 ID 时就显示 ID 本身。 */
    fun modelLabelOf(model: AiModelInfo?, fallbackId: String): String =
        model?.displayLabel()?.ifBlank { null } ?: fallbackId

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

    // 与 Material 版对齐：配好地址与 Key 后自动拉一次模型目录，新增提供商不再显示 0 个模型。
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

    /** 新增提供商一律带序号（提供商 1、提供商 2……），共享逻辑，两套外壳同一规则。 */
    fun uniqueNewProviderName(): String =
        nextNumberedName(draft.providers.map { it.name }, providerNameTemplate)

    fun updateCurrentProvider(transform: (AiProvider) -> AiProvider) {
        val existing = currentProvider
        if (existing != null && draft.providers.any { it.id == existing.id }) {
            onDraftChange(
                draft.copy(
                    providers = draft.providers.map {
                        if (it.id == existing.id) transform(it) else it
                    },
                ),
            )
            return
        }
        val seed = existing ?: AiProvider(
            id = "p" + System.currentTimeMillis(),
            name = nextNumberedName(draft.providers.map { it.name }, providerNameTemplate),
            format = draft.format,
            endpoint = draft.endpoint,
            apiKey = draft.apiKey,
        )
        val updated = transform(seed)
        onDraftChange(
            draft.copy(
                providers = listOf(updated),
                currentProviderId = updated.id,
                currentModelId = updated.models.firstOrNull()?.id ?: "",
            ),
        )
    }

    /** 保存编辑结果：已存在就原地更新，新增则追加并立即切成当前提供商。 */
    fun saveProvider(provider: AiProvider) {
        val exists = draft.providers.any { it.id == provider.id }
        val providers = upsertProvider(draft.providers, provider)
        val becomesCurrent = !exists || provider.id == currentProvider?.id
        if (becomesCurrent) {
            onDraftChange(
                draft.copy(
                    providers = providers,
                    currentProviderId = provider.id,
                    currentModelId = provider.modelId.ifBlank {
                        provider.models.firstOrNull()?.id.orEmpty()
                    },
                ),
            )
        } else {
            onDraftChange(draft.copy(providers = providers))
        }
    }

    /** 按 id 删除提供商；回落到剩余第一个、删空时清旧字段的规则统一走共享层。 */
    fun deleteProvider(id: String) {
        val updated = removeProviderFromConfig(draft, id)
        if (updated != draft) onDraftChange(updated)
    }

    // 对齐应用设置页：总开关单独一张卡，其余按分组各一张卡，组标题用中性色。
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AiSettingsCardMiuix {
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_master_switch),
            summary = stringResource(R.string.ai_master_switch_summary),
            checked = draft.enabled,
            onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
        )
        }
        AiSettingsCardMiuix(
            modifier = focusCard,
            highlighted = highlight == AiSettingsTarget.Model,
        ) {
        // 分组标题与 M3 对齐：标题右侧直接给出提供商数量，不再单独占一行「提供商」。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ai_provider_group),
                style = MiuixTheme.textStyles.title4,
            )
            Badge(
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = draft.providers.size.toString(),
                    style = MiuixTheme.textStyles.footnote2,
                )
            }
        }
        Text(
            text = stringResource(R.string.ai_connection_trust),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        draft.providers.forEach { provider ->
            AiProviderRowMiuix(
                provider = provider,
                isCurrent = provider.id == currentProvider?.id,
                fallbackName = defaultProviderName,
                onSelect = {
                    onDraftChange(
                        draft.copy(
                            currentProviderId = provider.id,
                            currentModelId = provider.modelId.ifBlank {
                                provider.models.firstOrNull()?.id.orEmpty()
                            },
                            // 与 Material 口径一致：切换提供商把推理档位重置为默认 AUTO，避免残留上一提供商的高档位。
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
        Button(
            onClick = {
                haptics.tap()
                editingProvider = null
                showProviderEditor = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(
                text = stringResource(R.string.ai_provider_add),
                style = MiuixTheme.textStyles.button,
            )
        }
        // 不再单独放获取按钮：点开下拉就自动拉取，列表里还能手填模型 ID。
        AiSelectFieldMiuix(
            label = stringResource(R.string.ai_main_model) + stringResource(R.string.ai_field_required),
            value = modelLabelOf(selectedModel, draft.model),
            placeholder = stringResource(R.string.ai_model_not_selected),
            onClick = { pickerTarget = MiuixModelPickerTarget.Main },
            modifier = Modifier.fillMaxWidth(),
        )

        // 测试直接跑上面下拉框选中的模型，按钮跟在模型选择下面更直观。
        Text(
            text = stringResource(
                R.string.ai_provider_test_hint,
                currentProvider?.name ?: defaultProviderName,
                modelLabelOf(selectedModel, draft.model).ifBlank {
                    stringResource(R.string.ai_model_not_selected)
                }.localizedModelLabel(),
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        // 测试连接是这一组的结束动作，用填充按钮占满一行，比左对齐的文字按钮更像按钮。
        Button(
            onClick = {
                haptics.tap()
                onTest()
            },
            enabled = !testState.testing,
            modifier = Modifier.fillMaxWidth(),
            colors = when {
                testState.message != null && testState.success -> ButtonDefaults.buttonColors(
                    color = AiTestSuccessContainer,
                    contentColor = AiTestSuccessContent,
                )
                testState.message != null -> ButtonDefaults.buttonColors(
                    color = colorScheme.error,
                    contentColor = androidx.compose.ui.graphics.Color.White,
                )
                else -> ButtonDefaults.buttonColors()
            },
        ) {
            when {
                testState.testing -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        size = 16.dp,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ai_testing),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                // 结果直接替换按钮文字：不再在按钮下方多占一行字和一块结果卡。
                testState.message != null -> Text(
                    text = testState.message,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                else -> Text(
                    text = stringResource(R.string.ai_test_connection),
                    style = MiuixTheme.textStyles.button,
                )
            }
        }

        Text(
            text = stringResource(R.string.ai_main_effort_title),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        val effortSupported = AiSettings.activeModel(draft)?.supportedReasoningModes()
            ?: AiThinkingMode.entries.toList()
        val alwaysOnEffort = setOf(AiThinkingMode.AUTO, AiThinkingMode.OFF)
        AiChoiceCapsule(
            options = AiThinkingMode.entries.map { mode ->
                AiCapsuleOption(
                    value = mode,
                    label = stringResource(mode.labelRes()),
                    enabled = mode in alwaysOnEffort || mode in effortSupported,
                )
            },
            selected = draft.thinkingMode,
            onSelect = { onDraftChange(draft.copy(thinkingMode = it)) },
            trackColor = MiuixTheme.colorScheme.surfaceContainerHighest,
            selectedIndicatorColor = MiuixTheme.colorScheme.primary,
        ) { option, isSelected ->
            Text(
                text = option.label,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    !option.enabled -> colorScheme.onSurfaceVariantSummary.copy(alpha = 0.38f)
                    isSelected -> MiuixTheme.colorScheme.onPrimary
                    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.ai_thinking_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        if (AiThinkingMode.entries.any { it !in alwaysOnEffort && it !in effortSupported }) {
            Text(
                text = stringResource(R.string.ai_thinking_unsupported_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }


        // 标题模型只选模型：推理强度固定关闭，不再让用户选。
        AiSelectFieldMiuix(
            label = stringResource(R.string.ai_title_model_with_usage),
            value = draft.fastModel,
            placeholder = stringResource(R.string.ai_title_model_follow_main),
            onClick = { pickerTarget = MiuixModelPickerTarget.Title },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.ai_title_model_hint),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        AiSelectFieldMiuix(
            label = stringResource(R.string.ai_image_model) + stringResource(R.string.ai_field_optional),
            value = draft.imageModel,
            placeholder = stringResource(R.string.ai_image_model_none),
            onClick = { pickerTarget = MiuixModelPickerTarget.Image },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.ai_image_model_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        AiToggleRowMiuix(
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
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.error,
            )
            AppFloatingTextField(
                value = draft.advancedOptionsJson,
                onValueChange = { onDraftChange(draft.copy(advancedOptionsJson = it)) },
                label = stringResource(R.string.ai_advanced_options),
                singleLine = false,
                minLines = 4,
                maxLines = 10,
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
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                )
            }
            Text(
                text = stringResource(R.string.ai_advanced_options_help),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = stringResource(R.string.ai_advanced_fill_example),
                    onClick = {
                        haptics.tap()
                        onDraftChange(
                            draft.copy(advancedOptionsJson = AiAdvancedOptions.exampleJson())
                        )
                    },
                )
                TextButton(
                    text = stringResource(R.string.ai_advanced_reset),
                    onClick = {
                        haptics.tap()
                        onDraftChange(draft.copy(advancedOptionsJson = ""))
                    },
                )
            }
        }

        }
        beforeSystemPrompt()
        AiSettingsCardMiuix {
        Text(
            text = stringResource(R.string.ai_system_prompt) + stringResource(R.string.ai_field_optional),
            style = MiuixTheme.textStyles.title4,
        )
        Text(
            text = stringResource(R.string.ai_system_prompt_help),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = stringResource(R.string.ai_system_prompt_presets),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiSystemPromptPreset.entries.forEachIndexed { index, preset ->
                val presetText = presetTexts[index]
                MiuixFormatChip(
                    selected = hasPromptPreset(draft.systemPrompt, presetText),
                    text = stringResource(preset.labelRes),
                    onClick = {
                        onDraftChange(
                            draft.copy(
                                systemPrompt = togglePromptPreset(draft.systemPrompt, presetText),
                            ),
                        )
                    },
                )
            }
        }
        // 清空和放大收进输入框内部，不再单独占一行；放大后编辑的仍是同一份草稿。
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
                        Text(
                            text = "×",
                            style = MiuixTheme.textStyles.title3,
                            color = colorScheme.onSurfaceVariantActions,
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
                        tint = colorScheme.onSurfaceVariantActions,
                    )
                }
            }
        }
        Text(
            text = promptHint,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        run {
            MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
            motion = aiGlassDialogMotion(),
                show = promptExpanded,
                title = stringResource(R.string.ai_system_prompt),
                onDismissRequest = { promptExpanded = false },
                content = { dismiss, dismissAfter ->
                    AiGlassTextFieldOrFallback(
                        glass = true,
                        value = draft.systemPrompt,
                        onValueChange = { onDraftChange(draft.copy(systemPrompt = it)) },
                        label = stringResource(R.string.ai_system_prompt),
                        useLabelAsPlaceholder = true,
                        minLines = 8,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    )
                    Text(
                        text = promptHint,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(
                            text = clearLabel,
                            onClick = {
                                haptics.tap()
                                onDraftChange(draft.copy(systemPrompt = ""))
                            },
                            enabled = draft.systemPrompt.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.ai_done),
                            onClick = {
                                haptics.tap()
                                dismiss()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                },
            )
        }
        }
        // 行为偏好：放在权限控制之前
        AiSettingsCardMiuix(
            modifier = focusBehavior,
            highlighted = highlight == AiSettingsTarget.Behavior,
        ) {
        Text(
            text = stringResource(R.string.ai_behavior_section),
            style = MiuixTheme.textStyles.title4,
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_include_context),
            summary = stringResource(R.string.ai_include_context_summary),
            checked = draft.includeContext,
            onCheckedChange = { onDraftChange(draft.copy(includeContext = it)) },
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_streaming),
            summary = stringResource(R.string.ai_streaming_summary),
            checked = draft.streaming,
            onCheckedChange = { onDraftChange(draft.copy(streaming = it)) },
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_tool_calling),
            summary = stringResource(R.string.ai_tool_calling_summary),
            checked = draft.toolCalling,
            onCheckedChange = { onDraftChange(draft.copy(toolCalling = it)) },
        )
        AiToggleRowMiuix(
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
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_keep_history),
            summary = stringResource(R.string.ai_keep_history_summary),
            checked = draft.keepHistory,
            onCheckedChange = { onDraftChange(draft.copy(keepHistory = it)) },
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_continue_asking),
            summary = stringResource(R.string.ai_continue_asking_summary),
            checked = draft.continueAsking,
            onCheckedChange = { onDraftChange(draft.copy(continueAsking = it)) },
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_show_thinking_content),
            summary = stringResource(R.string.ai_show_thinking_content_summary),
            checked = draft.showThinkingContent,
            onCheckedChange = { onDraftChange(draft.copy(showThinkingContent = it)) },
        )
        AiToggleRowMiuix(
            title = stringResource(R.string.ai_auto_close_thinking),
            summary = stringResource(R.string.ai_auto_close_thinking_summary),
            checked = draft.autoCloseThinking,
            onCheckedChange = { onDraftChange(draft.copy(autoCloseThinking = it)) },
        )
        AiToggleRowMiuix(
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
                    style = MiuixTheme.textStyles.body1,
                    color = colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.ai_chat_scroll_mode_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            AiChoiceCapsule(
                options = listOf(
                    AiCapsuleOption(AiChatScrollMode.PIN_MESSAGE, stringResource(R.string.ai_chat_scroll_mode_pin)),
                    AiCapsuleOption(AiChatScrollMode.FOLLOW_REPLY, stringResource(R.string.ai_chat_scroll_mode_follow)),
                ),
                selected = draft.chatScrollMode,
                onSelect = { onDraftChange(draft.copy(chatScrollMode = it)) },
                trackColor = MiuixTheme.colorScheme.surfaceContainerHighest,
                selectedIndicatorColor = MiuixTheme.colorScheme.primary,
            ) { option, isSelected ->
                Text(
                    text = option.label,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        }

        // 权限控制：访问范围的开关直接挂在卡片标题下，超级用户控制、写入权限各自成节，
        // 子分组之间用分隔线区分。
        AiSettingsCardMiuix(
            modifier = focusReadScope,
            highlighted = highlight == AiSettingsTarget.ReadScope ||
                highlight == AiSettingsTarget.WriteScope,
        ) {
            // 卡片级标题：与 Material 主题及同页「行为偏好」卡片口径一致。
            Text(
                text = stringResource(R.string.ai_permissions_section),
                style = MiuixTheme.textStyles.title4,
            )
            // 开关列表与顺序全部来自能力登记表，新增能力不用再改这里。
            AiCapabilityRegistry.section(AiCapabilitySection.SCOPE).forEach { spec ->
                AiCapabilityToggleRowMiuix(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                thickness = 0.5.dp,
                color = colorScheme.outline.copy(alpha = 0.5f),
            )

            PermissionSubsectionHeaderMiuix(
                title = stringResource(R.string.ai_superuser_section),
            )
            AiCapabilityRegistry.section(AiCapabilitySection.SUPERUSER).forEach { spec ->
                AiCapabilityToggleRowMiuix(
                    spec = spec,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    requestRisk = ::requestRisk,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                thickness = 0.5.dp,
                color = colorScheme.outline.copy(alpha = 0.5f),
            )

            Column(
                modifier = focusWriteScope,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PermissionSubsectionHeaderMiuix(
                    title = stringResource(R.string.ai_write_section),
                )
                AiCapabilityRegistry.section(AiCapabilitySection.WRITE).forEach { spec ->
                    AiCapabilityToggleRowMiuix(
                        spec = spec,
                        draft = draft,
                        onDraftChange = onDraftChange,
                        requestRisk = ::requestRisk,
                    )
                    // 主题写入与扩展写入各有特性子集，开关打开后就地展开。
                    when (spec.capability) {
                        AiCapability.THEME -> if (draft.allowThemeWrite) {
                            AiThemeFeatureChipsMiuix(
                                selected = draft.themeWriteFeatures,
                                onToggle = { feature, enabled ->
                                    val updated = draft.themeWriteFeatures.toMutableSet()
                                    if (enabled) updated += feature.id else updated -= feature.id
                                    onDraftChange(draft.copy(themeWriteFeatures = updated))
                                },
                            )
                        }
                        AiCapability.EXTENSIONS -> if (draft.allowExtensionWrite) {
                            AiExtensionFeatureChipsMiuix(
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
                AiToggleRowMiuix(
                    title = stringResource(R.string.ai_confirm_actions),
                    summary = stringResource(R.string.ai_confirm_actions_summary),
                    checked = draft.requireConfirmation,
                    onCheckedChange = { onDraftChange(draft.copy(requireConfirmation = it)) },
                )
            }
        }
    }

    run {
        AiProviderEditDialogMiuix(
            show = showProviderEditor,
            provider = editingProvider,
            suggestedName = editingProvider?.name?.ifBlank { null } ?: uniqueNewProviderName(),
            onDismiss = { showProviderEditor = false },
            onConfirm = { saved ->
                saveProvider(saved)
                showProviderEditor = false
            },
            onDelete = { provider ->
                deleteProvider(provider.id)
                showProviderEditor = false
            },
        )
    }

    var lastProviderPendingDelete by remember { mutableStateOf(providerPendingDelete) }
    if (providerPendingDelete != null) lastProviderPendingDelete = providerPendingDelete
    lastProviderPendingDelete?.let { provider ->
        MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
        motion = aiGlassDialogMotion(),
            show = providerPendingDelete != null,
            title = stringResource(R.string.ai_provider_delete_title),
            onDismissRequest = { providerPendingDelete = null },
            content = { dismiss, dismissAfter ->
                Text(
                    text = stringResource(
                        R.string.ai_provider_delete_message,
                        provider.name.ifBlank { defaultProviderName },
                    ),
                    style = MiuixTheme.textStyles.body2,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.ai_close),
                        onClick = {
                            haptics.tap()
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.ai_delete_message_confirm),
                        onClick = {
                            haptics.tap()
                            deleteProvider(provider.id)
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(
                            textColor = colorScheme.error,
                        ),
                    )
                }
            },
        )
    }

    var lastPickerTarget by remember { mutableStateOf(pickerTarget) }
    if (pickerTarget != null) lastPickerTarget = pickerTarget
    lastPickerTarget?.let { target ->
        // 打开下拉就自动拉一次模型列表，用户不用再找获取按钮。
        if (pickerTarget != null) {
            LaunchedEffect(target, currentProvider?.id) {
                // 统一走设置页的带缓存拉取，不再单独打一次接口。
                onFetchModels(false)
            }
        }
        val pickerOptions = when (target) {
            MiuixModelPickerTarget.Main -> textModels
            MiuixModelPickerTarget.Image -> imageModels
            MiuixModelPickerTarget.Title -> textModels
        }
        val currentValue = when (target) {
            MiuixModelPickerTarget.Main -> selectedModel?.id ?: draft.model
            MiuixModelPickerTarget.Image -> draft.imageModel
            MiuixModelPickerTarget.Title -> draft.fastModel
        }
        AiModelPickerDialogMiuix(
            show = pickerTarget != null,
            title = stringResource(
                when (target) {
                    MiuixModelPickerTarget.Main -> R.string.ai_main_model
                    MiuixModelPickerTarget.Image -> R.string.ai_image_model
                    MiuixModelPickerTarget.Title -> R.string.ai_title_model
                },
            ),
            options = pickerOptions,
            selectedId = currentValue,
            emptyText = stringResource(R.string.ai_models_empty),
            noneLabel = stringResource(
                when (target) {
                    MiuixModelPickerTarget.Main -> R.string.ai_model_not_selected
                    MiuixModelPickerTarget.Image -> R.string.ai_image_model_none
                    MiuixModelPickerTarget.Title -> R.string.ai_title_model_follow_main
                },
            ),
            showNone = target != MiuixModelPickerTarget.Main,
            fetching = fetchingModels,
            onDismiss = { pickerTarget = null },
            onPick = { id ->
                when (target) {
                    MiuixModelPickerTarget.Main -> {
                        val known = pickerOptions.firstOrNull { it.id == id || it.name == id }
                        if (known != null) {
                            selectModel(known)
                        } else if (id.isNotBlank()) {
                            // 手填的模型 ID 不在列表里也要能用。
                            applyModelId(id)
                        }
                    }
                    MiuixModelPickerTarget.Image -> onDraftChange(draft.copy(imageModel = id))
                    MiuixModelPickerTarget.Title -> onDraftChange(draft.copy(fastModel = id))
                }
                pickerTarget = null
            },
        )
    }

    var lastRiskKind by remember { mutableStateOf(pendingRiskKind) }
    var lastRiskPhrase by remember { mutableStateOf(pendingRiskPhrase) }
    if (pendingRiskKind != null) {
        lastRiskKind = pendingRiskKind
        lastRiskPhrase = pendingRiskPhrase
    }
    lastRiskKind?.let { kind ->
        AiRiskDialogMiuix(
            show = pendingRiskKind != null,
            kind = kind,
            phrase = lastRiskPhrase,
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
    // 联网搜索与 MCP 由设置页以独立分组卡片承载（见 AiSettingsScreen）。
}

/** 权限控制大卡内部的小标题，比分组标题低一级，避免看起来像又开了一张卡。 */
@Composable
private fun PermissionSubsectionHeaderMiuix(
    title: String,
) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.body1,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onBackground,
    )
}

@Composable
internal fun MiuixFormatChip(
    selected: Boolean,
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAiHaptics()
    val background = when {
        !enabled -> colorScheme.secondaryContainer.copy(alpha = 0.35f)
        selected -> colorScheme.primary
        else -> colorScheme.secondaryContainer
    }
    val content = when {
        !enabled -> colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)
        selected -> colorScheme.onPrimary
        else -> colorScheme.onSecondaryContainer
    }
    Box(
        modifier = modifier
            .squircleSurface(color = background, cornerRadius = 14.dp)
            .clickable(enabled = enabled) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MiuixTheme.textStyles.body2, color = content)
    }
}

@Composable
private fun AiThemeFeatureChipsMiuix(
    selected: Set<String>,
    onToggle: (AiThemeFeature, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ai_theme_features),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiThemeFeature.entries.forEach { feature ->
                MiuixFormatChip(
                    selected = feature.id in selected,
                    text = stringResource(feature.labelRes),
                    onClick = { onToggle(feature, feature.id !in selected) },
                )
            }
        }
    }
}

@Composable
private fun AiExtensionFeatureChipsMiuix(
    selected: Set<String>,
    onToggle: (AiExtensionFeature, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ai_extension_features),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AiExtensionFeature.entries.forEach { feature ->
                MiuixFormatChip(
                    selected = feature.id in selected,
                    text = stringResource(feature.labelRes),
                    onClick = { onToggle(feature, feature.id !in selected) },
                )
            }
        }
    }
}

@Composable
/**
 * 登记表驱动的一行开关：标题、副标题、当前值、风险确认、级联写入全部来自
 * [AiCapabilityRegistry]，与 Material 版行为一致。
 */
private fun AiCapabilityToggleRowMiuix(
    spec: AiCapabilitySpec,
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    requestRisk: (AiRiskKind, String?, () -> Unit) -> Unit,
) {
    val checked = spec.read(draft)
    AiToggleRowMiuix(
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
private fun AiToggleRowMiuix(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // Miuix Text 默认用 onSurfaceVariantSummary，标题会显得发灰；行标题要 onBackground 才和应用设置页一致。
            Text(text = title, style = MiuixTheme.textStyles.body1, color = colorScheme.onBackground)
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 下拉选择行：左边标签 + 当前值，右边展开箭头，整行点击打开选项弹窗。 */
@Composable
internal fun AiSelectFieldMiuix(
    label: String,
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAiHaptics()
    val hasValue = value.isNotBlank()
    Row(
        modifier = modifier
            .squircleSurface(color = colorScheme.surfaceContainerHigh, cornerRadius = 16.dp)
            // 描边和输入框对齐：不描边时整块和卡片底色糊在一起，看不出这是可点的控件。
            .squircleBorder(width = 1.dp, color = colorScheme.outline.copy(alpha = 0.5f), cornerRadius = 16.dp)
            .clickable {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = (if (hasValue) value else placeholder).localizedModelLabel(),
                style = MiuixTheme.textStyles.body1,
                color = if (hasValue) colorScheme.onBackground else colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariantActions,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 三个下拉入口共用一套弹窗，只是标题与候选不同。 */
private enum class MiuixModelPickerTarget { Main, Image, Title }

@Composable
private fun AiModelPickerDialogMiuix(
    show: Boolean = true,
    title: String,
    options: List<AiModelInfo>,
    selectedId: String,
    emptyText: String,
    noneLabel: String,
    showNone: Boolean,
    fetching: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val haptics = rememberAiHaptics()
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        // 标题自己画：右侧预留固定宽度的转圈槽位，加载结束只隐藏图标，标题位置不跳。
        title = null,
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.title3,
                    color = colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.size(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (fetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            size = 14.dp,
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
            // 列表之外再给一个手填入口：有些自建服务返回的 id 不在 /models 里。
            var manualId by remember(selectedId) { mutableStateOf("") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = manualId,
                    onValueChange = { manualId = it },
                    label = stringResource(R.string.ai_model_id_manual),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.ai_model_use),
                    onClick = {
                        haptics.tap()
                        dismissAfter { onPick(manualId.trim()) }
                    },
                    enabled = manualId.isNotBlank(),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showNone) {
                    AiModelOptionRow(
                        text = noneLabel,
                        selected = selectedId.isBlank(),
                        onClick = { dismissAfter { onPick("") } },
                    )
                }
                options.forEach { model ->
                    AiModelOptionRow(
                        text = model.displayLabel().localizedModelLabel(),
                        selected = model.id == selectedId,
                        onClick = { dismissAfter { onPick(model.id) } },
                    )
                }
                if (options.isEmpty()) {
                    Text(
                        text = emptyText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Button(
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = stringResource(R.string.ai_done),
                    style = MiuixTheme.textStyles.button,
                )
            }
        },
    )
}

@Composable
private fun AiModelOptionRow(text: String, selected: Boolean, onClick: () -> Unit) {
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(cornerRadius = 12.dp)
            .clickable {
                haptics.select()
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body1,
            color = if (selected) colorScheme.primary else colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 设置页里平铺的提供商行：整行点击切换，右侧编辑与删除，视觉与管理弹窗一致。 */
@Composable
private fun AiProviderRowMiuix(
    provider: AiProvider,
    isCurrent: Boolean,
    fallbackName: String,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val rowBackground = if (isCurrent) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
    val rowContent = if (isCurrent) colorScheme.onPrimaryContainer else colorScheme.onBackground
    // 非当前项描一圈边与卡片底色区分开；当前项已经有主题蓝底和打勾标识选中，
    // 外边框会和内部选中底色形成双层描边，因此选中态不再描边。
    val rowBorder = colorScheme.outline.copy(alpha = 0.5f)
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = rowBackground, cornerRadius = 14.dp)
            .then(
                if (isCurrent) {
                    Modifier
                } else {
                    Modifier.squircleBorder(width = 1.dp, color = rowBorder, cornerRadius = 14.dp)
                },
            )
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .squircleClip(cornerRadius = 10.dp)
                .clickable {
                    haptics.select()
                    onSelect()
                }
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = provider.name.ifBlank { fallbackName },
                style = MiuixTheme.textStyles.body1,
                color = rowContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(provider.format.labelRes()) + " · " +
                    stringResource(R.string.ai_provider_models_count, provider.models.size),
                style = MiuixTheme.textStyles.footnote1,
                color = if (isCurrent) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariantSummary
                },
            )
        }
        if (isCurrent) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.ai_provider_current_mark),
                tint = rowContent,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = stringResource(R.string.ai_provider_edit),
            style = MiuixTheme.textStyles.body2,
            color = if (isCurrent) colorScheme.onPrimaryContainer else colorScheme.primary,
            modifier = Modifier
                .squircleClip(cornerRadius = 8.dp)
                .clickable {
                    haptics.tap()
                    onEdit()
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
        IconButton(
            onClick = {
                haptics.tap()
                onDelete()
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.ai_provider_delete_title),
                tint = colorScheme.error,
            )
        }
    }
}
