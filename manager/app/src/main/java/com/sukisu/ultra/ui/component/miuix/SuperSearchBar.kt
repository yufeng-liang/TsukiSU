package com.sukisu.ultra.ui.component.miuix

import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalCardBackgroundAlpha
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.component.FloatingTopBarPill
import com.sukisu.ultra.ui.component.floatingTopBarPillColor
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text

import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableStatusBars


internal fun Modifier.deferredTopPadding(top: () -> Dp): Modifier = layout { measurable, constraints ->
    val topPx = top().roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(
        Constraints(
            minWidth = constraints.minWidth,
            maxWidth = constraints.maxWidth,
            minHeight = (constraints.minHeight - topPx).coerceAtLeast(0),
            maxHeight = if (constraints.maxHeight == Constraints.Infinity) {
                Constraints.Infinity
            } else {
                (constraints.maxHeight - topPx).coerceAtLeast(0)
            }
        )
    )
    val width = constraints.constrainWidth(placeable.width)
    val height = constraints.constrainHeight(placeable.height + topPx)
    layout(width, height) {
        placeable.place(0, topPx)
    }
}

// Search Box Composable
@Composable
fun SearchStatus.SearchBox(
    content: @Composable () -> Unit
) {
    if (shouldCollapsed()) content()
}

// Search Pager Composable
@Composable
fun SearchStatus.SearchPager(
    onSearchStatusChange: (SearchStatus) -> Unit,
    defaultResult: @Composable () -> Unit,
    expandBar: @Composable (SearchStatus, (SearchStatus) -> Unit, Dp) -> Unit = { searchStatus, onStatusChange, padding ->
        SearchBar(searchStatus, onStatusChange, padding)
    },
    searchBarTopPadding: Dp = 12.dp,
    // 帮助页等需要「搜索框自带叉号关闭」的页面可隐藏内置的「取消」文字按钮；返回键关闭仍保留。
    showCancelButton: Boolean = true,
    result: @Composable () -> Unit
) {
    val searchStatus = this

    // 悬浮玻璃档改用官方 GlassSearchOverlay：搜索框、取消按钮、渐进模糊和结果区
    // 的玻璃效果都由 miuix 自带，页面不再自绘一套搜索浮层。
    if (LocalTopBarStyle.current.isGlass) {
        GlassSearchPager(
            searchStatus = searchStatus,
            onSearchStatusChange = onSearchStatusChange,
            searchBarTopPadding = searchBarTopPadding,
            defaultResult = defaultResult,
            result = result,
        )
        return
    }
    val systemBarsPadding = WindowInsets.stableSystemBars.asPaddingValues().calculateTopPadding()
    val topPadding by animateDpAsState(
        targetValue = if (searchStatus.shouldExpand()) {
            systemBarsPadding + 5.dp
        } else {
            max(searchStatus.offsetY, 0.dp)
        },
        animationSpec = tween(300, easing = LinearOutSlowInEasing),
        label = "SearchPagerTopPadding"
    ) {
        onSearchStatusChange(searchStatus.onAnimationComplete())
    }
    val hasBackgroundImage = LocalBackgroundImagePath.current.isNotEmpty()
    val cardAlpha = LocalCardBackgroundAlpha.current
    val surfaceAlpha by animateFloatAsState(
        if (searchStatus.shouldExpand()) if (hasBackgroundImage) cardAlpha else 1f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "SearchPagerSurfaceAlpha"
    )
    val surfaceColor = colorScheme.surface

    Column(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(5f)
            .drawBehind { drawRect(surfaceColor.copy(alpha = surfaceAlpha)) }
            .then(
                if (!searchStatus.isCollapsed()) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures { }
                        }
                        .draggable(
                            state = rememberDraggableState { },
                            orientation = Orientation.Horizontal,
                        )
                } else Modifier
            )
    ) {
        // The full-screen scrim above already covers the page (opaque without a custom
        // background, translucent over a wallpaper). Painting the row and the field slot again
        // would stack the same surface colour and turn the header into a dark rectangle.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = topPadding),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!searchStatus.isCollapsed()) {
                Box(modifier = Modifier.weight(1f)) {
                    expandBar(searchStatus, onSearchStatusChange, searchBarTopPadding)
                }
            }
            if (showCancelButton) {
                RevealAnimatedVisibility(
                    visible = searchStatus.isExpand() || searchStatus.isAnimatingExpand(),
                    enter = expandHorizontally() + slideInHorizontally(initialOffsetX = { it }),
                    exit = shrinkHorizontally() + slideOutHorizontally(targetOffsetX = { it })
                ) {
                    Text(
                        text = stringResource(android.R.string.cancel),
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 4.dp, end = 16.dp, top = searchBarTopPadding, bottom = 6.dp)
                            .clickable(
                                interactionSource = null,
                                enabled = searchStatus.isExpand(),
                                indication = null
                            ) {
                                onSearchStatusChange(
                                    searchStatus.copy(
                                        searchText = "",
                                        current = SearchStatus.Status.COLLAPSING
                                    )
                                )
                            }
                    )
                }
            }
            if (searchStatus.isExpand() || searchStatus.isAnimatingExpand()) {
                val navEventState = rememberNavigationEventState(NavigationEventInfo.None)
                NavigationBackHandler(
                    state = navEventState,
                    isBackEnabled = true,
                    onBackCompleted = {
                        onSearchStatusChange(
                            searchStatus.copy(
                                searchText = "",
                                current = SearchStatus.Status.COLLAPSING
                            )
                        )
                    }
                )
            }
        }
        RevealAnimatedVisibility(
            visible = searchStatus.isExpand(),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1f),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            when (searchStatus.resultStatus) {
                SearchStatus.ResultStatus.DEFAULT -> defaultResult()
                SearchStatus.ResultStatus.EMPTY -> {}
                SearchStatus.ResultStatus.LOAD -> {}
                SearchStatus.ResultStatus.SHOW -> result()
            }
        }
    }
}

