package com.sukisu.ultra.ui.screen.settings

import com.sukisu.ultra.ui.component.material.TopBarActionIcon
import androidx.compose.foundation.background
import android.net.Uri
import com.sukisu.ultra.ui.component.profile.TemporaryRootPreferences
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Search
import com.sukisu.ultra.ai.api.UiSemanticColors
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.Natives
import com.sukisu.ultra.data.proxy.ProxyHealth
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedDropdownItem
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.data.repository.ModuleContributionPrefs
import com.sukisu.ultra.ui.util.LocaleHelper
import com.sukisu.ultra.ui.viewmodel.MainPageRequest
import com.sukisu.ultra.ui.component.KsuIsValid
import com.sukisu.ultra.ui.component.material.SegmentedSwitchItem
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.listItemOneShotSource
import com.sukisu.ultra.ui.component.material.SendLogBottomSheet
import com.sukisu.ultra.ui.component.material.SnackBarHost
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootAction
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootChoices
import android.content.Intent
import androidx.compose.material.icons.filled.Settings
import com.sukisu.ultra.ui.component.uninstalldialog.UninstallDialog
import kotlinx.coroutines.delay
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.syncAfterListScroll

/**
 * 设置一级页（Material 3）。
 *
 * 结构只剩两块：外观与语言（4 行 inline，不跳页）与三个分组入口。
 * 分组内容见 [ModuleSettingsMaterial]、[RootSecurityMaterial]、[MaintenanceMaterial]。
 *
 * @author weishu
 * @date 2023/1/1.
 */
@Composable
fun SettingPagerMaterial(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    bottomInnerPadding: Dp,
    sectionRequest: MainPageRequest? = null,
    onSectionConsumed: (Long) -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val anchorRequesters = remember { mutableMapOf<String, BringIntoViewRequester>() }
    var highlightedAnchor by remember { mutableStateOf<String?>(null) }
    // 每次跳转递增：同一个锚点连续跳也要重新滚动/对齐顶栏
    var highlightNonce by remember { mutableStateOf(0) }

    // 只有落在一级页的锚点会走到这里（二级页在 SettingPager 里就被导航掉了）。
    LaunchedEffect(sectionRequest?.token) {
        val request = sectionRequest ?: return@LaunchedEffect
        delay(120)
        val anchor = SettingsSection.normalize(request.section)
        // cardFor 兜底到 APPEARANCE（一级页唯一既有外观卡），没有锚点就什么都不滚
        val requesterAnchor = SettingsSection.cardFor(anchor)
        // LazyColumn 只组合可见项：目标卡片在屏幕外时 anchorRequesters 里还没有它的 requester，
        // 必须先按卡片下标滚过去，等目标卡片进入组合后再精确 bringIntoView（与 Miuix 设置页一致）。
        val itemIndex = when (requesterAnchor) {
            SettingsSection.APPEARANCE, SettingsSection.UI_MODE, SettingsSection.LANGUAGE,
            SettingsSection.THEME, SettingsSection.THEME_STORE, SettingsSection.BACKUP -> 0
            SettingsSection.MODULE_UPLOAD -> 1
            SettingsSection.MODULE_SETTINGS_ENTRY, SettingsSection.ROOT_SECURITY_ENTRY,
            SettingsSection.MAINTENANCE_ENTRY -> 2
            SettingsSection.ABOUT -> 3
            else -> 0
        }
        listState.scrollToItem(itemIndex)
        // scrollToItem 不经过嵌套滚动，顶栏不会自己收/放；跳完先对齐一次，
        // 否则从搜索跳到下面的卡片时大标题会压在卡片上。
        scrollBehavior.syncAfterListScroll(listState)
        delay(80)
        anchorRequesters[requesterAnchor]?.bringIntoView()
        // 目标行已在屏幕内时也播放一次两秒高亮，避免“跳转后没有反馈”
        // 高亮用卡片级锚点：GENERAL/别名会先经 cardFor 归并到实际渲染的卡片或行
        highlightedAnchor = requesterAnchor
        highlightNonce += 1
        onSectionConsumed(request.token)
    }
    // bringIntoView 的滚动可能晚于请求消费落定：由独立 effect（不随 sectionRequest 清空被取消）
    // 等它结束后再按真实位置对齐顶栏。
    MaterialSettingsScrollSync(highlightNonce, highlightedAnchor, scrollBehavior, listState)
    // 高亮由独立 effect 负责清理：消费请求会让 sectionRequest 变为 null，
    // 若清理仍放在上面的 effect 里，页面切换会把协程取消，高亮状态可能残留。
    LaunchedEffect(highlightNonce) {
        if (highlightedAnchor == null) return@LaunchedEffect
        delay(2_000)
        highlightedAnchor = null
    }

    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    ExpressiveScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopBar(scrollBehavior = scrollBehavior, onSearch = actions.onOpenSearch)
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    ) { paddingValues ->
        // 一级页拆成按卡片的 LazyColumn item：滚动时只组合/测量视口附近的卡片，
        // 不再每次重组都把四张卡和全部行一起过一遍（与 Miuix 设置页的 LazyColumn 对齐）。
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(paddingValues)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            item(key = "appearance") {
                SettingsAnchor(SettingsSection.APPEARANCE, anchorRequesters, highlightedAnchor) {
                    AppearanceColumn(
                        uiState = uiState,
                        actions = actions,
                        registry = anchorRequesters,
                        highlightedAnchor = highlightedAnchor,
                    )
                }
            }
            item(key = "moduleUpload") {
                ModuleUploadColumn(actions = actions, registry = anchorRequesters, highlightedAnchor = highlightedAnchor)
            }
            item(key = "groupEntry") {
                GroupEntryColumn(actions = actions, registry = anchorRequesters, highlightedAnchor = highlightedAnchor)
            }
            item(key = "about") {
                AboutColumn(actions = actions, registry = anchorRequesters, highlightedAnchor = highlightedAnchor)
            }
            item(key = "bottomSpacer") {
                Spacer(modifier = Modifier.height(bottomInnerPadding))
            }
        }
    }
}

