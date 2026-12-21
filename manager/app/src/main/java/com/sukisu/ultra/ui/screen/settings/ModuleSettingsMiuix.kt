package com.sukisu.ultra.ui.screen.settings

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.ModuleContributionPrefs
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.awaitProgrammaticScroll
import com.sukisu.ultra.ui.util.syncAfterListScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop


import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.util.oneShotSource
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// ---------------------------------------------------------------------------
// 三个二级页（模块设置 / Root 与安全 / 维护）共用的列表骨架。
// 之所以放在这个文件：它是第一批落地的页面之一，其余两页直接用同包 internal。
// ---------------------------------------------------------------------------

/**
 * 分段位置：同一张卡的相邻行拼起来，只让首段 / 末段带圆角。
 *
 * LazyColumn 里不能把整卡塞进一个 item（AGENTS 第 9 条），所以卡片观感靠这个位置拼：
 * 首段圆上角、末段圆下角、单行四角全圆、中间段方角。
 */
internal enum class MiuixSettingsSegmentPosition { Single, Top, Middle, Bottom }

/** 列表里的一项：可跳转的行（带锚点），或者一句小节标题。 */
internal class MiuixSettingsSlot(
    val key: String,
    val anchor: String? = null,
    val headerRes: Int? = null,
    val position: MiuixSettingsSegmentPosition = MiuixSettingsSegmentPosition.Middle,
    /** 行体自己就是一张卡（例如临时 Root 偏好块），不能再套分角背景。 */
    val selfCard: Boolean = false,
    /** 一镜到底：这一行点击后推入的目标路由；null 表示这一行不参与共享元素展开。 */
    val sourceRoute: NavKey? = null,
    /** 同一来源页里同一目标的多个绑定之间必须唯一（这里直接用锚点）。 */
    val sourceKey: String? = null,
    val row: (@Composable () -> Unit)? = null,
)

/**
 * 追加一张卡：行序即 item 顺序，分段位置在这里算好，页面里不用手写 Top / Bottom。
 *
 * @param rows 卡片里的行，元素是「锚点 to 行体」。
 * @param extra 有条件才出现的末行；vararg 拼不出条件行，所以单独留一个入口。
 */
internal fun MutableList<MiuixSettingsSlot>.miuixSettingsGroup(
    vararg rows: Pair<String, @Composable () -> Unit>,
    extra: Pair<String, @Composable () -> Unit>? = null,
    /** 本组里哪些行点击后会进行导航（锚点 to 目标路由），供一镜到底记录源卡片。 */
    sourceRoutes: Map<String, NavKey> = emptyMap(),
) {
    val all = if (extra == null) rows.toList() else rows.toList() + extra
    all.forEachIndexed { index, (anchor, content) ->
        val position = when {
            all.size == 1 -> MiuixSettingsSegmentPosition.Single
            index == 0 -> MiuixSettingsSegmentPosition.Top
            index == all.lastIndex -> MiuixSettingsSegmentPosition.Bottom
            else -> MiuixSettingsSegmentPosition.Middle
        }
        val route = sourceRoutes[anchor]
        add(
            MiuixSettingsSlot(
                key = anchor,
                anchor = anchor,
                position = position,
                sourceRoute = route,
                sourceKey = if (route != null) "miuix-settings-$anchor" else null,
                row = content,
            ),
        )
    }
}

/** 追加一行自带卡片的设置：行体自己画 AppCard，高亮只能改成描边。 */
internal fun MutableList<MiuixSettingsSlot>.miuixSettingsSelfCardGroup(
    anchor: String,
    row: @Composable () -> Unit,
) {
    add(
        MiuixSettingsSlot(
            key = anchor,
            anchor = anchor,
            position = MiuixSettingsSegmentPosition.Single,
            selfCard = true,
            row = row,
        ),
    )
}

/** 追加一句小节标题：SmallTitle 自带上下留白，这里不再补 Spacer。 */
internal fun MutableList<MiuixSettingsSlot>.miuixSettingsHeader(
    @StringRes titleRes: Int,
) {
    add(MiuixSettingsSlot(key = "header-" + titleRes, headerRes = titleRes))
}

/**
 * 行首图标：miuix 的 Icon 组件，和 SettingPagerMiuix 一样留 6.dp 行距。
 *
 * 图标沿用的是 Material icons：仓库现有的 MiuixIcons 里没有本页这些语义
 * （memory / developer mode / security / policy / adb / verified user …），
 * 换图标只改这里的调用点，不影响布局。禁用态由调用方传 tint。
 */
