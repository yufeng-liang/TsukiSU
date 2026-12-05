package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 页面级玻璃采样源。
 *
 * 对话框、底部弹窗这类浮层不在页面录制子树里，拿不到 rememberBlurBackdrop 记录的图层，
 * 官方玻璃组件只好退回不透明底。页面创建 backdrop 时会登记到这里，浮层再从这里取当前页的
 * 采样源：模糊关闭或设备不支持时为 null，玻璃组件自动用实心底，观感与改造前一致。
 */
class GlassBackdropHolder {
    var backdrop: Backdrop? by mutableStateOf(null)
        internal set
}

private val DefaultGlassBackdropHolder = GlassBackdropHolder()

val LocalGlassBackdropHolder = staticCompositionLocalOf { DefaultGlassBackdropHolder }

/** 当前页的玻璃采样图层；没有页面登记时为 null。 */
val LocalGlassBackdrop: Backdrop?
    @Composable get() = LocalGlassBackdropHolder.current.backdrop

/**
 * 由 rememberBlurBackdrop 调用：把页面图层登记为当前页的玻璃采样源。
 *
 * 同一页面可能有多个 backdrop（搜索栏等），这里让非空值覆盖、空值不覆盖，
 * 页面离开时再按实例比对清理，避免浮层落到空采样源上。
 */
@Composable
internal fun registerGlassBackdrop(backdrop: Backdrop?) {
    val holder = LocalGlassBackdropHolder.current
    SideEffect {
        if (backdrop != null) {
            holder.backdrop = backdrop
        }
    }
    DisposableEffect(backdrop) {
        onDispose {
            if (holder.backdrop === backdrop) holder.backdrop = null
        }
    }
}