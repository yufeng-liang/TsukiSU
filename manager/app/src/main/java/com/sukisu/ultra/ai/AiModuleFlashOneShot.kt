package com.sukisu.ultra.ai

/** 模块刷入卡片 → 全屏刷入弹窗的一镜到底配对 key；同一个刷入任务 id 在卡片和弹窗两侧一致。 */
internal fun moduleFlashOneShotKey(flashId: String?): String? =
    flashId?.takeIf { it.isNotBlank() }?.let { "ai-module-flash:$it" }