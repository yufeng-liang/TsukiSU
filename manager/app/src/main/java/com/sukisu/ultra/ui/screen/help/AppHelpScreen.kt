package com.sukisu.ultra.ui.screen.help

import androidx.compose.animation.animateContentSize

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.AiAmbientCardBackdrop
import com.sukisu.ultra.ai.AiCardArrowMaterial
import com.sukisu.ultra.ai.AiCardArrowMiuix
import com.sukisu.ultra.ai.AiChatPrefill
import com.sukisu.ultra.ai.rememberAmbientResumedActive
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.component.miuix.SearchPager
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.rememberPageGlassBackdrop
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.settings.SettingsHighlight
import com.sukisu.ultra.ui.screen.settings.SettingsPage
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import com.sukisu.ultra.ui.screen.settings.settingsRouteFor
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.syncAfterListScroll
import com.sukisu.ultra.ui.util.rememberProgressiveBarBlurModifier
import com.sukisu.ultra.ui.util.rememberUniformBarBlurModifier
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSafeDrawing
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.viewmodel.MainActivityViewModel
import com.sukisu.ultra.ui.viewmodel.MainPagerConfig
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop


/** Material 搜索空态里十类可搜索范围的语义图标。 */
private fun helpScopeMaterialIcon(categoryId: String): ImageVector = when (categoryId) {
    "start" -> Icons.Rounded.Home
    "superuser" -> Icons.Rounded.AdminPanelSettings
    "module" -> Icons.Rounded.Extension
    "security" -> Icons.Rounded.Security
    "extensions" -> Icons.Rounded.Tune
    "appearance" -> Icons.Rounded.Palette
    "ai" -> Icons.Rounded.AutoAwesome
    "maintenance" -> Icons.Rounded.Build
    "glossary" -> Icons.Rounded.MenuBook
    else -> Icons.AutoMirrored.Rounded.HelpOutline
}

/** MIUIX 搜索空态里十类可搜索范围的语义图标，使用 MIUIX 自带 symbol。 */
private fun helpScopeSymbol(categoryId: String) = when (categoryId) {
    "start" -> MiuixIcons.Symbol.Rocket
    "superuser" -> MiuixIcons.Symbol.AccessControl
    "module" -> MiuixIcons.Symbol.Widget
    "security" -> MiuixIcons.Symbol.Security1
    "extensions" -> MiuixIcons.Symbol.Tune
    "appearance" -> MiuixIcons.Symbol.Theme
    "ai" -> MiuixIcons.Symbol.Ai
    "maintenance" -> MiuixIcons.Symbol.Maintenance
    "glossary" -> MiuixIcons.Symbol.Book
    else -> MiuixIcons.Symbol.Help
}

