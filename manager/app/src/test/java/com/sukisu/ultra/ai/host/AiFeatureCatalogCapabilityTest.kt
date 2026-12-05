package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiCapability
import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 目录条目与能力登记表的一致性契约。
 *
 * 纯 JVM：只调 [AiFeatureCatalog.pageEntries] 这类不探测设备的入口，
 * 配置由参数注入，不读 SharedPreferences，因此不需要 Android 运行时。
 */
class AiFeatureCatalogCapabilityTest {

    /**
     * 登记表里已登记、但确实没有独立页面的能力。新增这类能力必须在这里显式登记。
     *
     * MODULE_FLASH 没有管理器页面：刷入界面是助手聊天页里的进度卡片与全屏浮层，
     * 由 module_flash_* 工具驱动，因此目录里找不到它的跳转目标。
     */
    private val exemptCapabilities = setOf(
        AiCapability.ROOT,
        AiCapability.WEB,
        AiCapability.THEME,
        AiCapability.EXTENSIONS,
        AiCapability.MODULE_FLASH,
    )

    /** 全部开关打开的配置：按登记表的写入函数逐项打开，避免手写字段清单。 */
    private fun allEnabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, true) }

    /** 全部开关关闭的配置。 */
    private fun allDisabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, false) }

    // 1. 每个登记的能力要么有页面引用，要么在豁免名单里显式登记。
    @Test
    fun everyCapabilityHasAPageOrIsExplicitlyExempt() {
        val withoutPage = AiFeatureCatalog.capabilitiesWithoutPage().toSet()
        assertEquals(
            "capabilities without a page changed: " + withoutPage,
            exemptCapabilities,
            withoutPage,
        )
    }

    // 2. 页面引用到的能力必须都在登记表里，避免目录写出拼错或未登记的能力。
    @Test
    fun pageCapabilitiesAreAllRegistered() {
        val registered = AiCapabilityRegistry.entries.map { it.capability }.toSet()
        val unknown = AiFeatureCatalog.pageCapabilities().toSet() - registered
        assertEquals("page entries reference unregistered capabilities: " + unknown, emptySet<AiCapability>(), unknown)
    }

    // 3. 能力开关关闭时，对应页面必须降级成「不可用」，并给出带配置键的原因与解法。
    @Test
    fun disablingACapabilityDisablesItsPages() {
        val disabled = AiFeatureCatalog.pageEntries(allDisabled())
        val offenders = mutableListOf<String>()
        disabled.filter { it.capability != null }.forEach { entry ->
            val capability = entry.capability ?: return@forEach
            val key = AiCapabilityRegistry.of(capability).configKey
            if (entry.supported || entry.openable || entry.target != null) {
                offenders += entry.id + " (" + capability.name + ") stayed available"
            }
            if (entry.reason.isBlank()) {
                offenders += entry.id + " has no reason"
            }
            // 有些条目自带更具体的硬件/网络原因，因此只要求原因与解法合计点名配置键。
            if (!(entry.reason + entry.solution).contains(key)) {
                offenders += entry.id + " never mentions " + key
            }
        }
        assertEquals("disabled capabilities leaked through: " + offenders, emptyList<String>(), offenders)
    }

    // 4. 全部开关打开时，带能力的条目必须可用，且「可跳转」与「有跳转目标」必须一致：
    //    需要 package_name / module_id 这类参数的详情页按设计 openable=false 且 target=null，
    //    由 openPage 的参数分支接管；其余页面必须 openable=true 且带 target。
    @Test
    fun enablingEveryCapabilityMakesItsPagesAvailable() {
        val enabled = AiFeatureCatalog.pageEntries(allEnabled())
        val offenders = enabled.filter { it.capability != null }.mapNotNull { entry ->
            val consistent = entry.openable == (entry.target != null)
            if (entry.supported && consistent) {
                null
            } else {
                entry.id + " (" + entry.capability?.name + ") stayed unavailable: " + entry.reason
            }
        }
        assertEquals("enabled capabilities blocked pages: " + offenders, emptyList<String>(), offenders)
    }

    // 5. Settings 页签的锚点必须真的存在于 [SettingsSection.ALL]，否则跳转会被静默降级成 general。
    @Test
    fun settingsAnchorsExistInSettingsSection() {
        val offenders = AiFeatureCatalog.pageEntries(allEnabled()).mapNotNull { entry ->
            val tab = entry.target as? ManagerAiTarget.Tab ?: return@mapNotNull null
            val section = tab.section ?: return@mapNotNull null
            if (AiFeatureCatalog.normalizeSection(section) in SettingsSection.ALL) {
                null
            } else {
                entry.id + " -> " + section
            }
        }
        assertEquals("unknown Settings anchors: " + offenders, emptyList<String>(), offenders)
    }

    // 6. 目录 id 唯一，能力标注与 id 的对应关系可重复但必须非空字符串。
    @Test
    fun pageIdsAreUnique() {
        val ids = AiFeatureCatalog.pageEntries(allEnabled()).map { it.id }
        val duplicates = ids.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue("duplicate page ids: " + duplicates, duplicates.isEmpty())
        assertFalse(ids.isEmpty())
    }
}