@Composable
internal fun MiuixSettingsRowIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color = colorScheme.onBackground,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.padding(end = 6.dp),
    )
}

@Composable
internal fun MiuixSettingsRowIcon(
    painter: androidx.compose.ui.graphics.painter.Painter,
    contentDescription: String?,
    tint: Color = colorScheme.onBackground,
) {
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.padding(end = 6.dp),
    )
}

/**
 * 一行的分角背景。
 *
 * 高亮统一成「按压态」的中性灰：在行底色上叠 10% onSurface，和一级页（关于/备份那些入口）
 * 用的是同一套语言，不再整行换成强调色——那层蓝在设置页里太抢眼。用颜色混合而不是再铺一层
 * 半透明，圆角和分组外轮廓都不会被盖住。
 *
 * 形状用 RoundedCornerShape 分角（圆角取卡片默认 16.dp）：AGENTS 第 2 条本来要求 squircle，
 * 但这套 miuix（0.9.4）没有可分角的 squircle 重载可核实，换回 squircle 只需要改这一个函数。
 */
@Composable
internal fun MiuixSettingsSegment(
    position: MiuixSettingsSegmentPosition,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    sourceRoute: NavKey? = null,
    sourceKey: String? = null,
    content: @Composable () -> Unit,
) {
    val highlightProgress by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "miuixSettingsRowHighlight",
    )
    val container = lerp(
        backgroundAwareColor(colorScheme.surfaceContainer),
        colorScheme.onSurface,
        0.10f * highlightProgress,
    )
    val corner = CardDefaults.CornerRadius
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val shape = when (position) {
        MiuixSettingsSegmentPosition.Single -> RoundedCornerShape(corner)
        MiuixSettingsSegmentPosition.Top -> RoundedCornerShape(topStart = corner, topEnd = corner)
        MiuixSettingsSegmentPosition.Bottom -> RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
        MiuixSettingsSegmentPosition.Middle -> RoundedCornerShape(0.dp)
    }
    // 水平 12.dp 是卡片到屏幕边缘的距离；只有整张卡的末段才补 12.dp 底边距，
    // 组内相邻行必须严丝合缝，否则一张卡会被切成好几张漂浮小卡
    val outerSpacing = if (
        position == MiuixSettingsSegmentPosition.Bottom || position == MiuixSettingsSegmentPosition.Single
    ) {
        Modifier.padding(bottom = 12.dp)
    } else {
        Modifier
    }
    val edge = GlassEdgeStrokes.forTheme(isDark)
    val sourceModifier = Modifier.oneShotSource(
        route = sourceRoute,
        containerColor = backgroundAwareColor(colorScheme.surfaceContainer),
        shape = shape,
        sourceKey = sourceKey,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .then(outerSpacing)
            .then(sourceModifier)
            // 先裁再铺底色：段内的点按涟漪也必须被裁进圆角，不然会从方角溢出来
            .clip(shape)
            .background(color = container, shape = shape)
            .drawWithContent {
                drawContent()
                drawSettingsGroupEdge(position = position, corner = corner, stroke = edge)
            },
    ) {
        content()
    }
}

/**
 * 只画整组分段卡的外轮廓：段与段之间不再重复描边，避免内部出现横线。
 * 顶段保留上圆角和左右边，中段只留左右边，底段保留下圆角和左右边。
 */
private fun DrawScope.drawSettingsGroupEdge(
    position: MiuixSettingsSegmentPosition,
    corner: Dp,
    stroke: EdgeStroke,
) {
    val strokeWidth = stroke.width.toPx()
    val half = strokeWidth / 2f
    val radius = (corner.toPx() - half).coerceAtLeast(0f)
    val width = size.width
    val height = size.height
    if (position == MiuixSettingsSegmentPosition.Single) {
        drawRoundRect(
            color = stroke.color,
            topLeft = Offset(half, half),
            size = Size(
                width = (width - strokeWidth).coerceAtLeast(0f),
                height = (height - strokeWidth).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = strokeWidth),
        )
        return
    }
    val path = Path().apply {
        when (position) {
            MiuixSettingsSegmentPosition.Top -> {
                moveTo(half, height)
                lineTo(half, radius + half)
                quadraticBezierTo(half, half, radius + half, half)
                lineTo(width - radius - half, half)
                quadraticBezierTo(width - half, half, width - half, radius + half)
                lineTo(width - half, height)
            }

            MiuixSettingsSegmentPosition.Middle -> {
                moveTo(half, 0f)
                lineTo(half, height)
                moveTo(width - half, 0f)
                lineTo(width - half, height)
            }

            MiuixSettingsSegmentPosition.Bottom -> {
                moveTo(half, 0f)
                lineTo(half, height - radius - half)
                quadraticBezierTo(half, height - half, radius + half, height - half)
                lineTo(width - radius - half, height - half)
                quadraticBezierTo(width - half, height - half, width - half, height - radius - half)
                lineTo(width - half, 0f)
            }

            MiuixSettingsSegmentPosition.Single -> Unit
        }
    }
    drawPath(path = path, color = stroke.color, style = Stroke(width = strokeWidth))
}

