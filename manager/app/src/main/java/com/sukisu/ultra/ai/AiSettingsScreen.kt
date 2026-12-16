package com.sukisu.ultra.ai

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ai.api.AiSettingsFocus
import com.sukisu.ultra.ai.api.AiSettingsTarget

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import com.sukisu.ultra.ui.util.awaitProgrammaticScroll
import com.sukisu.ultra.ui.util.syncAfterScrollOffset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.WarningCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map


import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** 模型目录缓存有效期：10 分钟内重复打开下拉不再请求接口。 */
private const val MODEL_CACHE_TTL_MS = 10 * 60 * 1000L

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun AiSettingsScreen(
    onBack: () -> Unit,
    miuix: Boolean = false,
    // 详情页已经是宿主导航的一层路由，打开动作交回宿主；设置页自己不做导航。
    onOpenMcpServerDetail: (String) -> Unit = {},
) {
    val model = rememberAiChatViewModel()
    // 只订阅配置：聊天在后台继续流式时 uiState 每 50ms 变一次，设置页整页跟着重组毫无意义。
    // 这里把 config 单独抽成一条去重的流，其余状态与设置页无关。
    val config by remember(model) {
        model.uiState.map { it.config }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = model.currentConfig())
    val context = LocalContext.current
    val localNetworkPermissionDenied = stringResource(R.string.ai_local_network_permission_denied)
    val scope = rememberCoroutineScope()
    var draft by remember(config) { mutableStateOf(config) }
    // 连接测试结果只对「被测试的那套参数」有效：地址/密钥/模型/格式一变就作废，
    // 让按钮回到初始的「测试连接」，避免切到模型 B 后仍显示模型 A 的 OK 结果。
    val testKey = remember(draft) { connectionTestKey(draft) }
    var testState by remember(testKey) { mutableStateOf(AiTestState()) }
    var fetchingModels by remember { mutableStateOf(false) }
    var pendingNetworkAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val networkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingNetworkAction?.invoke()
        } else {
            testState = AiTestState(
                message = localNetworkPermissionDenied,
                success = false,
            )
            Toast.makeText(context, localNetworkPermissionDenied, Toast.LENGTH_LONG).show()
        }
        pendingNetworkAction = null
    }
    val runWithLocalNetwork: (() -> Unit) -> Unit = { action ->
        if (AiLocalNetwork.needsPermission(context, draft)) {
            pendingNetworkAction = action
            networkPermissionLauncher.launch(AiLocalNetwork.PERMISSION)
        } else {
            action()
        }
    }

    fun advancedOptionsError(config: AiConfig = draft): Throwable? =
        if (config.advancedMode && config.advancedOptionsJson.isNotBlank()) {
            AiAdvancedOptions.parse(config.advancedOptionsJson).exceptionOrNull()
        } else {
            null
        }

    fun reportAdvancedOptionsError(error: Throwable) {
        Toast.makeText(
            context,
            context.getString(
                R.string.ai_advanced_options_invalid,
                error.message ?: error.javaClass.simpleName,
            ),
            Toast.LENGTH_LONG,
        ).show()
    }

    val fetchModels: (Boolean) -> Unit = fetch@ { force ->
        advancedOptionsError()?.let {
            reportAdvancedOptionsError(it)
            return@fetch
        }
        val resolvedDraft = draft.copy(
            endpoint = AiSettings.resolveEndpoint(draft),
            apiKey = AiSettings.resolveApiKey(draft),
            model = AiSettings.resolveModel(draft),
        )
        if (!fetchingModels) {
            // 模型目录有缓存：短时间重复点开下拉不重复打接口，手动刷新按钮传 force=true 绕过。
            val activeProvider = AiSettings.activeProvider(draft)
            // 旧配置迁移出来的模型只有 id（contextWindow=0 等全空），必须重新拉取补全。
            val onlyStubModels = activeProvider?.models?.isNotEmpty() == true &&
                activeProvider.models.all { model ->
                    model.contextWindow == 0 && model.maxOutput == 0 &&
                        !model.reasoningKnown && !model.imagesKnown && model.reasoningOptions.isEmpty()
                }
            val cacheFresh = activeProvider != null &&
                activeProvider.models.isNotEmpty() &&
                activeProvider.modelsFetchedAt > 0L &&
                !onlyStubModels &&
                System.currentTimeMillis() - activeProvider.modelsFetchedAt < MODEL_CACHE_TTL_MS
            if (!force && cacheFresh) return@fetch
            if (resolvedDraft.endpoint.isBlank()) {
                Toast.makeText(context, R.string.ai_address_required, Toast.LENGTH_SHORT).show()
            } else {
                runWithLocalNetwork {
                    fetchingModels = true
                    scope.launch {
                        try {
                            val models = AiApiClient.fetchModels(resolvedDraft)
                            if (models.isEmpty()) {
                                Toast.makeText(context, R.string.ai_no_models, Toast.LENGTH_SHORT).show()
                            } else {
                                // 拉到的目录直接写回当前供应商，主模型/生图/标题三个下拉框共用。
                                val provider = AiSettings.activeProvider(draft)
                                val enriched = ModelCatalog.enrich(
                                    models,
                                    provider?.id.orEmpty(),
                                    provider?.modelsDevProviderKey.orEmpty(),
                                    force = force,
                                )
                                val format = provider?.format ?: draft.format
                                val resolvedFormat = if (format == AiProviderFormat.AUTO) {
                                    AiProviderFormat.detect(AiSettings.resolveEndpoint(draft))
                                } else {
                                    format
                                }
                                val firstId = enriched.firstOrNull()?.id.orEmpty()
                                // 手填/自定义模型 id 即使不在新目录里也要保留，不能被第一个模型顶掉。
                                val previousId = provider?.modelId?.takeIf { it.isNotBlank() }
                                    ?: draft.currentModelId.takeIf { it.isNotBlank() }
                                    ?: draft.model.takeIf { it.isNotBlank() }
                                val updated = (provider ?: AiProvider(
                                    id = "p" + System.currentTimeMillis(),
                                    modelsDevProviderKey = AiSettings.inferModelsDevProviderKey(
                                        resolvedDraft.endpoint,
                                        draft.providers.firstOrNull()?.name.orEmpty(),
                                    ),
                                ))
                                    .copy(
                                        format = resolvedFormat,
                                        models = enriched,
                                        modelsFetchedAt = System.currentTimeMillis(),
                                        modelId = previousId ?: firstId,
                                    )
                                draft = draft.copy(
                                    providers = if (provider != null && draft.providers.any { it.id == provider.id }) {
                                        draft.providers.map { if (it.id == provider.id) updated else it }
                                    } else {
                                        listOf(updated)
                                    },
                                    currentProviderId = updated.id,
                                    currentModelId = updated.modelId,
                                )
                                model.updateConfig(draft)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Toast.makeText(
                                context,
                                error.message ?: context.getString(R.string.ai_fetch_models_failed),
                                Toast.LENGTH_LONG,
                            ).show()
                        } finally {
                            fetchingModels = false
                        }
                    }
                }
            }
        }
    }

    val testConnection: () -> Unit = test@{
        advancedOptionsError()?.let {
            reportAdvancedOptionsError(it)
            return@test
        }
        if (!testState.testing) {
            val resolvedDraft = draft.copy(
                endpoint = AiSettings.resolveEndpoint(draft),
                apiKey = AiSettings.resolveApiKey(draft),
                model = AiSettings.resolveModel(draft),
            )
            runWithLocalNetwork {
                testState = AiTestState(testing = true)
                scope.launch { testState = runAiConnectionTest(resolvedDraft) }
            }
        }
    }

    val updateDraft: (AiConfig) -> Unit = { updated ->
        draft = updated
        // Advanced JSON is expert input; keep the last valid stored config
        // while the editor text is invalid instead of persisting a broken one.
        if (advancedOptionsError(updated) == null) {
            model.updateConfig(updated)
        }
    }

    // 聊天页快捷条过来的落点：滚到对应分组并亮一下，别把用户丢在页面顶部。
    val focusTarget = remember { AiSettingsFocus.consume() }
    var focusHighlight by remember { mutableStateOf(focusTarget) }
    val cardAnchor = remember { BringIntoViewRequester() }
    val searchAnchor = remember { BringIntoViewRequester() }
    val readScopeAnchor = remember { BringIntoViewRequester() }
    val writeScopeAnchor = remember { BringIntoViewRequester() }
    val behaviorAnchor = remember { BringIntoViewRequester() }
    val mcpAnchor = remember { BringIntoViewRequester() }
    LaunchedEffect(focusTarget) {
        if (focusTarget == null) return@LaunchedEffect
        // 目标卡要先完成一次布局，滚过去才有落点。
        delay(80)
        when (focusTarget) {
            AiSettingsTarget.Model -> cardAnchor.bringIntoView()
            AiSettingsTarget.Search -> searchAnchor.bringIntoView()
            AiSettingsTarget.Mcp -> mcpAnchor.bringIntoView()
            AiSettingsTarget.ReadScope -> readScopeAnchor.bringIntoView()
            AiSettingsTarget.WriteScope -> writeScopeAnchor.bringIntoView()
            AiSettingsTarget.Behavior -> behaviorAnchor.bringIntoView()
        }
        // 亮 1.4 秒就撤，别一直描着边影响阅读。
        delay(1400)
        focusHighlight = null
    }

    if (miuix) {
        AiSettingsMiuix(
            draft = draft,
            onDraftChange = updateDraft,
            testState = testState,
            fetchingModels = fetchingModels,
            onTest = testConnection,
            onFetchModels = fetchModels,
            focusCard = Modifier.bringIntoViewRequester(cardAnchor),
            focusSearch = Modifier.bringIntoViewRequester(searchAnchor),
            focusReadScope = Modifier.bringIntoViewRequester(readScopeAnchor),
            focusWriteScope = Modifier.bringIntoViewRequester(writeScopeAnchor),
            focusBehavior = Modifier.bringIntoViewRequester(behaviorAnchor),
            focusMcp = Modifier.bringIntoViewRequester(mcpAnchor),
            highlight = focusHighlight,
            onOpenMcpServerDetail = onOpenMcpServerDetail,
            onBack = {
                advancedOptionsError()?.let { reportAdvancedOptionsError(it) }
                onBack()
            },
        )
    } else {
        AiSettingsMaterial(
            draft = draft,
            onDraftChange = updateDraft,
            testState = testState,
            fetchingModels = fetchingModels,
            onTest = testConnection,
            onFetchModels = fetchModels,
            focusCard = Modifier.bringIntoViewRequester(cardAnchor),
            focusSearch = Modifier.bringIntoViewRequester(searchAnchor),
            focusReadScope = Modifier.bringIntoViewRequester(readScopeAnchor),
            focusWriteScope = Modifier.bringIntoViewRequester(writeScopeAnchor),
            focusBehavior = Modifier.bringIntoViewRequester(behaviorAnchor),
            focusMcp = Modifier.bringIntoViewRequester(mcpAnchor),
            highlight = focusHighlight,
            onOpenMcpServerDetail = onOpenMcpServerDetail,
            onBack = {
                advancedOptionsError()?.let { reportAdvancedOptionsError(it) }
                onBack()
            },
        )
    }
}