@Composable
private fun GlassSearchPager(
    searchStatus: SearchStatus,
    onSearchStatusChange: (SearchStatus) -> Unit,
    searchBarTopPadding: Dp,
    defaultResult: @Composable () -> Unit,
    result: @Composable () -> Unit,
) {
    val searchExpanded = searchStatus.shouldExpand()
    val blurEnabled = LocalEnableBlur.current
    // 300ms 收尾期间用户可能已经在输入；用最新状态而不是 LaunchedEffect 启动时的快照。
    val latestStatus by rememberUpdatedState(searchStatus)

    // SearchStatus 的动画收尾原本由 SearchPager 的 animateDpAsState 驱动。
    // 官方 GlassSearchOverlay 的进度动画是 400ms，这里必须同长收尾，
    // 否则假搜索条和页面顶栏会提前恢复，出现两层搜索框交叠。
    LaunchedEffect(searchStatus.current) {
        when (searchStatus.current) {
            SearchStatus.Status.EXPANDING -> {
                delay(400)
                onSearchStatusChange(latestStatus.copy(current = SearchStatus.Status.EXPANDED))
            }
            SearchStatus.Status.COLLAPSING -> {
                delay(400)
                onSearchStatusChange(latestStatus.onAnimationComplete())
            }
            else -> Unit
        }
    }

    GlassSearchOverlay(
        expanded = searchExpanded,
        onDismissRequest = {
            if (!searchStatus.isCollapsed()) {
                onSearchStatusChange(
                    searchStatus.copy(
                        searchText = "",
                        current = SearchStatus.Status.COLLAPSING,
                    )
                )
            }
        },
        label = searchStatus.label,
        scrollOffset = { 0f },
        searchTopPadding = { searchBarTopPadding },
        blurEnabled = blurEnabled,
    ) { query ->
        // 官方 GlassSearchOverlay 自己持有输入框状态；把 query 同步回 SearchStatus，
        // 页面现有的 ViewModel 过滤逻辑（searchResults / resultStatus）照常工作。
        LaunchedEffect(query) {
            if (query != searchStatus.searchText) {
                onSearchStatusChange(searchStatus.copy(searchText = query))
            }
        }
        // 官方 GlassSearchOverlay 的搜索胶囊悬浮在内容上方；结果区必须自己让出顶部高度，
        // 否则第一条结果会钻到状态栏/搜索框底下。这里把状态栏、搜索胶囊和留白一起算进去。
        val contentTopPadding = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding() +
            searchBarTopPadding + 52.dp
        Box(modifier = Modifier.fillMaxSize().padding(top = contentTopPadding)) {
            when (searchStatus.resultStatus) {
                SearchStatus.ResultStatus.DEFAULT -> defaultResult()
                SearchStatus.ResultStatus.EMPTY, SearchStatus.ResultStatus.LOAD -> Unit
                SearchStatus.ResultStatus.SHOW -> result()
            }
        }
    }
}

