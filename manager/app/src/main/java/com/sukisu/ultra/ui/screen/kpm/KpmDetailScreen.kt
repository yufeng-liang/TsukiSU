package com.sukisu.ultra.ui.screen.kpm

import androidx.compose.runtime.Composable
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode

@Composable
fun KpmDetailScreen(moduleId: String, onBack: () -> Unit) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> KpmDetailMiuix(moduleId, onBack)
        UiMode.Material -> KpmDetailMaterial(moduleId, onBack)
    }
}