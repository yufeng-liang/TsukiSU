package com.sukisu.ultra.ui.screen.fastbootrescue

import androidx.compose.runtime.Composable
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode

/** fastbootd 救援说明页：按当前皮肤分发到 Material / Miuix 两套实现。 */
@Composable
fun FastbootRescueScreen(onBack: () -> Unit) {
    when (LocalUiMode.current) {
        UiMode.Material -> FastbootRescueMaterial(onBack = onBack)
        UiMode.Miuix -> FastbootRescueMiuix(onBack = onBack)
    }
}