@Composable
fun SearchBar(
    searchStatus: SearchStatus,
    onSearchStatusChange: (SearchStatus) -> Unit,
    searchBarTopPadding: Dp = 12.dp,
) {
    val focusRequester = remember { FocusRequester() }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(searchStatus.searchText)) }
    val floating = LocalTopBarStyle.current.isFloating
    val glass = LocalTopBarStyle.current.isGlass

    LaunchedEffect(searchStatus.searchText) {
        if (textFieldValue.text != searchStatus.searchText) {
            textFieldValue = TextFieldValue(searchStatus.searchText)
        }
    }

    BasicTextField(
        value = textFieldValue,
        onValueChange = {
            textFieldValue = it
            onSearchStatusChange(searchStatus.copy(searchText = it.text))
        },
        singleLine = true,
        textStyle = TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = colorScheme.onSurface
        ),
        cursorBrush = SolidColor(colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = searchBarTopPadding, bottom = 6.dp)
            .heightIn(min = 45.dp)
            .background(
                color = if (floating && !glass) {
                    floatingTopBarPillColor(colorScheme.surfaceContainerHigh)
                } else {
                    backgroundAwareColor(colorScheme.surfaceContainerHigh)
                },
                shape = CircleShape,
            )
            .then(
                if (floating) {
                    Modifier.border(
                        width = 0.5.dp,
                        color = colorScheme.outline.copy(
                            alpha = if (glass) 0.7f else 0.35f,
                        ),
                        shape = CircleShape,
                    )
                } else {
                    Modifier
                }
            )
            .focusRequester(focusRequester),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                    contentDescription = "search",
                    modifier = Modifier
                        .size(44.dp)
                        .padding(start = 16.dp, end = 8.dp),
                        tint = colorScheme.onSurfaceContainerHigh,
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (textFieldValue.text.isEmpty()) {
                        Text(
                            text = searchStatus.label,
                            style = MiuixTheme.textStyles.body1,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
                RevealAnimatedVisibility(
                    searchStatus.searchText.isNotEmpty(),
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear),
                        tint = colorScheme.onSurface,
                        contentDescription = "Clean",
                        modifier = Modifier
                            .size(44.dp)
                            .padding(start = 8.dp, end = 16.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null
                            ) {
                                textFieldValue = TextFieldValue("")
                                onSearchStatusChange(searchStatus.copy(searchText = ""))
                            },
                    )
                }
            }
        }
    )

    LaunchedEffect(Unit) {
        if (searchStatus.isAnimatingExpand()) {
            focusRequester.requestFocus()
        }
    }
}