/**
 * 一行可跳转设置。
 *
 * requester 必须在这个 item 自己的组合里创建：LazyColumn 是惰性组合的，
 * 目标行还没被组合过时页面级滚动找不到 requester，只能先按已知下标滚过去。
 */
@Composable
internal fun MiuixSettingsRow(
    anchor: String,
    highlightAnchor: String?,
    onHighlightConsumed: () -> Unit,
    position: MiuixSettingsSegmentPosition,
    sourceRoute: NavKey? = null,
    sourceKey: String? = null,
    content: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    val targeted = highlightAnchor == anchor
    var highlighted by remember { mutableStateOf(false) }

    LaunchedEffect(targeted, anchor) {
        if (!targeted) {
            // 高亮被别的行抢走或已消费：别留一盏不会熄灭的灯
            highlighted = false
            return@LaunchedEffect
        }
        requester.bringIntoView()
        highlighted = true
        // 和一级页同一个节奏：亮 2 秒就撤
        delay(2_000)
        highlighted = false
        onHighlightConsumed()
    }

    MiuixSettingsSegment(
        position = position,
        highlighted = highlighted,
        modifier = Modifier.bringIntoViewRequester(requester),
        sourceRoute = sourceRoute,
        sourceKey = sourceKey,
    ) {
        content()
    }
}

/**
 * 自带卡片的行（临时 Root 偏好块自己就是一张 AppCard）。
 *
 * 这类行改不了行体底色，所以高亮改成在卡片上盖一层 10% 中性色（按压态同款），
 * 不再画蓝色描边。覆盖层要避开行体自带的 12dp 顶部间距，否则会盖到卡片外面。
 */
@Composable
internal fun MiuixSettingsSelfCardRow(
    anchor: String,
    highlightAnchor: String?,
    onHighlightConsumed: () -> Unit,
    content: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    val targeted = highlightAnchor == anchor
    var highlighted by remember { mutableStateOf(false) }

    LaunchedEffect(targeted, anchor) {
        if (!targeted) {
            highlighted = false
            return@LaunchedEffect
        }
        requester.bringIntoView()
        highlighted = true
        delay(2_000)
        highlighted = false
        onHighlightConsumed()
    }

    // 高亮改成在卡片上盖一层 10% onSurface 的**半透明**叠层（按压态同款）。
    // 不能像普通行那样用 lerp 混成不透明色：这张卡改不了自身底色，叠层是画在卡片内容之上的，
    // 不透明色会把卡片里的文字整个盖住。半透明叠层在卡片底色上的混合结果与 lerp 一致，
    // 文字只是被轻微提亮，依然清晰可读。
    val highlightProgress by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "miuixSettingsSelfCardHighlight",
    )
    val overlayColor = colorScheme.onSurface.copy(alpha = 0.10f * highlightProgress)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            // 自带卡片的行没有段落容器替它收尾，这里补上卡片之间的 12 dp 间距
            .padding(bottom = 12.dp)
            .bringIntoViewRequester(requester),
    ) {
        content()
        // 只让开行体顶部那 12.dp 外边距；底部不能再让，否则卡片下沿会留一条没被盖住的边。
        // matchParentSize 量的是别处 padding 之后的区域，行末 12.dp 的卡片间距本来就不在里面。
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = 12.dp)
                .background(overlayColor, RoundedCornerShape(CardDefaults.CornerRadius)),
        )
    }
}

