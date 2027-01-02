package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog
import com.sukisu.ultra.R

import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.ai.api.UiSemanticColors
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.FabPosition as MiuixFabPosition
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.ToolbarPosition
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

/**
 * AI 界面内部使用的 UI 模式标记。上游 ai-api 已移除 AiUiMode（助手恒用 MD3），
 * 这里保留同名 internal 枚举仅为旧 Miuix 组件（保留为死代码）的调用点可编译。
 */
internal enum class AiUiMode {
    Material,
    Miuix,
}

@Composable
private fun backgroundImageActive(): Boolean =
    AiAssistant.requireHost().isBackgroundImageActive()

@Composable
private fun cardBackgroundAlpha(): Float =
    AiAssistant.requireHost().cardBackgroundAlpha()

@Composable
private fun TopBarVeil(color: Color, content: @Composable () -> Unit) {
    if (!backgroundImageActive()) {
        content()
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to color.copy(alpha = 0.28f),
                        0.65f to color.copy(alpha = 0.12f),
                        1f to color.copy(alpha = 0f),
                    )
                )
        ) {
            content()
        }
    }
}

/**
 * 内层滚动到达边界后，把剩余拖拽和惯性滚动全部吃掉。
 *
 * 思考区等放在外层 LazyColumn 里的独立 [ScrollState]，滚到上下边界后默认会把
 * 吃不掉的增量继续交给父级 nestedScroll，表现为「在思考区滑到顶/底后，整页
 * 跟着走」。这里在 post-scroll 阶段消费边界上的剩余纵向增量（拖拽 UserInput
 * 与惯性滚动 SideEffect 都处理），并在 post-fling 阶段吃掉剩余速度，页面就只在
 * 该滚动区域之外滚动。
 */
internal fun Modifier.consumeScrollAtEdge(state: ScrollState): Modifier = nestedScroll(
    EdgeConsumingNestedScrollConnection(
        canScrollBackward = { state.canScrollBackward },
        canScrollForward = { state.canScrollForward },
    ),
)

internal class EdgeConsumingNestedScrollConnection(
    private val canScrollBackward: () -> Boolean,
    private val canScrollForward: () -> Boolean,
) : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        // 不限制 source：拖拽（UserInput）、惯性动画/程序滚动（SideEffect）的边界剩余量都要吞掉。
        val consumedY = edgeOverscrollDelta(
            availableY = available.y,
            canScrollBackward = canScrollBackward(),
            canScrollForward = canScrollForward(),
        )
        return if (consumedY == 0f) Offset.Zero else Offset(0f, consumedY)
    }

    // 内层惯性滚动撞到边缘后剩下的纵向速度也由这里吸收，避免外层聊天列表接着惯性滑动。
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (available.y == 0f) Velocity.Zero else Velocity(0f, available.y)
}

/**
 * 计算边界上应被吞掉的纵向滚动增量。
 *
 * nestedScroll 的 available.y 与拖拽方向一致：正值朝内容顶部滚动（向下拉），
 * 负值朝内容底部滚动（向上推）。因此到顶时吞正值、到底时吞负值；内容不足一屏
 * （既不能向后也不能向前）时两个方向都吞。
 */
internal fun edgeOverscrollDelta(
    availableY: Float,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
): Float {
    if (availableY == 0f) return 0f
    val atTop = !canScrollBackward
    val atBottom = !canScrollForward
    return when {
        availableY > 0f && atTop -> availableY
        availableY < 0f && atBottom -> availableY
        else -> 0f
    }
}