/** 外观与语言：4 行都是 inline 操作，直接在一级页改完，不跳页。 */
@Composable
private fun AppearanceColumn(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
) {
    // 四行各自注册行级 requester：搜索/AI 跳到「语言」时只滚到那一行，而不是整张卡
    fun requester(anchor: String): BringIntoViewRequester =
        registry.getOrPut(anchor) { BringIntoViewRequester() }

    val languageSystemLabel = stringResource(id = R.string.settings_language_system)
    val languageTags = remember { listOf(LocaleHelper.SYSTEM) + LocaleHelper.SUPPORTED_TAGS }
    val languageNames = remember(languageSystemLabel) {
        languageTags.map { if (it.isEmpty()) languageSystemLabel else LocaleHelper.displayName(it) }
    }
    val themeTitle = customText(CustomTextKey.PAGE_APPEARANCE)

    SegmentedColumn(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp),
        content = buildList {
            // 下拉项没有 modifier 参数，用 SettingsAnchor 包一层挂行级锚点
            add {
                SettingsAnchor(SettingsSection.UI_MODE, registry, highlightedAnchor) {
                    SegmentedDropdownItem(
                        icon = Icons.Filled.DisplaySettings,
                        title = customText(CustomTextKey.SETTING_UI_MODE),
                        summary = stringResource(id = R.string.settings_ui_mode_summary),
                        items = UiMode.entries.map { it.name },
                        selectedIndex = if (uiState.uiMode == UiMode.Material.value) 1 else 0,
                        onItemSelected = actions.onSetUiModeIndex
                    )
                }
            }
            add {
                SettingsAnchor(SettingsSection.LANGUAGE, registry, highlightedAnchor) {
                    SegmentedDropdownItem(
                        icon = Icons.Rounded.Language,
                        title = customText(CustomTextKey.SETTING_LANGUAGE),
                        summary = stringResource(id = R.string.settings_language_summary),
                        items = languageNames,
                        selectedIndex = languageTags.indexOf(uiState.appLanguage).coerceAtLeast(0),
                        onItemSelected = { index -> actions.onSetLanguage(languageTags[index]) }
                    )
                }
            }
            add {
                SegmentedListItem(
                    modifier = Modifier
                        .bringIntoViewRequester(requester(SettingsSection.THEME))
                        .settingsAnchorHighlight(SettingsSection.THEME, highlightedAnchor, MaterialTheme.colorScheme.onSurface)
                        .listItemOneShotSource(route = Route.ColorPalette(), sourceKey = "settings-material-theme"),
                    onClick = actions.onOpenTheme,
                    headlineContent = { Text(themeTitle) },
                    supportingContent = { Text(stringResource(id = R.string.settings_theme_summary)) },
                    leadingContent = { IconTile(Icons.Filled.Palette, themeTitle) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                )
            }
            // 主题商店入口已隐藏；原位置换成「备份与恢复」，从诊断与维护页提级上来。
            // 备份依赖管理器身份，非管理器身份下这一行不渲染（与维护页原来的条件一致）。
            if (Natives.isManager) {
                add {
                    val backupTitle = stringResource(R.string.backup_title)
                    SegmentedListItem(
                        modifier = Modifier
                            .bringIntoViewRequester(requester(SettingsSection.BACKUP))
                            .settingsAnchorHighlight(SettingsSection.BACKUP, highlightedAnchor, MaterialTheme.colorScheme.onSurface)
                            .listItemOneShotSource(route = Route.Backup, sourceKey = "settings-material-backup"),
                        onClick = actions.onOpenBackup,
                        headlineContent = { Text(backupTitle) },
                        supportingContent = { Text(stringResource(id = R.string.backup_entry_summary)) },
                        leadingContent = { IconTile(Icons.Filled.Backup, backupTitle) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                    )
                }
            }
        }
    )
}

/**
 * 三个分组入口。一级页只保留这一层索引，具体开关都沉到二级页，
 * 这样一级页永远是一屏能看完的长度。
 */
@Composable
private fun GroupEntryColumn(
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
) {
    fun entry(
        anchor: String,
        title: String,
        summary: String,
        icon: androidx.compose.ui.graphics.vector.ImageVector,
        route: Route,
        onClick: () -> Unit
    ): @Composable () -> Unit = {
        SegmentedListItem(
            // 三个入口各挂行级锚点：搜索/AI 跳到「维护」时滚到这一行，而不是整张卡
            modifier = Modifier.bringIntoViewRequester(
                registry.getOrPut(anchor) { BringIntoViewRequester() },
            ).settingsAnchorHighlight(anchor, highlightedAnchor, MaterialTheme.colorScheme.onSurface)
                .listItemOneShotSource(route = route, sourceKey = "settings-material-$anchor"),
            onClick = onClick,
            headlineContent = { Text(title) },
            supportingContent = { Text(summary) },
            leadingContent = { IconTile(icon, title) },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
        )
    }

    SegmentedColumn(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp),
        content = listOf(
            entry(
                anchor = SettingsSection.MODULE_SETTINGS_ENTRY,
                title = stringResource(R.string.settings_group_module),
                summary = stringResource(R.string.settings_group_module_summary),
                icon = Icons.Filled.Extension,
                route = Route.ModuleSettings,
                onClick = actions.onOpenModuleSettings
            ),
            entry(
                anchor = SettingsSection.ROOT_SECURITY_ENTRY,
                title = stringResource(R.string.settings_group_root_security),
                summary = stringResource(R.string.settings_group_root_security_summary),
                icon = Icons.Filled.Security,
                route = Route.RootSecurity,
                onClick = actions.onOpenRootSecurity
            ),
            entry(
                anchor = SettingsSection.MAINTENANCE_ENTRY,
                title = stringResource(R.string.settings_group_maintenance),
                summary = stringResource(R.string.settings_group_maintenance_summary),
                icon = Icons.Filled.BugReport,
                route = Route.Maintenance,
                onClick = actions.onOpenMaintenance
            )
        )
    )
}

