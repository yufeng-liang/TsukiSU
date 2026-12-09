package com.sukisu.ultra.ui.screen.settings

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Security
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.ModuleContributionPrefs
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.Storefront
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.GlassCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.sinkPressFeedback
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.LocaleHelper
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.sukisu.ultra.ui.viewmodel.MainPageRequest
import com.sukisu.ultra.ui.component.KsuIsValid
import com.sukisu.ultra.ui.component.dialog.rememberLoadingDialog
import com.sukisu.ultra.ui.component.miuix.SendLogDialog
import com.sukisu.ultra.ui.component.profile.TemporaryRootPreferences
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootAction
import com.sukisu.ultra.ui.component.rebootlistpopup.rememberRebootChoices
import com.sukisu.ultra.ui.component.uninstalldialog.UninstallDialog
import com.sukisu.ultra.ui.screen.builtinzygisk.problemMessage
import com.sukisu.ultra.ui.screen.builtinzygisk.problemTitle
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop

import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback as OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 设置一级页（miuix）。
 *
 * 与 Material 版结构一致：外观与语言 4 行 inline + 三个分组入口。
 * 分组内容见 ModuleSettingsMiuix、RootSecurityMiuix、MaintenanceMiuix。
 *
 * @author weishu
 * @date 2023/1/1.
 */
@Composable
fun SettingPagerMiuix(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    bottomInnerPadding: Dp,
    sectionRequest: MainPageRequest? = null,
    onSectionConsumed: (Long) -> Unit = {},
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    var highlightedAnchor by remember { mutableStateOf<String?>(null) }
    val anchorRequesters = remember { mutableMapOf<String, BringIntoViewRequester>() }
    fun requester(anchor: String): BringIntoViewRequester =
        anchorRequesters.getOrPut(anchor) { BringIntoViewRequester() }

    // 只有落在一级页的锚点会走到这里（二级页在 SettingPager 里就被导航掉了）。
    LaunchedEffect(sectionRequest?.token) {
        val request = sectionRequest ?: return@LaunchedEffect
        delay(120)
        val anchor = SettingsSection.normalize(request.section)
        // cardFor 兜底到 APPEARANCE（一级页唯一既有外观卡），没有锚点就什么都不滚
        val requesterAnchor = SettingsSection.cardFor(anchor)
        // LazyColumn 只组合可见项：先按卡片下标滚过去，等目标卡片进入组合后再精确 bringIntoView
        val itemIndex = when (requesterAnchor) {
            SettingsSection.APPEARANCE, SettingsSection.UI_MODE, SettingsSection.LANGUAGE,
            SettingsSection.THEME, SettingsSection.THEME_STORE -> 0
            SettingsSection.MODULE_UPLOAD -> 1
            SettingsSection.MODULE_SETTINGS_ENTRY, SettingsSection.ROOT_SECURITY_ENTRY,
            SettingsSection.MAINTENANCE_ENTRY -> 2
            SettingsSection.ABOUT -> 3
            else -> 0
        }
        listState.scrollToItem(itemIndex)
        delay(80)
        anchorRequesters[requesterAnchor]?.bringIntoView()
        // 目标行已可见时也播放一次两秒高亮，避免“跳转后没有反馈”
        // 高亮用卡片级锚点：GENERAL/别名会先经 cardFor 归并到实际渲染的卡片或行
        highlightedAnchor = requesterAnchor
        onSectionConsumed(request.token)
    }
    // 高亮由独立 effect 负责清理：消费请求会让 sectionRequest 变为 null，
    // 若清理仍放在上面的 effect 里，页面切换会把协程取消，高亮状态可能残留。
    LaunchedEffect(highlightedAnchor, sectionRequest?.token) {
        if (highlightedAnchor == null) return@LaunchedEffect
        delay(2_000)
        highlightedAnchor = null
    }
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    // 下拉单独采样一层纯色背景，避免直接采样页面时把后方文字透出来。
    // 使用 onDrawUnderlay：颜色只进入采样层，不绘制到设置页本身，页面仍是纯黑。
    val dropdownSampleColor = colorScheme.surfaceContainer
    val dropdownBackdrop = rememberLayerBackdrop(
        backgroundColor = Color.Transparent,
        onDrawUnderlay = { drawRect(dropdownSampleColor) },
    )
    // Opaque while neither the bar blur nor a custom background is active: a transparent bar there
    // lets the list scroll through the title. Matches the other Miuix pages.
    val barColor = if (backdrop != null || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        // 与首页保持同一口径：只有自定义背景才透出壁纸，其余情况铺 surface。
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = customText(CustomTextKey.PAGE_SETTINGS),
                    scrollBehavior = scrollBehavior,
                    actions = {
                        // 不加额外 end padding：miuix TopAppBar 的 actions 槽自带右边距，
                        // 模块 tab 顶栏的排序按钮就是这么写的
                        IconButton(onClick = actions.onOpenSearch) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                contentDescription = stringResource(R.string.settings_search_title),
                                tint = colorScheme.onBackground,
                            )
                        }
                    }
                )
            }
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            // 只用于下拉玻璃采样；空内容不会改变页面观感。
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(dropdownBackdrop))
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                state = listState,
                overscrollEffect = null,
            ) {
                item {
                    GlassCard(
                        modifier = Modifier
                            .bringIntoViewRequester(requester(SettingsSection.APPEARANCE))
                            .padding(top = 12.dp)
                            .settingsAnchorHighlight(SettingsSection.APPEARANCE, highlightedAnchor, colorScheme.onSurface)
                            .fillMaxWidth(),
                    ) {
                        AppearancePreferences(
                            uiState = uiState,
                            actions = actions,
                            registry = anchorRequesters,
                            highlightedAnchor = highlightedAnchor,
                            dropdownBackdrop = if (hasCustomBackground) null else dropdownBackdrop,
                        )
                    }
                }
                // 模块投稿：单独一张卡，压在「模块与扩展」分组上面
                item {
                    GlassCard(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth()
                            .bringIntoViewRequester(requester(SettingsSection.MODULE_UPLOAD)),
                    ) {
                        ModuleUploadPreference(actions = actions, highlightedAnchor = highlightedAnchor)
                    }
                }
                item {
                    GlassCard(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth(),
                    ) {
                        // 三个入口各挂行级锚点，锚点登记在卡内的每一行上（同一节点挂多个
                        // bringIntoViewRequester 只有最后一个生效，所以不能挂在卡片这一层）
                        GroupEntryPreferences(
                            actions = actions,
                            registry = anchorRequesters,
                            highlightedAnchor = highlightedAnchor,
                        )
                    }
                }
                // 关于：独立成组，放在一级页最末
                item {
                    GlassCard(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth()
                            .bringIntoViewRequester(requester(SettingsSection.ABOUT)),
                    ) {
                        AboutPreference(actions = actions, highlightedAnchor = highlightedAnchor)
                    }
                }
                // M3 底栏自带 12dp 顶部留白，Miuix 底栏没有；这里补上同样的呼吸空间。
                item { Spacer(Modifier.height(bottomInnerPadding + 12.dp)) }
            }
        }
    }
}