/** Material 3 scaffold that follows the host's custom background image. */
@Composable
fun AiExpressiveScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    contentWindowInsets: WindowInsets = WindowInsets.stableSystemBarsForVisualComponents,
    content: @Composable (PaddingValues) -> Unit,
) {
    val resolvedContainerColor = when {
        containerColor != Color.Unspecified -> containerColor
        backgroundImageActive() -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val containerContentColor = contentColorFor(resolvedContainerColor)
    val resolvedContentColor = when {
        contentColor != Color.Unspecified -> contentColor
        containerContentColor != Color.Unspecified -> containerContentColor
        else -> LocalContentColor.current
    }
    Scaffold(
        modifier = modifier,
        topBar = { TopBarVeil(MaterialTheme.colorScheme.surface) { topBar() } },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        containerColor = resolvedContainerColor,
        contentColor = resolvedContentColor,
        contentWindowInsets = contentWindowInsets,
        content = content,
    )
}

@Composable
fun aiExpressiveTopAppBarColors(
    containerColor: Color = Color.Unspecified,
    scrolledContainerColor: Color = Color.Unspecified,
): TopAppBarColors {
    val resolvedContainerColor = when {
        containerColor != Color.Unspecified -> containerColor
        backgroundImageActive() -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val resolvedScrolledContainerColor = if (scrolledContainerColor != Color.Unspecified) {
        scrolledContainerColor
    } else {
        resolvedContainerColor
    }
    return TopAppBarDefaults.topAppBarColors(
        containerColor = resolvedContainerColor,
        scrolledContainerColor = resolvedScrolledContainerColor,
    )
}

/** Miuix scaffold that follows the host's custom background image. */
@Composable
fun AiAppScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: MiuixFabPosition = MiuixFabPosition.End,
    floatingToolbar: @Composable () -> Unit = {},
    floatingToolbarPosition: ToolbarPosition = ToolbarPosition.BottomCenter,
    snackbarHost: @Composable () -> Unit = {},
    popupHost: @Composable () -> Unit = { MiuixPopupHost() },
    containerColor: Color = Color.Unspecified,
    contentWindowInsets: WindowInsets = WindowInsets.stableSystemBarsForVisualComponents,
    content: @Composable (PaddingValues) -> Unit,
) {
    val resolvedContainerColor = when {
        containerColor != Color.Unspecified -> containerColor
        backgroundImageActive() -> Color.Transparent
        else -> MiuixTheme.colorScheme.surface
    }
    MiuixScaffold(
        modifier = modifier,
        topBar = { TopBarVeil(MiuixTheme.colorScheme.surface) { topBar() } },
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        floatingToolbar = floatingToolbar,
        floatingToolbarPosition = floatingToolbarPosition,
        snackbarHost = snackbarHost,
        popupHost = popupHost,
        containerColor = resolvedContainerColor,
        contentWindowInsets = contentWindowInsets,
        content = content,
    )
}

@Composable
fun aiBackgroundAwareColor(
    color: Color,
    backgroundAlpha: Float = cardBackgroundAlpha(),
): Color = if (backgroundImageActive()) {
    color.copy(alpha = backgroundAlpha)
} else {
    color
}

@Composable
fun aiBackgroundAwareCardColors(
    color: Color = MiuixTheme.colorScheme.surfaceContainer,
    contentColor: Color = MiuixTheme.colorScheme.onSurfaceContainer,
    backgroundAlpha: Float = cardBackgroundAlpha(),
): CardColors {
    val adjusted = if (backgroundImageActive()) color.copy(alpha = backgroundAlpha) else color
    return MiuixCardDefaults.defaultColors(color = adjusted, contentColor = contentColor)
}

@Composable
fun AiAppCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MiuixCardDefaults.CornerRadius,
    insideMargin: PaddingValues = MiuixCardDefaults.InsideMargin,
    colors: CardColors = aiBackgroundAwareCardColors(),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick == null) {
        MiuixCard(
            modifier = modifier.aiCardGlassRim(cornerRadius),
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = colors,
            content = content,
        )
    } else {
        // 交互卡片交给 miuix 自己处理按压反馈，避免外挂 clickable 的水波纹越过圆角。
        MiuixCard(
            modifier = modifier.aiCardGlassRim(cornerRadius),
            cornerRadius = cornerRadius,
            insideMargin = insideMargin,
            colors = colors,
            showIndication = true,
            onClick = onClick,
            content = content,
        )
    }
}

@Composable
fun AiTonalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentColor: Color = contentColorFor(containerColor),
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = aiBackgroundAwareColor(containerColor),
            contentColor = contentColor,
        ),
        shape = shape,
    ) { content() }
}