/** MIUIX 搜索展开后的初始空态：搜索图标 + 标题说明 + 可搜索范围分组卡片。 */
@Composable
private fun HelpSearchScopeMiuix(entries: List<AppHelpEntry>) {
    val counts = remember(entries) { entries.groupingBy { it.category }.eachCount() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            MiuixIcon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
        MiuixText(
            text = stringResource(R.string.app_help_search_scope_title),
            style = MiuixTheme.textStyles.title3,
            color = colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        MiuixText(
            text = stringResource(R.string.app_help_search_scope_hint),
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        MiuixText(
            text = stringResource(R.string.app_help_search_scope_section),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 4.dp),
        )
        HelpCategories.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { (categoryId, titleRes) ->
                    HelpSearchScopeTagMiuix(
                        categoryId = categoryId,
                        title = stringResource(titleRes),
                        count = counts[categoryId] ?: 0,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HelpSearchScopeTagMiuix(
    categoryId: String,
    title: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            MiuixIcon(
                painter = rememberSymbolPainter(helpScopeSymbol(categoryId)),
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            MiuixText(
                text = title,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MiuixText(
                text = stringResource(R.string.app_help_search_scope_count, count),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

/** Material 3 搜索展开后的初始空态，与 MIUIX 版信息层级保持一致。 */
@Composable
private fun HelpSearchScopeMaterial(entries: List<AppHelpEntry>) {
    val counts = remember(entries) { entries.groupingBy { it.category }.eachCount() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = stringResource(R.string.app_help_search_scope_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.app_help_search_scope_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = stringResource(R.string.app_help_search_scope_section),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
        )
        HelpCategories.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { (categoryId, titleRes) ->
                    HelpSearchScopeTagMaterial(
                        categoryId = categoryId,
                        title = stringResource(titleRes),
                        count = counts[categoryId] ?: 0,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HelpSearchScopeTagMaterial(
    categoryId: String,
    title: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = helpScopeMaterialIcon(categoryId),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.app_help_search_scope_count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun AppHelpScreen(navigator: Navigator, entryId: String? = null) {
    val context = LocalContext.current
    val entries = remember(context) { AppHelpIndex.entries(context) }
    val zh = remember { AppHelpIndex.isChinese() }
    val ambientActive = rememberAmbientResumedActive()
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    val mainViewModel: MainActivityViewModel = if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
    val askAi: (String) -> Unit = { prompt ->
        // 从帮助页进入助手必须新开会话，不沿用之前聊天记录；预填问题仍保留。
        AiChatPrefill.set(prompt, freshSession = true)
        // 帮助页可能是从助手打开的：栈里已有助手时 push 会被幂等跳过，变成点了没反应；
        // navigateTo 会弹回已有助手页，同时让紧随其后的预填生效。
        navigator.navigateTo(Route.AiAssistant)
    }
    val onAskAi: (AppHelpEntry?) -> Unit = { entry ->
        val prompt = if (entry == null) {
            context.getString(R.string.app_help_ask_ai_generic)
        } else {
            context.getString(R.string.app_help_ask_ai_entry, entry.title(zh))
        }
        askAi(prompt)
    }
    val openTarget: (String) -> Unit = { target ->
        when {
            target.startsWith("route:") -> {
                resolveHelpRoute(target.removePrefix("route:"))?.let { route ->
                    // 帮助页可能正压在目标页之上（例如从诊断与帮助进帮助又点回总览），
                    // push 对已在栈内的相同路由会静默跳过，必须用 navigateTo 回到已有页面或新开。
                    navigator.navigateTo(route)
                }
            }
            target.startsWith("settings:") -> {
                val anchor = target.removePrefix("settings:")
                if (anchor in SettingsSection.ALL) {
                    val page = SettingsSection.pageFor(anchor)
                    if (page == SettingsPage.APPEARANCE) {
                        mainViewModel.openMainPage(MainPagerConfig.LAST_PAGE_INDEX, anchor)
                        navigator.popUntil { it is Route.Main }
                    } else {
                        SettingsHighlight.request(anchor)
                        navigator.navigateTo(settingsRouteFor(page))
                    }
                }
            }
            target == "page:ai" -> onAskAi(null)
            target == "page:superuser" -> {
                mainViewModel.openMainPage(BottomBarDestination.SuperUser.ordinal, null)
                navigator.popUntil { it is Route.Main }
            }
            target == "page:module" -> {
                mainViewModel.openMainPage(BottomBarDestination.Module.ordinal, null)
                navigator.popUntil { it is Route.Main }
            }
            target == "page:main" -> {
                mainViewModel.openMainPage(BottomBarDestination.Home.ordinal, null)
                navigator.popUntil { it is Route.Main }
            }
        }
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> AppHelpMiuix(
            entries = entries,
            zh = zh,
            entryId = entryId,
            ambientActive = ambientActive,
            onBack = { navigator.pop() },
            onOpenTarget = openTarget,
            onAskAi = onAskAi,
        )
        UiMode.Material -> AppHelpMaterial(
            entries = entries,
            zh = zh,
            entryId = entryId,
            ambientActive = ambientActive,
            onBack = { navigator.pop() },
            onOpenTarget = openTarget,
            onAskAi = onAskAi,
        )
    }
}

@Composable
private fun MiuixHelpText(
    text: String,
    color: Color = colorScheme.onSurface,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MiuixTheme.textStyles.body1,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    MiuixText(
        text = text,
        color = color,
        modifier = modifier,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
    )
}

private const val HELP_COLLAPSED_MAX_LINES = 5
private val HelpInlineLinkGap = 6.dp

/** 正文拆成「前面按完整卡片宽度正常换行的部分」+「与展开/收起按钮同行的最后一段」。 */
private data class HelpInlineBodySplit(val prefix: String, val suffix: String)

/**
 * 折叠态拆分：前 N-1 行保留完整卡片宽度；第 N 行放进 Row，与右侧按钮共享一行。
 * 之前给整个 Text 加 end padding 会把每一行都压窄、右侧留出空白列，这里拆行后正常行不再预留按钮槽位。
 */
private fun splitCollapsedHelpBody(
    body: String,
    measurer: TextMeasurer,
    style: TextStyle,
    fullWidthPx: Int,
    maxLines: Int = HELP_COLLAPSED_MAX_LINES,
): HelpInlineBodySplit {
    val layout = measurer.measure(
        text = body,
        style = style,
        constraints = Constraints(maxWidth = fullWidthPx),
        maxLines = maxLines,
    )
    val lastLineIndex = (layout.lineCount - 1).coerceIn(0, maxLines - 1)
    if (lastLineIndex == 0) return HelpInlineBodySplit("", body)
    val prefixEnd = layout.getLineStart(lastLineIndex)
    if (prefixEnd <= 0 || prefixEnd >= body.length) return HelpInlineBodySplit("", body)
    return HelpInlineBodySplit(
        prefix = body.substring(0, prefixEnd).trimEnd('\n', '\r'),
        suffix = body.substring(prefixEnd).trimStart('\n', '\r'),
    )
}

/**
 * 展开态拆分：全文仍然不截断，但把最后一行调整为能塞进「按钮左侧可用宽度」的后缀，
 * 这样只有最后一行让出按钮位置，上方所有行继续使用完整卡片宽度。
 */
private fun splitExpandedHelpBody(
    body: String,
    measurer: TextMeasurer,
    style: TextStyle,
    fullWidthPx: Int,
    availableTextPx: Int,
): HelpInlineBodySplit {
    fun fits(suffix: String): Boolean = measurer.measure(
        text = suffix,
        style = style,
        maxLines = 1,
        softWrap = false,
    ).size.width <= availableTextPx

    val layout = measurer.measure(
        text = body,
        style = style,
        constraints = Constraints(maxWidth = fullWidthPx),
        maxLines = Int.MAX_VALUE,
    )
    val lastLineStart = layout.getLineStart((layout.lineCount - 1).coerceAtLeast(0))
        .coerceIn(0, body.length)
    val naturalLastLine = body.substring(lastLineStart)
    if (naturalLastLine.isEmpty() || fits(naturalLastLine)) {
        return HelpInlineBodySplit(
            prefix = body.substring(0, lastLineStart).trimEnd('\n', '\r'),
            suffix = naturalLastLine.trimStart('\n', '\r'),
        )
    }
    // 最后一行太长：从后往前找能放进按钮左侧宽度的最长后缀；找不到（极端字号）用最后一个完整字符兜底。
    var lo = lastLineStart + 1
    var hi = body.length - 1
    var cut = body.length - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (fits(body.substring(mid))) {
            cut = mid
            hi = mid - 1
        } else {
            lo = mid + 1
        }
    }
    // 不把代理对（emoji 等）拦腰截断；必要时把高位代理也放进后缀。
    while (cut > lastLineStart && Character.isLowSurrogate(body[cut])) {
        cut--
    }
    val safeCut = cut.coerceIn(lastLineStart, body.length - 1)
    return HelpInlineBodySplit(
        prefix = body.substring(0, safeCut).trimEnd('\n', '\r'),
        suffix = body.substring(safeCut).trimStart('\n', '\r'),
    )
}

/**
 * 帮助条目可折叠正文，MIUIX / Material 两套卡片共用同一套排版：
 * - 折叠时正文最多 5 行：前 4 行按卡片完整宽度换行，第 5 行与右侧「展开」按钮同一行，
 *   文字以省略号收尾且紧邻按钮；不额外占行、也不再给普通行预留按钮列。
 * - 展开后展示全文，只有最后一行让出按钮位置，「收起」仍在最后一行右对齐。
 * - 点击文案区域任意位置或按钮均可展开/折叠；折叠状态由调用方按条目 id 用 rememberSaveable 保存。
 */
@Composable
private fun HelpCollapsibleBody(
    body: String,
    bodyStyle: TextStyle,
    bodyColor: Color,
    linkStyle: TextStyle,
    linkColor: Color,
    collapsible: Boolean,
    expanded: Boolean,
    expandLabel: String,
    collapseLabel: String,
    onToggle: (Boolean) -> Unit,
) {
    if (!collapsible) {
        Text(
            text = body,
            style = bodyStyle,
            color = bodyColor,
            overflow = TextOverflow.Clip,
        )
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val displayBody = remember(body) { body.trimEnd('\n', '\r').ifEmpty { body } }
    if (displayBody.isBlank()) {
        Text(
            text = displayBody,
            style = bodyStyle,
            color = bodyColor,
            overflow = TextOverflow.Clip,
        )
        return
    }
    val linkLabel = if (expanded) collapseLabel else expandLabel
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        val fullWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val gapPx = with(density) { HelpInlineLinkGap.roundToPx() }
        val safetyPx = with(density) { 1.dp.roundToPx() }
        val labelWidthPx = measurer.measure(
            text = linkLabel,
            style = linkStyle,
            maxLines = 1,
            softWrap = false,
        ).size.width
        val availableTextPx = (fullWidthPx - labelWidthPx - gapPx - safetyPx).coerceAtLeast(1)
        val split = remember(
            displayBody,
            expanded,
            fullWidthPx,
            availableTextPx,
            density,
            bodyStyle.fontSize,
            bodyStyle.lineHeight,
            bodyStyle.fontWeight,
            bodyStyle.fontFamily,
        ) {
            if (expanded) {
                splitExpandedHelpBody(displayBody, measurer, bodyStyle, fullWidthPx, availableTextPx)
            } else {
                splitCollapsedHelpBody(displayBody, measurer, bodyStyle, fullWidthPx)
            }
        }
        val toggleCurrent = { onToggle(!expanded) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 整块文案区域（包括右侧空白）可展开/折叠，按钮自身点击会优先消费事件。
                .clickable { toggleCurrent() },
        ) {
            if (split.prefix.isNotEmpty()) {
                Text(
                    text = split.prefix,
                    style = bodyStyle,
                    color = bodyColor,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = split.suffix,
                    style = bodyStyle,
                    color = bodyColor,
                    maxLines = 1,
                    overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier
                        .weight(1f)
                        .alignByBaseline(),
                )
                Spacer(Modifier.width(HelpInlineLinkGap))
                Text(
                    text = linkLabel,
                    style = linkStyle,
                    color = linkColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .alignByBaseline()
                        .clickable(role = Role.Button) { toggleCurrent() },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// MIUIX
// ---------------------------------------------------------------------------

@Composable
private fun AppHelpMiuix(
    entries: List<AppHelpEntry>,
    zh: Boolean,
    entryId: String?,
    ambientActive: Boolean,
    onBack: () -> Unit,
    onOpenTarget: (String) -> Unit,
    onAskAi: (AppHelpEntry?) -> Unit,
) {
    val context = LocalContext.current
    val searchHint = stringResource(R.string.app_help_search_hint)
    val scrollBehavior = MiuixScrollBehavior()
    var selectedCat by rememberSaveable { mutableStateOf("start") }
    var searchStatus by rememberSaveable(stateSaver = SearchStatusSaver) {
        mutableStateOf(normalizeSearchStatus(SearchStatus(label = searchHint)))
    }
    val searchText = searchStatus.searchText
    var activeEntryId by rememberSaveable { mutableStateOf(entryId) }
    var jumpToken by rememberSaveable { mutableIntStateOf(0) }
    val targetEntry = remember(activeEntryId) { AppHelpIndex.byId(context, activeEntryId) }
    val mainListState = rememberLazyListState()
    val searchListState = key(searchText) { rememberLazyListState() }

    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (backdrop != null || hasCustomBackground) Color.Transparent else colorScheme.surface
    val filtered = remember(entries, selectedCat) { entries.filter { it.category == selectedCat } }
    val selectedCategoryLabel = stringResource(helpCategoryTitleRes(selectedCat))

    // 防抖查询：输入变化时取消上一次未完成的计算，延迟一小段时间再写结果状态；
    // 空查询立即回空列表，避免首帧残留旧结果。计算不阻塞界面。
    var searchResults by remember(entries) { mutableStateOf<List<AppHelpEntry>>(emptyList()) }
    LaunchedEffect(entries, searchText) {
        if (searchText.isBlank()) {
            searchResults = emptyList()
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        searchResults = withContext(Dispatchers.Default) { AppHelpIndex.search(entries, searchText, 40) }
    }
    val isSearchExpanded = searchStatus.shouldExpand()
    val isSearchCollapsed = searchStatus.isCollapsed()

    // 相关条目不再 push 新路由：直接切换当前分类并滚动到目标条目，返回键不会退回上一张帮助页。
    val openEntry: (AppHelpEntry) -> Unit = { entry ->
        activeEntryId = entry.id
        jumpToken += 1
        if (searchStatus.shouldExpand()) {
            searchStatus = normalizeSearchStatus(
                searchStatus.copy(current = SearchStatus.Status.COLLAPSING)
            )
        }
    }

    LaunchedEffect(entryId) {
        if (!entryId.isNullOrBlank() && activeEntryId != entryId) {
            activeEntryId = entryId
            jumpToken += 1
        }
    }
    LaunchedEffect(targetEntry?.id) {
        if (targetEntry != null) {
            selectedCat = targetEntry.category
        }
    }
    LaunchedEffect(activeEntryId, jumpToken, selectedCat, isSearchCollapsed, filtered) {
        if (isSearchCollapsed && targetEntry != null && targetEntry.category == selectedCat) {
            val index = filtered.indexOfFirst { it.id == targetEntry.id }
            if (index >= 0) {
                // 顶部有 AI 卡片 + 分类 chips 两个 item；让目标条目位于顶栏下方，不被遮挡。
                mainListState.scrollToItem(index + 2)
                // 代码滚动不会经过 nested scroll，顶栏状态不会跟着收起；这里手动同步为折叠态，
                // 否则大标题和透明顶栏会停留在展开态并盖在已滚动的列表上。
                withFrameNanos { }
                scrollBehavior.syncAfterListScroll(mainListState)
            }
        }
    }

    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBarVisible = !isSearchExpanded,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.app_help_title),
                    largeTitle = stringResource(R.string.app_help_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        MiuixIconButton(onClick = onBack) {
                            val layoutDirection = LocalLayoutDirection.current
                            MiuixIcon(
                                modifier = Modifier.graphicsLayer {
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    actions = {
                        MiuixIconButton(onClick = {
                            searchStatus = normalizeSearchStatus(
                                searchStatus.copy(
                                    searchText = "",
                                    current = SearchStatus.Status.EXPANDING,
                                )
                            )
                        }) {
                            MiuixIcon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                contentDescription = searchHint,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                )
            }
        },
        popupHost = {
            // 复用项目 SearchPager 的展开/收起动画与结果层：搜索栏替代顶栏，
            // 隐藏内置「取消」文字按钮，改由搜索框右侧叉号清除并收起。
            searchStatus.SearchPager(
                onSearchStatusChange = { next -> searchStatus = normalizeSearchStatus(next) },
                defaultResult = {
                    HelpSearchScopeMiuix(entries)
                },
                expandBar = { status, onStatusChange, _ ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        HelpSearchFieldMiuix(
                            status = status,
                            onStatusChange = onStatusChange,
                            backdrop = backdrop,
                        )
                    }
                },
                searchBarTopPadding = 6.dp,
                showCancelButton = false,
            ) {
                LazyColumn(
                    state = searchListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .overScrollVertical()
                        .padding(horizontal = 12.dp)
                        .imePadding(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    overscrollEffect = null,
                ) {
                    if (searchResults.isEmpty()) {
                        item(key = "search-empty") {
                            MiuixHelpText(
                                text = stringResource(R.string.app_help_empty),
                                color = colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    } else {
                        itemsIndexed(searchResults, key = { _, entry -> entry.id }) { index, entry ->
                            HelpEntryCardMiuix(
                                entry = entry,
                                index = index + 1,
                                categoryLabel = stringResource(helpCategoryTitleRes(entry.category)),
                                zh = zh,
                                onOpenTarget = onOpenTarget,
                                onOpenEntry = openEntry,
                                onAskAi = onAskAi,
                            )
                        }
                    }
                    item(key = "help-bottom-spacer") {
                        Spacer(modifier = Modifier.height(12.dp).stableNavigationBarsPadding())
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                state = mainListState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp)
                    .imePadding(),
                // 只设顶部内边距：内容会滚到透明顶栏下面，列表首项不会被顶栏遮挡。
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                overscrollEffect = null,
            ) {
                item(key = "ask-ai") {
                    AskAiCardMiuix(active = ambientActive, onAsk = { onAskAi(null) })
                }
                item(key = "categories") {
                    CategoryChipsMiuix(selected = selectedCat, onSelect = { selectedCat = it })
                }
                itemsIndexed(filtered, key = { _, entry -> entry.id }) { index, entry ->
                    HelpEntryCardMiuix(
                        entry = entry,
                        index = index + 1,
                        categoryLabel = selectedCategoryLabel,
                        zh = zh,
                        onOpenTarget = onOpenTarget,
                        onOpenEntry = openEntry,
                        onAskAi = onAskAi,
                    )
                }
                item(key = "help-bottom-spacer") {
                    Spacer(modifier = Modifier.height(12.dp).stableNavigationBarsPadding())
                }
            }
        }
    }
}

/** 搜索输入防抖延迟：连续打字时只保留最后一次查询，避免每次按键都重算全量索引。 */
private const val SEARCH_DEBOUNCE_MS = 140L

private val SearchStatusSaver = listSaver<SearchStatus, Any>(
    save = { status ->
        listOf(
            status.label,
            status.searchText,
            status.current.name,
            status.offsetY.value,
            status.resultStatus.name,
        )
    },
    restore = { values ->
        // 进程重建恢复出的保存值同样经过归一化：折叠态清空残留文本、回落 DEFAULT，
        // 避免首帧用旧文本算出结果而 resultStatus 仍是 DEFAULT。
        normalizeSearchStatus(
            SearchStatus(
                label = values[0] as String,
                searchText = values[1] as String,
                current = SearchStatus.Status.valueOf(values[2] as String),
                offsetY = Dp(values[3] as Float),
                resultStatus = SearchStatus.ResultStatus.valueOf(values[4] as String),
            )
        )
    },
)

/** 搜索状态归一化：空查询只展示范围提示，有查询才显示结果；收起时清空搜索词。 */
private fun normalizeSearchStatus(raw: SearchStatus): SearchStatus {
    val collapsing = raw.current == SearchStatus.Status.COLLAPSING ||
        raw.current == SearchStatus.Status.COLLAPSED
    val text = if (collapsing) "" else raw.searchText
    val resultStatus = when {
        collapsing || text.isBlank() -> SearchStatus.ResultStatus.DEFAULT
        else -> SearchStatus.ResultStatus.SHOW
    }
    return raw.copy(searchText = text, resultStatus = resultStatus)
}

@Composable
private fun HelpSearchFieldMiuix(
    status: SearchStatus,
    onStatusChange: (SearchStatus) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val isDark = colorScheme.background.luminance() < 0.5f
    val glassBackdrop = rememberPageGlassBackdrop(backdrop)
    LaunchedEffect(status.current) {
        when (status.current) {
            SearchStatus.Status.EXPANDING, SearchStatus.Status.EXPANDED ->
                focusRequester.requestFocus()
            SearchStatus.Status.COLLAPSING, SearchStatus.Status.COLLAPSED ->
                focusManager.clearFocus()
        }
    }
    BasicTextField(
        value = status.searchText,
        onValueChange = { onStatusChange(status.copy(searchText = it.take(AppHelpIndex.MAX_QUERY_LENGTH))) },
        singleLine = true,
        textStyle = TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = colorScheme.onSurface,
        ),
        cursorBrush = SolidColor(colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .heightIn(min = 45.dp)
            .focusRequester(focusRequester)
            .glassPanel(
                backdrop = glassBackdrop,
                shape = GlassShape(22.5.dp),
                style = GlassDefaults.style(isDark),
                material = GlassSearchOverlayDefaults.material(),
                stroke = GlassTopAppBarDefaults.buttonStroke(),
                shading = false,
                fallback = Modifier.background(backgroundAwareColor(colorScheme.surfaceContainerHigh), CircleShape),
            ),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiuixIcon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .padding(start = 16.dp, end = 8.dp),
                    tint = colorScheme.onSurfaceContainerHigh,
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (status.searchText.isEmpty()) {
                        MiuixText(
                            text = stringResource(R.string.app_help_search_hint),
                            style = MiuixTheme.textStyles.body1,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
                // 搜索框右侧常驻叉号：清除当前输入并收起搜索，恢复标题栏 + 搜索图标。
                MiuixIcon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = stringResource(R.string.app_help_search_close),
                    tint = colorScheme.onSurface,
                    modifier = Modifier
                        .size(44.dp)
                        .padding(start = 8.dp, end = 14.dp)
                        .clickable(
                            role = Role.Button,
                            interactionSource = null,
                            indication = null,
                        ) {
                            focusManager.clearFocus()
                            onStatusChange(
                                status.copy(
                                    searchText = "",
                                    current = SearchStatus.Status.COLLAPSING,
                                )
                            )
                        },
                )
            }
        },
    )
}

private class AskAiCardPressState(
    val interactionSource: MutableInteractionSource,
    val scale: Float,
    val overlayProgress: Float,
)

/**
 * 「问 AI」动态卡片的按压反馈：按下时整卡略微缩小并叠一层主题状态层。
 * OS3 动态背景会盖住默认水波纹，所以显式做缩放 + 状态层，浅色/深色主题用
 * onBackground 自动取反，保证两套主题都明显但不刺眼。
 */
@Composable
private fun rememberAskAiCardPressState(): AskAiCardPressState {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 170),
        label = "askAiCardPressScale",
    )
    val overlayProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 170),
        label = "askAiCardPressOverlay",
    )
    return AskAiCardPressState(interactionSource, scale, overlayProgress)
}

@Composable
private fun Modifier.askAiCardPress(
    press: AskAiCardPressState,
    shape: RoundedCornerShape,
    overlayColor: Color,
    onClick: () -> Unit,
): Modifier = this
    .graphicsLayer {
        scaleX = press.scale
        scaleY = press.scale
    }
    .clip(shape)
    .clickable(
        interactionSource = press.interactionSource,
        indication = LocalIndication.current,
        role = Role.Button,
        onClick = onClick,
    )
    .drawWithContent {
        drawContent()
        if (press.overlayProgress > 0f) {
            drawRect(overlayColor.copy(alpha = overlayColor.alpha * press.overlayProgress))
        }
    }

@Composable
private fun AskAiCardMiuix(active: Boolean, onAsk: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val press = rememberAskAiCardPressState()
    val pressOverlay = colorScheme.onBackground.copy(alpha = 0.16f)
    AiAmbientCardBackdrop(
        modifier = Modifier
            .fillMaxWidth()
            .askAiCardPress(
                press = press,
                shape = shape,
                overlayColor = pressOverlay,
                onClick = onAsk,
            ),
        active = active,
    ) { logoBlendModifier ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 整卡铺动态背景；左侧不再放 AI 头像，只保留一个小星标代表 AI 语义。
            Icon(
                painter = painterResource(R.drawable.ic_ai_assistant_logo),
                contentDescription = null,
                tint = colorScheme.onBackground,
                modifier = Modifier
                    .size(22.dp)
                    .then(logoBlendModifier),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MiuixHelpText(
                    text = stringResource(R.string.app_help_ask_ai_title),
                    color = colorScheme.onBackground,
                    style = MiuixTheme.textStyles.headline1,
                    modifier = logoBlendModifier,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MiuixHelpText(
                    text = stringResource(R.string.app_help_ask_ai_subtitle),
                    color = colorScheme.onBackground,
                    style = MiuixTheme.textStyles.body2,
                    modifier = logoBlendModifier,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AiCardArrowMiuix(
                iconOnly = true,
                logoBlendModifier = logoBlendModifier,
            )
        }
    }
}

@Composable
private fun CategoryChipsMiuix(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HelpCategories.forEach { (id, res) ->
            val isSelected = id == selected
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colorScheme.primary else colorScheme.surfaceContainerHigh)
                    .clickable(role = Role.Button) { onSelect(id) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                MiuixHelpText(
                    text = stringResource(res),
                    color = if (isSelected) colorScheme.onPrimary else colorScheme.onSurfaceContainerHigh,
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
    }
}

@Composable
private fun HelpActionButtonMiuix(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(
                if (primary) colorScheme.primary.copy(alpha = 0.12f)
                else colorScheme.surfaceContainerHigh
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        MiuixHelpText(
            text = text,
            color = if (primary) colorScheme.primary else colorScheme.onSurface,
            style = MiuixTheme.textStyles.body2.copy(
                fontWeight = if (primary) FontWeight.Bold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun HelpMetaChipsMiuix(index: Int, categoryLabel: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colorScheme.primary.copy(alpha = 0.12f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            MiuixHelpText(
                text = String.format(java.util.Locale.ROOT, "%02d", index),
                color = colorScheme.primary,
                style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colorScheme.surfaceContainerHigh)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            MiuixHelpText(
                text = categoryLabel,
                color = colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RelatedEntriesRowMiuix(
    related: List<String>,
    zh: Boolean,
    onOpenEntry: (AppHelpEntry) -> Unit,
) {
    val context = LocalContext.current
    val items = remember(related, zh) {
        related.mapNotNull { id -> AppHelpIndex.byId(context, id)?.let { it to it.title(zh) } }
    }
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MiuixHelpText(
            text = stringResource(R.string.app_help_related),
            color = colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.footnote1,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEach { (entry, title) ->
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button) { onOpenEntry(entry) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MiuixHelpText(
                        text = title,
                        color = colorScheme.onSurface,
                        style = MiuixTheme.textStyles.footnote1,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpEntryCardMiuix(
    entry: AppHelpEntry,
    index: Int,
    categoryLabel: String,
    zh: Boolean,
    onOpenTarget: (String) -> Unit,
    onOpenEntry: (AppHelpEntry) -> Unit,
    onAskAi: (AppHelpEntry?) -> Unit,
) {
    val body = entry.body(zh)
    val example = entry.example(zh)
    val path = entry.path(zh)
    val collapsible = remember(entry.id, body) {
        if (zh) body.length > 128 else body.length > 240
    }
    // 以条目 id 作为保存键：分类/搜索切换后懒列表按位置复用条目时，不会把上一条目的展开状态串过来。
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // 按钮组只相对前两行「分类 chips + 标题」垂直居中；路径在下方单独一行，
            // 不参与按钮对齐，避免路径把按钮整体往下拉。
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        HelpMetaChipsMiuix(index = index, categoryLabel = categoryLabel)
                        MiuixHelpText(
                            text = entry.title(zh),
                            style = MiuixTheme.textStyles.headline1,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 顺序按需求：最右「去设置」，其左「问 AI」；无 target 时只保留「问 AI」。
                        HelpActionButtonMiuix(
                            text = stringResource(R.string.app_help_ask_ai_short),
                            primary = false,
                            onClick = { onAskAi(entry) },
                        )
                        if (!entry.target.isNullOrBlank()) {
                            HelpActionButtonMiuix(
                                text = stringResource(R.string.app_help_go_settings),
                                primary = true,
                                onClick = { onOpenTarget(entry.target) },
                            )
                        }
                    }
                }
                if (path.isNotBlank()) {
                    MiuixHelpText(
                        text = path,
                        color = colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                    )
                }
            }
            HelpCollapsibleBody(
                body = body,
                bodyStyle = MiuixTheme.textStyles.body1.copy(lineHeight = 21.sp),
                bodyColor = colorScheme.onSurface,
                linkStyle = MiuixTheme.textStyles.body1.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp,
                ),
                linkColor = colorScheme.primary,
                collapsible = collapsible,
                expanded = expanded,
                expandLabel = stringResource(R.string.app_help_expand),
                collapseLabel = stringResource(R.string.app_help_collapse),
                onToggle = { expanded = it },
            )
            if (example.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceContainer)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    MiuixHelpText(
                        text = stringResource(R.string.app_help_example_prefix) + example,
                        color = colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1.copy(lineHeight = 19.sp),
                    )
                }
            }
            if (entry.related.isNotEmpty()) {
                RelatedEntriesRowMiuix(entry.related, zh, onOpenEntry)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Material 3
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppHelpMaterial(
    entries: List<AppHelpEntry>,
    zh: Boolean,
    entryId: String?,
    ambientActive: Boolean,
    onBack: () -> Unit,
    onOpenTarget: (String) -> Unit,
    onAskAi: (AppHelpEntry?) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    var selectedCat by rememberSaveable { mutableStateOf("start") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var activeEntryId by rememberSaveable { mutableStateOf(entryId) }
    var jumpToken by rememberSaveable { mutableIntStateOf(0) }
    val targetEntry = remember(activeEntryId) { AppHelpIndex.byId(context, activeEntryId) }
    val mainListState = rememberLazyListState()
    val searchListState = key(query) { rememberLazyListState() }
    val listState: LazyListState = if (searching) searchListState else mainListState

    val filtered = remember(entries, selectedCat) { entries.filter { it.category == selectedCat } }
    val selectedCategoryLabel = stringResource(helpCategoryTitleRes(selectedCat))

    // 防抖查询：输入变化时取消上一次未完成的计算，延迟一小段时间再写结果状态；
    // 空查询立即回空列表，避免首帧残留旧结果。计算不阻塞界面。
    var results by remember(entries) { mutableStateOf<List<AppHelpEntry>>(emptyList()) }
    LaunchedEffect(entries, query) {
        if (query.isBlank()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        results = withContext(Dispatchers.Default) { AppHelpIndex.search(entries, query, 40) }
    }

    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val progressiveBlur = enableBlur && LocalEnableProgressiveBlur.current && isRuntimeShaderSupported()
    val backdrop = rememberBlurBackdrop(
        enableBlur,
        // Material 顶栏/搜索框和页面底色都取 Material surfaceContainer，不能沿用 Miuix surface，
        // 否则采样层的 backgroundColor 会把整个页面内容区域刷成浅色。
        surfaceColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    val fieldShape = RoundedCornerShape(28.dp)
    // 搜索框区域：渐进模糊优先，其次均匀模糊；都不可用时退实底。全部复用项目模糊体系。
    val searchFieldBlurModifier = when {
        progressiveBlur && backdrop != null -> rememberProgressiveBarBlurModifier(
            backdrop = backdrop,
            gradient = ProgressiveBlur.Top,
            tint = MaterialTheme.colorScheme.surfaceContainer,
            tintAlpha = 0.82f,
            shape = fieldShape,
        )
        enableBlur && backdrop != null -> rememberUniformBarBlurModifier(
            backdrop = backdrop,
            tint = MaterialTheme.colorScheme.surfaceContainer,
            tintAlpha = 0.82f,
            shape = fieldShape,
        )
        else -> Modifier.background(
            backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
            fieldShape,
        )
    }

    // 相关条目页内跳转：切换分类并滚动到目标条目，不再 push 新帮助页。
    val openEntry: (AppHelpEntry) -> Unit = { entry ->
        activeEntryId = entry.id
        jumpToken += 1
        searching = false
        query = ""
    }

    LaunchedEffect(entryId) {
        if (!entryId.isNullOrBlank() && activeEntryId != entryId) {
            activeEntryId = entryId
            jumpToken += 1
        }
    }
    LaunchedEffect(targetEntry?.id) {
        if (targetEntry != null) {
            selectedCat = targetEntry.category
            searching = false
            query = ""
        }
    }
    LaunchedEffect(activeEntryId, jumpToken, selectedCat, searching, filtered) {
        if (!searching && targetEntry != null && targetEntry.category == selectedCat) {
            val index = filtered.indexOfFirst { it.id == targetEntry.id }
            if (index >= 0) {
                mainListState.scrollToItem(index + 2)
                // 代码滚动不经过 nested scroll，复用共享扩展按列表真实位置对齐大标题顶栏。
                withFrameNanos { }
                scrollBehavior.syncAfterListScroll(mainListState)
            }
        }
    }
    LaunchedEffect(searching) {
        if (searching) {
            focusRequester.requestFocus()
        } else {
            focusManager.clearFocus()
        }
    }

    ExpressiveScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            if (searching) {
                val headerSolid = backdrop == null || (!progressiveBlur && !enableBlur)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (headerSolid) {
                                Modifier.background(
                                    backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainer)
                                )
                            } else {
                                Modifier
                            }
                        )
                        .windowInsetsPadding(
                            WindowInsets.stableSafeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 搜索展开后顶栏只保留搜索框（不再显示返回按钮/标题）；右侧叉号清除并收起。
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(AppHelpIndex.MAX_QUERY_LENGTH) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .focusRequester(focusRequester)
                            .then(searchFieldBlurModifier),
                        singleLine = true,
                        shape = fieldShape,
                        placeholder = { Text(stringResource(R.string.app_help_search_hint)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                searching = false
                                query = ""
                                focusManager.clearFocus()
                            }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.app_help_search_close),
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    )
                }
            } else {
                LargeFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.app_help_title)) },
                    navigationIcon = { TopBarBackButton(onClick = onBack) },
                    actions = {
                        IconButton(onClick = { searching = true }) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.app_help_search_hint),
                            )
                        }
                    },
                    colors = expressiveTopAppBarColors(),
                    windowInsets = WindowInsets.stableSafeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    ),
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    // 搜索展开后内容区域从搜索框下方开始，避免滚动时内容钻到搜索框/状态栏上方；
                    // 非搜索态仍保留顶部 contentPadding，让列表内容滚动到透明大标题栏下方。
                    .then(
                        if (searching) {
                            Modifier.padding(top = paddingValues.calculateTopPadding())
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 16.dp)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .imePadding(),
                contentPadding = PaddingValues(
                    top = if (searching) 8.dp else paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (searching) {
                    if (query.isBlank()) {
                        item(key = "search-scope-hint") {
                            HelpSearchScopeMaterial(entries)
                        }
                    } else if (results.isEmpty()) {
                        item(key = "search-empty") {
                            Text(
                                text = stringResource(R.string.app_help_empty),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    } else {
                        itemsIndexed(results, key = { _, entry -> entry.id }) { index, entry ->
                            HelpEntryCardMaterial(
                                entry = entry,
                                index = index + 1,
                                categoryLabel = stringResource(helpCategoryTitleRes(entry.category)),
                                zh = zh,
                                onOpenTarget = onOpenTarget,
                                onOpenEntry = openEntry,
                                onAskAi = onAskAi,
                            )
                        }
                    }
                } else {
                    item(key = "ask-ai") {
                        AskAiCardMaterial(active = ambientActive, onAsk = { onAskAi(null) })
                    }
                    item(key = "categories") {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HelpCategories.forEach { (id, res) ->
                                val isSelected = id == selectedCat
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                        .clickable(role = Role.Button) { selectedCat = id }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(res),
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(filtered, key = { _, entry -> entry.id }) { index, entry ->
                        HelpEntryCardMaterial(
                            entry = entry,
                            index = index + 1,
                            categoryLabel = selectedCategoryLabel,
                            zh = zh,
                            onOpenTarget = onOpenTarget,
                            onOpenEntry = openEntry,
                            onAskAi = onAskAi,
                        )
                    }
                }
                item(key = "help-bottom-spacer") {
                    Spacer(modifier = Modifier.height(12.dp).stableNavigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun AskAiCardMaterial(active: Boolean, onAsk: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val press = rememberAskAiCardPressState()
    val pressOverlay = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.16f)
    AiAmbientCardBackdrop(
        modifier = Modifier
            .fillMaxWidth()
            .askAiCardPress(
                press = press,
                shape = shape,
                overlayColor = pressOverlay,
                onClick = onAsk,
            ),
        active = active,
    ) { logoBlendModifier ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_ai_assistant_logo),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(22.dp)
                    .then(logoBlendModifier),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_help_ask_ai_title),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = logoBlendModifier,
                )
                Text(
                    text = stringResource(R.string.app_help_ask_ai_subtitle),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = logoBlendModifier,
                )
            }
            AiCardArrowMaterial(
                iconOnly = true,
                logoBlendModifier = logoBlendModifier,
            )
        }
    }
}

@Composable
private fun HelpActionButtonMaterial(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(
                if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (primary) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun HelpMetaChipsMaterial(index: Int, categoryLabel: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = String.format(java.util.Locale.ROOT, "%02d", index),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = categoryLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RelatedEntriesRowMaterial(
    related: List<String>,
    zh: Boolean,
    onOpenEntry: (AppHelpEntry) -> Unit,
) {
    val context = LocalContext.current
    val items = remember(related, zh) {
        related.mapNotNull { id -> AppHelpIndex.byId(context, id)?.let { it to it.title(zh) } }
    }
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.app_help_related),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEach { (entry, title) ->
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(role = Role.Button) { onOpenEntry(entry) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpEntryCardMaterial(
    entry: AppHelpEntry,
    index: Int,
    categoryLabel: String,
    zh: Boolean,
    onOpenTarget: (String) -> Unit,
    onOpenEntry: (AppHelpEntry) -> Unit,
    onAskAi: (AppHelpEntry?) -> Unit,
) {
    val body = entry.body(zh)
    val example = entry.example(zh)
    val path = entry.path(zh)
    val collapsible = remember(entry.id, body) {
        if (zh) body.length > 128 else body.length > 240
    }
    // 以条目 id 作为保存键：分类/搜索切换后懒列表按位置复用条目时，不会把上一条目的展开状态串过来。
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // 按钮组只相对前两行「分类 chips + 标题」垂直居中；路径在下方单独一行，
            // 不参与按钮对齐，避免路径把按钮整体往下拉。
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        HelpMetaChipsMaterial(index = index, categoryLabel = categoryLabel)
                        Text(
                            text = entry.title(zh),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 顺序按需求：最右「去设置」，其左「问 AI」；无 target 时只保留「问 AI」。
                        HelpActionButtonMaterial(
                            text = stringResource(R.string.app_help_ask_ai_short),
                            primary = false,
                            onClick = { onAskAi(entry) },
                        )
                        if (!entry.target.isNullOrBlank()) {
                            HelpActionButtonMaterial(
                                text = stringResource(R.string.app_help_go_settings),
                                primary = true,
                                onClick = { onOpenTarget(entry.target) },
                            )
                        }
                    }
                }
                if (path.isNotBlank()) {
                    Text(
                        text = path,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HelpCollapsibleBody(
                body = body,
                bodyStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                bodyColor = MaterialTheme.colorScheme.onSurface,
                linkStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp,
                ),
                linkColor = MaterialTheme.colorScheme.primary,
                collapsible = collapsible,
                expanded = expanded,
                expandLabel = stringResource(R.string.app_help_expand),
                collapseLabel = stringResource(R.string.app_help_collapse),
                onToggle = { expanded = it },
            )
            if (example.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_help_example_prefix) + example,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (entry.related.isNotEmpty()) {
                RelatedEntriesRowMaterial(entry.related, zh, onOpenEntry)
            }
        }
    }
}