/** 外观与语言：4 行 inline，不跳页。 */
@Composable
private fun AppearancePreferences(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
    dropdownBackdrop: Backdrop?,
) {
    // 四行各自注册行级 requester：搜索/AI 跳到「语言」时只滚到那一行，而不是整张卡
    fun requester(anchor: String): BringIntoViewRequester =
        registry.getOrPut(anchor) { BringIntoViewRequester() }

    OverlayDropdownPreference(
        title = customText(CustomTextKey.SETTING_UI_MODE),
        summary = stringResource(id = R.string.settings_ui_mode_summary),
        items = UiMode.entries.map { it.name },
        startAction = {
            Icon(
                Icons.Rounded.DisplaySettings,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = customText(CustomTextKey.SETTING_UI_MODE),
                tint = colorScheme.onBackground
            )
        },
        selectedIndex = if (uiState.uiMode == UiMode.Material.value) 1 else 0,
        onSelectedIndexChange = actions.onSetUiModeIndex,
        renderInRootScaffold = false,
        backdropOverride = dropdownBackdrop,
        modifier = Modifier
            .bringIntoViewRequester(requester(SettingsSection.UI_MODE))
            .settingsAnchorHighlight(SettingsSection.UI_MODE, highlightedAnchor, colorScheme.onSurface)
    )
    val languageSystemLabel = stringResource(id = R.string.settings_language_system)
    val languageTags = remember { listOf(LocaleHelper.SYSTEM) + LocaleHelper.SUPPORTED_TAGS }
    val languageNames = remember(languageSystemLabel) {
        languageTags.map { if (it.isEmpty()) languageSystemLabel else LocaleHelper.displayName(it) }
    }
    OverlayDropdownPreference(
        title = customText(CustomTextKey.SETTING_LANGUAGE),
        summary = stringResource(id = R.string.settings_language_summary),
        items = languageNames,
        startAction = {
            Icon(
                Icons.Rounded.Language,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = customText(CustomTextKey.SETTING_LANGUAGE),
                tint = colorScheme.onBackground
            )
        },
        selectedIndex = languageTags.indexOf(uiState.appLanguage).coerceAtLeast(0),
        onSelectedIndexChange = { index -> actions.onSetLanguage(languageTags[index]) },
        renderInRootScaffold = false,
        backdropOverride = dropdownBackdrop,
        modifier = Modifier
            .bringIntoViewRequester(requester(SettingsSection.LANGUAGE))
            .settingsAnchorHighlight(SettingsSection.LANGUAGE, highlightedAnchor, colorScheme.onSurface)
    )
    val themeTitle = customText(CustomTextKey.PAGE_APPEARANCE)
    ArrowPreference(
        title = themeTitle,
        summary = stringResource(id = R.string.settings_theme_summary),
        startAction = {
            Icon(
                Icons.Rounded.Palette,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = themeTitle,
                tint = colorScheme.onBackground
            )
        },
        onClick = actions.onOpenTheme,
        modifier = Modifier
            .bringIntoViewRequester(requester(SettingsSection.THEME))
            .settingsAnchorHighlight(SettingsSection.THEME, highlightedAnchor, colorScheme.onSurface)
            .sinkPressFeedback()
    )
    val themeStoreTitle = customText(CustomTextKey.PAGE_THEME_STORE)
    ArrowPreference(
        title = themeStoreTitle,
        summary = stringResource(id = R.string.theme_store_summary),
        startAction = {
            Icon(
                Icons.Rounded.Storefront,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = themeStoreTitle,
                tint = colorScheme.onBackground
            )
        },
        onClick = actions.onOpenThemeStore,
        modifier = Modifier
            .bringIntoViewRequester(requester(SettingsSection.THEME_STORE))
            .settingsAnchorHighlight(SettingsSection.THEME_STORE, highlightedAnchor, colorScheme.onSurface)
            .sinkPressFeedback()
    )
}

