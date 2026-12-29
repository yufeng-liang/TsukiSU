package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.component.bottombar.LocalRailCenterObstructionStart
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * 页面图层采样器：玻璃档下由 BlurredBar 提供。
 *
 * 官方 GlassTopAppBar 需要自己拿到页面的 backdrop 才能实时采样滚动中的内容；为 null 时
 * （模糊被关掉或设备不支持 RenderEffect）官方会退回实心底，不会出现透明穿帮。
 */
val LocalGlassBarBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 玻璃档顶栏：画法、折叠动画、按钮材质与动效全部交给官方 GlassTopAppBar，
 * 槽位里的图标按钮通过 [TopBarIconButton] 使用官方 GlassIconButton。
 */
@Composable
fun GlassMiuixTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    largeTitle: String = title,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    bottomContent: @Composable () -> Unit = {},
    expandable: Boolean = true,
    showAlternateButtons: Boolean? = null,
    alternateNavigationIcon: (@Composable () -> Unit)? = null,
    alternateActions: (@Composable RowScope.() -> Unit)? = null,
) {
    CompositionLocalProvider(LocalInGlassTopBar provides true) {
        GlassTopAppBar(
            title = title,
            modifier = modifier,
            expandable = expandable,
            progressiveBlur = true,
            backdrop = LocalGlassBarBackdrop.current,
            // 宽屏折叠侧栏的胶囊会压住页面左缘：把它的末端交给顶栏，居中标题据此收窄避让。
            centerObstructionStart = LocalRailCenterObstructionStart.current(),
            largeTitle = largeTitle,
            subtitle = subtitle,
            scrollBehavior = scrollBehavior,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            navigationIcon = navigationIcon,
            // 官方 demo 的玻璃顶栏操作按钮是并排的独立 44dp 玻璃圆钮，间距 8dp。
            actions = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            },
            showAlternateButtons = showAlternateButtons,
            alternateNavigationIcon = alternateNavigationIcon,
            alternateActions = alternateActions?.let { alternate ->
                {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        alternate()
                    }
                }
            },
            bottomContent = bottomContent,
        )
    }
}

/**
 * 玻璃顶栏是否走官方实现。
 *
 * 官方 GlassTopAppBar 自带「渐进式」玻璃带（贴边模糊、向内过渡到清晰）。用户关掉
 * 「模糊」总开关、「渐进式背景模糊」或设备没有 RuntimeShader 时，这里让页面退回原本的
 * 悬浮栏，由 BlurredBar 接着按开关画均匀磨砂或实底，保证两个开关都被遵守。
 */
@Composable
internal fun progressiveGlassTopBarEnabled(): Boolean =
    LocalTopBarStyle.current.isGlass &&
        LocalEnableBlur.current &&
        LocalEnableProgressiveBlur.current &&
        isRuntimeShaderSupported()