package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * openPage 三个参数化早分支（app_profile / module_repo_detail / module_column /
 * column_wizard）的门控回归：早分支返回导航目标前，必须复用目录条目工厂算出的
 * supported（含能力位与设备前置）做同一道门控。
 *
 * 纯 JVM：走 [AiFeatureCatalog.testEntry] 注入合成环境与配置，不探测设备、不读偏好。
 */
class AiFeatureCatalogOpenPageGateTest {

    private fun availability(
        isManager: Boolean = true,
        rootAvailable: Boolean = true,
        networkAvailable: Boolean = true,
    ) = AiFeatureAvailability(
        isManager = isManager,
        rootAvailable = rootAvailable,
        isPreviewMode = rootAvailable && !isManager,
        lkmMode = true,
        safeMode = false,
        lateLoadMode = false,
        networkAvailable = networkAvailable,
        kpmAvailable = true,
        susfsAvailable = true,
    )

    private fun allEnabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, true) }

    private fun allDisabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, false) }

    /** 三个早分支对应的目录条目 id。 */
    private val earlyBranchIds = listOf(
        "app_profile", "module_repo_detail", "module_column", "column_wizard",
    )

    @Test
    fun supportedWhenDeviceReadyAndAllCapabilitiesEnabled() {
        val config = allEnabled()
        earlyBranchIds.forEach { id ->
            val entry = AiFeatureCatalog.testEntry(availability(), id, config)
            assertNotNull("catalog entry missing for $id", entry)
            assertTrue("$id should be supported on a ready device", entry!!.supported)
        }
    }

    @Test
    fun disabledCapabilityBlocksTheEarlyBranches() {
        val config = allDisabled()

        val appProfile = AiFeatureCatalog.testEntry(availability(), "app_profile", config)
        assertNotNull(appProfile)
        assertFalse("app_profile must be blocked when SUPERUSER_ROOT is off", appProfile!!.supported)
        assertTrue(
            "降级文案要点名 allowSuperuserRootControl",
            (appProfile.reason + appProfile.solution).contains("allowSuperuserRootControl"),
        )

        listOf("module_repo_detail", "module_column").forEach { id ->
            val entry = AiFeatureCatalog.testEntry(availability(), id, config)
            assertNotNull(entry)
            assertFalse("$id must be blocked when MODULE_DATA is off", entry!!.supported)
            assertTrue(
                "降级文案要点名 allowModuleAccess",
                (entry.reason + entry.solution).contains("allowModuleAccess"),
            )
        }

        // column_wizard 未挂能力位，只受设备/网络前置约束，能力全关不应在这里被拦。
        val wizard = AiFeatureCatalog.testEntry(availability(), "column_wizard", config)
        assertNotNull(wizard)
        assertTrue("column_wizard has no capability gate", wizard!!.supported)
    }

    @Test
    fun networkDownBlocksNetworkDependentPages() {
        val config = allEnabled()
        val offline = availability(networkAvailable = false)

        listOf("module_repo_detail", "module_column", "column_wizard").forEach { id ->
            val entry = AiFeatureCatalog.testEntry(offline, id, config)
            assertNotNull(entry)
            assertFalse("$id must be blocked when offline", entry!!.supported)
            assertTrue(entry.reason.contains("No validated network"))
        }

        val appProfile = AiFeatureCatalog.testEntry(offline, "app_profile", config)
        assertNotNull(appProfile)
        assertTrue("app_profile does not depend on network", appProfile!!.supported)
    }

    @Test
    fun nonManagerBlocksKernelReadyPages() {
        val config = allEnabled()
        val preview = availability(isManager = false)

        val appProfile = AiFeatureCatalog.testEntry(preview, "app_profile", config)
        assertNotNull(appProfile)
        assertFalse(appProfile!!.supported)
        assertTrue(appProfile.reason.contains("No SukiSU kernel"))

        val wizard = AiFeatureCatalog.testEntry(preview, "column_wizard", config)
        assertNotNull(wizard)
        assertFalse(wizard!!.supported)
        assertTrue(wizard.reason.contains("No SukiSU kernel"))

        // 仓库详情 / 专栏页只要求网络 + MODULE_DATA，不要求 manager 态。
        listOf("module_repo_detail", "module_column").forEach { id ->
            val entry = AiFeatureCatalog.testEntry(preview, id, config)
            assertNotNull(entry)
            assertTrue("$id does not require manager state", entry!!.supported)
        }
    }

    @Test
    fun rootMissingBlocksKernelReadyPages() {
        val config = allEnabled()
        val noRoot = availability(rootAvailable = false)

        val appProfile = AiFeatureCatalog.testEntry(noRoot, "app_profile", config)
        assertNotNull(appProfile)
        assertFalse(appProfile!!.supported)
        assertTrue(appProfile.reason.contains("Root access is not available"))

        val wizard = AiFeatureCatalog.testEntry(noRoot, "column_wizard", config)
        assertNotNull(wizard)
        assertFalse(wizard!!.supported)
        assertTrue(wizard.reason.contains("Root access is not available"))
    }
}
