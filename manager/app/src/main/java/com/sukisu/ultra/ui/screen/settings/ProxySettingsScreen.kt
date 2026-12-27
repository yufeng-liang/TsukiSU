package com.sukisu.ultra.ui.screen.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.proxy.DIRECT_ID
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyHealth
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import com.sukisu.ultra.ui.component.miuix.TopAppBar


import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.sukisu.ultra.ui.util.stableSafeDrawing

/**
 * 「GitHub 下载加速」子页：从设置页的一行入口点进来。
 *
 * 设置页不再铺开模式选择 + 每条代理 + 测速按钮那一大块，只留一行入口；
 * 交互细节（模式三选一、指定代理、测速）全部收在这里。
 *
 * 这里按 [LocalUiMode] 分派两套实现：Miuix 主题下必须用 Miuix 组件，
 * 否则从 Miuix 设置页点进来会突然变成 Material 观感。
 */
@Composable
internal fun ProxySettingsScreen(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    onBack: () -> Unit,
) {
    // 进入页面自动测一次；ViewModel 内部有 3 分钟缓存，短时间重复进入不会重复请求。
    LaunchedEffect(Unit) {
        actions.onEnsureProxyTested()
    }
    when (LocalUiMode.current) {
        UiMode.Miuix -> ProxySettingsScreenMiuix(uiState = uiState, actions = actions, onBack = onBack)
        UiMode.Material -> ProxySettingsScreenMaterial(uiState = uiState, actions = actions, onBack = onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProxySettingsScreenMaterial(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    onBack: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_proxy_title)) },
                navigationIcon = {
                    TopBarBackButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onBack()
                    })
                },
                colors = expressiveTopAppBarColors(),
                windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState()),
        ) {
            ProxySettingsContentMaterial(uiState = uiState, actions = actions)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * 模式胶囊 + 该模式的说明 + 通道列表 + 测速（Material 版）。
 *
 * 列表里的勾代表「现在真正会用来下载的那条通道」：
 * 官方直连勾 github.com，自动选优勾这轮测速最快的一条，指定代理勾用户选中的那条。
 */
@Composable
private fun ProxySettingsContentMaterial(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
) {
    val haptic = LocalHapticFeedback.current
    val proxyMode = ProxyMode.from(uiState.proxyMode)
    val proxyPinned = proxyMode == ProxyMode.PINNED
    val testing = uiState.proxyTesting
    val proxyHealthById = uiState.proxyHealth.associateBy { it.id }
    val proxyRows = buildProxyListRows(uiState.proxyEntries, proxyHealthById)
    // 存下来的 id 可能已经不在列表里（下发源下线或改了 id）。这时下载会悄悄退回自动排序，
    // 界面却还停在「指定代理」上，所以要和「还没选」分开提示。
    // 列表本身为空时判断不了是 id 失效还是列表没拉到，这种情况交给下面的空态文案。
    val proxyPinnedMissing = proxyPinned &&
        uiState.proxyPinnedId.isNotBlank() &&
        uiState.proxyEntries.isNotEmpty() &&
        uiState.proxyEntries.none { it.id == uiState.proxyPinnedId }
    val checkedId = resolveCheckedChannelId(
        mode = proxyMode,
        pinnedId = uiState.proxyPinnedId,
        rows = proxyRows,
        health = proxyHealthById,
        testing = testing,
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_proxy_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        )
        ProxyModeCapsule(
            selected = proxyMode,
            onSelect = { actions.onSetProxyMode(it.value) },
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            selectedIndicatorColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { text, isSelected ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(proxyModeFootnoteRes(proxyMode)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
        )
        SegmentedColumn(modifier = Modifier.padding(horizontal = 16.dp)) {
            // 选了「指定代理」但还没选具体哪一条、或选的那条已经失效时，
            // 明确告诉用户现在的实际走法，别让人以为还在用某个代理。
            if (proxyPinned && (uiState.proxyPinnedId.isBlank() || proxyPinnedMissing)) {
                item {
                    SegmentedListItem(
                        headlineContent = {
                            Text(
                                stringResource(
                                    if (proxyPinnedMissing) {
                                        R.string.settings_proxy_pinned_missing
                                    } else {
                                        R.string.settings_proxy_pinned_hint
                                    }
                                )
                            )
                        }
                    )
                }
            }
            proxyRows.forEach { row ->
                item(key = row.id) {
                    val health = proxyHealthById[row.id]
                    SegmentedListItem(
                        // 只有「指定代理」模式下这些行才是可点的；测速期间行会随结果重排，
                        // 这时放开点击很容易点到刚挪到指下的另一条。
                        onClick = if (proxyPinned && row.entry != null && !testing) {
                            { actions.onSetProxyPinnedId(row.id) }
                        } else {
                            null
                        },
                        headlineContent = { Text(proxyChannelTitle(row)) },
                        leadingContent = {
                            ChannelCheckSlot(
                                checked = row.id == checkedId,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailingContent = {
                            ChannelTrailingMaterial(health = health, testing = testing)
                        }
                    )
                }
            }
            if (uiState.proxyEntries.isEmpty()) {
                item {
                    SegmentedListItem(
                        headlineContent = {
                            Text(stringResource(R.string.settings_proxy_empty))
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        TestAllCapsuleMaterial(testing = testing) {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            actions.onTestProxies()
        }
    }
}

@Composable
private fun ProxySettingsScreenMiuix(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    onBack: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)

    AppScaffold(
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    title = stringResource(R.string.settings_proxy_title),
                    navigationIcon = {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onBack()
                        }) {
                            // 这里以前没写 tint：Miuix 的 IconButton 不提供 LocalContentColor，
                            // 落到 Material3 Icon 的默认值就是纯黑，暗色模式下箭头直接看不见。
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            Column(
                modifier = Modifier
                    // 这页一直漏挂页面采样层，顶栏玻璃没有可采样的内容。
                    .padding(innerPadding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProxySettingsContentMiuix(uiState = uiState, actions = actions)
            }
        }
    }
}

/**
 * 模式胶囊 + 该模式的说明 + 通道列表 + 测速（Miuix 版）。
 *
 * 卡片、胶囊和状态点用 Miuix 自己的配色与组件，不借用 Material 的 SegmentedColumn，
 * 保证和 Miuix 设置页同一套观感。
 */
@Composable
private fun ProxySettingsContentMiuix(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
) {
    val haptic = LocalHapticFeedback.current
    val proxyMode = ProxyMode.from(uiState.proxyMode)
    val proxyPinned = proxyMode == ProxyMode.PINNED
    val testing = uiState.proxyTesting
    val proxyHealthById = uiState.proxyHealth.associateBy { it.id }
    val proxyRows = buildProxyListRows(uiState.proxyEntries, proxyHealthById)
    val proxyPinnedMissing = proxyPinned &&
        uiState.proxyPinnedId.isNotBlank() &&
        uiState.proxyEntries.isNotEmpty() &&
        uiState.proxyEntries.none { it.id == uiState.proxyPinnedId }
    val checkedId = resolveCheckedChannelId(
        mode = proxyMode,
        pinnedId = uiState.proxyPinnedId,
        rows = proxyRows,
        health = proxyHealthById,
        testing = testing,
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MiuixText(
            text = stringResource(R.string.settings_proxy_intro),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            // 和胶囊下面那句 footnote 同一套左右边距：页面 12dp + 这里 4dp = 16dp，
            // 两段说明文字的左边缘才对得齐。
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        ProxyModeCapsule(
            selected = proxyMode,
            onSelect = { actions.onSetProxyMode(it.value) },
            trackColor = MiuixTheme.colorScheme.surfaceContainerHighest,
            selectedIndicatorColor = MiuixTheme.colorScheme.primary,
        ) { text, isSelected ->
            MiuixText(
                text = text,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isSelected) {
                    MiuixTheme.colorScheme.onPrimary
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        MiuixText(
            text = stringResource(proxyModeFootnoteRes(proxyMode)),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (proxyPinned && (uiState.proxyPinnedId.isBlank() || proxyPinnedMissing)) {
            AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                MiuixText(
                    text = stringResource(
                        if (proxyPinnedMissing) {
                            R.string.settings_proxy_pinned_missing
                        } else {
                            R.string.settings_proxy_pinned_hint
                        }
                    ),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
        }
        AppCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(8.dp)) {
            Column {
                proxyRows.forEach { row ->
                    ProxyChannelRowMiuix(
                        title = proxyChannelTitle(row),
                        health = proxyHealthById[row.id],
                        checked = row.id == checkedId,
                        // 只有「指定代理」模式下这些行才是可点的；测速期间列表会重排，
                        // 这时放开点击容易点到刚挪到指下的另一条。
                        clickable = proxyPinned && row.entry != null && !testing,
                        testing = testing,
                        onClick = { actions.onSetProxyPinnedId(row.id) },
                    )
                }
                if (uiState.proxyEntries.isEmpty()) {
                    MiuixText(
                        text = stringResource(R.string.settings_proxy_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
        }
        // 不套 AppCard：按钮自己就是一颗胶囊，外面再包矩形卡片会多出一层边。
        TestAllCapsuleMiuix(testing = testing) {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            actions.onTestProxies()
        }
    }
}

/**
 * 三种模式的长胶囊选择器。
 *
 * 轨道是整条胶囊，选中项是一颗会滑过去的内胶囊；两侧文字颜色跟着选中状态走。
 * 两套 UI 只差一组颜色和文字组件，所以共用同一份布局，避免两边圆角/间距漂移。
 *
 * [selectedIndicatorColor] 是选中指示器的填充色，必须传主题色 primary；
 * 选中项的文字颜色由调用方配合使用 onPrimary，保证对比可读。
 * selected 不在选项集合中（脏数据 / 枚举被裁剪后残留旧值）时不绘制滑块指示器，
 * 不回退首项高亮；正常命中路径行为不变。
 */
@Composable
private fun ProxyModeCapsule(
    selected: ProxyMode,
    onSelect: (ProxyMode) -> Unit,
    trackColor: Color,
    selectedIndicatorColor: Color,
    modifier: Modifier = Modifier,
    label: @Composable (text: String, selected: Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val options = PROXY_MODE_OPTIONS
    val selectedIndex = options.indexOfFirst { it.first == selected }.takeIf { it >= 0 }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(trackColor)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = selectedIndex?.let { segmentWidth * it } ?: 0.dp,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 700f),
            label = "proxy-mode-indicator",
        )
        if (selectedIndex != null) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(selectedIndicatorColor),
            )
        }
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (mode, labelRes) ->
                val isSelected = mode == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable {
                            if (!isSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(mode)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    label(stringResource(labelRes), isSelected)
                }
            }
        }
    }
}

private val PROXY_MODE_OPTIONS: List<Pair<ProxyMode, Int>> = listOf(
    ProxyMode.OFFICIAL to R.string.settings_proxy_mode_official,
    ProxyMode.AUTO to R.string.settings_proxy_mode_auto,
    ProxyMode.PINNED to R.string.settings_proxy_mode_pinned,
)

private fun proxyModeFootnoteRes(mode: ProxyMode): Int = when (mode) {
    ProxyMode.OFFICIAL -> R.string.settings_proxy_mode_footnote_official
    ProxyMode.AUTO -> R.string.settings_proxy_mode_footnote_auto
    ProxyMode.PINNED -> R.string.settings_proxy_mode_footnote_pinned
}

/**
 * 测速进行中时返回一个 0→360 循环角度；不在测速时直接返回 0，连动画对象都不创建。
 *
 * 旋转只写进 graphicsLayer（绘制阶段），不触发重新布局，滚动时几乎不额外耗性能。
 */
@Composable
private fun rememberTestingSpin(rotating: Boolean): Float {
    if (!rotating) return 0f
    val transition = rememberInfiniteTransition(label = "proxy-testing-spin")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "proxy-testing-spin-angle",
    ).value
}

/**
 * 设置页列表中的一行通道：entry 为 null 表示官方直连。
 * 直连不是代理，不能在「指定代理」里选中，只参与测速、展示和自动选优。
 */
private data class ProxyListRow(
    val id: String,
    val entry: ProxyEntry?,
)

/**
 * 把官方直连和代理拼成同一张列表，按测速延迟升序排列。
 * 未测或不可达的条目统一排在最后；[sortedWith] 是稳定排序，会保留原有相对顺序。
 */
private fun buildProxyListRows(
    entries: List<ProxyEntry>,
    health: Map<String, ProxyHealth>,
): List<ProxyListRow> = buildList {
    add(ProxyListRow(DIRECT_ID, null))
    entries.forEach { entry -> add(ProxyListRow(entry.id, entry)) }
}.sortedWith(
    compareBy<ProxyListRow> { row ->
        val item = health[row.id]
        if (item == null || !item.reachable) Long.MAX_VALUE else item.latencyMs
    },
)

/**
 * 列表里该打勾的通道。
 *
 * - 官方直连：勾 github.com。即使这轮测速显示它不可达，下载也确实会走它，勾不能跟着测速结果跑。
 * - 指定代理：勾用户选中的那条；选中的 id 已经不在列表里时不勾，靠上面的提示条解释现状。
 * - 自动选优：勾这轮测速最快且可达的一条；测速过程中结果还在陆续回填，勾会来回跳，
 *   所以只在测速结束后才给勾（用户要的就是「测完再打勾」）。
 */
private fun resolveCheckedChannelId(
    mode: ProxyMode,
    pinnedId: String,
    rows: List<ProxyListRow>,
    health: Map<String, ProxyHealth>,
    testing: Boolean,
): String? = when (mode) {
    ProxyMode.OFFICIAL -> DIRECT_ID
    ProxyMode.PINNED -> pinnedId.takeIf { id ->
        id.isNotBlank() && rows.any { it.id == id && it.entry != null }
    }

    ProxyMode.AUTO -> if (testing) {
        null
    } else {
        rows.asSequence()
            .mapNotNull { row ->
                health[row.id]?.takeIf { it.reachable }?.let { row.id to it.latencyMs }
            }
            .minByOrNull { it.second }
            ?.first
    }
}

@Composable
private fun proxyChannelTitle(row: ProxyListRow): String =
    row.entry?.name ?: stringResource(R.string.settings_proxy_direct_name)

/**
 * 通道前面的勾选位：固定 24dp 宽，勾与不勾都不改变行内对齐；出现时做一个轻微放大。
 */
@Composable
private fun ChannelCheckSlot(checked: Boolean, tint: Color) {
    val alpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        label = "proxy-channel-check",
    )
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (alpha > 0.01f) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = tint.copy(alpha = tint.alpha * alpha),
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        scaleX = 0.7f + 0.3f * alpha
                        scaleY = 0.7f + 0.3f * alpha
                    },
            )
        }
    }
}

@Composable
private fun ChannelTrailingMaterial(health: ProxyHealth?, testing: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (testing && health == null) {
            ProxyTestingWave(MaterialTheme.colorScheme.primary)
        } else {
            Text(proxyLatencyLabel(health))
            Spacer(Modifier.width(8.dp))
            ProxyStatusDot(health)
        }
    }
}

@Composable
private fun ProxyChannelRowMiuix(
    title: String,
    health: ProxyHealth?,
    checked: Boolean,
    clickable: Boolean,
    testing: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = clickable, onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            })
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChannelCheckSlot(checked = checked, tint = MiuixTheme.colorScheme.primary)
        // 行文字与状态点始终按正常对比度渲染：自动选优/官方直连下这些通道仍在被实际使用，
        // 以前整行按「不可点」灰掉，默认模式的列表反而最难读。
        MiuixText(
            text = title,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        // 只给「这一轮还没测到」的行画波浪线：先测完的先显示毫秒，别让全表陪着最慢的那条等。
        if (testing && health == null) {
            ProxyTestingWave(MiuixTheme.colorScheme.primary)
        } else {
            MiuixText(
                text = miuixProxyLatencyLabel(health),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(8.dp))
            ProxyStatusDotMiuix(health = health)
        }
    }
}

/**
 * 「测试全部」：整条实心主色胶囊。
 *
 * 以前是 10% 透明度的主色底 + 主色文字，暗色主题下底色几乎融进背景、文字本身也偏暗，
 * 整颗按钮看着像不可点；改成实心主色 + onPrimary 文字后两套主题都有明确对比。
 * 测速中只在左侧转图标、右侧换文案，不再额外画三个点。
 */
@Composable
private fun TestAllCapsuleMaterial(testing: Boolean, onClick: () -> Unit) {
    val spinAngle = rememberTestingSpin(testing)
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.primary)
            // 测速中禁用点击，避免叠出好几轮并发探测
            .clickable(enabled = !testing, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.settings_proxy_test_all),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = spinAngle },
            )
        }
        Text(
            text = stringResource(
                if (testing) R.string.settings_proxy_testing else R.string.settings_proxy_test_all
            ),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TestAllCapsuleMiuix(testing: Boolean, onClick: () -> Unit) {
    val spinAngle = rememberTestingSpin(testing)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MiuixTheme.colorScheme.primary)
            .clickable(enabled = !testing, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.onPrimary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            // 旋转放在外层 Box：不依赖 Miuix 图标是否暴露 modifier，包一层最稳
            Box(modifier = Modifier.graphicsLayer { rotationZ = spinAngle }) {
                MiuixIcon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
        MiuixText(
            text = stringResource(
                if (testing) R.string.settings_proxy_testing else R.string.settings_proxy_test_all
            ),
            color = MiuixTheme.colorScheme.onPrimary,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 测速中的波浪线：三个小点依次起伏，比转圈更能表达「按域名逐个探测」的过程。
 * 只用在中转中的列表行里，不再塞进「测试全部」按钮内部。
 */
@Composable
private fun ProxyTestingWave(color: Color) {
    val transition = rememberInfiniteTransition(label = "proxy-testing-wave")
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 450, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * 120),
                ),
                label = "proxy-testing-dot-$index",
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        scaleY = 0.4f + 0.6f * phase
                        alpha = 0.4f + 0.6f * phase
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun miuixProxyLatencyLabel(health: ProxyHealth?): String = when {
    health == null -> stringResource(R.string.settings_proxy_untested)
    !health.reachable -> stringResource(R.string.settings_proxy_unavailable)
    else -> stringResource(R.string.settings_proxy_latency, health.latencyMs)
}

@Composable
private fun ProxyStatusDotMiuix(health: ProxyHealth?) {
    val color = when {
        health == null -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)
        health.reachable -> miuixSuccessColor()
        else -> MiuixTheme.colorScheme.error
    }
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .size(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}