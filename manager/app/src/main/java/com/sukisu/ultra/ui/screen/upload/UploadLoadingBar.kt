package com.sukisu.ultra.ui.screen.upload

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * 顶部那条 3dp 进度条的防闪烁开关。
 *
 * 本地扫描很快（几十毫秒），但上传页每次重新进入都会先建一个 loading = true 的状态；
 * 直接按 loading 画进度条会闪一下又消失，看起来像页面卡了一下。这里要求「忙碌状态
 * 连续保持 [delayMs] 以上」才把进度条露出来：扫描/查缓存秒完的路径根本不会闪，
 * 真正慢的首次扫描或查重仍会在稍后如实出现。
 */
@Composable
internal fun rememberDelayedBusy(active: Boolean, delayMs: Long = 300L): Boolean {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            delay(delayMs)
            shown = true
        } else {
            shown = false
        }
    }
    return active && shown
}