/**
 * 模块投稿：单独一张卡，压在「模块与扩展」分组上面。
 * 二级页里已删掉这一行，避免同一条目两处入口；投稿被暂停时整卡隐藏。
 */
@Composable
private fun ModuleUploadColumn(
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
) {
    if (ModuleContributionPrefs.SUSPENDED) return
    val uploadTitle = stringResource(R.string.module_upload_entry_title)
    SegmentedColumn(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp),
        content = listOf {
            SettingsAnchor(SettingsSection.MODULE_UPLOAD, registry, highlightedAnchor) {
                SegmentedListItem(
                    modifier = Modifier.listItemOneShotSource(
                        route = Route.ModuleUpload,
                        sourceKey = "settings-material-upload",
                    ),
                    onClick = actions.onOpenModuleUpload,
                    headlineContent = { Text(uploadTitle) },
                    supportingContent = {
                        Text(stringResource(R.string.module_upload_entry_summary))
                    },
                    leadingContent = { IconTile(Icons.Filled.Publish, uploadTitle) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                )
            }
        }
    )
}

/** 关于：单独一张卡放在一级页最末，跟其它分组区分开。 */
@Composable
private fun AboutColumn(
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
) {
    val aboutTitle = customText(CustomTextKey.PAGE_ABOUT)
    SegmentedColumn(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp),
        content = listOf {
            SettingsAnchor(SettingsSection.ABOUT, registry, highlightedAnchor) {
                SegmentedListItem(
                    modifier = Modifier.listItemOneShotSource(
                        route = Route.About,
                        sourceKey = "settings-material-about",
                    ),
                    onClick = actions.onOpenAbout,
                    headlineContent = { Text(aboutTitle) },
                    leadingContent = { IconTile(Icons.Filled.Info, aboutTitle) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                )
            }
        }
    )
}

