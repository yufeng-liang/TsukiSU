package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility

import android.widget.Toast
import com.sukisu.ultra.ai.local.LocalMcpServer
import com.sukisu.ultra.ai.local.ui.CoolapkAuthCardMiuix
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableColumn
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip

import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * Miuix 设置页的分组卡片。
 *
 * Material 侧的 [SettingsSection] 用 Material3 Card 承载分组；Miuix 侧不能复用，
 * 否则卡片底色与文字配色都拿不到 Miuix 主题，整段会发灰。这里用 [AiAppCard] 加同构的标题区。
 */
@Composable
internal fun AiSettingsCardMiuix(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 对齐应用设置页：卡片左右 16dp、上下 12dp 内边距，行与行 10dp。之前用卡片默认内边距，
    // 文字几乎贴着卡片边框。
    // highlighted：从聊天页快捷条跳进来时给目标卡描一圈边，滚到位也认得出是哪一组。
    AiAppCard(
        modifier = modifier
            .aiFocusRing(highlighted, RoundedCornerShape(16.dp), colorScheme.primary)
            .fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun AiSettingsSectionMiuix(
    title: String? = null,
    subtitle: String? = null,
    contentSpacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    AiSettingsCardMiuix(modifier = modifier, highlighted = highlighted) {
        if (title != null) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
            )
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(contentSpacing), content = content)
    }
}

/**
 * Miuix 设置页的「联网搜索」分组。
 *
 * 数据与交互与 Material 版 [AiSearchSettingsSection] 完全一致，只把控件换成 Miuix：
 * Material3 的 Switch / Text 在 Miuix 外壳里拿不到主题配色，整段会变成半透明的灰。
 */
