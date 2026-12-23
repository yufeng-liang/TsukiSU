package com.sukisu.ultra.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import com.sukisu.ultra.ui.util.DisableDialogDimBehind
import com.sukisu.ultra.ui.util.OneShotCardDialogFrame
import com.sukisu.ultra.ui.util.rememberOneShotCardDialogController
import com.sukisu.ultra.ui.util.stableSafeDrawing

/**
 * 全屏翻页看图浮层。左右滑动翻页、双击空白关闭、点遮罩关闭、右上角关闭按钮。
 *
 * 实现原本在 app 模块的 FullscreenPagerDialog（主题预览、主题商店在用），聊天里的图片也要用同一种看图体验，
 * 于是下沉到 ai 模块，app 侧改成薄委托，看图浮层全工程只有这一份。
 * [content] 拿这一页的 modifier 与页索引自己画内容；[closeLabel] 由调用方传本地化文案，避免依赖宿主资源。
 */
@Composable
fun AiFullscreenPagerDialog(
    show: Boolean,
    pageCount: Int,
    initialPage: Int = 0,
    originKeys: List<Any?> = emptyList(),
    cardOriginKey: Any? = null,
    closeLabel: String,
    onDismiss: () -> Unit,
    content: @Composable (Modifier, Int) -> Unit,
) {
    if (!show || pageCount <= 0) return
    val haptics = rememberAiHaptics()
    val initialClampedPage = initialPage.coerceIn(0, pageCount - 1)
    val pagerState = rememberPagerState(
        initialPage = initialClampedPage,
        pageCount = { pageCount },
    )
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val oneShot = rememberAiImageOneShot(
        containerSize = containerSize,
        initialOriginKey = originKeys.getOrNull(initialClampedPage),
        currentOriginKey = { originKeys.getOrNull(pagerState.currentPage) },
        onDismiss = onDismiss,
    )
    val cardOneShot = rememberOneShotCardDialogController(cardOriginKey, onDismiss)
    val useCardOneShot = cardOriginKey != null
    // 卡片一镜到底路径的进度由 OneShotCardDialogFrame 的 contentAlpha 统一驱动，内部不再做第二重淡入，
    // 否则背景与内容会被乘两次（中段变亮、首尾跳变）；非卡片路径仍由图片展开进度驱动。
    val transitionProgress: () -> Float = when {
        useCardOneShot -> { { 1f } }
        else -> { { oneShot.progress.value } }
    }
    val closeViewer: () -> Unit = {
        if (useCardOneShot) cardOneShot.requestClose() else oneShot.requestClose()
    }
    Dialog(
        onDismissRequest = closeViewer,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 黑色半透明看图浮层：铺满整屏并隐藏状态栏（沉浸式看图），图标固定为浅色。
        // 隐藏状态栏会让宿主页面拿到的实时 insets 归零，宿主页面与浮层控件都改用 stable* insets 留白，
        // 布局不随状态栏显隐变化，所以不会出现页面高度跳变。
        DialogSystemBarAppearance(darkTheme = true, hideStatusBar = true)
        DisableDialogDimBehind()
        // 页码只在大图打开或左右切页后短暂显示 1.5 秒，之后自动隐藏，避免干扰看图。
        var pageIndicatorVisible by remember(pageCount) { mutableStateOf(pageCount > 1) }
        var pageIndicatorGeneration by remember { mutableIntStateOf(0) }
        LaunchedEffect(pagerState.currentPage, pageCount) {
            if (pageCount > 1) {
                pageIndicatorVisible = true
                pageIndicatorGeneration++
            }
        }
        LaunchedEffect(pageIndicatorGeneration) {
            if (pageIndicatorGeneration > 0) {
                delay(1_500L)
                pageIndicatorVisible = false
            }
        }
        val pagerContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f * transitionProgress()))
                    .onSizeChanged { containerSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures {
                            // 单击空白处只关闭，不触感；只有点右上角叉号才给轻触反馈。
                            closeViewer()
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = transitionProgress() },
                ) {
                    // 翻页容器铺满整屏（延伸到状态栏 / 导航栏后面），只有关闭按钮、页码这些控件按安全区避让。
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = {
                                    closeViewer()
                                })
                            },
                    ) { page ->
                        content(Modifier.fillMaxSize(), page)
                    }
                    AnimatedVisibility(
                        visible = pageCount > 1 && pageIndicatorVisible,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(
                                WindowInsets.stableSafeDrawing.only(
                                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                ),
                            )
                            .padding(bottom = 20.dp),
                        enter = fadeIn(animationSpec = tween(durationMillis = 180)) +
                            scaleIn(initialScale = 0.92f, animationSpec = tween(durationMillis = 180)),
                        exit = fadeOut(animationSpec = tween(durationMillis = 280)) +
                            scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 280)),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} / $pageCount",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(
                                WindowInsets.stableSafeDrawing.only(
                                    WindowInsetsSides.Top + WindowInsetsSides.End,
                                ),
                            )
                            .padding(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable {
                                haptics.tap()
                                closeViewer()
                            }
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = closeLabel,
                            tint = Color.White,
                        )
                    }
                }
                if (oneShot.overlayVisible) {
                    AiImageOneShotOverlay(
                        controller = oneShot,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        if (useCardOneShot) {
            OneShotCardDialogFrame(
                controller = cardOneShot,
                targetCornerRadius = 0.dp,
                targetColor = Color.Transparent,
                // 浮层内容自带 0.78 黑底并随 frame 的 contentAlpha 淡入，frame 不再叠加第二层遮罩。
                scrimAlpha = 0f,
            ) {
                pagerContent()
            }
        } else {
            pagerContent()
        }
    }
}