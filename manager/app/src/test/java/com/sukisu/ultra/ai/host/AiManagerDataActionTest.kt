package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiTools
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AiManagerData.moduleCapabilities] 回给模型的工具名必须真的存在。
 *
 * 这里曾经列过 search_registry / list_installed / install_registry 这类「看起来合理」的名字，
 * 模型照着调会全部命中 Unknown tool，整个模块域在提示词层面就是不可达的。
 * 所以把清单钉在 [AiTools.specsFor] 的真实工具名上：以后改名忘了同步，这里先红。
 */
class AiManagerDataActionTest {

    private fun capabilityArray(key: String): List<String> {
        val root = Json.parseToJsonElement(AiManagerData.moduleCapabilities()).jsonObject
        return root.getValue(key).jsonArray.map { it.jsonPrimitive.content }
    }

    @Test
    fun aiActionsAreRealTools() {
        val registered = AiTools.specsFor(AiConfig()).map { it.name }.toSet()
        val missing = capabilityArray("ai_actions").filterNot { it in registered }
        assertEquals("module capabilities 里出现了不存在的工具名：$missing", emptyList<String>(), missing)
    }

    @Test
    fun manualActionsAreNotAdvertisedAsTools() {
        // 手写动作（撤销卸载、WebUI、上传、仓库源）没有工具，不能和 ai_actions 混在一起，
        // 否则模型会以为它们也能调用。
        val ai = capabilityArray("ai_actions").toSet()
        val manual = capabilityArray("manual_ui_actions").toSet()
        assertTrue("manual_ui_actions 不能出现在 ai_actions 里：${ai intersect manual}", (ai intersect manual).isEmpty())
        assertTrue("manual_ui_actions 不能是真实工具名：${manual}", manual.none { it in ai })
    }

    @Test
    fun moduleWriteToolsNeedTheModuleOpsToggle() {
        // 三个写操作必须带 module_ops_ 前缀，提示词与权限开关都按这个前缀描述。
        val ai = capabilityArray("ai_actions")
        for (name in listOf("module_ops_set_enabled", "module_ops_uninstall", "module_ops_run_action")) {
            assertTrue("$name 应当出现在 ai_actions 里", name in ai)
        }
    }
}