@Composable
internal fun AiSearchSettingsSectionMiuix(modifier: Modifier = Modifier) {
    // 配置里带着加密的 API Key，解密要走 Android Keystore；放到 IO 上读，别压转场首帧。
    var config by remember { mutableStateOf(AiSearchConfig()) }
    LaunchedEffect(Unit) {
        config = withContext(Dispatchers.IO) { AiSearchSettings.load() }
    }
    // 同一时刻只允许一个测试请求在跑；null 表示空闲。
    var testing by remember { mutableStateOf<AiSearchProvider?>(null) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    val testResults = remember { mutableStateMapOf<AiSearchProvider, AiSearchTestResult>() }
    var testQuery by remember { mutableStateOf("") }
    var detailProvider by remember { mutableStateOf<AiSearchProvider?>(null) }
    val scope = rememberCoroutineScope()

    // 离开设置页就取消未完成的测试，避免回调写进已经销毁的组合。
    DisposableEffect(Unit) {
        onDispose {
            testJob?.cancel()
            testJob = null
        }
    }

    /** 先更新内存状态再落盘，保证开关立即响应。 */
    fun persist(next: AiSearchConfig) {
        config = next
        AiSearchSettings.save(next)
    }

    /** 发起一次真实搜索测试：消耗一次调用，结果在弹窗里展示。 */
    fun runTest(provider: AiSearchProvider, query: String) {
        if (testing != null) return
        testing = provider
        testResults.remove(provider)
        testJob = scope.launch {
            try {
                val result = try {
                    AiWebSearch.test(provider, config.keyOf(provider), query)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    AiSearchTestResult.Failure(provider, error.message ?: error.javaClass.simpleName)
                }
                testResults[provider] = result
            } finally {
                // 协程被取消（离开页面 / 任务中止）也要复位 testing，避免按钮卡在测试态。
                testing = null
            }
        }
    }

    val order = config.uiOrder()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ① 总开关：关掉后下面的服务行全部禁用（内容仍可见，方便先填 Key 再打开）。
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.ai_search_enable),
                    style = MiuixTheme.textStyles.body1,
                )
                Text(
                    text = stringResource(R.string.ai_search_enable_desc),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            Switch(
                checked = config.searchEnabled,
                onCheckedChange = { persist(config.copy(searchEnabled = it)) },
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            thickness = 0.5.dp,
            color = colorScheme.outline.copy(alpha = 0.5f),
        )

        // ② 四家搜索服务：列表只留名称与开关，更多设置进二级弹窗。
        // 拖拽排序交给 reorderable 库（项目已有该依赖），拖动时行会跟着手指走，其余行自动让位。
        ReorderableColumn(
            list = order,
            // 总闸关闭时整组压暗：视觉上明确“这些服务现在不参与搜索”，但开关仍可点（点开关会自动打开总闸）。
            modifier = Modifier.alpha(if (config.searchEnabled) 1f else 0.55f),
            // 库把位移回调叫 onSettle：from/to 是交换前后的下标，直接落盘即可。
            // 排序规则走共享层 reorderSearchProviders，与 Material 侧同一套口径，不在本侧另写一份。
            onSettle = { from, to -> persist(reorderSearchProviders(config, from, to)) },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { _, provider, isDragging ->
            ReorderableItem(Modifier.fillMaxWidth()) {
            SearchProviderRowMiuix(
                provider = provider,
                checked = config.isEnabled(provider),
                sectionEnabled = config.searchEnabled,
                keyMissing = provider.requiresKey && config.keyOf(provider).isBlank(),
                firecrawlNoKeyWarning = provider == AiSearchProvider.FIRECRAWL && config.keyOf(provider).isBlank(),
                dragging = isDragging,
                // 排序只是配置，与总闸是否打开无关，永远可拖。
                handleModifier = Modifier.draggableHandle(),
                onOpen = { detailProvider = provider },
                // 三态开关（关最后一家 → 关总闸；总闸关着点开某家 → 顺手开总闸）走共享层 toggleSearchProvider。
                onToggle = { enabled -> persist(toggleSearchProvider(config, provider, enabled)) },
            )
            }
        }

        // ③ 空链或缺 Key 都要明说：否则用户会以为搜索在工作，其实一次请求都不会发出。
        if (config.enabled.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_search_none_enabled),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            val missingKeys = config.enabled.count { it.requiresKey && config.keyOf(it).isBlank() }
            if (missingKeys > 0) {
                Text(
                    text = stringResource(R.string.ai_search_missing_key_summary, missingKeys),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }

    var lastDetailProvider by remember { mutableStateOf(detailProvider) }
    if (detailProvider != null) lastDetailProvider = detailProvider
    lastDetailProvider?.let { provider ->
        SearchProviderDetailDialogMiuix(
            show = detailProvider != null,
            provider = provider,
            config = config,
            testing = testing,
            result = testResults[provider],
            testQuery = testQuery,
            onQueryChange = { testQuery = it },
            onKeyChange = { value ->
                persist(config.copy(keys = config.keys + (provider.name to value)))
            },
            onTest = { runTest(provider, testQuery) },
            onDismiss = { detailProvider = null },
        )
    }
}

/** 单个搜索服务行（Miuix）：[拖柄][服务名称][启用开关]，整行可点进二级弹窗。 */
@Composable
private fun SearchProviderRowMiuix(
    provider: AiSearchProvider,
    checked: Boolean,
    sectionEnabled: Boolean,
    keyMissing: Boolean,
    firecrawlNoKeyWarning: Boolean,
    dragging: Boolean,
    handleModifier: Modifier,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val nameColor = if (sectionEnabled) colorScheme.onSurface else colorScheme.onSurfaceVariantSummary
    val haptics = rememberAiHaptics()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = {
                haptics.tap()
                onOpen()
            })
            .squircleBackground(
                color = if (dragging) colorScheme.surfaceContainerHigh else Color.Transparent,
                cornerRadius = 12.dp,
            )
            .padding(horizontal = 2.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.size(DragHandleTouchSize).then(handleModifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = stringResource(R.string.ai_search_drag_handle),
                tint = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerTitle(provider),
                style = MiuixTheme.textStyles.body1,
                color = nameColor,
            )
            // 必填 Key 的服务在没填 Key 时明确标出来，否则“已启用却永远搜不到”无从解释。
            if (keyMissing) {
                Text(
                    text = stringResource(R.string.ai_search_missing_key),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                )
            }
            if (firecrawlNoKeyWarning) {
                Text(
                    text = stringResource(R.string.ai_search_firecrawl_no_key_warning),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggle(it) },
        )
    }
}

/** 单个搜索服务的二级设置弹窗（Miuix）：说明、API Key、申请入口、测试与最近一次结果。 */
@Composable
private fun SearchProviderDetailDialogMiuix(
    show: Boolean = true,
    provider: AiSearchProvider,
    config: AiSearchConfig,
    testing: AiSearchProvider?,
    result: AiSearchTestResult?,
    testQuery: String,
    onQueryChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onTest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val keyUrl = keyUrlOf(provider)
    val isTesting = testing == provider
    val haptics = rememberAiHaptics()
    // Key 输入只改本地草稿，停止输入 500ms 后才落盘，避免每敲一个字符都写 SharedPreferences。
    var draftKey by remember(provider) { mutableStateOf(config.keyOf(provider)) }
    LaunchedEffect(show, provider) {
        if (show) draftKey = config.keyOf(provider)
    }
    LaunchedEffect(draftKey) {
        if (show && draftKey != config.keyOf(provider)) {
            delay(500)
            onKeyChange(draftKey)
        }
    }

    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = providerTitle(provider),
        onDismissRequest = {
            // 关闭弹窗时把尚未到 debounce 的输入补一次落盘，避免丢字。
            if (draftKey != config.keyOf(provider)) onKeyChange(draftKey)
            onDismiss()
        },
        content = { onDismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = providerDescription(provider),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = draftKey,
                    onValueChange = { draftKey = it },
                    // 免 Key 也能用的服务，占位词直接标“可选”，省得用户以为必须去申请。
                    label = stringResource(R.string.ai_search_api_key) +
                        if (provider.requiresKey) {
                            stringResource(R.string.ai_field_required)
                        } else {
                            stringResource(R.string.ai_field_optional)
                        },
                    useLabelAsPlaceholder = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth(),
                )
                // 免 Key 服务可选提示：与 Material 侧 supportingText 同文案，匿名访问额度更低。
                if (provider == AiSearchProvider.ANYSEARCH || provider == AiSearchProvider.FIRECRAWL) {
                    Text(
                        text = stringResource(R.string.ai_search_key_optional),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (keyUrl != null) {
                    // 走浏览器领 Key；填完回来接着写，不打断弹窗。这里只做文字链，不要块状按钮抢主次。
                    Text(
                        text = stringResource(R.string.ai_search_get_key),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                        modifier = Modifier
                            .squircleClip(cornerRadius = 8.dp)
                            .clickable {
                                haptics.tap()
                                uriHandler.openUri(keyUrl)
                            }
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.ai_search_test_query),
                    style = MiuixTheme.textStyles.footnote1,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiGlassTextFieldOrFallback(
                        glass = true,
                        value = testQuery,
                        onValueChange = onQueryChange,
                        label = stringResource(R.string.ai_search_test_query_hint),
                        useLabelAsPlaceholder = true,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = {
                        haptics.tap()
                        onTest()
                    }) {
                        if (isTesting) {
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    size = 16.dp,
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.ai_search_test_run),
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                when (result) {
                    is AiSearchTestResult.Success -> {
                        if (result.count == 0) {
                            Text(
                                text = stringResource(R.string.ai_search_test_no_result),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.ai_search_test_success,
                                    result.latencyMs,
                                    result.count,
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.primary,
                            )
                            // 只展示前三条，弹窗里能确认真实返回即可。
                            result.results.take(3).forEach { item ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.title,
                                        style = MiuixTheme.textStyles.footnote1,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = item.url,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    is AiSearchTestResult.Failure -> {
                        Text(
                            text = stringResource(
                                R.string.ai_search_test_failure,
                                result.message,
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                        )
                    }

                    null -> Unit
                }
                Text(
                    text = stringResource(R.string.ai_search_test_cost),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = stringResource(R.string.ai_search_connectivity_only),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            TextButton(
                text = stringResource(R.string.ai_provider_save),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        },
    )
}

/**
 * Miuix 设置页的「MCP 服务器」分组：列表 + 新增 + 详情。
 *
 * 与 Material 版 [AiMcpSettingsSection] 同数据同行为，控件换成 Miuix；
 * 请求头在两个弹窗里都用「一行一条 Key: Value」的文本框，比逐行增删输入框更适合窄屏。
 */
@Composable
internal fun AiMcpSettingsSectionMiuix(
    modifier: Modifier = Modifier,
    // 详情页已经是宿主导航的一层路由，这里只把「要打开哪个服务器」抛回给宿主。
    onOpenDetail: (String) -> Unit = {},
) {
    // 首帧先给空列表：读 prefs + Keystore 解密都要 IO，别让它在主线程上等。
    var servers by remember { mutableStateOf(emptyList<AiMcpServer>()) }
    LaunchedEffect(Unit) {
        // 内置服务注册失败不该让整段崩掉：同 Material 皮肤一样吞掉异常，列表照常读
        withContext(Dispatchers.IO) { runCatching { LocalMcpServer.ensureRegistered() } }
        servers = withContext(Dispatchers.IO) { AiMcpSettings.list() }
    }
    // 列表数据见下方声明：先注册内置服务再读，首次进设置页就能看到它。
    var showAddServer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberAiHaptics()

    fun refresh() {
        // 读配置要过 Keystore 解密，交给 IO；数据回来再切回主线程写 state
        scope.launch { servers = withContext(Dispatchers.IO) { AiMcpSettings.list() } }
    }

    // 详情页是独立路由，pop 回来这一段不会重建：删服务器、刷新工具后靠订阅把列表同步过来。
    DisposableEffect(Unit) {
        val unsubscribe = AiMcpSettings.observe { scope.launch { refresh() } }
        onDispose { unsubscribe() }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (servers.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_mcp_empty),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            servers.forEachIndexed { index, server ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        thickness = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = 0.5f),
                    )
                }
                McpServerRowMiuix(
                    server = server,
                    onToggle = { checked ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AiMcpSettings.update(server.copy(enabled = checked))
                            }
                            refresh()
                        }
                    },
                    onOpen = { onOpenDetail(server.id) },
                )
            }
        }
        TextButton(
            text = stringResource(R.string.ai_mcp_add),
            onClick = {
                haptics.tap()
                showAddServer = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
        // 酷安登录态：内置本地 MCP 服务调接口要用，放在 MCP 分组末尾当子块（不另起卡片）。
        CoolapkAuthCardMiuix()
    }

    run {
        McpAddServerFlowMiuix(
            show = showAddServer,
            onDismiss = { showAddServer = false },
            onSave = { server ->
                showAddServer = false
                scope.launch {
                    withContext(Dispatchers.IO) { AiMcpSettings.add(server) }
                    refresh()
                    // 刚加完就把工具清单拉一遍，点进详情页时不用再等一次网络。
                    refreshMcpTools(server)
                }
            },
        )
    }
}

/** 服务器列表行（Miuix）：整行可点进详情，右侧开关直接控制启用。 */
@Composable
private fun McpServerRowMiuix(
    server: AiMcpServer,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = {
                haptics.tap()
                onOpen()
            })
            .padding(horizontal = 2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = server.name,
                    style = MiuixTheme.textStyles.body1,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (server.id == LocalMcpServer.BUILTIN_SERVER_ID) {
                    McpBuiltinBadgeMiuix()
                }
                if (!server.enabled) {
                    Text(
                        text = stringResource(R.string.ai_mcp_disabled_tag),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            // 地址独占一行并允许换行，长路径不会在主机名之后被切断。
            Text(
                text = server.url,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (server.tools.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.ai_mcp_tool_count, server.tools.size),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Switch(checked = server.enabled, onCheckedChange = onToggle)
        // 右箭头提示这一行能进详情页。
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 认证方式选择 + 密钥输入；「自定义」时退回整段请求头文本。 */
@Composable
internal fun McpAuthFieldsMiuix(
    mode: McpAuthMode,
    onModeChange: (McpAuthMode) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    extraHeaders: String,
    onExtraHeadersChange: (String) -> Unit,
    glass: Boolean = false,
) {
    var showKey by remember { mutableStateOf(false) }
    var showExtra by remember { mutableStateOf(extraHeaders.isNotBlank()) }
    val haptics = rememberAiHaptics()

    Text(
        // 有的 MCP 服务器不校验凭据，认证方式和密钥都不标必填。
        text = stringResource(R.string.ai_mcp_auth),
        style = MiuixTheme.textStyles.footnote1,
    )
    // 与设置页「推理强度」同一套胶囊选择器：整条轨道 + 会滑到选中项的指示块。
    AiChoiceCapsule(
        options = McpAuthMode.entries.map { candidate ->
            AiCapsuleOption(candidate, stringResource(candidate.labelRes()))
        },
        selected = mode,
        onSelect = onModeChange,
        trackColor = colorScheme.surfaceContainerHighest,
        selectedIndicatorColor = colorScheme.primary,
    ) { option, isSelected ->
        Text(
            text = option.label,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (mode == McpAuthMode.Custom) {
        AiGlassTextFieldOrFallback(
            glass = glass,
            value = extraHeaders,
            onValueChange = onExtraHeadersChange,
            label = stringResource(R.string.ai_mcp_headers) + stringResource(R.string.ai_field_optional),
            useLabelAsPlaceholder = true,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        AiGlassTextFieldOrFallback(
            glass = glass,
            value = apiKey,
            onValueChange = onApiKeyChange,
            label = stringResource(R.string.ai_mcp_key),
            useLabelAsPlaceholder = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { haptics.tap(); showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (showKey) R.string.ai_hide_key else R.string.ai_show_key,
                        ),
                        tint = colorScheme.onSurfaceVariantActions,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!showExtra) {
            // 次要入口用轻量文字，别做成和「保存」同尺寸的块状按钮。
            Text(
                text = "+ " + stringResource(R.string.ai_mcp_extra_headers),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
                modifier = Modifier
                    .squircleClip(cornerRadius = 8.dp)
                    .clickable {
                        haptics.tap()
                        showExtra = true
                    }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
            )
        }
        RevealAnimatedVisibility(visible = showExtra) {
            AiGlassTextFieldOrFallback(
                glass = glass,
                value = extraHeaders,
                onValueChange = onExtraHeadersChange,
                label = stringResource(R.string.ai_mcp_extra_headers),
                useLabelAsPlaceholder = true,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    Text(
        text = stringResource(mode.keyHintRes()),
        style = MiuixTheme.textStyles.footnote1,
        color = colorScheme.onSurfaceVariantSummary,
    )
}

/** 导入弹窗（Miuix）：粘贴 MCP 配置 JSON，解析成功后回填表单或直接落库。 */
@Composable
private fun McpImportDialogMiuix(
    show: Boolean = true,
    text: String,
    failed: Boolean,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: ((() -> Unit) -> Unit) -> Unit,
) {
    val haptics = rememberAiHaptics()
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_mcp_import_title),
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 占位符是 7 行的示例 JSON（和用户贴的配置同形），初始高度就得容下它，
                // 否则空态下会裁掉几行；输入变长再长到 12 行，超出交给外层滚动。
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = text,
                    onValueChange = onTextChange,
                    label = stringResource(R.string.ai_mcp_import_placeholder),
                    useLabelAsPlaceholder = true,
                    minLines = 7,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(
                        if (failed) R.string.ai_mcp_import_invalid else R.string.ai_mcp_import_hint,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (failed) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.ai_mcp_cancel),
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.ai_mcp_import_confirm),
                    onClick = {
                        haptics.tap()
                        onConfirm(dismissAfter)
                    },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}

/** 添加服务器先选入口：粘贴 JSON 导入，或者手动填表单。 */
@Composable
private fun McpAddChoiceDialogMiuix(
    show: Boolean = true,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onForm: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(),
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_mcp_add_choose_title),
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                McpAddChoiceRowMiuix(
                    icon = R.drawable.ai_ic_plus_file,
                    title = stringResource(R.string.ai_mcp_add_import),
                    subtitle = stringResource(R.string.ai_mcp_add_import_desc),
                    onClick = { dismissAfter { onImport() } },
                )
                McpAddChoiceRowMiuix(
                    icon = R.drawable.ai_ic_mcp_manual,
                    title = stringResource(R.string.ai_mcp_add_form),
                    subtitle = stringResource(R.string.ai_mcp_add_form_desc),
                    onClick = { dismissAfter { onForm() } },
                )
            }
            // 约定底部「取消」：不选入口直接关掉向导，走 onDismiss。
            TextButton(
                text = stringResource(R.string.ai_mcp_cancel),
                onClick = {
                    haptics.tap()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        },
    )
}

/** 一个可点整行的入口：标题 + 一行说明，两行并排看比两个按钮更清楚。 */
@Composable
private fun McpAddChoiceRowMiuix(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    val haptics = rememberAiHaptics()
    val colorScheme = MiuixTheme.colorScheme
    AiPlusCard(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = CardDefaults.defaultColors(color = colorScheme.surface),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        onClick = {
            haptics.tap()
            onClick()
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MiuixTheme.textStyles.body1, color = colorScheme.onSurface)
                Text(text = subtitle, style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}

/**
 * 「添加服务器」向导：先选入口，再进粘贴导入或手动表单。
 *
 * 导入只命中一台服务器时回到表单并预填，用户还能改名、补密钥；命中多台直接落库。
 */
// 跳过条数要到点击时才拿到，Toast 只活 2 秒；配置变化导致这一句话落后可忽略。
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
@Composable
private fun McpAddServerFlowMiuix(
    show: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (AiMcpServer) -> Unit,
) {
    var mode by remember { mutableStateOf(McpAddServerMode.Choose) }
    var prefill by remember { mutableStateOf<AiMcpServer?>(null) }
    var importText by remember { mutableStateOf("") }
    var importFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(show) {
        if (show) {
            mode = McpAddServerMode.Choose
            prefill = null
            importText = ""
            importFailed = false
        }
    }

    McpAddChoiceDialogMiuix(
        show = show && mode == McpAddServerMode.Choose,
        onDismiss = onDismiss,
        onImport = { mode = McpAddServerMode.Import },
        onForm = {
            prefill = null
            mode = McpAddServerMode.Form
        },
    )

    McpImportDialogMiuix(
        show = show && mode == McpAddServerMode.Import,
        text = importText,
        failed = importFailed,
        onTextChange = { importText = it; importFailed = false },
        onDismiss = { mode = McpAddServerMode.Choose },
        onConfirm = { dismissAfter ->
            val imported = importMcpServers(importText)
            if (imported == null) {
                importFailed = true
            } else {
                if (imported.skipped.isNotEmpty()) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.ai_mcp_import_skipped, imported.skipped.size),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                if (imported.servers.size == 1) {
                    dismissAfter {
                        importText = ""
                        importFailed = false
                        prefill = imported.servers.first()
                        mode = McpAddServerMode.Form
                    }
                } else {
                    dismissAfter {
                        imported.servers.forEach(onSave)
                        onDismiss()
                    }
                }
            }
        },
    )

    McpServerAddDialogMiuix(
        show = show && mode == McpAddServerMode.Form,
        prefill = prefill,
        onDismiss = onDismiss,
        onSave = onSave,
    )
}

/** 新增 MCP 服务器（Miuix）：名称 → 地址 → 认证方式/密钥 → 保存。[prefill] 来自 JSON 导入。 */
@Composable
private fun McpServerAddDialogMiuix(
    show: Boolean = true,
    prefill: AiMcpServer?,
    onDismiss: () -> Unit,
    onSave: (AiMcpServer) -> Unit,
) {
    val prefilledAuth = remember(prefill) { prefill?.headers?.let { detectMcpAuth(it) } }
    var name by remember { mutableStateOf(prefill?.name.orEmpty()) }
    var url by remember { mutableStateOf(prefill?.url.orEmpty()) }
    var authMode by remember { mutableStateOf(prefilledAuth?.mode ?: McpAuthMode.Bearer) }
    var apiKey by remember { mutableStateOf(prefilledAuth?.key.orEmpty()) }
    var extraHeaders by remember { mutableStateOf(prefilledAuth?.extraHeaders.orEmpty()) }
    var enabled by remember { mutableStateOf(true) }
    val haptics = rememberAiHaptics()

    val urlValid = url.isBlank() || isValidMcpUrl(url)

    LaunchedEffect(show, prefill) {
        if (show) {
            val auth = prefill?.headers?.let { detectMcpAuth(it) }
            name = prefill?.name.orEmpty()
            url = prefill?.url.orEmpty()
            authMode = auth?.mode ?: McpAuthMode.Bearer
            apiKey = auth?.key.orEmpty()
            extraHeaders = auth?.extraHeaders.orEmpty()
            enabled = true
        }
    }

    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_mcp_add),
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ai_mcp_enabled),
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required),
                    useLabelAsPlaceholder = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth(),
                )
                AiGlassTextFieldOrFallback(
                    glass = true,
                    value = url,
                    onValueChange = { url = it },
                    label = stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required),
                    useLabelAsPlaceholder = true,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!urlValid) {
                    Text(
                        text = stringResource(R.string.ai_mcp_url_invalid),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.error,
                    )
                }
                McpAuthFieldsMiuix(
                    mode = authMode,
                    onModeChange = { authMode = it },
                    apiKey = apiKey,
                    onApiKeyChange = { apiKey = it },
                    extraHeaders = extraHeaders,
                    onExtraHeadersChange = { extraHeaders = it },
                    glass = true,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.ai_mcp_cancel),
                    onClick = {
                        haptics.tap()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.ai_mcp_save),
                    onClick = {
                        haptics.tap()
                        dismissAfter {
                            onSave(
                                AiMcpServer(
                                    id = "mcp_" + System.currentTimeMillis(),
                                    name = name.trim(),
                                    url = url.trim(),
                                    enabled = enabled,
                                    headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
                                ),
                            )
                        }
                    },
                    enabled = name.isNotBlank() && isValidMcpUrl(url),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}
