package com.sukisu.ultra.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * 和 `androidx.compose.animation.AnimatedVisibility` 用法完全一致，但**首次组合时如果
 * `visible == true`，直接按最终状态布局，不播放一遍入场动画**。
 *
 * 为什么需要它：`AnimatedVisibility(visible = true)` 在第一次进入组合时会被 Compose 当成
 * 「从隐藏变为显示」，于是首帧从 0 尺寸（或透明）展开。页面本身已经在做转场动画，这一层
 * 额外的展开动画会让首帧重新测量整块内容，并让随后十几帧都在反复 measure/layout，表现为
 * 进入二级页时偶尔掉一帧（实测：Material 主题设置页 push 首帧 47–80ms，来源就是一处
 * `AnimatedVisibility(visible = true, enter = expandVertically())`）。
 *
 * 做法与 ColorPaletteScreenMiuix 的 SectionReveal 相同：把初始状态直接建为 `visible`，
 * 让 currentState 与 targetState 一致，首帧就是最终尺寸；之后 `visible` 真正发生变化时，
 * 才由 LaunchedEffect 更新 targetState 并照常播放进入/退出动画。
 *
 * 对于首次组合时 `visible == false` 的调用点（弹窗、搜索框、错误提示等），行为和原生
 * AnimatedVisibility 完全一致：首次不播动画，之后变 true 时正常播放入场。
 */
@Composable
fun RevealAnimatedVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    // 默认转场与 ColumnScope.AnimatedVisibility 相同（原地纵向展开/收起 + 淡入淡出）：
    // 原来省略 enter/exit 的调用点都写在 Column/列表项里，走的是这组默认值。
    enter: EnterTransition = fadeIn() + expandVertically(),
    exit: ExitTransition = fadeOut() + shrinkVertically(),
    label: String = "RevealAnimatedVisibility",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(visible) }
    LaunchedEffect(visible) { state.targetState = visible }
    // 收起动画播完（或首帧就不可见）后不再向父布局发射任何节点。
    // AnimatedVisibility 即使内容为空也会留下一个 0 高度的布局节点，放在
    // Column(verticalArrangement = Arrangement.spacedBy(...)) 里时父布局仍会为它
    // 保留一份间距：展开区收完后底部残留一截空白，看起来像没完全收起。
    // 这里在彻底隐藏后直接不发射节点，父 Column 就不再把这份间距算进去。
    if (!visible && !state.currentState && state.isIdle) return
    AnimatedVisibility(
        visibleState = state,
        modifier = modifier,
        enter = enter,
        exit = exit,
        label = label,
        content = content,
    )
}