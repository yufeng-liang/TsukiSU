package com.sukisu.ultra.ui.screen.install

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.sukisu.ultra.getKernelVersion
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.util.getCurrentKmi
import com.sukisu.ultra.ui.util.getSlotSuffix
import com.sukisu.ultra.ui.util.isAbDevice

/** 安装说明页用到的本机探测结果，用于顶部生成本机推荐提示。 */
@Immutable
internal data class InstallGuideInfo(
    val isGki: Boolean,
    val isAb: Boolean,
    val kmi: String,
    val slot: String,
)

/** 安装说明页：解释各安装方式与术语，按当前皮肤分发到 Miuix / Material 两套实现。 */
@Composable
fun InstallGuideScreen(onBack: () -> Unit) {
    // 探测完成前保持 null，避免先误显示「非 GKI」提示再跳变
    val info by produceState<InstallGuideInfo?>(initialValue = null) {
        val gki = runCatching { getKernelVersion().isGKI() }.getOrDefault(false)
        val ab = runCatching { isAbDevice() }.getOrDefault(false)
        val kmi = runCatching { getCurrentKmi() }.getOrDefault("")
        val slot = runCatching { getSlotSuffix(false) }.getOrDefault("")
        value = InstallGuideInfo(gki, ab, kmi, slot)
    }
    when (LocalUiMode.current) {
        UiMode.Miuix -> InstallGuideMiuix(info = info, onBack = onBack)
        UiMode.Material -> InstallGuideMaterial(info = info, onBack = onBack)
    }
}