@Composable
fun AiExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors = aiExpressiveSwitchColors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    showThumbIcon: Boolean = true,
) {
    val haptics = rememberAiHaptics()
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { callback ->
            { value ->
                haptics.select()
                callback(value)
            }
        },
        modifier = modifier,
        thumbContent = thumbContent ?: if (showThumbIcon && (checked || enabled)) {
            {
                Icon(
                    imageVector = if (checked) Icons.Filled.Check else Icons.Filled.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else null,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
    )
}

@Composable
fun aiExpressiveSwitchColors(
    checkedIconColor: Color = MaterialTheme.colorScheme.primary,
    uncheckedIconColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    disabledCheckedThumbColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.38f),
    disabledCheckedTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    disabledCheckedIconColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    disabledUncheckedThumbColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.38f),
    disabledUncheckedTrackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.12f),
    disabledUncheckedBorderColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    disabledUncheckedIconColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
): SwitchColors = SwitchDefaults.colors(
    checkedIconColor = checkedIconColor,
    uncheckedIconColor = uncheckedIconColor,
    disabledCheckedThumbColor = disabledCheckedThumbColor,
    disabledCheckedTrackColor = disabledCheckedTrackColor,
    disabledCheckedIconColor = disabledCheckedIconColor,
    disabledUncheckedThumbColor = disabledUncheckedThumbColor,
    disabledUncheckedTrackColor = disabledUncheckedTrackColor,
    disabledUncheckedBorderColor = disabledUncheckedBorderColor,
    disabledUncheckedIconColor = disabledUncheckedIconColor,
)

@Composable
fun AiTopBarBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val haptics = rememberAiHaptics()
    IconButton(
        modifier = modifier.padding(horizontal = 10.dp),
        onClick = {
            haptics.tap()
            onClick()
        },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = contentDescription,
        )
    }
}

@Composable
fun AiExpressiveDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}

/** Simple two-button confirmation dialog shared by both UI flavours. */
class AiConfirmDialogHandle internal constructor() {
    internal var visible by mutableStateOf(false)
        private set
    internal var title by mutableStateOf("")
        private set
    internal var content by mutableStateOf("")
        private set
    internal var confirmLabel by mutableStateOf("")
        private set
    private var confirmed: (() -> Unit)? = null
    private var dismissed: (() -> Unit)? = null

    fun showConfirm(
        title: String,
        content: String,
        confirm: String,
    ) {
        this.title = title
        this.content = content
        this.confirmLabel = confirm
        visible = true
    }

    internal fun confirm() {
        val callback = confirmed
        visible = false
        callback?.invoke()
    }

    internal fun dismiss() {
        val callback = dismissed
        visible = false
        callback?.invoke()
    }

    internal fun bind(onConfirm: () -> Unit, onDismiss: () -> Unit) {
        confirmed = onConfirm
        dismissed = onDismiss
    }
}

@Composable
internal fun rememberAiConfirmDialog(
    uiMode: AiUiMode,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {},
): AiConfirmDialogHandle {
    val handle = remember { AiConfirmDialogHandle() }
    handle.bind(onConfirm, onDismiss)
    when (uiMode) {
        AiUiMode.Material -> if (handle.visible) AlertDialog(
            onDismissRequest = handle::dismiss,
            // 防误触：点对话框外部不关闭，只有「取消 / 确认」或返回键才关。
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(handle.title) },
            text = { Text(handle.content) },
            confirmButton = {
                TextButton(
                    onClick = handle::confirm,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text(handle.confirmLabel) }
            },
            dismissButton = {
                TextButton(onClick = handle::dismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )

        AiUiMode.Miuix -> MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
            motion = aiGlassDialogMotion(),
                show = handle.visible,
                title = handle.title,
                // 防误触：屏蔽外部点击与宿主返回键，返回键改由下面的
                // OverlayNavigationBackHandler 接管，关闭时仍走容器退场动画。
                onDismissRequest = handle::dismiss,
                dismissOnOutsideTap = false,
            ) { dismiss, dismissAfter ->
                OverlayNavigationBackHandler(onBack = dismiss) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiuixText(
                            text = handle.content,
                            style = MiuixTheme.textStyles.body2,
                            textAlign = TextAlign.Start,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AiGlassDialogButtonOrFallback(
                                text = stringResource(android.R.string.cancel),
                                onClick = dismiss,
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Normal,
                            )
                            AiGlassDialogButtonOrFallback(
                                text = handle.confirmLabel,
                                onClick = { dismissAfter { handle.confirm() } },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Destructive,
                            )
                        }
                    }
                }
            }
    }
    return handle
}

