package com.sukisu.ultra.ui.screen.about

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.onEach
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.component.ModuleEcoBadge
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import com.sukisu.ultra.ui.component.miuix.effect.BgEffectBackground
import com.sukisu.ultra.ui.component.miuix.effect.ColorBlendToken
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.component.TopBarVeil
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.component.miuix.AppCard
import top.yukonga.miuix.kmp.basic.Card
import com.sukisu.ultra.ui.component.miuix.AppCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
// 关于页是全屏沉浸式头部：顶栏要能按滚动进度从全透明渐变到底色，
// 玻璃档的统一顶栏不参与这里的透明渐隐，所以这里固定用官方基础小标题栏。
import com.sukisu.ultra.ui.component.miuix.SmallTopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur


import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

@Composable
fun AboutScreenMiuix(
    state: AboutUiState,
    actions: AboutScreenActions,
) {
    val topAppBarScrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()
    var logoHeightPx by remember { mutableIntStateOf(0) }

    val scrollProgress by remember {
        derivedStateOf {
            if (logoHeightPx <= 0) {
                0f
            } else {
                val index = lazyListState.firstVisibleItemIndex
                val offset = lazyListState.firstVisibleItemScrollOffset
                if (index > 0) 1f else (offset.toFloat() / logoHeightPx).coerceIn(0f, 1f)
            }
        }
    }

    val enableBlur = LocalEnableBlur.current
    val barBlurBackdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = barBlurBackdrop != null && scrollProgress == 1f
    val barColor = if (blurActive) {
        Color.Transparent
    } else {
        if (scrollProgress == 1f) colorScheme.surface else Color.Transparent
    }

    Scaffold(
        topBar = {
            // 悬浮/自定义背景下顶栏自身没有底色，必须套一层与 AppScaffold 相同的 veil；
            // 否则列表会从透明顶栏底下穿出来（标准样式看不出来，悬浮样式一眼穿帮）。
            TopBarVeil(colorScheme.surface) {
                BlurredBar(backdrop = barBlurBackdrop, blurActive = blurActive) {
                    SmallTopAppBar(
                        title = state.title,
                        scrollBehavior = topAppBarScrollBehavior,
                        color = barColor,
                        titleColor = colorScheme.onSurface.copy(
                            alpha = ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f),
                        ),
                        navigationIcon = {
                            MiuixBackButton(
                                onClick = actions.onBack,
                                tint = colorScheme.onBackground,
                            )
                        },
                    )
                }
            }
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (barBlurBackdrop != null) Modifier.layerBackdrop(barBlurBackdrop) else Modifier) {
            AboutContent(
                state = state,
                actions = actions,
                innerPadding = innerPadding,
                topAppBarScrollBehavior = topAppBarScrollBehavior,
                lazyListState = lazyListState,
                scrollProgress = scrollProgress,
                onLogoHeightChanged = { logoHeightPx = it },
            )
        }
    }
}