/**
 * 页面级跳转：先按已知槽位下标滚过去，行自己的 requester 再把行体精确带进视野。
 *
 * 目标行在当前状态下不存在（例如内置 Zygisk 面板被关掉）时直接消费掉高亮，避免反复重试。
 *
 * `scrollToItem` 不产生嵌套滚动增量，顶栏不会自己收起，所以跳完必须手动对齐一次，
 * 否则从搜索跳进来时大标题会压在目标行上（列表是 contentPadding，内容本来就穿过栏底）。
 */
@Composable
internal fun MiuixSettingsHighlightScroll(
    listState: LazyListState,
    slots: List<MiuixSettingsSlot>,
    highlightAnchor: String?,
    onHighlightConsumed: () -> Unit,
    scrollBehavior: ScrollBehavior,
    topOffsetPx: Int = 0,
) {
    LaunchedEffect(highlightAnchor, topOffsetPx) {
        val anchor = highlightAnchor ?: return@LaunchedEffect
        val index = slots.indexOfFirst { it.anchor == anchor }
        // 负偏移把目标行压到顶栏下沿：顶栏是半透明的，滚到下标 0 会把行整条藏在标题后面
        if (index < 0) {
            onHighlightConsumed()
        } else {
            listState.scrollToItem(index, -topOffsetPx)
            scrollBehavior.syncAfterListScroll(listState)
            // 行级 requester 的 bringIntoView 是异步 Relocation，可能再拉动列表（甚至拉回顶部）；
            // 等滚动落定后按真实位置二次对齐，避免顶栏停在展开态、内容已滑到标题下面。
            launch {
                awaitProgrammaticScroll { listState.isScrollInProgress }
                scrollBehavior.syncAfterListScroll(listState)
            }
        }
    }
}

/** 把槽位表铺进 LazyColumn：小节标题走 SmallTitle，其余每行单独一个 item。 */
internal fun LazyListScope.miuixSettingsSlots(
    slots: List<MiuixSettingsSlot>,
    highlightAnchor: String?,
    onHighlightConsumed: () -> Unit,
) {
    itemsIndexed(items = slots, key = { _, slot -> slot.key }) { _, slot ->
        val headerRes = slot.headerRes
        val anchor = slot.anchor
        val row = slot.row
        when {
            headerRes != null -> SmallTitle(text = stringResource(headerRes))
            anchor != null && row != null && slot.selfCard -> MiuixSettingsSelfCardRow(
                anchor = anchor,
                highlightAnchor = highlightAnchor,
                onHighlightConsumed = onHighlightConsumed,
                content = row,
            )
            anchor != null && row != null -> MiuixSettingsRow(
                anchor = anchor,
                highlightAnchor = highlightAnchor,
                onHighlightConsumed = onHighlightConsumed,
                position = slot.position,
                sourceRoute = slot.sourceRoute,
                sourceKey = slot.sourceKey,
                content = row,
            )
        }
    }
}

/**
 * 模块设置（Miuix 皮肤）。
 *
 * 行内容与 Material 版一一对应（6 行）：分享开关不依赖 root，
 * 其余行只在管理器身份下出现。模块投稿入口留在一级页，「更新后不保留安装包」在「关于」页。
 */