@Composable
private fun SettingsAnchor(
    anchor: String,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String? = null,
    content: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    SideEffect { registry[anchor] = requester }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .settingsAnchorHighlight(anchor, highlightedAnchor, MaterialTheme.colorScheme.onSurface)
            .bringIntoViewRequester(requester),
    ) {
        content()
    }
}

@Composable
private fun TopBar(
    scrollBehavior: TopAppBarScrollBehavior? = null,
    onSearch: () -> Unit,
) {
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    LargeFlexibleTopAppBar(
        title = { Text(customText(CustomTextKey.PAGE_SETTINGS)) },
        actions = {
            IconButton(onClick = onSearch) {
                TopBarActionIcon(
                    Icons.Filled.Search,
                    contentDescription = stringResource(R.string.settings_search_title)
                )
            }
        },
        colors = expressiveTopAppBarColors(
            containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            scrolledContainerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        ),
        windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        scrollBehavior = scrollBehavior
    )
}

/** 延迟文案：未测 / 不可用 / 具体毫秒三种情况分开，避免把内部值 -1 ms 直接显示出来。 */
@Composable
internal fun proxyLatencyLabel(health: ProxyHealth?): String = when {
    health == null -> stringResource(R.string.settings_proxy_untested)
    !health.reachable -> stringResource(R.string.settings_proxy_unavailable)
    else -> stringResource(R.string.settings_proxy_latency, health.latencyMs)
}

/**
 * 状态点：绿=可连通、红=不可用、灰=未测。文案已经说了状态，这里只补一个一眼可见的颜色。
 * 行不可交互（非「指定代理」模式）时整体降透明度，跟 Material3 的 disabled 令牌对齐。
 */
@Composable
internal fun ProxyStatusDot(health: ProxyHealth?, enabled: Boolean = true) {
    val color = when {
        health == null -> MaterialTheme.colorScheme.outline
        health.reachable -> proxySuccessColor()
        else -> MaterialTheme.colorScheme.error
    }
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (enabled) color else color.copy(alpha = 0.38f))
    )
}

/**
 * Material 侧的成功绿：与 Miuix 侧 `miuixSuccessColor()` 对标同一语义色
 *（[UiSemanticColors.SuccessLight] / [UiSemanticColors.SuccessDark]，标量 #36D167），
 * 按当前底色明暗取档，不再写死裸色值。
 */
@Composable
private fun proxySuccessColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        UiSemanticColors.SuccessDark
    } else {
        UiSemanticColors.SuccessLight
    }
