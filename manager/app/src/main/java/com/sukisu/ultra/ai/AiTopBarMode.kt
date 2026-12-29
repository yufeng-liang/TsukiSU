package com.sukisu.ultra.ai

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * 应用顶栏风格的 ai 模块镜像，由 app 从 LocalTopBarStyle 注入。
 *
 * ai 是独立模块、读不到 app 的 TopBarStyle，所以用这份等价枚举做分发；
 * 默认标准档，未注入时保持 miuix 原有顶栏。
 */
enum class AiTopBarMode { Standard, Floating, FloatingGlass }

val LocalAiTopBarMode = staticCompositionLocalOf { AiTopBarMode.Standard }

/**
 * app 注入的「悬浮」档顶栏实现。
 *
 * 悬浮档那套胶囊栏（FloatingTopBarPill + 模糊带）住在 app 模块，ai 不能反向依赖 app，
 * 所以把「怎么画」作为组合局部传进来：标题、页面图层采样器、滚动状态、导航图标槽、动作槽，
 * app 那边直接用现成的 TopAppBar + BlurredBar 渲染，ai 里不再抄一份。
 */
typealias AiFloatingTopBar = @Composable (
    title: String,
    backdrop: LayerBackdrop?,
    scrollBehavior: ScrollBehavior?,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) -> Unit

val LocalAiFloatingTopBar = staticCompositionLocalOf<AiFloatingTopBar?> { null }

/**
 * app 注入的胶囊底（悬浮档顶栏控件共用）。
 *
 * ai 的聊天页顶栏是自绘的，只需要把按钮包进 app 那种悬浮胶囊，不需要整条顶栏；
 * 实现仍由 app 提供，保证与其它页面的悬浮按钮同一套描边与高光。
 */
/**
 * app 注入的「悬浮」档顶栏背景（不含标题）。
 *
 * 聊天页顶栏要复刻 e393dfa 的固定标题 Row，标题不能交给 app 的 TopAppBar 渲染；
 * 这里只借用 app 的 BlurredBar 画出与悬浮档一致的整条模糊带。
 */
typealias AiFloatingBarBackground = @Composable (backdrop: LayerBackdrop?) -> Unit

val LocalAiFloatingBarBackground = staticCompositionLocalOf<AiFloatingBarBackground?> { null }

typealias AiFloatingPill = @Composable (
    visibility: (() -> Float)?,
    content: @Composable () -> Unit,
) -> Unit

val LocalAiFloatingPill = staticCompositionLocalOf<AiFloatingPill?> { null }

/**
 * ai 模块镜像的「渐进式背景模糊」开关，由 app 从 LocalEnableProgressiveBlur 注入。
 *
 * 官方玻璃顶栏的模糊带本身是渐进式的；这个开关关闭时 ai 侧不再画渐进带，
 * 让用户设置里的开关在助手页面同样生效。
 */
val LocalAiProgressiveBlur = staticCompositionLocalOf { false }

/**
 * ai 模块镜像的「模糊」总开关，由 app 从 LocalEnableBlur 注入。
 *
 * 渐进模糊只是风格；总开关关闭时，助手页的顶栏、底栏与弹窗都不再模糊。
 */
val LocalAiEnableBlur = staticCompositionLocalOf { false }

/**
 * ai 模块镜像的「顶栏按钮背景随滚动淡入」开关，由 app 从 LocalTopBarPillFade 注入。
 *
 * 打开时按钮玻璃底板在页面未滚动时隐藏，随大标题折叠逐渐显现；图标本身始终可见。
 */
val LocalAiTopBarPillFade = staticCompositionLocalOf { true }