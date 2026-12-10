package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 页面级玻璃采样源。
 *
 * 对话框、底部弹窗这类浮层不在页面录制子树里，拿不到 rememberBlurBackdrop 记录的图层，
 * 官方玻璃组件只好退回不透明底。页面创建 backdrop 时会登记到这里，浮层再从这里取当前页的
 * 采样源：模糊关闭或设备不支持时为 null，玻璃组件自动用实心底，观感与改造前一致。
 *
 * 这里用登记栈而不是单槽：横向 pager 会同时组合多个 tab，二级页面也有自己的采样层。
 * 单槽只记住最后一次登记，非当前页重组或二级页返回时很容易把采样源换成不可见的图层或清空；
 * 栈顶始终是最近登记、且通常就是用户当前看到的页面，二级页销毁时自动回落到下面的封面页。
 */
class GlassBackdropHolder {
    private val registered = mutableStateListOf<Backdrop>()

    /** 最近登记的采样图层；没有页面登记时为 null。 */
    val backdrop: Backdrop?
        get() = registered.lastOrNull()

    internal fun register(backdrop: Backdrop) {
        registered.remove(backdrop)
        registered.add(backdrop)
    }

    internal fun unregister(backdrop: Backdrop) {
        registered.remove(backdrop)
    }
}

private val DefaultGlassBackdropHolder = GlassBackdropHolder()

val LocalGlassBackdropHolder = staticCompositionLocalOf { DefaultGlassBackdropHolder }

/** 当前页的玻璃采样图层；没有页面登记时为 null。 */
val LocalGlassBackdrop: Backdrop?
    @Composable get() = LocalGlassBackdropHolder.current.backdrop

/**
 * 由 rememberBlurBackdrop 调用：把页面图层登记为当前页的玻璃采样源。
 *
 * [enabled] 为 false 时（横向 pager 里不可见的 tab 页、未打开浮层时的整页录制层）不登记，
 * 避免不可见页面的图层盖住真正可见的那一页，浮层就会采到屏幕外的一层空白。
 * 只在 [backdrop] 或 [enabled] 变化时登记/注销，不随每次重组重排栈顶：否则浮层打开后，
 * 页面一次普通重组就会把页面图层重新压到浮层之上，让浮层又采到缺少 FAB 的旧图层。
 */
@Composable
internal fun registerGlassBackdrop(backdrop: Backdrop?, enabled: Boolean = true) {
    val holder = LocalGlassBackdropHolder.current
    DisposableEffect(backdrop, enabled) {
        if (enabled && backdrop != null) {
            holder.register(backdrop)
        }
        onDispose {
            if (backdrop != null) {
                holder.unregister(backdrop)
            }
        }
    }
}