/** 三个分组入口：一级页只做索引，具体开关都沉到二级页。 */
/**
 * 模块投稿：单独一张卡，压在「模块与扩展」分组上面。
 * 二级页里已删掉这一行；投稿被暂停时整卡不显示。
 */
@Composable
private fun ModuleUploadPreference(actions: SettingsScreenActions, highlightedAnchor: String?) {
    if (ModuleContributionPrefs.SUSPENDED) return
    val uploadTitle = stringResource(R.string.module_upload_entry_title)
    ArrowPreference(
        title = uploadTitle,
        summary = stringResource(R.string.module_upload_entry_summary),
        startAction = {
            Icon(
                Icons.Rounded.Publish,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = uploadTitle,
                tint = colorScheme.onBackground
            )
        },
        onClick = actions.onOpenModuleUpload,
        modifier = Modifier
            .settingsAnchorHighlight(SettingsSection.MODULE_UPLOAD, highlightedAnchor, colorScheme.onSurface)
            .sinkPressFeedback()
    )
}

/** 关于：独立成组，放在一级页最末。 */
@Composable
private fun AboutPreference(actions: SettingsScreenActions, highlightedAnchor: String?) {
    val aboutTitle = customText(CustomTextKey.PAGE_ABOUT)
    ArrowPreference(
        title = aboutTitle,
        startAction = {
            Icon(
                Icons.Rounded.Info,
                modifier = Modifier.padding(end = 6.dp),
                contentDescription = aboutTitle,
                tint = colorScheme.onBackground
            )
        },
        onClick = actions.onOpenAbout,
        modifier = Modifier
            .settingsAnchorHighlight(SettingsSection.ABOUT, highlightedAnchor, colorScheme.onSurface)
            .sinkPressFeedback()
    )
}

@Composable
private fun GroupEntryPreferences(
    actions: SettingsScreenActions,
    registry: MutableMap<String, BringIntoViewRequester>,
    highlightedAnchor: String?,
) {
    fun requester(anchor: String): BringIntoViewRequester =
        registry.getOrPut(anchor) { BringIntoViewRequester() }

    @Composable
    fun entry(
        anchor: String,
        title: String,
        summary: String,
        icon: ImageVector,
        onClick: () -> Unit,
    ) {
        ArrowPreference(
            title = title,
            modifier = Modifier
                .bringIntoViewRequester(requester(anchor))
                .settingsAnchorHighlight(anchor, highlightedAnchor, colorScheme.onSurface)
                .sinkPressFeedback(),
            summary = summary,
            startAction = {
                Icon(
                    icon,
                    modifier = Modifier.padding(end = 6.dp),
                    contentDescription = title,
                    tint = colorScheme.onBackground
                )
            },
            onClick = onClick
        )
    }

    entry(
        anchor = SettingsSection.MODULE_SETTINGS_ENTRY,
        title = stringResource(R.string.settings_group_module),
        summary = stringResource(R.string.settings_group_module_summary),
        icon = Icons.Rounded.Extension,
        onClick = actions.onOpenModuleSettings
    )
    entry(
        anchor = SettingsSection.ROOT_SECURITY_ENTRY,
        title = stringResource(R.string.settings_group_root_security),
        summary = stringResource(R.string.settings_group_root_security_summary),
        icon = Icons.Rounded.Security,
        onClick = actions.onOpenRootSecurity
    )
    entry(
        anchor = SettingsSection.MAINTENANCE_ENTRY,
        title = stringResource(R.string.settings_group_maintenance),
        summary = stringResource(R.string.settings_group_maintenance_summary),
        icon = Icons.Rounded.BugReport,
        onClick = actions.onOpenMaintenance
    )
}