@Composable
internal fun ModuleSettingsMiuix(
    uiState: SettingsUiState,
    actions: SettingsScreenActions,
    onBack: () -> Unit,
    highlightAnchor: String?,
    onHighlightConsumed: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    // 有实时模糊或自定义背景时顶栏必须透明：模糊层自己会画底色，背景图本来就要透出来
    // 两者都没有时用不透明 surface，否则滚动内容会直接露在标题底下
    // 顶栏透明条件比页面底色宽：实时模糊时顶栏透出模糊层是对的，页面底色不能跟着透
    val translucentBar = backdrop != null || hasCustomBackground
    val barColor = if (translucentBar) Color.Transparent else colorScheme.surface
    val listState = rememberLazyListState()
    // 判据与 KsuValidCheck 一致（Natives.isManager）；不用 remember，身份变化后能跟着刷新
    val ksuReady = Natives.isManager

    // 行序即 item 下标：页面级跳转按锚点反查下标，所以生成顺序必须稳定
    val slots: List<MiuixSettingsSlot> = buildList {
        // 模块投稿不依赖 root：没有管理器身份也能看、也能关
        if (!ModuleContributionPrefs.SUSPENDED) {
            miuixSettingsGroup(

                SettingsSection.MODULE_SHARE to {
                    val title = stringResource(R.string.module_upload_after_install_title)
                    SwitchPreference(
                        title = title,
                        summary = stringResource(R.string.module_upload_after_install_summary),
                        startAction = { MiuixSettingsRowIcon(Icons.Rounded.Share, title) },
                        checked = uiState.moduleContributionEnabled,
                        onCheckedChange = actions.onSetModuleContributionEnabled,
                    )
                },
            )
        }
        if (ksuReady) {
            miuixSettingsGroup(
                SettingsSection.PROFILE_TEMPLATES to {
                    val title = customText(CustomTextKey.PAGE_TEMPLATE)
                    ArrowPreference(
                        title = title,
                        summary = stringResource(R.string.settings_profile_template_summary),
                        startAction = { MiuixSettingsRowIcon(Icons.Rounded.Description, title) },
                        onClick = actions.onOpenProfileTemplate,
                    )
                },
                sourceRoutes = mapOf(SettingsSection.PROFILE_TEMPLATES to Route.AppProfileTemplate),
            )
            miuixSettingsGroup(
                SettingsSection.EXTENSIONS to {
                    val title = customText(CustomTextKey.PAGE_EXTENSIONS)
                    ArrowPreference(
                        title = title,
                        summary = stringResource(R.string.extension_section_summary),
                        startAction = { MiuixSettingsRowIcon(Icons.Rounded.Memory, title) },
                        onClick = actions.onOpenExtensions,
                    )
                },
                sourceRoutes = mapOf(SettingsSection.EXTENSIONS to Route.Extensions),
            )
            miuixSettingsGroup(
                SettingsSection.TOOLS to {
                    val title = customText(CustomTextKey.PAGE_TOOLS)
                    ArrowPreference(
                        title = title,
                        summary = stringResource(R.string.settings_tools_summary),
                        startAction = { MiuixSettingsRowIcon(Icons.Rounded.DeveloperMode, title) },
                        onClick = { actions.onOpenTools() },
                    )
                },
                sourceRoutes = mapOf(SettingsSection.TOOLS to Route.Tool),
            )
            miuixSettingsGroup(
                SettingsSection.DEFAULT_UMOUNT_MODULES to {
                    val title = customText(CustomTextKey.SETTING_UMOUNT_MODULES_DEFAULT)
                    SwitchPreference(
                        title = title,
                        summary = stringResource(R.string.settings_umount_modules_default_summary),
                        startAction = { MiuixSettingsRowIcon(Icons.AutoMirrored.Rounded.Rule, title) },
                        checked = uiState.isDefaultUmountModules,
                        onCheckedChange = actions.onSetDefaultUmountModules,
                    )
                },

            )
            miuixSettingsGroup(
                SettingsSection.AUTO_DELETE_MODULE_ZIP to {
                    val title = stringResource(R.string.settings_auto_delete_module_zip)
                    SwitchPreference(
                        title = title,
                        summary = stringResource(R.string.settings_auto_delete_module_zip_summary),
                        startAction = { MiuixSettingsRowIcon(rememberSymbolPainter(MiuixIcons.Symbol.Delete), title) },
                        checked = uiState.autoDeleteModuleZip,
                        onCheckedChange = actions.onSetAutoDeleteModuleZip,
                    )
                },
            )
        }
    }

    AppScaffold(
        // 页面底色只跟自定义背景走：实时模糊开着时整页仍需自己的底色，
        // 否则会透出上一页（顶栏透明交给 barColor 处理）
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.settings_group_module),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            val layoutDirection = LocalLayoutDirection.current
                            Icon(
                                modifier = Modifier.graphicsLayer {
                                    // miuix 的返回箭头在 RTL 下要镜像，跟其它页面保持一致
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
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
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        // 顶栏高度 + 卡片上边距：列表内容会滚到顶栏底下，目标行要留出这段才不会被盖住
        val topOffsetPx = with(LocalDensity.current) {
            (innerPadding.calculateTopPadding() + 12.dp).roundToPx()
        }
        MiuixSettingsHighlightScroll(
            listState = listState,
            slots = slots,
            highlightAnchor = highlightAnchor,
            onHighlightConsumed = onHighlightConsumed,
            scrollBehavior = scrollBehavior,
            topOffsetPx = topOffsetPx,
        )
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                // contentPadding 只设顶部：底部留白靠末尾 Spacer + 导航栏内边距
                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding() + 12.dp),
                overscrollEffect = null,
            ) {
                miuixSettingsSlots(slots, highlightAnchor, onHighlightConsumed)
                item(key = "bottom-spacer") {
                    Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
                }
            }
        }
    }
}
