package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 系统提示里的能力清单必须由 [AiCapabilityRegistry] 生成。
 *
 * 这一条是被真实 bug 逼出来的：刷入功能当初没写进手写的能力段落，模型看到「Module download/install
 * 关着」就断定刷入不可用，连工具都不调。现在提示改由登记表循环生成，这个测试再兜一层——
 * 谁把循环改回手写、或者新增能力却漏了 promptLabel，这里会红。
 */
class AiCapabilityPromptTest {

    @Test
    fun everyCapabilityAppearsInSystemPrompt() {
        val prompt = AiTools.buildSystemPrompt(AiConfig(), null)
        AiCapabilityRegistry.entries.forEach { spec ->
            assertTrue(
                "system prompt is missing the capability line for " + spec.capability.name,
                prompt.contains("- " + spec.promptLabel + ": "),
            )
        }
    }

    @Test
    fun capabilityLinesFollowTheToggleValue() {
        // 带子特性开关的两项在提示里给的是子项列表，不参与 on/off 断言。
        val plain = AiCapabilityRegistry.entries.filter { !it.featureChips }
        val off = AiConfig()
        val offPrompt = AiTools.buildSystemPrompt(off, null)
        plain.forEach { spec ->
            val expected = if (spec.read(off)) "enabled" else "disabled"
            assertTrue(
                spec.capability.name + " should read " + expected + " with the default config",
                offPrompt.contains("- " + spec.promptLabel + ": " + expected),
            )
        }
        val on = AiCapabilityRegistry.entries.fold(AiConfig()) { acc, spec -> spec.write(acc, true) }
        val onPrompt = AiTools.buildSystemPrompt(on, null)
        plain.forEach { spec ->
            assertTrue(
                spec.capability.name + " should read enabled after turning it on",
                onPrompt.contains("- " + spec.promptLabel + ": enabled"),
            )
        }
    }

    @Test
    fun promptLabelsAreUnique() {
        val labels = AiCapabilityRegistry.entries.map { it.promptLabel }
        assertEquals(labels.size, labels.toSet().size)
    }
}
