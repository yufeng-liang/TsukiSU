package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.sukisu.ultra.ui.component.miuix.isTopNavEntry
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * ai 页面自己创建的玻璃采样源登记表。
 *
 * 聊天页与助手设置页各自 rememberLayerBackdrop；页面会留在导航栈里保持组合，
 * 用单个变量会被「后进入的页面」覆盖、离开时又把前一个页面的采样源清空。
 * 这里按登记顺序保存，后登记的页面优先；页面销毁时只移除自己那一项。
 */
object AiPageBackdropRegistry {
    private val entries = mutableStateListOf<Pair<Any, Backdrop>>()

    /** 当前可用的采样源；没有 ai 页面登记时为 null。 */
    val current: Backdrop?
        get() = entries.lastOrNull()?.second

    internal fun add(token: Any, backdrop: Backdrop) {
        entries.removeAll { it.first === token }
        entries.add(token to backdrop)
    }

    internal fun remove(token: Any) {
        entries.removeAll { it.first === token }
    }
}

/** app 注入的兜底读取器：ai 页面没登记时，用 app 当前页登记的采样源。 */
val LocalAiHostBackdrop = staticCompositionLocalOf<() -> Backdrop?> { { null } }

/** 当前 ai 页面是否具备玻璃渲染能力：总模糊开关打开且设备支持 RenderEffect / RuntimeShader。 */
@Composable
internal fun isAiGlassEffectAvailable(): Boolean =
    LocalAiEnableBlur.current &&
        isRenderEffectSupported() &&
        isRuntimeShaderSupported()

/**
 * 在 ai 页面里登记自己的采样源；backdrop 为 null（不支持模糊）时什么都不做。
 * 和 app 页面一样只让导航栈最上层的页面登记：被盖住但仍留在组合里的页面重新组合时，
 * 不能因为登记得晚就压到栈顶页的采样源上面。
 */
@Composable
fun AiPageBackdropRegistration(backdrop: Backdrop?) {
    val token = remember(backdrop) { Any() }
    val active = backdrop != null && isTopNavEntry()
    DisposableEffect(token, backdrop, active) {
        if (active) AiPageBackdropRegistry.add(token, backdrop!!)
        onDispose { AiPageBackdropRegistry.remove(token) }
    }
}
