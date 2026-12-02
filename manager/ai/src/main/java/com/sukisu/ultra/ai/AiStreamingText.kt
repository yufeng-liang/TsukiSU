package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * 流式内容的一次「逐字显示」结果。
 *
 * [text] 是当前应该交给 Markdown 渲染的可见文本，[streaming] 表示这次渲染是否仍处于
 * 未完成状态（还在追新增字符，或者模型仍在输出）。
 */
internal data class AiStreamingDisplay(
    val text: String,
    val streaming: Boolean,
)

/**
 * 把模型返回的大块增量平滑成逐字显示。
 *
 * 模型/网络经常每几百毫秒才吐一大段文本，直接整段塞进 Markdown 会看到「一坨字突然出现」。
 * 这里只在显示层保留一个可见长度，按固定节奏向目标长度推进；消息本身的 content 始终是完整
 * 文本，复制、保存、重新渲染都不受影响。
 *
 * 自适应速度：新增较少时一个刷新周期内追上，新增较多时最多用约 500ms 追平，既能填满
 * 500ms 左右的大块间隔，也不会让长段落拖太久。内容被替换（切换会话、重新生成）时直接
 * 对齐，避免从旧位置乱跳。
 */
@Composable
internal fun rememberAiStreamingDisplay(content: String, streaming: Boolean): AiStreamingDisplay {
    // 流式消息第一次进入组合时可能已经带了一大段内容（例如思考结束后的第一段正文），
    // 此时也要从 0 开始显示；非流式历史消息则直接完整显示，避免重播。
    var visibleLength by remember { mutableIntStateOf(if (streaming) 0 else content.length) }
    var previousContent by remember { mutableStateOf(content) }

    LaunchedEffect(content, streaming) {
        val target = content.length
        val appended = content.startsWith(previousContent) && target >= visibleLength
        previousContent = content

        // 切消息、重新生成、内容被删短：直接显示完整内容，不做插值。
        if (!appended) {
            visibleLength = target
            return@LaunchedEffect
        }
        if (!streaming) {
            // 已经生成完，但显示层可能还差最后几个字：仍按短动画追平，避免结尾突然跳一下。
            // 这里不直接 snap，交给下面的循环；目标长度不会再增长。
        }
        if (visibleLength >= target) return@LaunchedEffect

        val start = visibleLength
        val added = target - start
        // 约 90 字/秒；新增很多时最多 520ms 追平，新增很少时至少 80ms 保持节奏。
        val durationMs = (added * 1000f / 90f).coerceIn(80f, 520f)
        val startNanos = withFrameNanos { it }
        var lastEmitNanos = startNanos
        while (visibleLength < target) {
            val now = withFrameNanos { it }
            val progress = ((now - startNanos) / 1_000_000f / durationMs).coerceIn(0f, 1f)
            val next = (start + (added * progress).toInt()).coerceAtMost(target)
            // 30fps 左右刷新即可，避免每个屏幕帧都触发一次 Markdown 重排。
            if (next > visibleLength && (now - lastEmitNanos >= 32_000_000L || next >= target)) {
                visibleLength = next
                lastEmitNanos = now
            }
        }
    }

    val visible = if (visibleLength >= content.length) content else content.substring(0, visibleLength)
    return AiStreamingDisplay(
        text = visible,
        streaming = streaming || visibleLength < content.length,
    )
}
