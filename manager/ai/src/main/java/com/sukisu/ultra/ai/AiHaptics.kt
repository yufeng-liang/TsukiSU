package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** AI 页面统一触感入口，语义与其它页面保持一致：普通点击 VirtualKey，选择/按压 TextHandleMove，长按 LongPress。 */
internal class AiHaptics(private val feedback: HapticFeedback) {
    fun tap() {
        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
    }

    fun select() {
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun longPress() {
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
internal fun rememberAiHaptics(): AiHaptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { AiHaptics(feedback) }
}
