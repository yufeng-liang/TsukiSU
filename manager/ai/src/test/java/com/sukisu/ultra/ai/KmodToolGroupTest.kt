package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内核模块工具组的参数契约：模型只能按这些名字调用，改名会让真机操作静默失效。 */
class KmodToolGroupTest {

    private val specs = KmodToolGroup.tools

    @Test
    fun registersAllSixKernelModuleTools() {
        assertEquals(
            setOf("kmod_list", "kmod_install", "kmod_update", "kmod_load", "kmod_unload", "kmod_remove"),
            specs.map { it.name }.toSet(),
        )
        assertTrue(specs.all { it.description.isNotBlank() })
    }

    @Test
    fun everyToolIsRoutedBackToThisGroup() {
        specs.forEach { spec -> assertSame(KmodToolGroup, AiToolGroups.groupOf(spec.name)) }
    }

    @Test
    fun installExposesMethodBootStageAndLoadNow() {
        val params = specs.first { it.name == "kmod_install" }.parameters.toString()
        listOf("name", "method", "command", "boot_stage", "load_now", "params").forEach {
            assertTrue("missing " + it + " in " + params, params.contains("\"" + it + "\""))
        }
        listOf("ksud", "system", "custom", "off", "post-fs-data", "service").forEach {
            assertTrue("missing enum " + it + " in " + params, params.contains(it))
        }
    }

    @Test
    fun singleModuleToolsRequireName() {
        listOf("kmod_update", "kmod_load", "kmod_unload", "kmod_remove").forEach { name ->
            val params = specs.first { it.name == name }.parameters.toString()
            assertTrue(name + " must require name: " + params, params.contains("\"required\":[\"name\"]"))
        }
    }
}
