package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope

/**
 * 页面级玻璃采样源。
 *
 * 对话框、底部弹窗这类浮层不在页面录制子树里，拿不到 rememberBlurBackdrop 记录的图层，
 * 官方玻璃组件只好退回不透明底。页面创建 backdrop 时会登记到这里，浮层再从这里取当前页的
 * 采样源：模糊关闭或设备不支持时为 null，玻璃组件自动用实心底，观感与改造前一致。
 *
 * 这里用登记栈而不是单槽：横向 pager 会同时组合多个 tab，二级页面也有自己的采样层。
 * 单槽只记住最后一次登记，非当前页重组或二级页返回时很容易把采样源换成不可见的图层或清空；
 * 栈顶始终是最近登记、且通常是用户当前看到的页面（登记资格由 registerGlassBackdrop 按
 * 导航层级把关），当前页销毁时自动回落到下面的封面页。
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

/**
 * MainActivity 在 NavDisplay 外层提供 true：让 [registerGlassBackdrop] 按导航层级判断页面是否
 * 位于最上层。预览等没有 NavDisplay 的环境保持 false，退回只按调用方 [enabled] 登记。
 */
internal val LocalNavBackdropGate = staticCompositionLocalOf { false }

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
 *
 * 另外还要按导航层级把关：MiuixDefaultKeepCovered 会把被盖住的那页留在组合里，三级页面
 * 返回二级页面时，更下层被盖住的 Main（含 pager 各 tab）会重新组合，它的采样层注册时机
 * 晚于仍在栈顶的二级页，按登记顺序就会压到二级页头上。此后二级页的玻璃弹窗会采到被视差
 * 挪到屏幕外的下层页面图层，右侧采出边界外变成一条透明带。这里读取 NavDisplay 给每个
 * entry 的 relativeDepth（0 = 当前置顶页，>0 为被盖住的页，<0 为入场/离场中的页），只在
 * 页面进入屏幕中央（d <= 0.5）时登记，被盖住的页面无论何时重新组合都不会占用栈顶。
 */
@Composable
internal fun registerGlassBackdrop(backdrop: Backdrop?, enabled: Boolean = true) {
    if (backdrop == null) return
    val isTopEntry = isTopNavEntry()
    val active = enabled && isTopEntry
    val holder = LocalGlassBackdropHolder.current
    DisposableEffect(holder, backdrop, active) {
        if (active) {
            holder.register(backdrop)
            onDispose { holder.unregister(backdrop) }
        } else {
            onDispose {}
        }
    }
}

/**
 * 当前 entry 是否位于导航栈最上层（或正处于成为最上层的途中）。
 *
 * 不在 NavDisplay 里的环境（预览等）[LocalNavBackdropGate] 为 false，恒返回 true。
 * relativeDepth 是随转场逐帧更新的快照状态，用 derivedStateOf 收敛成布尔值，只在跨过 0.5 时触发重组。
 */
@Composable
internal fun isTopNavEntry(): Boolean {
    if (!LocalNavBackdropGate.current) return true
    val navScope = LocalNavTransitionScope.current
    val top by remember(navScope) {
        derivedStateOf { navScope.relativeDepth <= 0.5f }
    }
    return top
}

/**
 * 主页 pager 当前可见 tab 的整页录制层。
 *
 * Miuix 主页（首页/超级用户/模块/设置）各自会录一整层全屏内容（页面顶栏、FAB 的玻璃都采样它）。
 * 底栏在 Scaffold 的独立槽位，不在页面录制子树里：如果 pager 外层再录一层给底栏采样，同一屏
 * 内容每帧就会被离屏渲染两遍。这里让页面把已经录好的层登记给 pager 宿主、底栏直接采样它，
 * 全屏只录一层；底栏也不在页面录制子树内，不会出现「控件采样包含自己的层」的自采样递归。
 *
 * 只在 MainActivity 的 pager 子树内通过 [LocalMainPagerBackdropHolder] 提供，其他页面为 null。
 */
class MainPagerBackdropHolder {
    private val registered = mutableStateListOf<LayerBackdrop>()

    /** 当前可见 tab 的整页录制层；没有页面登记时为 null。 */
    val backdrop: LayerBackdrop?
        get() = registered.lastOrNull()

    internal fun register(backdrop: LayerBackdrop) {
        registered.remove(backdrop)
        registered.add(backdrop)
    }

    internal fun unregister(backdrop: LayerBackdrop) {
        registered.remove(backdrop)
    }
}

val LocalMainPagerBackdropHolder = staticCompositionLocalOf<MainPagerBackdropHolder?> { null }