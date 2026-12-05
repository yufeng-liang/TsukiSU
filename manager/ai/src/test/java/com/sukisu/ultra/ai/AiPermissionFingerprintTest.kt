package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 授权指纹的回归测试。
 *
 * 这里盯的是「新增一个权限开关时忘了加进指纹」这件事：漏一个不会编译失败，
 * 只会让「关掉这个开关后旧授权仍然生效」的漏洞悄悄上线，真机上极难复现。
 */
class AiPermissionFingerprintTest {

    private fun fingerprint(block: AiConfig.() -> AiConfig): String =
        AiPermissionFingerprint.of(AiConfig().block())

    @Test
    fun sameConfigGivesSameFingerprint() {
        assertEquals(AiPermissionFingerprint.of(AiConfig()), AiPermissionFingerprint.of(AiConfig()))
    }

    @Test
    fun moduleFlashSwitchChangesFingerprint() {
        // 刷入开关漏进指纹，就等于「关掉刷入权限后，等待中的刷入审批仍然放行」。
        assertNotEquals(fingerprint { this }, fingerprint { copy(allowModuleFlash = true) })
    }

    @Test
    fun everyScopeToggleChangesFingerprint() {
        // 逐个翻转，任何一个不进指纹都会让这条断言变红，新增开关时自动被逼着补上。
        // 逐个取反（而不是一律置 true）：好几个开关默认就是开的，置 true 等于没变。
        val toggles: List<Pair<String, AiConfig.() -> AiConfig>> = listOf(
            "allowRootAccess" to { copy(allowRootAccess = !allowRootAccess) },
            "allowSuperuserAccess" to { copy(allowSuperuserAccess = !allowSuperuserAccess) },
            "allowSuperuserRootControl" to { copy(allowSuperuserRootControl = !allowSuperuserRootControl) },
            "allowSuperuserTemporaryRoot" to { copy(allowSuperuserTemporaryRoot = !allowSuperuserTemporaryRoot) },
            "allowSuperuserSwitch" to { copy(allowSuperuserSwitch = !allowSuperuserSwitch) },
            "allowModuleAccess" to { copy(allowModuleAccess = !allowModuleAccess) },
            "allowModuleInstall" to { copy(allowModuleInstall = !allowModuleInstall) },
            "allowModuleFlash" to { copy(allowModuleFlash = !allowModuleFlash) },
            "allowModuleOps" to { copy(allowModuleOps = !allowModuleOps) },
            "allowBackupWrite" to { copy(allowBackupWrite = !allowBackupWrite) },
            "allowExtensionAccess" to { copy(allowExtensionAccess = !allowExtensionAccess) },
            "allowWebAccess" to { copy(allowWebAccess = !allowWebAccess) },
            "allowThemeRead" to { copy(allowThemeRead = !allowThemeRead) },
            "allowThemeWrite" to { copy(allowThemeWrite = !allowThemeWrite) },
            "allowThemeStoreRead" to { copy(allowThemeStoreRead = !allowThemeStoreRead) },
            "allowThemeStoreWrite" to { copy(allowThemeStoreWrite = !allowThemeStoreWrite) },
            "allowExtensionWrite" to { copy(allowExtensionWrite = !allowExtensionWrite) },
            "allowProxyWrite" to { copy(allowProxyWrite = !allowProxyWrite) },
            "allowSettingsWrite" to { copy(allowSettingsWrite = !allowSettingsWrite) },
            "allowMaintenanceWrite" to { copy(allowMaintenanceWrite = !allowMaintenanceWrite) },
            "allowPackageRename" to { copy(allowPackageRename = !allowPackageRename) },
            // 下面四个不是「能力开关」而是运行时总闸：它们同样会让等待中的审批失去意义。
            "enabled" to { copy(enabled = !enabled) },
            "toolCalling" to { copy(toolCalling = !toolCalling) },
            "requireConfirmation" to { copy(requireConfirmation = !requireConfirmation) },
            "allowCodeExecution" to { copy(allowCodeExecution = !allowCodeExecution) },
        )
        val base = AiPermissionFingerprint.of(AiConfig())
        val missing = toggles.filter { (_, toggle) -> AiPermissionFingerprint.of(AiConfig().toggle()) == base }
            .map { it.first }
        assertEquals("这些开关没进授权指纹", emptyList<String>(), missing)
    }

    @Test
    fun nonPermissionFieldsDoNotChangeFingerprint() {
        // 换模型、改温度、开关流式输出都不该作废已点过的「允许」。
        val base = AiPermissionFingerprint.of(AiConfig())
        val changed = AiPermissionFingerprint.of(
            AiConfig(model = "other", temperature = 0.1f, streaming = !AiConfig().streaming),
        )
        assertEquals(base, changed)
    }

    @Test
    fun themeFeatureOrderDoesNotMatter() {
        // 功能集合是 Set：同一组功能换顺序不该被当成权限变了。
        val one = AiPermissionFingerprint.of(AiConfig(themeWriteFeatures = setOf("a", "b")))
        val two = AiPermissionFingerprint.of(AiConfig(themeWriteFeatures = setOf("b", "a")))
        assertEquals(one, two)
        assertTrue(one.contains("a"))
    }
}