/** 首页与帮助页 AI 入口共用的箭头（MIUIX）。iconOnly=true 时只画 Logo Blend 箭头（帮助页动态卡片用）。 */
@Composable
fun AiCardArrowMiuix(
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    logoBlendModifier: Modifier = Modifier,
) {
    if (iconOnly) {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(R.string.ai_open_chat),
            tint = MiuixTheme.colorScheme.onBackground,
            modifier = modifier
                .size(28.dp)
                .then(logoBlendModifier),
        )
        return
    }
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(R.string.ai_open_chat),
            tint = MiuixTheme.colorScheme.onPrimary,
            modifier = Modifier.size(28.dp),
        )
    }
}

/** 首页与帮助页 AI 入口共用的箭头（Material 3）。iconOnly=true 时只画 Logo Blend 箭头。 */
@Composable
fun AiCardArrowMaterial(
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    logoBlendModifier: Modifier = Modifier,
) {
    if (iconOnly) {
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(R.string.ai_open_chat),
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = modifier
                .size(28.dp)
                .then(logoBlendModifier),
        )
        return
    }
    Surface(
        modifier = modifier,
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

/**
 * 首页 AI 入口行尾箭头（MIUIX）：与设置页 ArrowPreference 行尾完全一致——
 * `Next` 符号 Light 权重、10×16dp 视觉尺寸、`onSurfaceVariantActions` 着色并支持 RTL 翻转。
 * 整卡可点，箭头本身不单独承载点击或语义描述。
 */
@Composable
fun AiPreferenceArrowMiuix(modifier: Modifier = Modifier) {
    val actionColor = MiuixTheme.colorScheme.onSurfaceVariantActions
    val tintFilter = remember(actionColor) { ColorFilter.tint(actionColor) }
    val layoutDirection = LocalLayoutDirection.current
    val flipModifier = if (layoutDirection == LayoutDirection.Rtl) {
        Modifier.graphicsLayer { scaleX = -1f }
    } else {
        Modifier
    }
    Image(
        modifier = modifier
            .size(width = 10.dp, height = 16.dp)
            .wrapContentSize(unbounded = true)
            .size(width = 12.dp, height = 32.dp)
            .then(flipModifier),
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Next, weight = SymbolWeights.Light),
        contentDescription = null,
        colorFilter = tintFilter,
    )
}

/**
 * 首页 AI 入口行尾箭头（Material 3）：与设置页「关于」等 SegmentedListItem 行尾一致——
 * 默认 24dp 的自动镜像 KeyboardArrowRight，颜色取当前内容色（LocalContentColor）。
 */
@Composable
fun AiPreferenceArrowMaterial(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = LocalContentColor.current,
        modifier = modifier.size(24.dp),
    )
}

/**
 * AI 助手品牌标识：固定蓝紫渐变圆底 + 白色四角星。
 *
 * 品牌色刻意不读取 MaterialTheme / MiuixTheme —— AI 入口是独立品牌，
 * 跟随主题蓝/绿/红变化会让它和宿主应用混在一起，也常在深色主题下失去辨识度。
 * 渐变在浅色、深色主题下都能保持足够对比度，白色星标压在渐变上始终清晰。
 */
