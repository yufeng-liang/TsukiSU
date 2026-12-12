package com.sukisu.ultra.ui.util

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastRoundToInt
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition

/**
 * 与 [top.yukonga.miuix.kmp.nav.transition.NavTransitions.MiuixDefault] 逐像素一致的转场，
 * 唯一的差别是把 opaqueDepth 从 1f 抬到 1.02f。
 *
 * MiuixDefault 里被盖住的那页在稳态时 d 正好等于 1.0，卡在 NavDisplayLayout.isVisibleAt
 * 的包含边界（d <= opaqueDepth）上；弹簧过冲或浮点误差一旦让它落到 1.0 之上，整页就会被
 * 判定为不可见并 dispose，返回时再从零组合一次。实测主题设置页首帧 measure 70ms，pop 回来
 * 要重付一遍，就是那一卡。
 *
 * 抬到 1.02 只是把这一页留在组合里，d -> 视觉的映射没有任何改动，观感与 demo 相同。
 */
val MiuixDefaultKeepCovered = navGraphicsTransition(opaqueDepth = 1.02f) { scope ->
    val width = scope.layoutSize.width.toFloat()
    val d = scope.relativeDepth
    val rtl = scope.layoutDirection == LayoutDirection.Rtl
    if (d <= 0f) {
        // 入场：整宽从尾部滑入，按设备像素取整，避免圆角裁切的前缘在小数偏移下闪一条细线。
        translationX =
            ((if (rtl) -1f else 1f) * (-d).coerceIn(0f, 1f) * width).fastRoundToInt().toFloat()
    } else {
        // 被盖住：向起始边视差四分之一宽，配 10% 的透明度衰减（与 MiuixDefault 完全一致）。
        val progress = d.coerceIn(0f, 1f)
        translationX = (if (rtl) 1f else -1f) * progress * width * 0.25f
        alpha = 1f - 0.1f * progress
    }
}
