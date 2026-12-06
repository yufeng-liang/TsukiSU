package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.layout.DialogMotion

/**
 * ai 普通弹窗的玻璃表面：只有「悬浮玻璃」档且当前页有采样源时才启用；
 * 其余档位返回 null，OverlayDialog 回到原来的不透明底。
 *
 * 采样源优先用 ai 页面自己登记的（聊天页/助手设置页），
 * 没有时回落到 app 注入的当前页采样源（例如首页的助手入口卡弹出的对话框）。
 */
@Composable
fun aiGlassDialogSurface() =
    if (LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass && isAiGlassEffectAvailable()) {
        (AiPageBackdropRegistry.current ?: LocalAiHostBackdrop.current())?.let {
            glassDialogSurface(backdrop = it)
        }
    } else {
        null
    }

/** AI 玻璃弹窗的官方动效：只有玻璃表面真正启用时才用 [DialogMotion.Glass]。 */
@Composable
fun aiGlassDialogMotion(): DialogMotion =
    if (aiGlassDialogSurface() != null) DialogMotion.Glass else DialogMotion.Default