@Composable
fun AiAvatarImage(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    ambient: Boolean = false,
    ambientActive: Boolean = true,
) {
    if (ambient) {
        // 首页 / 帮助页的动态入口：MIUIX OS3 动态背景，5 秒后停帧；星星本身也采样背景做 Logo Blend。
        AiAmbientAvatar(
            modifier = modifier,
            size = size,
            active = ambientActive,
        ) { logoBlendModifier ->
            Icon(
                painter = painterResource(R.drawable.ic_ai_assistant_logo),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize(0.82f)
                    .then(logoBlendModifier),
                tint = AiBrandStarColor,
            )
        }
    } else {
        // 聊天历史头像保持静态品牌渐变，避免列表里常驻动态着色器。
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(AiBrandGradient)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_ai_assistant_logo),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.82f),
                tint = AiBrandStarColor,
            )
        }
    }
}

/** 品牌渐变：亮蓝 → 靛蓝 → 紫，固定色值，不参与动态取色。 */
private val AiBrandGradient = listOf(
    Color(0xFF4C6FFF),
    Color(0xFF6C5CE7),
    Color(0xFF9B5CFF),
)

/** 星标颜色：与渐变中段拉开明度差，保证小尺寸下也能看清轮廓。 */
private val AiBrandStarColor = Color(0xFFFFFFFF)

/** 1234 -> 1.2k，1234567 -> 1.2M；用量行与悬浮卡共用。 */
internal fun formatCompactTokens(count: Int): String = when {
    count >= 1_000_000 -> ((count / 100_000).toDouble() / 10).toString() + "M"
    // 以 100 为单位取整再除以 10，10k 以上才不会少一个数量级（24104 -> 24.1k）。
    count >= 1_000 -> ((count / 100).toDouble() / 10).toString() + "k"
    else -> count.toString()
}

/**
 * 毫秒转「8.2s」「1m 12s」；思考耗时与生成耗时共用。
 *
 * 不足 0.1s 的正数显示「<0.1s」而不是「0.0s」：思考/工具确实花了几十毫秒时，
 * 「0.0s」看起来像没记到时间（中转攒批下发曾让每段思考都变成「用时 0.0s」）。
 */
internal fun formatDurationShort(ms: Long): String {
    if (ms <= 0L) return "0s"
    if (ms < 100L) return "<0.1s"
    val totalSeconds = ms / 1000.0
    return if (totalSeconds < 60) {
        ((totalSeconds * 10).toLong() / 10.0).toString() + "s"
    } else {
        val minutes = ms / 60_000
        val seconds = (ms % 60_000) / 1000
        "${minutes}m ${seconds}s"
    }
}

/** 测试连接成功时的绿色容器；Material 与 Miuix 两套按钮共用，避免各自散落色值。 */
internal val AiTestSuccessContainer = UiSemanticColors.SuccessLight

/** 亮绿容器上的文字颜色：按要求统一使用白色。 */
internal val AiTestSuccessContent = Color.White

/** 刷入成功态的图标底：与「测试连接成功」共用同一套语义绿，避免两处绿色不一致。 */
internal val AiModuleFlashSuccessContainer = UiSemanticColors.SuccessLight

/** 刷入成功态图标块里的对勾颜色（亮绿底墨绿勾）。 */
internal val AiModuleFlashSuccessContent = UiSemanticColors.SuccessContent

/**
 * 刷入成功态的阶段文字色（直接排在卡片/浮层背景上的那行绿字）。
 *
 * 现在统一为品牌成功绿 #36D167，深浅两档取同一值；保留 surface 判据与双档命名，
 * 是为了以后若再拆深浅绿时调用方无需改动。
 *
 * 判据不能用 isSystemInDarkTheme()：MD3 调色板由设置的「颜色模式」决定，用户可以「强制浅色 +
 * 系统深色」，那时系统判深但卡片其实是浅色，会取到亮绿落在浅底上。所以由调用方把真正铺在
 * 下面的背景色传进来，按亮度判；miuix 与 Material 各自传自己的 surface，互不串味。
 */
internal fun aiSuccessColor(surface: Color): Color =
    if (surface.luminance() < 0.5f) UiSemanticColors.SuccessDark else UiSemanticColors.SuccessLight

/** 刷入成功态标签专用别名，保持既有调用点语义清晰。 */
internal fun aiModuleFlashSuccessLabelColor(surface: Color): Color = aiSuccessColor(surface)