@Composable
fun SearchBarFake(
    label: String,
    searchBarTopPadding: Dp = 12.dp,
    pageBackdrop: Backdrop? = LocalGlassBackdrop,
) {
    val floating = LocalTopBarStyle.current.isFloating
    val glass = LocalTopBarStyle.current.isGlass
    val isDark = colorScheme.background.luminance() < 0.5f
    // 顶栏在页面 layerBackdrop 外；页面层与壁纸层合成后采样，避免自定义壁纸下
    // 搜索胶囊只采到透明空白，也避免直接采样页面层造成自采样。
    // pageBackdrop 由各页显式传入：全局 LocalGlassBackdrop 会被 HorizontalPager 里
    // 最后组合的 tab 页覆盖，采样到别的页面层会让搜索框失去内容模糊。
    val glassBackdrop = rememberPageGlassBackdrop(pageBackdrop)
    val outerModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp)
        .padding(top = searchBarTopPadding, bottom = 6.dp)
    // 占位态搜索栏不再复用 InputField：输入框内部标签色由 InputField 写死。
    // 这里用纯展示行，图标与占位词统一取设置页搜索框的 onSurfaceContainerHigh /
    // onSurfaceVariantSummary，保证全 APP 搜索栏视觉一致。
    val field: @Composable (Modifier) -> Unit = { fieldModifier ->
        Row(
            modifier = fieldModifier
                .fillMaxWidth()
                .heightIn(min = 45.dp)
                .then(
                    if (!floating && !glass) {
                        Modifier.background(
                            color = backgroundAwareColor(colorScheme.surfaceContainerHigh),
                            shape = CircleShape,
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colorScheme.onSurfaceContainerHigh,
            )
            Text(
                text = label,
                modifier = Modifier.padding(start = 8.dp),
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
    if (glass) {
        Box(
            modifier = outerModifier.glassPanel(
                backdrop = glassBackdrop,
                shape = GlassShape(22.5.dp),
                style = GlassDefaults.style(isDark),
                material = GlassSearchOverlayDefaults.material(),
                stroke = GlassTopAppBarDefaults.buttonStroke(),
                shading = false,
                fallback = Modifier.background(
                    color = backgroundAwareColor(colorScheme.surfaceContainerHigh),
                    shape = CircleShape,
                ),
            )
        ) {
            field(Modifier)
        }
    } else if (floating) {
        FloatingTopBarPill(
            color = floatingTopBarPillColor(colorScheme.surfaceContainerHigh),
            modifier = outerModifier,
            shape = CircleShape,
            borderColor = colorScheme.outline.copy(
                alpha = 0.35f,
            ),
        ) {
            field(Modifier)
        }
    } else {
        field(outerModifier)
    }
}

/**
 * 页面内可编辑搜索框：视觉与设置页搜索框一致（44dp 图标位、22.5dp 玻璃胶囊、
 * surfaceContainerHigh 占位底色），供顶栏 bottomContent 里的页面使用。
 *
 * [backdrop] 传当前页面的录制层；该组件应放在页面 layerBackdrop 录制子树之外，
 * 否则会自采样递归。没有可用采样源时由 glassPanel 的 fallback 退回实色胶囊。
 */
@Composable
fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    backdrop: Backdrop?,
) {
    val focusManager = LocalFocusManager.current
    val isDark = colorScheme.background.luminance() < 0.5f
    val glass = LocalTopBarStyle.current.isGlass
    val glassBackdrop = rememberPageGlassBackdrop(backdrop)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = colorScheme.onSurface,
        ),
        cursorBrush = SolidColor(colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onSearch = { focusManager.clearFocus() },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 12.dp)
            .heightIn(min = 45.dp)
            .then(
                if (glass) {
                    Modifier.glassPanel(
                        backdrop = glassBackdrop,
                        shape = GlassShape(22.5.dp),
                        style = GlassDefaults.style(isDark),
                        material = GlassSearchOverlayDefaults.material(),
                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                        shading = false,
                        fallback = Modifier.background(backgroundAwareColor(colorScheme.surfaceContainerHigh), CircleShape),
                    )
                } else {
                    Modifier.background(backgroundAwareColor(colorScheme.surfaceContainerHigh), CircleShape)
                },
            ),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .padding(start = 16.dp, end = 8.dp),
                    tint = colorScheme.onSurfaceContainerHigh,
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MiuixTheme.textStyles.body1,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
                if (query.isNotEmpty()) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear),
                        contentDescription = null,
                        tint = colorScheme.onSurface,
                        modifier = Modifier
                            .size(44.dp)
                            .padding(start = 8.dp, end = 16.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                            ) { onQueryChange("") },
                    )
                }
            }
        },
    )
}
