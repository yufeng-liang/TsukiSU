package com.sukisu.ultra.ui.screen.help

import com.sukisu.ultra.ui.navigation3.Route

/**
 * 帮助条目 `route:<RouteName>` 的白名单解析器。
 *
 * 只开放不需要运行时参数的页面（或参数全部有默认值的路由），避免帮助页拼出无效 Route。
 * 新增可直达页面时在这里补一行，并在 AppHelpCoverageTest 中校验 route 名真实存在。
 */
fun resolveHelpRoute(name: String): Route? = when (name) {
    "ProxySettings" -> Route.ProxySettings
    "About" -> Route.About
    "Sulog" -> Route.Sulog
    "ColorPalette" -> Route.ColorPalette()
    "AppearanceOverlay" -> Route.AppearanceOverlay
    "CustomTexts" -> Route.CustomTexts
    "ThemeStore" -> Route.ThemeStore()
    "ThemeStoreAdaptiveUpload" -> Route.ThemeStoreAdaptiveUpload
    "ThemeStoreCurrentUpload" -> Route.ThemeStoreCurrentUpload
    "ThemeStoreSources" -> Route.ThemeStoreSources
    "ThemeAccount" -> Route.ThemeAccount()
    "AdaptiveThemeBuilder" -> Route.AdaptiveThemeBuilder
    "AppIcon" -> Route.AppIcon
    "DynamicWallpaper" -> Route.DynamicWallpaper()
    "AppProfileTemplate" -> Route.AppProfileTemplate
    "Install" -> Route.Install()
    "InstallGuide" -> Route.InstallGuide
    "ModuleRepo" -> Route.ModuleRepo()
    "Kpm" -> Route.Kpm
    "SuSFS" -> Route.SuSFS()
    "Tool" -> Route.Tool
    "Backup" -> Route.Backup
    "ModuleUpload" -> Route.ModuleUpload
    "ModuleUploadHistory" -> Route.ModuleUploadHistory
    "UmountManager" -> Route.UmountManager
    "KernelModules" -> Route.KernelModules
    "DynamicManagers" -> Route.DynamicManagers
    "PackageRename" -> Route.PackageRename
    "Extensions" -> Route.Extensions
    "CpuSpoof" -> Route.CpuSpoof
    "VersionSpoof" -> Route.VersionSpoof
    "AiSettings" -> Route.AiSettings
    "ModuleSettings" -> Route.ModuleSettings
    "RootSecurity" -> Route.RootSecurity
    "Maintenance" -> Route.Maintenance
    "FastbootRescue" -> Route.FastbootRescue
    "SafeModeRescue" -> Route.SafeModeRescue
    "AppHelp" -> Route.AppHelp()
    "SettingsSearch" -> Route.SettingsSearch
    else -> null
}