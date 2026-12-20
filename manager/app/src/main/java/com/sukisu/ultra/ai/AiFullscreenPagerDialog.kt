package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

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
    closeLabel: String,
    onDismiss: () -> Unit,
    content: @Composable (Modifier, Int) -> Unit,
) {
    if (!show || pageCount <= 0) return
    val haptics = rememberAiHaptics()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 黑色半透明看图浮层：固定用浅色系统栏图标，浅色主题下也不会变成看不清的深色图标。
        DialogSystemBarAppearance(darkTheme = true)
        val pagerState = rememberPagerState(
            initialPage = initialPage.coerceIn(0, pageCount - 1),
            pageCount = { pageCount },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .pointerInput(Unit) {
                    detectTapGestures {
                        haptics.tap()
                        onDismiss()
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                haptics.tap()
                                onDismiss()
                            })
                        },
                ) { page ->
                    content(Modifier.fillMaxSize(), page)
                }
                if (pageCount > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 20.dp)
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
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable {
                            haptics.tap()
                            onDismiss()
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
        }
    }
}