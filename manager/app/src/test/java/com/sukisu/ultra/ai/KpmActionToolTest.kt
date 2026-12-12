package com.sukisu.ultra.ai

import org.junit.Assert.assertTrue
import org.junit.Test

/** kpm_action 的参数契约：新增的详情页动作与参数必须出现在 spec 里，漏登记会让模型调用静默失效。 */
class KpmActionToolTest {

    private val spec = AiTools.specsFor(AiConfig()).first { it.name == "kpm_action" }
    private val params = spec.parameters.toString()

    @Test
    fun exposesEveryKpmDetailAction() {
        listOf(
            "list", "info", "get_config", "control", "load", "unload", "install", "uninstall",
            "set_enabled", "enable", "disable", "set_stage", "set_args", "set_order",
            "set_config", "capture_config", "clear_config", "reload",
        ).forEach { action ->
            assertTrue("missing action $action in $params", params.contains("\"" + action + "\""))
        }
    }

    @Test
    fun exposesEveryKpmDetailParameter() {
        listOf("name", "path", "args", "embed", "enabled", "stage", "order", "config", "apply").forEach {
            assertTrue("missing parameter $it in $params", params.contains("\"" + it + "\""))
        }
        listOf("post-fs-data", "service", "late-load").forEach {
            assertTrue("missing stage enum $it in $params", params.contains(it))
        }
        assertTrue("action must be the only required parameter", params.contains("\"required\":[\"action\"]"))
        listOf(
            "get_config", "set_enabled", "set_stage", "set_args", "set_order",
            "set_config", "capture_config", "clear_config", "reload",
        ).forEach { action ->
            assertTrue("description missing $action: ${spec.description}", spec.description.contains(action))
        }
    }
}
