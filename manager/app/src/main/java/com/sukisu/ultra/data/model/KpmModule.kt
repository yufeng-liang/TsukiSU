package com.sukisu.ultra.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class KpmModule(
    val id: String,
    val name: String = id,
    val version: String = "",
    val author: String = "",
    val description: String = "",
    val args: String = "",
    val enabled: Boolean = true,
    val installed: Boolean = true,
    val loaded: Boolean = false,
    val hasAction: Boolean = false,
    val bootStage: String = "post-fs-data",
    val hasConfig: Boolean = false,
    val configSize: Long = 0,
    val order: Int = 100,
)

@Immutable
data class KpmOverview(
    val configSupported: Boolean = false,
    val host: String = "unknown",
    val modules: List<KpmModule> = emptyList(),
    // 是否降级到旧的文本接口：true 表示结构化 JSON 接口不可用，界面需要提示用户
    val degraded: Boolean = false,
)

@Immutable
data class KpmConfig(
    val exists: Boolean = false,
    val size: Long = 0,
    val content: String = "",
)