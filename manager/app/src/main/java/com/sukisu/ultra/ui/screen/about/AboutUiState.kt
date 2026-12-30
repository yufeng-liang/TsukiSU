package com.sukisu.ultra.ui.screen.about

import androidx.compose.runtime.Immutable
import com.sukisu.ultra.ui.util.BuiltinAppIcon

@Immutable
data class AboutUiState(
    val title: String,
    val appName: String,
    val versionName: String,
    val buildTime: String,
    val icon: BuiltinAppIcon,
    val links: List<LinkInfo>,
    val checkUpdate: Boolean = true,
    val checkPrereleaseUpdate: Boolean = false,
    /** 连续点按关于页 Logo 三次解锁后为 true，才显示预发布检测开关。 */
    val showPrereleaseOption: Boolean = false,
    val checkModuleUpdate: Boolean = true,
    val autoDeleteUpdateApk: Boolean = true,
)

@Immutable
data class AboutScreenActions(
    val onBack: () -> Unit,
    val onOpenLink: (String) -> Unit,
    val onSetCheckUpdate: (Boolean) -> Unit = {},
    val onSetCheckPrereleaseUpdate: (Boolean) -> Unit = {},
    val onUnlockPrereleaseCheck: () -> Unit = {},
    val onSetCheckModuleUpdate: (Boolean) -> Unit = {},
    val onSetAutoDeleteUpdateApk: (Boolean) -> Unit = {},
)