@Composable
private fun AiSettingsMaterial(
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    testState: AiTestState,
    fetchingModels: Boolean,
    onTest: () -> Unit,
    onFetchModels: (Boolean) -> Unit,
    focusCard: Modifier = Modifier,
    focusSearch: Modifier = Modifier,
    focusReadScope: Modifier = Modifier,
    focusWriteScope: Modifier = Modifier,
    focusBehavior: Modifier = Modifier,
    focusMcp: Modifier = Modifier,
    highlight: AiSettingsTarget? = null,
    onOpenMcpServerDetail: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    AiExpressiveScaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            // 紧凑顶栏：设置页用固定顶栏即可；启用状态交给页面里的总开关，顶栏不再重复提示。
            TopAppBar(
                title = { Text(stringResource(R.string.ai_settings)) },
                navigationIcon = { AiTopBarBackButton(onClick = onBack) },
                colors = aiExpressiveTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
        ) {
            if (AiLocalNetwork.isSupported() && AiLocalNetwork.isLanEndpoint(draft)) {
                Text(
                    text = stringResource(R.string.ai_local_network_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            // 字段级必填直接用星号标在标签上，不再加顶部说明行。
            if (AiSettings.secureStoreUnavailable) AiSecureStoreWarningMaterial()
            AiConfigEditorMaterial(
                draft = draft,
                onDraftChange = onDraftChange,
                testState = testState,
                onTest = onTest,
                fetchingModels = fetchingModels,
                onFetchModels = onFetchModels,
                focusCard = focusCard,
                focusSearch = focusSearch,
                focusReadScope = focusReadScope,
                focusWriteScope = focusWriteScope,
                focusBehavior = focusBehavior,
                focusMcp = focusMcp,
                highlight = highlight,
                onOpenMcpServerDetail = onOpenMcpServerDetail,
            )
        }
    }
}

@Composable
private fun AiSettingsMiuix(
    draft: AiConfig,
    onDraftChange: (AiConfig) -> Unit,
    testState: AiTestState,
    fetchingModels: Boolean,
    onTest: () -> Unit,
    onFetchModels: (Boolean) -> Unit,
    focusCard: Modifier = Modifier,
    focusSearch: Modifier = Modifier,
    focusReadScope: Modifier = Modifier,
    focusWriteScope: Modifier = Modifier,
    focusBehavior: Modifier = Modifier,
    focusMcp: Modifier = Modifier,
    highlight: AiSettingsTarget? = null,
    onOpenMcpServerDetail: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    // 聊天页快捷条跳进来用的是 bringIntoView：它直接改滚动位置，不产生嵌套滚动增量，
    // 玻璃栏因此收不起来，大标题会一直压在跳上来的卡片上。等这次滚动落定后按真实偏移补一次。
    val pageScroll = rememberScrollState()
    LaunchedEffect(highlight) {
        if (highlight == null) return@LaunchedEffect
        // 先等 bringIntoView 把页面滚过去，落定后再按真实偏移对齐（它不走嵌套滚动，栏不会自己收）
        awaitProgrammaticScroll { pageScroll.isScrollInProgress }
        scroll.syncAfterScrollOffset(pageScroll)
    }
    val haptics = rememberAiHaptics()
    // 玻璃顶栏的采样源：把页面内容录进 backdrop，玻璃栏自己在记录范围之外，
    // 内容滚到栏下方时会被实时模糊，而不是糊着一层纯色。
    val backdrop = rememberLayerBackdrop()
    // 玻璃渲染门控：模糊总开关与设备 RenderEffect/RuntimeShader 能力都满足时才启用。
    val barBlurEnabled = isAiGlassEffectAvailable()
    // 玻璃顶栏只在「悬浮玻璃」档、且「渐进式背景模糊」打开时启用；
    // 官方玻璃带本身就是渐进模糊，开关关掉就退回不透明栏。
    val glassTopBar = LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass &&
        barBlurEnabled &&
        LocalAiProgressiveBlur.current
    // 顶栏按钮底板跟 app 的设置项一致：未滚动时隐藏，随大标题折叠淡入；图标本身始终可见。
    val glassButtonAlpha = if (!LocalAiTopBarPillFade.current) {
        1f
    } else {
        (scroll.state.collapsedFraction * 3f).coerceIn(0f, 1f)
    }
    // 悬浮档用 app 注入的胶囊悬浮栏；没注入（例如独立预览 ai 模块）时退回原来的 miuix 顶栏。
    // 「悬浮玻璃」档在渐进模糊关闭时也走这条：app 首页此时渲染的正是旧的胶囊悬浮栏，
    // 助手设置页要跟它保持一致，而不是掉回标准大标题栏。
    val floatingTopBar = LocalAiFloatingTopBar.current?.takeIf {
        LocalAiTopBarMode.current == AiTopBarMode.Floating ||
            (LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass && !glassTopBar)
    }
    // 这两档的栏都浮在内容上：内容要录进 backdrop，并靠滚动内容里的占位滑到栏下面。
    val floatingPageTopBar = glassTopBar || floatingTopBar != null
    // 同一个采样源登记给 ai 弹窗，助手设置里的对话框才能跟着玻璃化。
    // 只有内容真的挂上 layerBackdrop（悬浮/悬浮玻璃顶栏档）时才登记：标准档的页面内容不录制，
    // 登记一个没接上录制器的层会让登记表栈顶指向一份永远为空的采样源。
    AiPageBackdropRegistration(if (barBlurEnabled && floatingPageTopBar) backdrop else null)
    // 玻璃档的图标统一用 GlassIconButton，与应用设置页的玻璃顶栏一致。
    AiAppScaffold(
        containerColor = colorScheme.surface,
        topBar = {
            if (glassTopBar) {
                GlassTopAppBar(
                    title = stringResource(R.string.ai_settings),
                    // 与应用设置页一致：玻璃档保留大标题，随滚动折叠收起，而不是聊天页那种固定小标题。
                    expandable = true,
                    progressiveBlur = true,
                    backdrop = backdrop,
                    scrollBehavior = scroll,
                    navigationIcon = {
                        val glassBack: @Composable () -> Unit = {
                            GlassIconButton(
                                surfaceAlpha = glassButtonAlpha,
                                onClick = {
                                    haptics.tap()
                                    onBack()
                                },
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                    contentDescription = null,
                                    tint = colorScheme.onBackground,
                                )
                            }
                        }
                        glassBack()
                    },
                )
            } else if (floatingTopBar != null) {
                floatingTopBar(
                    stringResource(R.string.ai_settings),
                    // 总开关关掉时传 null，让胶囊栏退回实底而不是“透明但没糊”。
                    backdrop.takeIf { barBlurEnabled },
                    scroll,
                    {
                        IconButton(onClick = {
                            haptics.tap()
                            onBack()
                        }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    { },
                )
            } else {
                MiuixTopAppBar(
                    title = stringResource(R.string.ai_settings),
                    color = colorScheme.surface,
                    scrollBehavior = scroll,
                    navigationIcon = {
                        IconButton(onClick = {
                            haptics.tap()
                            onBack()
                        }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                )
            }
        },
        popupHost = { },
    ) { padding ->
        Box(modifier = if (floatingPageTopBar) Modifier.layerBackdrop(backdrop) else Modifier) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.surface)
                    .then(if (floatingPageTopBar) Modifier else Modifier.padding(padding))
                    .nestedScroll(scroll.nestedScrollConnection)
                    .verticalScroll(pageScroll)
                    .imePadding()
                    // 对齐应用设置页：页面左右留 12dp，卡片自己再给 16dp 内边距。
                    .padding(horizontal = 12.dp, vertical = if (floatingPageTopBar) 0.dp else 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 玻璃档把顶栏高度做成滚动内容里的占位，内容才能滑到玻璃栏下面；其它档沿用 Scaffold 边距。
                if (floatingPageTopBar) Spacer(modifier = Modifier.height(padding.calculateTopPadding() + 8.dp))
                if (AiLocalNetwork.isSupported() && AiLocalNetwork.isLanEndpoint(draft)) {
                    MiuixText(
                        text = stringResource(R.string.ai_local_network_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                // 编辑器自己按分组输出卡片，这里不要再套一层，否则卡片叠卡片看不出分组。
                // 字段级必填直接用星号标在标签上，不再加顶部说明行。
                if (AiSettings.secureStoreUnavailable) AiSecureStoreWarningMiuix()
                AiConfigEditorMiuix(
                    draft = draft,
                    onDraftChange = onDraftChange,
                    testState = testState,
                    onTest = onTest,
                    fetchingModels = fetchingModels,
                    onFetchModels = onFetchModels,
                    focusCard = focusCard,
                    focusReadScope = focusReadScope,
                    focusWriteScope = focusWriteScope,
                    focusBehavior = focusBehavior,
                    highlight = highlight,
                    beforeSystemPrompt = {
                        AiSettingsSectionMiuix(
                            title = stringResource(R.string.ai_search_section),
                            subtitle = stringResource(R.string.ai_search_section_summary),
                            modifier = focusSearch,
                            highlighted = highlight == AiSettingsTarget.Search,
                        ) {
                            AiSearchSettingsSectionMiuix()
                        }
                        AiSettingsSectionMiuix(
                            title = stringResource(R.string.ai_mcp_section),
                            modifier = focusMcp,
                            highlighted = highlight == AiSettingsTarget.Mcp,
                        ) {
                            AiMcpSettingsSectionMiuix(onOpenDetail = onOpenMcpServerDetail)
                        }
                    },
                )
                if (glassTopBar) Spacer(modifier = Modifier.height(padding.calculateBottomPadding() + 8.dp))
            }
        }
    }
}

@Composable
private fun AiModelListDialogMiuix(
    models: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    OverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = true,
        title = stringResource(R.string.ai_select_model),
        onDismissRequest = onDismiss,
        content = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(models) { model ->
                    top.yukonga.miuix.kmp.basic.TextButton(
                        text = model,
                        onClick = {
                            haptics.tap()
                            onSelect(model)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            top.yukonga.miuix.kmp.basic.TextButton(
                text = stringResource(android.R.string.cancel),
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

/**
 * 「密钥没存上」的提示（Material）。
 *
 * Keystore 不可用时 [AiSettings.save] 会硬失败、不退回明文，页面却看起来保存成功；
 * 这个横幅把真实结果说出来，提示用户换设备/修好安全存储后再填密钥。
 * 读的是运行时标记而不是 Compose state：保存后 draft 会更新并触发重组，重组时再读一次即可。
 */
@Composable
private fun AiSecureStoreWarningMaterial() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Text(
            text = stringResource(R.string.ai_secure_store_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** 「密钥没存上」的提示（Miuix）：同一句文案，胶囊配色跟皮肤走。 */
@Composable
private fun AiSecureStoreWarningMiuix() {
    WarningCard(message = stringResource(R.string.ai_secure_store_unavailable))
}