/**
 * 用量卡各分段的固定配色。
 *
 * 以前直接用主题的 primary / secondary / tertiary 和它们的半透明变体：多数主题里这几个
 * 本来就是同一色系（蓝/紫/深灰）的深浅档，5 段排在一起几乎分不出谁是谁。
 * 这里改成色相拉开的固定色、明度接近，浅色和深色主题下 6dp 小圆点都能一眼区分。
 * 色值都按「对白底 #FFFFFF / 深底 #1C1C1E 的对比度都 ≥ 3:1」挑过（非文字元素可读性下限）：
 * 绿和橙如果取浅一档（#10B981 / #F59E0B），白底上只有 2.5:1 / 2.2:1，小圆点会发虚。
 */
internal object AiUsageColors {
    /** 系统提示：蓝（白底 3.68:1 / 深底 4.63:1） */
    val System = Color(0xFF3B82F6)

    /** 工具定义：青绿（白底 3.77:1 / 深底 4.52:1） */
    val Tools = Color(0xFF059669)

    /** 历史对话：紫（白底 3.96:1 / 深底 4.30:1） */
    val History = Color(0xFFA855F7)

    /** 工具结果：琥珀橙（白底 3.19:1 / 深底 5.34:1） */
    val ToolResults = Color(0xFFD97706)

    /** 上下文占用「偏高」提示：与工具结果共用同一档琥珀橙，白底/深底对非文字元素均 ≥ 3:1。 */
    val Warning = ToolResults

    /** 当前请求：玫红（白底 3.53:1 / 深底 4.82:1） */
    val User = Color(0xFFEC4899)

    /** 上下文构成条配色，顺序与 [AiContextParts] 字段一致。 */
    val Parts: List<Color> = listOf(System, Tools, History, ToolResults, User)

    /** 无构成明细时的兜底用量条：缓存命中（绿）/ 未命中输入（蓝）/ 输出（紫）。 */
    val Cached = Color(0xFF059669)
    val UncachedInput = Color(0xFF3B82F6)
    val Output = Color(0xFFA855F7)
}

/**
 * 上下文窗口占用条：缓存命中、未命中的输入、输出依次排开，剩余空间用轨道色填充。
 * Material 与 Miuix 的用量卡共用；三段配色统一取 [AiUsageColors]，轨道色由调用方传主题 token。
 */
