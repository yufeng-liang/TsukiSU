package com.sukisu.ultra.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.AiFullscreenPagerDialog

/**
 * 全屏翻页浮层，主题预览与主题商店在用。
 *
 * 实现已经下沉到 ai 模块的 [AiFullscreenPagerDialog]，与聊天里的图片看图共用同一份代码；
 * 这里只保留宿主侧的文案与旧签名，调用点不用改。
 */
@Composable
fun FullscreenPagerDialog(
    show: Boolean,
    pageCount: Int,
    initialPage: Int = 0,
    originKeys: List<Any?> = emptyList(),
    cardOriginKey: Any? = null,
    onDismiss: () -> Unit,
    content: @Composable (Modifier, Int) -> Unit,
) {
    AiFullscreenPagerDialog(
        show = show,
        pageCount = pageCount,
        initialPage = initialPage,
        originKeys = originKeys,
        cardOriginKey = cardOriginKey,
        closeLabel = stringResource(R.string.fullscreen_close),
        onDismiss = onDismiss,
        content = content,
    )
}