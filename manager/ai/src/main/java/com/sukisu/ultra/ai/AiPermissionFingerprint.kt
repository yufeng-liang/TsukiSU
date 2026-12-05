package com.sukisu.ultra.ai

/**
 * 与授权有关的配置指纹。
 *
 * 审批等待期间只要这些开关没变，这次授权就继续有效。这里刻意不用「设置变过就加一」的计数器：
 * 用户点「选择文件」会跳到系统文件选择器，回来时 Activity 恢复会触发配置重读，
 * 计数器一加就把刚点的「允许」作废了，表现为「选完文件点允许却显示用户拒绝」。
 *
 * 抽成独立对象是为了可测：漏掉一个开关（比如 allowModuleFlash）不会编译失败，
 * 只会让「关掉这个开关后旧授权仍然生效」这种漏洞悄悄上线。
 */
internal object AiPermissionFingerprint {

    fun of(config: AiConfig): String = buildString {
        append(config.enabled).append('|')
        append(config.toolCalling).append('|')
        append(config.requireConfirmation).append('|')
        append(config.allowCodeExecution).append('|')
        append(config.allowRootAccess).append('|')
        append(config.allowSuperuserAccess).append('|')
        append(config.allowModuleAccess).append('|')
        append(config.allowExtensionAccess).append('|')
        append(config.allowWebAccess).append('|')
        append(config.allowThemeRead).append('|')
        append(config.allowThemeWrite).append('|')
        append(config.themeWriteFeatures.sorted()).append('|')
        append(config.allowExtensionWrite).append('|')
        append(config.extensionWriteFeatures.sorted()).append('|')
        append(config.allowSuperuserRootControl).append('|')
        append(config.allowSuperuserTemporaryRoot).append('|')
        append(config.allowSuperuserSwitch).append('|')
        append(config.allowModuleInstall).append('|')
        append(config.allowBackupWrite).append('|')
        append(config.allowThemeStoreRead).append('|')
        append(config.allowThemeStoreWrite).append('|')
        append(config.allowProxyWrite).append('|')
        append(config.allowModuleOps).append('|')
        append(config.allowSettingsWrite).append('|')
        append(config.allowMaintenanceWrite).append('|')
        append(config.allowPackageRename).append('|')
        append(config.allowModuleFlash)
    }
}