@Composable
internal fun AiContextUsageBar(
    inputTokens: Int,
    cachedTokens: Int,
    outputTokens: Int,
    contextWindow: Int,
    cachedColor: Color,
    inputColor: Color,
    outputColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val cached = cachedTokens.coerceIn(0, inputTokens)
    val uncachedInput = (inputTokens - cached).coerceAtLeast(0)
    val output = outputTokens.coerceAtLeast(0)
    val contextTokens = inputTokens.coerceAtLeast(0) + output
    val capacity = maxOf(contextWindow, contextTokens, 1)
    val segments = listOf(
        cached to cachedColor,
        uncachedInput to inputColor,
        output to outputColor,
    ).filter { it.first > 0 }
    Canvas(modifier = modifier.fillMaxWidth().height(8.dp)) {
        if (segments.isEmpty()) {
            drawRoundRect(
                color = trackColor,
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
            return@Canvas
        }
        val gap = 2.dp.toPx()
        val hasFreeSpace = capacity > contextTokens
        val gaps = if (hasFreeSpace) segments.size else segments.size - 1
        val available = (size.width - gap * gaps).coerceAtLeast(0f)
        var x = 0f
        segments.forEach { (tokens, color) ->
            if (x >= size.width) return@forEach
            val width = (tokens.toFloat() / capacity * available).coerceAtLeast(size.height)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(width.coerceAtMost(size.width - x), size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
            x += width + gap
        }
        if (hasFreeSpace && x < size.width) {
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(size.width - x, size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
        }
    }
}

/**
 * 上下文构成条：系统提示 / 工具定义 / 历史 / 工具结果 / 当前请求依次排开。
 * 各段来自字符数估算，合计等于最后一次请求的真实输入 token。
 */
@Composable
internal fun AiContextPartsBar(
    parts: AiContextParts,
    contextWindow: Int,
    colors: List<Color>,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val values = listOf(parts.system, parts.tools, parts.history, parts.toolResults, parts.user)
    val used = values.sum().coerceAtLeast(0)
    val capacity = maxOf(contextWindow, used, 1)
    val segments = values.mapIndexedNotNull { index, tokens ->
        if (tokens > 0) tokens to colors.getOrElse(index) { colors.last() } else null
    }
    Canvas(modifier = modifier.fillMaxWidth().height(8.dp)) {
        if (segments.isEmpty()) {
            drawRoundRect(
                color = trackColor,
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
            return@Canvas
        }
        val gap = 2.dp.toPx()
        val hasFreeSpace = capacity > used
        val gaps = if (hasFreeSpace) segments.size else segments.size - 1
        val available = (size.width - gap * gaps).coerceAtLeast(0f)
        var x = 0f
        segments.forEach { (tokens, color) ->
            if (x >= size.width) return@forEach
            val width = (tokens.toFloat() / capacity * available).coerceAtLeast(size.height)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(width.coerceAtMost(size.width - x), size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
            x += width + gap
        }
        if (hasFreeSpace && x < size.width) {
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(size.width - x, size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
        }
    }
}

/**
 * 聊天页顶栏标题的自适应字号：按视觉宽度分档，中日韩字符按 2 个单位算，
 * 其余按 1 个单位算，保证最多两行时短标题够大、长标题也读得全。
 */
internal fun aiTopBarTitleSize(title: String): TextUnit {
    val width = title.sumOf { if (it.code > 0x2E80) 2 else 1 }
    return when {
        width <= 12 -> 22.sp
        width <= 20 -> 20.sp
        width <= 30 -> 17.sp
        width <= 44 -> 15.sp
        else -> 13.sp
    }
}

/**
 * HugeIcons Fullscreen 的本地 ImageVector 版本。
 *
 * rikkahub 用的是 HugeIcons 的 Fullscreen；本项目没有引入 hugeicons 依赖，
 * 所以按它 24×24、1.5dp 圆头描边的原始路径手抄一份，保证观感一致。
 */
internal val AiFullscreenIcon: ImageVector = ImageVector.Builder(
    name = "AiFullscreen",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathFillType = PathFillType.NonZero,
    ) {
        moveTo(17f, 3f)
        curveTo(17.4644f, 3f, 17.6966f, 3f, 17.8919f, 3.02201f)
        curveTo(19.5145f, 3.20484f, 20.7952f, 4.48545f, 20.978f, 6.10812f)
        curveTo(21f, 6.30344f, 21f, 6.53563f, 21f, 7f)
        moveTo(17f, 21f)
        curveTo(17.4644f, 21f, 17.6966f, 21f, 17.8919f, 20.978f)
        curveTo(19.5145f, 20.7952f, 20.7952f, 19.5145f, 20.978f, 17.8919f)
        curveTo(21f, 17.6966f, 21f, 17.4644f, 21f, 17f)
        moveTo(7f, 3f)
        curveTo(6.53563f, 3f, 6.30344f, 3f, 6.10812f, 3.02201f)
        curveTo(4.48545f, 3.20484f, 3.20484f, 4.48545f, 3.02201f, 6.10812f)
        curveTo(3f, 6.30344f, 3f, 6.53563f, 3f, 7f)
        moveTo(7f, 21f)
        curveTo(6.53563f, 21f, 6.30344f, 21f, 6.10812f, 20.978f)
        curveTo(4.48545f, 20.7952f, 3.20484f, 19.5145f, 3.02201f, 17.8919f)
        curveTo(3f, 17.6966f, 3f, 17.4644f, 3f, 17f)
    }
}.build()

/**
 * 输入框右下角的「全屏编辑」入口，统一使用 HugeIcons Fullscreen 造型。
 */
@Composable
internal fun AiExpandInputIcon(
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        imageVector = AiFullscreenIcon,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
