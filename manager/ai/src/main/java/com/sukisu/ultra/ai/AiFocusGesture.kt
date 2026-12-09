package com.sukisu.ultra.ai

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 在 Initial 阶段旁路观察按下事件，不消费事件本身。
 * 用于点击消息列表等非输入区域时回收输入框焦点，避免和子级点击/滚动抢手势。
 */
internal fun Modifier.clearFocusOnPress(focusManager: FocusManager): Modifier = pointerInput(focusManager) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press) {
                focusManager.clearFocus()
            }
        }
    }
}
