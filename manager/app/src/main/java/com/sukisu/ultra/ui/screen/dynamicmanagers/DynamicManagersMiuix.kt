package com.sukisu.ultra.ui.screen.dynamicmanagers

import top.yukonga.miuix.kmp.squircle.squircleClip
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import top.yukonga.miuix.kmp.icon.symbol.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.DialogSystemBarAppearance
import com.sukisu.ultra.ui.component.AppIconImage
import com.sukisu.ultra.ui.component.SearchEmptyHintMiuix
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.horizontalOnly
import com.sukisu.ultra.ui.util.isGlassSampleReady
import com.sukisu.ultra.ui.util.verticalOnly
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.DynamicManagerState
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableStatusBars
import com.sukisu.ultra.ui.component.miuix.FloatingActionButton
import top.yukonga.miuix.kmp.basic.FloatingActionButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

import top.yukonga.miuix.kmp.preference.SwitchPreference
@Composable
internal fun DynamicManagersMiuix(
    state: DynamicManagerState?,
    currentManager: InstalledApp?,
    installedApps: List<InstalledApp>,
    apps: List<InstalledApp>,
    busy: Boolean,
    error: String?,
    actions: DynamicManagersActions,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAddSearch by rememberSaveable { mutableStateOf(false) }
    val glassSearchOverlay = LocalTopBarStyle.current.isGlass
    val addSearchQueryState = rememberTextFieldState()
    val enableBlur = LocalEnableBlur.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState: LazyListState = rememberLazyListState()
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    color = barColor,
                    title = customText(CustomTextKey.PAGE_DYNAMIC_MANAGERS),
                    navigationIcon = {
                        MiuixBackButton(onClick = actions.onBack,
                            tint = colorScheme.onSurface,
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
        floatingActionButton = {
            val addManager = stringResource(R.string.dynamic_manager_add)
            FloatingActionButton(
                backdrop = backdrop,
                modifier = Modifier
                    .padding(bottom = 20.dp, end = 20.dp)
                    .alpha(if (busy) 0.5f else 1f)
                    .border(0.05.dp, colorScheme.outline.copy(alpha = 0.5f), CircleShape),
                shadowElevation = 0.dp,
                onClick = {
                    if (!busy) {
                        searchQuery = ""
                        showAddSearch = true
                        actions.onLoadApps()
                    }
                },
                content = {
                    Icon(
                        Icons.Rounded.Add,
                        addManager,
                        modifier = Modifier.size(40.dp),
                        tint = colorScheme.onPrimary,
                    )
                },
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val verticalPadding = innerPadding.verticalOnly()
        val pullToRefreshState = rememberPullToRefreshState()
        val refreshTexts = listOf(
            stringResource(R.string.refresh_pulling),
            stringResource(R.string.refresh_release),
            stringResource(R.string.refresh_refresh),
            stringResource(R.string.refresh_complete),
        )
        val contentPadding = PaddingValues(
            top = verticalPadding.calculateTopPadding() + 6.dp,
            bottom = FloatingActionButtonDefaults.MinHeight + 20.dp + 12.dp,
        )

        Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
        PullToRefresh(
            modifier = Modifier.padding(innerPadding.horizontalOnly()),
            isRefreshing = busy,
            pullToRefreshState = pullToRefreshState,
            onRefresh = actions.onRefresh,
            refreshTexts = refreshTexts,
            contentPadding = contentPadding,
        ) {
            Box {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = contentPadding,
                    overscrollEffect = null,
                ) {
                    item(key = "status", contentType = "status") {
                        StatusCard(
                            state = state,
                            error = error,
                            onSetEnabled = actions.onSetEnabled,
                        )
                    }

                    currentManager?.let { app ->
                        item(key = "current", contentType = "manager") {
                            val currentDetail = state?.entries
                                ?.firstOrNull { it.packageName == app.packageName }
                                ?.let { stringResource(R.string.dynamic_manager_signature_bytes, it.certSize, it.hash) }
                            ManagerCard(
                                app = app,
                                packageName = app.packageName,
                                uid = app.uid,
                                detail = currentDetail,
                                current = true,
                                onRemove = null,
                            )
                        }
                    }

                    val entries = state?.entries.orEmpty()
                    if (entries.isNotEmpty()) {
                        item(key = "authorized_header", contentType = "header") {
                            SectionTitle(stringResource(R.string.dynamic_manager_authorized))
                        }
                        items(
                            items = entries.filter { it.packageName != currentManager?.packageName },
                            key = { it.packageName },
                            contentType = { "manager" },
                        ) { entry ->
                            val app = installedApps.firstOrNull { it.packageName == entry.packageName }
                            ManagerCard(
                                app = app,
                                packageName = entry.packageName,
                                uid = entry.uid,
                                detail = stringResource(R.string.dynamic_manager_signature_bytes, entry.certSize, entry.hash),
                                current = false,
                            ) {
                                actions.onRemove(entry.packageName)
                            }
                        }
                    }

                }
            }
        }
        }
    }

    val entries = state?.entries.orEmpty()
    val availableApps = apps.filterNot { app -> entries.any { it.packageName == app.packageName } }
    val query = searchQuery.trim()
    val filteredApps = if (query.isEmpty()) availableApps else availableApps.filter { app ->
        app.uid.toString().contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true) ||
                app.label.contains(query, ignoreCase = true)
    }
    val focusManager = LocalFocusManager.current
    val closeSearch: () -> Unit = {
        focusManager.clearFocus()
        searchQuery = ""
        showAddSearch = false
    }

    LaunchedEffect(addSearchQueryState, showAddSearch, glassSearchOverlay) {
        if (glassSearchOverlay && showAddSearch) {
            snapshotFlow { addSearchQueryState.text.toString() }
                .distinctUntilChanged()
                .collect { value -> if (value != searchQuery) searchQuery = value }
        }
    }

    val addSearchItemContent: LazyListScope.() -> Unit = {
        if (busy && apps.isEmpty()) {
            item(key = "add_search_loading") {
                top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        error?.let { message ->
            item(key = "add_search_error") {
                Text(
                    text = message,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        if (query.isNotEmpty() && filteredApps.isEmpty() && !(busy && apps.isEmpty()) && error == null) {
            item(key = "add_search_empty") {
                SearchEmptyHintMiuix(
                    text = stringResource(R.string.search_no_results, query),
                )
            }
        }
        items(
            items = filteredApps,
            key = { "search_app_${it.packageName}" },
            contentType = { "app" },
        ) { app ->
            AppCandidateCard(
                app = app,
                onAdd = {
                    closeSearch()
                    actions.onAdd(app)
                },
            )
        }
    }

    if (glassSearchOverlay) {
        val searchListState = rememberLazyListState()
        val statusBarTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
        val navigationBarBottom = WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding()
        val contentTopPadding = statusBarTop + 10.dp +
            GlassSearchOverlayDefaults.BarHeight + GlassSearchOverlayDefaults.VerticalPadding * 2 + 12.dp
        val scrollOffset: () -> Float = {
            if (searchListState.firstVisibleItemIndex > 0) {
                Float.MAX_VALUE
            } else {
                searchListState.firstVisibleItemScrollOffset.toFloat()
            }
        }
        LaunchedEffect(searchQuery) {
            searchListState.scrollToItem(0)
        }
        GlassSearchOverlay(
            expanded = showAddSearch,
            onDismissRequest = closeSearch,
            label = stringResource(R.string.search_apps),
            scrollOffset = scrollOffset,
            searchTopPadding = { 10.dp },
            blurEnabled = LocalEnableBlur.current,
            queryState = addSearchQueryState,
        ) {
            LazyColumn(
                state = searchListState,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(),
                contentPadding = PaddingValues(
                    top = contentTopPadding,
                    bottom = navigationBarBottom + 16.dp,
                ),
                overscrollEffect = null,
            ) {
                addSearchItemContent()
            }
        }
    } else if (showAddSearch) {
        Dialog(
            onDismissRequest = closeSearch,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            DialogSystemBarAppearance(darkTheme = isInDarkTheme())
            val density = LocalDensity.current
            val surfaceColor = colorScheme.surface
            val statusBarTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
            val navigationBarBottom = WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding()
            val searchHeaderTopPadding = statusBarTop + 10.dp
            // 与列表卡片之间的间距保持一致（AppCandidateCard 底部 padding 为 12dp）。
            val searchHeaderBottomPadding = 12.dp
            val enableBlur = LocalEnableBlur.current
            val blurActive = enableBlur && isRuntimeShaderSupported()
            val dialogBackdrop = rememberLayerBackdrop()
            val backdropReady = dialogBackdrop.isGlassSampleReady()
            val blurReady = blurActive && backdropReady
            val progressiveBlur = blurReady && LocalEnableProgressiveBlur.current
            val isDark = colorScheme.background.luminance() < 0.5f
            val glassBackdrop = dialogBackdrop.takeIf { blurReady }
            val pillShape = remember { GlassShape(GlassSearchOverlayDefaults.BarHeight / 2) }
            val closeIcon = remember { MiuixIcons.Symbol.Close1.toImageVector() }
            val glassFieldModifier = Modifier.glassPanel(
                backdrop = glassBackdrop,
                shape = pillShape,
                style = GlassDefaults.style(isDark),
                material = GlassSearchOverlayDefaults.material(),
                stroke = GlassTopAppBarDefaults.buttonStroke(),
                shadow = GlassSearchOverlayDefaults.shadow(),
                shading = false,
                fallback = Modifier.background(
                    color = backgroundAwareColor(colorScheme.surfaceContainerHigh),
                    shape = CircleShape,
                ),
            )
            val listState = rememberLazyListState()
            val scrollOffset: () -> Float = {
                if (listState.firstVisibleItemIndex > 0) {
                    Float.MAX_VALUE
                } else {
                    listState.firstVisibleItemScrollOffset.toFloat()
                }
            }
            val bandActive by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                }
            }
            val rampDistancePx = with(density) { GlassTopAppBarDefaults.ProgressiveBlurRampDistance.toPx() }
            val bandHeight = searchHeaderTopPadding +
                GlassSearchOverlayDefaults.BarHeight +
                searchHeaderBottomPadding +
                GlassSearchOverlayDefaults.ProgressiveBlurOverhang
            val bandBlurColors = BlurDefaults.blurColors(
                blendColors = listOf(BlendColorEntry(surfaceColor.copy(alpha = 0.3f))),
            )
            // 列表铺满全屏，只把首项往下让出搜索框高度；列表滚动时内容会钻到搜索框下方供模糊采样。
            var searchHeaderHeight by remember(statusBarTop) {
                mutableStateOf(
                    searchHeaderTopPadding +
                        GlassSearchOverlayDefaults.BarHeight +
                        searchHeaderBottomPadding,
                )
            }

            // 输入框的自动聚焦由官方 InputField 在 expanded=true 时处理，见
            // DynamicManagerSearchFieldMiuix；这里不再额外抢占焦点。
            Box(modifier = Modifier.fillMaxSize().background(surfaceColor)) {
            AppCard(
                modifier = Modifier.fillMaxSize(),
                insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(
                    color = colorScheme.surface,
                    contentColor = colorScheme.onSurface,
                ),
                onClick = null,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (blurActive) Modifier.layerBackdrop(dialogBackdrop) else Modifier)
                            .background(surfaceColor),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .overScrollVertical(),
                            contentPadding = PaddingValues(
                                top = searchHeaderHeight,
                                bottom = navigationBarBottom + 16.dp,
                            ),
                            overscrollEffect = null,
                        ) {
                            if (busy && apps.isEmpty()) {
                                item(key = "add_search_loading") {
                                    top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            error?.let { message ->
                                item(key = "add_search_error") {
                                    Text(
                                        text = message,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            if (query.isNotEmpty() && filteredApps.isEmpty() && !(busy && apps.isEmpty()) && error == null) {
                                item(key = "add_search_empty") {
                                    SearchEmptyHintMiuix(
                                        text = stringResource(R.string.search_no_results, query),
                                    )
                                }
                            }
                            items(
                                items = filteredApps,
                                key = { "search_app_${it.packageName}" },
                                contentType = { "app" },
                            ) { app ->
                                AppCandidateCard(
                                    app = app,
                                    onAdd = {
                                        closeSearch()
                                        actions.onAdd(app)
                                    },
                                )
                            }
                        }
                    }

                    if (bandActive) {
                        val bandAlphaModifier = Modifier
                            .fillMaxWidth()
                            .height(bandHeight)
                            .graphicsLayer { alpha = (scrollOffset() / rampDistancePx).coerceIn(0f, 1f) }
                        if (blurReady) {
                            Box(
                                modifier = bandAlphaModifier.then(
                                    if (progressiveBlur) {
                                        Modifier.progressiveTextureBlur(
                                            backdrop = dialogBackdrop,
                                            shape = RectangleShape,
                                            gradient = DynamicManagerSearchBandGradient,
                                            blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                                            colors = bandBlurColors,
                                        )
                                    } else {
                                        Modifier.textureBlur(
                                            backdrop = dialogBackdrop,
                                            shape = RectangleShape,
                                            blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                                            colors = bandBlurColors,
                                        )
                                    },
                                ),
                            )
                        } else {
                            Box(
                                modifier = bandAlphaModifier.drawBehind {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                surfaceColor,
                                                surfaceColor.copy(alpha = 0.85f),
                                                Color.Transparent,
                                            ),
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { searchHeaderHeight = with(density) { it.height.toDp() } },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(top = searchHeaderTopPadding, bottom = searchHeaderBottomPadding),
                        ) {
                            DynamicManagerSearchFieldMiuix(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 54.dp)
                                    .height(GlassSearchOverlayDefaults.BarHeight)
                                    .then(glassFieldModifier),
                            )
                            IconButton(
                                onClick = closeSearch,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(GlassSearchOverlayDefaults.BarHeight)
                                    .then(glassFieldModifier),
                            ) {
                                Icon(
                                    imageVector = closeIcon,
                                    contentDescription = stringResource(R.string.close),
                                    modifier = Modifier.size(28.dp),
                                    tint = colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

private val DynamicManagerSearchBandGradient = ProgressiveBlur.Top.copy(curve = 0.5f)

@Composable
private fun DynamicManagerSearchFieldMiuix(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // 弹窗打开即展开并自动聚焦；API 24–27 只有 expanded=true 才会启用 BasicTextField。
    var expanded by remember { mutableStateOf(true) }
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            hadFocus = true
        } else if (hadFocus) {
            expanded = false
        }
    }
    // 复用官方 InputField（搜索图标、清空按钮、焦点与输入样式），外层玻璃胶囊由
    // 调用方的 glassFieldModifier 画在底下，输入框底色传透明。
    InputField(
        query = query,
        onQueryChange = onQueryChange,
        onSearch = { focusManager.clearFocus() },
        expanded = expanded,
        onExpandedChange = { expanded = it },
        label = stringResource(R.string.search_apps),
        color = Color.Transparent,
        interactionSource = interactionSource,
        modifier = modifier,
    )
}

@Composable
private fun StatusCard(
    state: DynamicManagerState?,
    error: String?,
    onSetEnabled: (Boolean) -> Unit,
) {
    AppCard(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(0.dp),
        onClick = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            SwitchPreference(
                checked = state?.enabled ?: false,
                onCheckedChange = onSetEnabled,
                title = stringResource(R.string.dynamic_manager_enabled),
                summary = stringResource(R.string.dynamic_manager_summary),
                enabled = state != null,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            )

            error?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ManagerCard(
    app: InstalledApp?,
    packageName: String,
    uid: Int,
    detail: String?,
    current: Boolean,
    onRemove: (() -> Unit)?,
) {
    var expanded by rememberSaveable(packageName) { mutableStateOf(false) }
    val tagBg = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val tagTint = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)

    AppCard(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(0.dp),
        onClick = { expanded = !expanded },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (app != null) {
                    AppIconImage(Modifier.size(48.dp), app.packageInfo, app.label)
                } else {
                    Spacer(Modifier.size(48.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp, end = 4.dp)
                ) {
                    Text(
                        text = app?.label ?: packageName,
                        style = MiuixTheme.textStyles.main,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dynamic_manager_uid_tag, uid),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariantSummary,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (current) {
                    Text(
                        text = stringResource(R.string.dynamic_manager_default),
                        style = MiuixTheme.textStyles.footnote1,
                        color = tagTint,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .squircleClip(6.dp)
                            .background(tagBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            RevealAnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    detail?.let {
                        Text(
                            text = it,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Text(
                        text = packageName,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariantSummary,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            if (onRemove != null) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    thickness = 0.5.dp,
                    color = colorScheme.outline.copy(alpha = 0.5f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    // 与模块页的卸载按钮同款：secondaryContainer 胶囊底 + error 色删除图标与文字。
                    IconButton(
                        minHeight = 35.dp,
                        minWidth = 35.dp,
                        onClick = onRemove,
                        backgroundColor = colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                modifier = Modifier.size(20.dp),
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                tint = colorScheme.error,
                                contentDescription = null,
                            )
                            Text(
                                modifier = Modifier.padding(start = 4.dp, end = 3.dp),
                                text = stringResource(R.string.dynamic_manager_remove),
                                color = colorScheme.error,
                                fontWeight = FontWeight.Medium,
                                style = MiuixTheme.textStyles.body1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppCandidateCard(
    app: InstalledApp,
    onAdd: () -> Unit,
) {
    val secondaryContainer = colorScheme.secondaryContainer.copy(alpha = 0.8f)
    val actionIconTint = colorScheme.onSurface.copy(alpha = if (isInDarkTheme()) 0.7f else 0.9f)

    AppCard(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(0.dp),
        onClick = null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconImage(Modifier.size(48.dp), app.packageInfo, app.label)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 4.dp)
            ) {
                Text(
                    text = app.label,
                    style = MiuixTheme.textStyles.main,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariantSummary,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 35.dp)
                    .widthIn(min = 35.dp)
                    .clip(CircleShape)
                    .background(secondaryContainer)
                    .clickable(onClick = onAdd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    modifier = Modifier.size(24.dp),
                    imageVector = Icons.Rounded.Add,
                    tint = actionIconTint,
                    contentDescription = stringResource(R.string.dynamic_manager_authorize, app.label),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.footnote1,
        fontWeight = FontWeight.Medium,
        color = colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(start = 28.dp, top = 8.dp, bottom = 8.dp),
    )
}