@Composable
private fun AboutContent(
    state: AboutUiState,
    actions: AboutScreenActions,
    innerPadding: PaddingValues,
    topAppBarScrollBehavior: ScrollBehavior,
    lazyListState: LazyListState,
    scrollProgress: Float,
    onLogoHeightChanged: (Int) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current

    val backdrop = rememberLayerBackdrop()

    val isInDark = isInDarkTheme()
    val enableBlur = LocalEnableBlur.current
    // 动态背景着色器可用即启用，不受「模糊」总开关影响；关于页默认无限播放，行为保持不变。
    val effectBackground =
        remember { isRuntimeShaderSupported() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM }
    // Logo Blend 采样的是着色器动态背景、不是磨砂玻璃，因此不受「模糊」总开关（enableBlur）影响；
    // 但首帧 backdrop 尚未 attach、坐标未就绪时 textureBlur 采不到背景内容，需保留坐标就绪门禁，
    // 坐标 attach 前回退普通纯色，背景就绪后再挂 blend。
    val logoBlurEnabled = effectBackground && backdrop.backdropCoordinates != null
    // 磨砂卡片仍需要 backdrop 已 attach 且模糊开关打开；否则 transparent 卡片会直接消失。
    val blurReady = enableBlur && backdrop.backdropCoordinates != null

    val blendColors = remember(isInDark) {
        if (isInDark) ColorBlendToken.Overlay_Thin_Light
        else ColorBlendToken.Pured_Regular_Light
    }
    val logoBlend = remember(isInDark) {
        if (isInDark) {
            listOf(
                BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }

    // Logo parallax/fade tracking
    var logoHeightDp by remember { mutableStateOf(300.dp) }
    var logoAreaY by remember { mutableFloatStateOf(0f) }
    var iconY by remember { mutableFloatStateOf(0f) }
    var projectNameY by remember { mutableFloatStateOf(0f) }
    var versionCodeY by remember { mutableFloatStateOf(0f) }

    var iconProgress by remember { mutableFloatStateOf(0f) }
    var projectNameProgress by remember { mutableFloatStateOf(0f) }
    var versionCodeProgress by remember { mutableFloatStateOf(0f) }
    var initialLogoAreaY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .onEach { offset ->
                if (lazyListState.firstVisibleItemIndex > 0) {
                    if (iconProgress != 1f) iconProgress = 1f
                    if (projectNameProgress != 1f) projectNameProgress = 1f
                    if (versionCodeProgress != 1f) versionCodeProgress = 1f
                    return@onEach
                }

                if (initialLogoAreaY == 0f && logoAreaY > 0f) {
                    initialLogoAreaY = logoAreaY
                }
                val refLogoAreaY = if (initialLogoAreaY > 0f) initialLogoAreaY else logoAreaY

                val stage1TotalLength = refLogoAreaY - versionCodeY
                val stage2TotalLength = versionCodeY - projectNameY
                val stage3TotalLength = projectNameY - iconY

                val versionCodeDelay = stage1TotalLength * 0.5f
                versionCodeProgress = ((offset.toFloat() - versionCodeDelay) / (stage1TotalLength - versionCodeDelay).coerceAtLeast(1f))
                    .coerceIn(0f, 1f)
                projectNameProgress = ((offset.toFloat() - stage1TotalLength) / stage2TotalLength.coerceAtLeast(1f))
                    .coerceIn(0f, 1f)
                iconProgress = ((offset.toFloat() - stage1TotalLength - stage2TotalLength) / stage3TotalLength.coerceAtLeast(1f))
                    .coerceIn(0f, 1f)
            }
            .collect { }
    }

    val scrollPadding = PaddingValues(
        top = innerPadding.calculateTopPadding(),
        start = innerPadding.calculateStartPadding(layoutDirection),
        end = innerPadding.calculateEndPadding(layoutDirection),
    )
    val logoPadding = PaddingValues(
        top = innerPadding.calculateTopPadding() + 12.dp,
        start = innerPadding.calculateStartPadding(layoutDirection),
        end = innerPadding.calculateEndPadding(layoutDirection),
    )
    // 更新检查的两个开关只在关于页有入口（上游 72eea67e 把设置页那两栏挪到这里），
    // 而 Miuix 关于页当时已被删掉，所以这些开关从来没在 Miuix 皮肤下露出过。
    val isKsuValid = remember { Natives.isManager }
    val onLogoTap = rememberPrereleaseUnlockTapHandler(actions.onUnlockPrereleaseCheck)
    val logoInteractionSource = remember { MutableInteractionSource() }

    BgEffectBackground(
        dynamicBackground = effectBackground,
        modifier = Modifier.fillMaxSize(),
        bgModifier = Modifier.layerBackdrop(backdrop),
        isFullSize = true,
        effectBackground = effectBackground,
        alpha = { 1f - scrollProgress },
    ) {
        // Logo area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = logoPadding.calculateTopPadding() + 20.dp,
                    start = logoPadding.calculateStartPadding(layoutDirection),
                    end = logoPadding.calculateEndPadding(layoutDirection),
                )
                .onSizeChanged { size ->
                    with(density) { logoHeightDp = size.height.toDp() }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(100.dp)
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = 1 - iconProgress
                        scaleX = 1 - (iconProgress * 0.05f)
                        scaleY = 1 - (iconProgress * 0.05f)
                    }
                    .onGloballyPositioned { coordinates ->
                        if (iconY != 0f) return@onGloballyPositioned
                        val y = coordinates.positionInWindow().y
                        val size = coordinates.size
                        iconY = y + size.height
                    },
            ) {
                Image(
                    // ic_launcher_foreground 的 512 视口里月牙只占中间约 237 高（46%），
                    // 外面 Box 是 100dp 且 clipToBounds；按 245dp 渲染月牙高约 113dp 会被上下裁掉，
                    // 200dp 时约 93dp，四周都留有余量不再被裁。
                    modifier = Modifier
                        .requiredSize(200.dp)
                        .then(
                            if (logoBlurEnabled) {
                                Modifier.textureBlur(
                                    backdrop = backdrop,
                                    shape = RoundedCornerShape(0.dp),
                                    blurRadius = 150f,
                                    colors = BlurColors(blendColors = logoBlend),
                                    contentBlendMode = ComposeBlendMode.DstIn,
                                    enabled = true,
                                )
                            } else Modifier
                        ),
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                )
            }
            Column(
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // graphicsLayer 放到外层 Box：若和 textureBlur 挂在同一个节点且排在其前面，
                // 实测（Android 17 真机）Text 的 logo blend 不生效、仍按原色显示；拆开后与月牙图标一致。
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = 1 - projectNameProgress
                            scaleX = 1 - (projectNameProgress * 0.05f)
                            scaleY = 1 - (projectNameProgress * 0.05f)
                        }
                        .onGloballyPositioned { coordinates ->
                            if (projectNameY != 0f) return@onGloballyPositioned
                            val y = coordinates.positionInWindow().y
                            val size = coordinates.size
                            projectNameY = y + size.height
                        },
                ) {
                    Text(
                        modifier = Modifier
                            .then(
                                if (logoBlurEnabled) {
                                    Modifier.textureBlur(
                                        backdrop = backdrop,
                                        shape = RoundedCornerShape(0.dp),
                                        blurRadius = 150f,
                                        colors = BlurColors(blendColors = logoBlend),
                                        contentBlendMode = ComposeBlendMode.DstIn,
                                        enabled = true,
                                    )
                                } else Modifier
                            ),
                        text = state.appName,
                        color = colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 35.sp,
                    )
                }
                ModuleEcoBadge(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .graphicsLayer {
                            // 和名字、版本号一样随滚动淡出，避免折叠时徽标孤零零留在原地。
                            alpha = 1 - projectNameProgress
                        },
                )
            }
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .graphicsLayer {
                        alpha = 1 - versionCodeProgress
                        scaleX = 1 - (versionCodeProgress * 0.05f)
                        scaleY = 1 - (versionCodeProgress * 0.05f)
                    }
                    .onGloballyPositioned { coordinates ->
                        if (versionCodeY != 0f) return@onGloballyPositioned
                        val y = coordinates.positionInWindow().y
                        val size = coordinates.size
                        versionCodeY = y + size.height
                    },
                color = colorScheme.onSurfaceVariantSummary,
                text = state.versionName,
                style = MiuixTheme.textStyles.body2,
                textAlign = TextAlign.Center,
            )
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .graphicsLayer {
                        alpha = 1 - versionCodeProgress
                        scaleX = 1 - (versionCodeProgress * 0.05f)
                        scaleY = 1 - (versionCodeProgress * 0.05f)
                    },
                color = colorScheme.onSurfaceVariantSummary,
                text = stringResource(R.string.about_build_time, state.buildTime),
                style = MiuixTheme.textStyles.footnote1,
                textAlign = TextAlign.Center,
            )
        }

        // Scrollable content
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = scrollPadding.calculateTopPadding(),
                start = scrollPadding.calculateStartPadding(layoutDirection),
                end = scrollPadding.calculateEndPadding(layoutDirection),
            ),
            overscrollEffect = null,
        ) {
            // Transparent spacer matching logo height
            item(key = "logoSpacer") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(
                            logoHeightDp + 20.dp + logoPadding.calculateTopPadding() - scrollPadding.calculateTopPadding() + 44.dp,
                        )
                        .onSizeChanged { size ->
                            onLogoHeightChanged(size.height)
                        }
                        .onGloballyPositioned { coordinates ->
                            val y = coordinates.positionInWindow().y
                            val size = coordinates.size
                            logoAreaY = y + size.height
                        }
                        .clipToBounds(),
                    contentAlignment = Alignment.TopCenter,
                    content = {
                        // 关于页 Logo 区画在这层 LazyColumn 底下，整屏的 LazyColumn 会先截走触摸，
                        // 所以隐藏入口的可点区域要叠在内容顶部的透明占位里。坐标对齐上方 Logo 区：
                        // Logo Column 距离内容顶 32dp，月牙 100dp + 间距 12dp + 标题文字约 44dp。
                        // 视觉 Logo 固定在屏幕顶部，而本项会随列表滚动上移；按滚动偏移反向补偿，
                        // 让点击区保持和 Logo 同一屏幕位置。月牙完全淡出后移除点击区，避免误挡下方卡片。
                        if (!state.showPrereleaseOption && iconProgress < 1f) {
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            x = 0,
                                            y = if (lazyListState.firstVisibleItemIndex == 0) {
                                                lazyListState.firstVisibleItemScrollOffset
                                            } else {
                                                0
                                            },
                                        )
                                    }
                                    .padding(
                                        top = 32.dp,
                                        start = logoPadding.calculateStartPadding(layoutDirection),
                                        end = logoPadding.calculateEndPadding(layoutDirection),
                                    )
                                    .size(width = 220.dp, height = 156.dp)
                                    .clickable(
                                        interactionSource = logoInteractionSource,
                                        indication = null,
                                        onClick = onLogoTap,
                                    ),
                            )
                        }
                    },
                )
            }

            item(key = "updates") {
                AppCard(
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .then(
                            if (blurReady) {
                                Modifier.textureBlur(
                                    backdrop = backdrop,
                                    shape = RoundedCornerShape(16.dp),
                                    blurRadius = 60f,
                                    colors = BlurColors(blendColors = blendColors),
                                    enabled = true,
                                )
                            } else Modifier
                        ),
                    colors = CardDefaults.defaultColors(
                        if (blurReady) Color.Transparent else colorScheme.surfaceContainer,
                        Color.Transparent,
                    ),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.settings_check_update),
                        summary = stringResource(R.string.settings_check_update_summary),
                        startAction = {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.AppUpdate),
                                modifier = Modifier.padding(end = 6.dp),
                                contentDescription = stringResource(R.string.settings_check_update),
                                tint = colorScheme.onBackground,
                            )
                        },
                        checked = state.checkUpdate,
                        onCheckedChange = actions.onSetCheckUpdate,
                    )
                    // 隐藏入口：关于页连续点 App Logo 三次解锁后才出现；总开关关闭时置灰。
                    // 解锁发生在当前页面内，用展开 + 淡入动画展示，避免整行突然弹出。
                    RevealAnimatedVisibility(visible = state.showPrereleaseOption) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_check_prerelease_update),
                            summary = stringResource(R.string.settings_check_prerelease_update_summary),
                            startAction = {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.PrivacyLab),
                                    modifier = Modifier.padding(end = 6.dp),
                                    contentDescription = stringResource(R.string.settings_check_prerelease_update),
                                    tint = colorScheme.onBackground,
                                )
                            },
                            checked = state.checkPrereleaseUpdate,
                            enabled = state.checkUpdate,
                            onCheckedChange = actions.onSetCheckPrereleaseUpdate,
                        )
                    }
                    // 模块仓库的更新只在管理器本身活着时才有意义（没 root 读不到模块仓库）。
                    if (isKsuValid) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_module_check_update),
                            summary = stringResource(R.string.settings_check_update_summary),
                            startAction = {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Update),
                                    modifier = Modifier.padding(end = 6.dp),
                                    contentDescription = stringResource(R.string.settings_module_check_update),
                                    tint = colorScheme.onBackground,
                                )
                            },
                            checked = state.checkModuleUpdate,
                            onCheckedChange = actions.onSetCheckModuleUpdate,
                        )
                    }
                    // 管理器自更新后是否删掉下载的 APK：与更新检查放一起，用户能一处配完
                    SwitchPreference(
                        title = customText(CustomTextKey.SETTING_AUTO_DELETE_UPDATE_APK),
                        summary = stringResource(R.string.settings_auto_delete_update_apk_summary),
                        startAction = {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.InstallationPackageCleanup),
                                modifier = Modifier.padding(end = 6.dp),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        },
                        checked = state.autoDeleteUpdateApk,
                        onCheckedChange = actions.onSetAutoDeleteUpdateApk,
                    )
                }
            }

            item(key = "about") {
                Column(
                    modifier = Modifier
                        .fillParentMaxHeight()
                        .padding(bottom = innerPadding.calculateBottomPadding() + 12.dp),
                ) {
                    AppCard(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .then(
                                if (blurReady) {
                                    Modifier.textureBlur(
                                        backdrop = backdrop,
                                        shape = RoundedCornerShape(16.dp),
                                        blurRadius = 60f,
                                        colors = BlurColors(blendColors = blendColors),
                                        enabled = true,
                                    )
                                } else Modifier
                            ),
                        colors = CardDefaults.defaultColors(
                            if (blurReady) Color.Transparent else colorScheme.surfaceContainer,
                            Color.Transparent,
                        ),
                    ) {
                        state.links.forEach { link ->
                            ArrowPreference(
                                title = link.fullText,
                                // 第二行小字给出地址本身，截图/录屏里也能直接看到仓库在哪
                                summary = link.url,
                                startAction = { AboutLinkStartIcon(link.icon) },
                                onClick = {
                                    actions.onOpenLink(link.url)
                                }
                            )
                        }
                    }
                    Spacer(
                        Modifier.height(
                            WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() +
                                    WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
                        )
                    )
                }
            }
        }
    }
}

/**
 * 外链行首图标：MIUIX Symbol 里没有代码 / Git 语义的图标，源码行借用 Material Icons
 * 的 `Code`（`</>`）；提需求反馈用 MIUIX 的 `BiologicalDisasters`，模块投稿网页端用 `UploadCloud`。
 * 留 6.dp 行距，与设置页行首图标保持同一口径。
 */
@Composable
private fun AboutLinkStartIcon(icon: AboutLinkIcon) {
    val modifier = Modifier.padding(end = 6.dp)
    val tint = colorScheme.onBackground
    when (icon) {
        AboutLinkIcon.SourceCode -> Icon(
            Icons.Rounded.Code,
            modifier = modifier,
            contentDescription = null,
            tint = tint,
        )
        AboutLinkIcon.IssueFeedback -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.BiologicalDisasters),
            modifier = modifier,
            contentDescription = null,
            tint = tint,
        )
        AboutLinkIcon.ModuleUpload -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.UploadCloud),
            modifier = modifier,
            contentDescription = null,
            tint = tint,
        )
        AboutLinkIcon.Generic -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
            modifier = modifier,
            contentDescription = null,
            tint = tint,
        )
    }
}
