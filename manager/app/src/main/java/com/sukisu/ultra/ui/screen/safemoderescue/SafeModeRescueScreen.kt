package com.sukisu.ultra.ui.screen.safemoderescue

import androidx.compose.runtime.Composable
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode

/** 安全模式（救砖）说明页：按当前皮肤分发到 Material / Miuix 两套实现。 */
@Composable
fun SafeModeRescueScreen(onBack: () -> Unit) {
    when (LocalUiMode.current) {
        UiMode.Material -> SafeModeRescueMaterial(onBack = onBack)
        UiMode.Miuix -> SafeModeRescueMiuix(onBack = onBack)
    }
}
