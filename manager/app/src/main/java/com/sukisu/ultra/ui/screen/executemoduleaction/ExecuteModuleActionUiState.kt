package com.sukisu.ultra.ui.screen.executemoduleaction

import androidx.compose.runtime.Immutable

@Immutable
data class ExecuteModuleActionUiState(
    val text: String,
    val isComplete: Boolean = false,
    
    val title: String? = null,
    
    val resultNotice: ActionResultNotice? = null,
)

enum class ActionResultKind { SUCCESS, NOT_APPLICABLE, FAILURE }

@Immutable
data class ActionResultNotice(val kind: ActionResultKind, val text: String)

@Immutable
data class ExecuteModuleActionScreenActions(
    val onBack: () -> Unit,
    val onSaveLog: () -> Unit,
    val onClose: () -> Unit = {},
    /** 运行中可点的「取消」入口；null 表示不展示取消按钮（已结束或无需取消）。 */
    val onCancel: (() -> Unit)? = null,
)
