package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 共享逻辑层的回归测试：两套外壳都调这些函数，语义只在这里定一次。
 */
class AiSettingsLogicTest {

    private fun config(
        searchEnabled: Boolean = true,
        enabled: Set<AiSearchProvider> = setOf(AiSearchProvider.FIRECRAWL),
        order: List<AiSearchProvider> = AiSearchProvider.orderDefault,
    ) = AiSearchConfig(searchEnabled = searchEnabled, enabled = enabled, order = order)

    // ------------------------------------------------------------ 搜索开关

    @Test
    fun turningOffTheLastProviderAlsoTurnsOffTheMasterSwitch() {
        val next = toggleSearchProvider(
            config(searchEnabled = true, enabled = setOf(AiSearchProvider.FIRECRAWL)),
            AiSearchProvider.FIRECRAWL,
            false,
        )
        assertTrue(next.enabled.isEmpty())
        assertEquals(false, next.searchEnabled)
    }

    @Test
    fun turningOnAProviderTurnsOnTheMasterSwitch() {
        val next = toggleSearchProvider(
            config(searchEnabled = false, enabled = emptySet()),
            AiSearchProvider.TAVILY,
            true,
        )
        assertEquals(setOf(AiSearchProvider.TAVILY), next.enabled)
        assertTrue(next.searchEnabled)
    }

    @Test
    fun otherCasesKeepTheMasterSwitchAsItWas() {
        val on = toggleSearchProvider(
            config(searchEnabled = true, enabled = setOf(AiSearchProvider.FIRECRAWL)),
            AiSearchProvider.TAVILY,
            true,
        )
        assertTrue(on.searchEnabled)
        assertEquals(setOf(AiSearchProvider.FIRECRAWL, AiSearchProvider.TAVILY), on.enabled)

        val off = toggleSearchProvider(
            config(searchEnabled = true, enabled = setOf(AiSearchProvider.FIRECRAWL)),
            AiSearchProvider.FIRECRAWL,
            false,
        )
        assertEquals(false, off.searchEnabled)
    }

    @Test
    fun reorderMovesTheProviderAndIgnoresOutOfRangeIndexes() {
        val order = listOf(AiSearchProvider.FIRECRAWL, AiSearchProvider.ANYSEARCH, AiSearchProvider.TAVILY)
        val moved = reorderSearchProviders(config(order = order), 0, 2)
        assertEquals(
            listOf(AiSearchProvider.ANYSEARCH, AiSearchProvider.TAVILY, AiSearchProvider.FIRECRAWL),
            moved.order,
        )
        val untouched = config(order = order)
        assertEquals(untouched.order, reorderSearchProviders(untouched, -1, 2).order)
        assertEquals(untouched.order, reorderSearchProviders(untouched, 0, 9).order)
    }

    // ------------------------------------------------------------ 提供商

    @Test
    fun nextNumberedNameAlwaysCarriesAnIndexAndFillsTheFirstFreeOne() {
        assertEquals("提供商 1", nextNumberedName(emptyList(), "提供商 %1\$d"))
        assertEquals("提供商 2", nextNumberedName(listOf("提供商 1", "提供商 3"), "提供商 %1\$d"))
        assertEquals("会话 1", nextNumberedName(listOf("", "标题"), "会话 %1\$d"))
    }

    @Test
    fun visibleSessionsHidesBlankOnesButKeepsTheActiveOne() {
        val filled = AiSession(id = "s1", title = "会话 1", turns = listOf(AiTurn("user", "hi")))
        val blankOld = AiSession(id = "s2", title = "会话 2")
        val activeBlank = AiSession(id = "s3", title = "会话 3")
        val all = listOf(filled, blankOld, activeBlank)

        // 历史空会话不展示，当前这个空的要留着
        assertEquals(listOf("s1", "s3"), visibleSessions(all, "s3").map { it.id })
        // 全部有内容时一个不少
        val allFilled = all.map { it.copy(turns = listOf(AiTurn("user", "hi"))) }
        assertEquals(listOf("s1", "s2", "s3"), visibleSessions(allFilled, "s3").map { it.id })
    }

    @Test
    fun upsertUpdatesInPlaceAndAppendsNewOnes() {
        val first = AiProvider(id = "p1", name = "A", endpoint = "https://a.example.com")
        val second = AiProvider(id = "p2", name = "B", endpoint = "https://b.example.com")
        val providers = listOf(first)

        val updated = upsertProvider(providers, first.copy(name = "A2"))
        assertEquals(1, updated.size)
        assertEquals("A2", updated[0].name)

        val appended = upsertProvider(providers, second)
        assertEquals(listOf("p1", "p2"), appended.map { it.id })
    }

    @Test
    fun removeAllowsDeletingTheLastProvider() {
        val first = AiProvider(id = "p1", name = "A", endpoint = "https://a.example.com")
        val second = AiProvider(id = "p2", name = "B", endpoint = "https://b.example.com")

        assertEquals(listOf("p2"), removeProvider(listOf(first, second), "p1").map { it.id })
        // 最后一个也允许删除，返回空列表，不再静默保留原列表。
        assertTrue(removeProvider(listOf(first), "p1").isEmpty())
    }

    @Test
    fun removeProviderFromConfigFallsBackAndClearsLegacyFieldsWhenEmpty() {
        val first = AiProvider(
            id = "p1",
            name = "A",
            endpoint = "https://a.example.com",
            models = listOf(AiModelInfo(id = "m1")),
            modelId = "m1",
            thinkingMode = AiThinkingMode.HIGH,
        )
        val second = AiProvider(
            id = "p2",
            name = "B",
            endpoint = "https://b.example.com",
            models = listOf(AiModelInfo(id = "m2")),
            modelId = "",
        )
        val config = AiConfig(
            providers = listOf(first, second),
            currentProviderId = "p1",
            currentModelId = "m1",
            endpoint = "https://legacy.example.com",
            apiKey = "legacy-key",
            model = "legacy-model",
        )

        // 删当前项：回落到剩下的第一个，并同步它的模型与推理档位。
        val fallback = removeProviderFromConfig(config, "p1")
        assertEquals(listOf("p2"), fallback.providers.map { it.id })
        assertEquals("p2", fallback.currentProviderId)
        assertEquals("m2", fallback.currentModelId)
        assertEquals(second.thinkingMode, fallback.thinkingMode)

        // 删掉最后一个：清空旧单配置字段，防止下次 load() 迁移出一个 legacy 提供商。
        val emptied = removeProviderFromConfig(removeProviderFromConfig(config, "p2"), "p1")
        assertTrue(emptied.providers.isEmpty())
        assertEquals("", emptied.currentProviderId)
        assertEquals("", emptied.currentModelId)
        assertEquals("", emptied.endpoint)
        assertEquals("", emptied.apiKey)
        assertEquals("", emptied.model)

        // 不存在的 id 原样返回。
        assertEquals(config, removeProviderFromConfig(config, "missing"))
    }

    @Test
    fun fallbackPrefersTheCurrentProviderThenTheFirstOne() {
        val first = AiProvider(id = "p1", name = "A", endpoint = "https://a.example.com")
        val second = AiProvider(id = "p2", name = "B", endpoint = "https://b.example.com")
        val providers = listOf(first, second)

        assertEquals("p2", fallbackProvider(providers, "p2")?.id)
        assertEquals("p1", fallbackProvider(providers, "missing")?.id)
        assertEquals("p1", fallbackProvider(providers, null)?.id)
        assertNull(fallbackProvider(emptyList(), "p1"))
    }

    // ------------------------------------------------------------ 指令预设

    @Test
    fun mergePromptPresetFillsAppendsAndIsIdempotent() {
        val preset = "回答用中文。"
        assertEquals(preset, mergePromptPreset("", preset))
        assertEquals("保持简短。\n$preset", mergePromptPreset("保持简短。", preset))
        assertEquals("保持简短。\n$preset", mergePromptPreset("保持简短。\n$preset", preset))
    }

    @Test
    fun togglePromptPresetAddsThenRemovesTheSameText() {
        val preset = "回答用中文。"
        val added = togglePromptPreset("保持简短。", preset)
        assertEquals("保持简短。\n$preset", added)
        assertTrue(hasPromptPreset(added, preset))
        // 再点一下：连模板带回的换行一并撤掉，不留下空行。
        assertEquals("保持简短。", togglePromptPreset(added, preset))
        assertFalse(hasPromptPreset("保持简短。", preset))
    }

    @Test
    fun removePromptPresetKeepsTheRestIntact() {
        val first = "回答用中文。"
        val second = "多用例子。"
        val both = mergePromptPreset(mergePromptPreset("", first), second)
        assertEquals(second, removePromptPreset(both, first))
        assertEquals("", removePromptPreset(first, first))
        // 用户把模板改过之后，删不掉也不能炸，原样返回。
        assertEquals("回答用中文", removePromptPreset("回答用中文", first))
    }

    // ------------------------------------------------------------ 连接测试结果失效

    private fun providerConfig(modelId: String) = AiConfig(
        providers = listOf(
            AiProvider(id = "p1", endpoint = "https://a.example.com", apiKey = "k", modelId = modelId)
        ),
        currentProviderId = "p1",
    )

    @Test
    fun connectionTestKeyChangesWhenTheModelChanges() {
        // 换了模型，归属键必须变，这样旧的 OK 才会失效、按钮回到「测试连接」。
        assertTrue(connectionTestKey(providerConfig("model-a")) != connectionTestKey(providerConfig("model-b")))
        // 同样的连接参数重复计算必须稳定，否则每次重组都会把测试结果冲掉。
        assertEquals(connectionTestKey(providerConfig("model-a")), connectionTestKey(providerConfig("model-a")))
    }

    @Test
    fun connectionTestKeyTracksEndpointKeyAndFormat() {
        val base = providerConfig("model-a")
        val first = base.providers.first()
        assertTrue(connectionTestKey(base) != connectionTestKey(base.copy(providers = listOf(first.copy(endpoint = "https://b.example.com")))))
        assertTrue(connectionTestKey(base) != connectionTestKey(base.copy(providers = listOf(first.copy(apiKey = "other")))))
        assertTrue(connectionTestKey(base) != connectionTestKey(base.copy(providers = listOf(first.copy(format = AiProviderFormat.OLLAMA)))))
    }

    @Test
    fun connectionTestKeyIgnoresUnrelatedSettings() {
        // 只改与连接无关的行为开关，不应让测试结果失效。
        val base = providerConfig("model-a")
        assertEquals(connectionTestKey(base), connectionTestKey(base.copy(showTokenUsage = !base.showTokenUsage)))
    }

    @Test
    fun supportedReasoningModesKeepsHighestAliasWithoutFakeOff() {
        val model = AiModelInfo(
            id = "model-a",
            reasoningOptions = listOf(
                AiReasoningOption(type = "effort", values = listOf("low", "xhigh")),
            ),
        )
        // 没有 none/off/disabled 别名时不能凭空造出 OFF，xhigh 仍按 HIGH 显示。
        assertEquals(
            listOf(AiThinkingMode.AUTO, AiThinkingMode.LOW, AiThinkingMode.HIGH),
            model.supportedReasoningModes(),
        )
    }

    @Test
    fun supportedReasoningModesRespectsExplicitCapability() {
        val unknown = AiModelInfo(id = "model-a", reasoning = false, reasoningKnown = false)
        assertEquals(AiThinkingMode.entries.toList(), unknown.supportedReasoningModes())

        val disabled = AiModelInfo(id = "model-a", reasoning = false, reasoningKnown = true)
        assertTrue(disabled.supportedReasoningModes().isEmpty())

        val toggle = AiModelInfo(
            id = "model-a",
            reasoningOptions = listOf(AiReasoningOption(type = "toggle", values = emptyList())),
        )
        assertEquals(
            listOf(AiThinkingMode.AUTO, AiThinkingMode.OFF, AiThinkingMode.LOW),
            toggle.supportedReasoningModes(),
        )

        val budget = AiModelInfo(
            id = "model-a",
            reasoningOptions = listOf(AiReasoningOption(type = "budget_tokens", values = emptyList())),
        )
        assertEquals(
            listOf(
                AiThinkingMode.AUTO, AiThinkingMode.OFF, AiThinkingMode.LOW,
                AiThinkingMode.MEDIUM, AiThinkingMode.HIGH,
            ),
            budget.supportedReasoningModes(),
        )
    }

    @Test
    fun effortAliasesKeepOriginalValuesAndOffNeedsAlias() {
        val withOff = AiReasoningOption(type = "effort", values = listOf("none", "xhigh"))
        assertEquals("none", withOff.resolveEffort(AiThinkingMode.OFF))
        assertEquals("xhigh", withOff.resolveEffort(AiThinkingMode.HIGH))
        assertEquals(
            listOf(AiThinkingMode.AUTO, AiThinkingMode.OFF, AiThinkingMode.HIGH),
            withOff.let { AiModelInfo(id = "model-a", reasoningOptions = listOf(it)) }.supportedReasoningModes(),
        )

        val noOff = AiReasoningOption(type = "effort", values = listOf("low", "xhigh"))
        assertNull(noOff.resolveEffort(AiThinkingMode.OFF))
        assertEquals("low", noOff.resolveEffort(AiThinkingMode.LOW))

        // 未知别名按 provider 原值透传，不硬编码成 high。
        val unknownAlias = AiReasoningOption(type = "effort", values = listOf("ultra"))
        assertEquals("ultra", unknownAlias.resolveEffort(AiThinkingMode.HIGH))
        assertNull(unknownAlias.resolveEffort(AiThinkingMode.LOW))

        assertEquals("high", AiThinkingMode.HIGH.wireEffort())
        assertEquals("medium", AiThinkingMode.MEDIUM.wireEffort())
        assertEquals("none", AiThinkingMode.OFF.wireEffort())
        assertNull(AiThinkingMode.AUTO.wireEffort())
    }

    @Test
    fun adaptiveClaudeThinkingFollowsModelGeneration() {
        assertTrue(supportsAdaptiveClaudeThinking("claude-opus-4-6"))
        assertTrue(supportsAdaptiveClaudeThinking("claude-sonnet-4-6"))
        assertTrue(supportsAdaptiveClaudeThinking("claude-opus-4-7"))
        assertTrue(supportsAdaptiveClaudeThinking("claude-haiku-5-5"))
        assertTrue(supportsAdaptiveClaudeThinking("custom-claude-model"))

        assertFalse(supportsAdaptiveClaudeThinking("claude-3-7-sonnet-20250219"))
        assertFalse(supportsAdaptiveClaudeThinking("claude-sonnet-4-20250514"))
        assertFalse(supportsAdaptiveClaudeThinking("claude-opus-4-1-20250805"))
        assertFalse(supportsAdaptiveClaudeThinking("claude-sonnet-4-5-20250929"))
        assertFalse(supportsAdaptiveClaudeThinking("claude-haiku-4-5-20251001"))
    }

    @Test
    fun customModelIdSurvivesCatalogMismatch() {
        val provider = AiProvider(
            id = "p1",
            endpoint = "https://a.example.com",
            apiKey = "k",
            modelId = "my-custom",
            models = listOf(AiModelInfo(id = "catalog-a")),
        )
        val config = AiConfig(providers = listOf(provider), currentProviderId = "p1")
        val resolved = AiSettings.resolveActiveProvider(config)
        assertEquals("my-custom", resolved.modelId)
        assertNull(resolved.model)
        assertEquals("my-custom", AiSettings.activeModel(config)?.id)
    }

    @Test
    fun legacyMigrationKeepsModelIdWithoutStubCapabilities() {
        val config = AiConfig(endpoint = "https://api.openai.com", model = "gpt-x")
        val (providers, current) = AiSettings.migrateLegacyToProviders(config)
        assertEquals("legacy", current)
        assertTrue(providers.first().models.isEmpty())
        assertEquals("gpt-x", providers.first().modelId)
        assertEquals("openai", providers.first().modelsDevProviderKey)
    }

    @Test
    fun modelInfoKeepsProviderMetadataFlags() {
        val model = AiModelInfo(
            id = "model-a",
            contextWindow = 200000,
            maxOutput = 32000,
            reasoning = true,
            reasoningKnown = true,
            supportsImages = true,
            imagesKnown = true,
        )
        assertEquals(200000, model.contextWindow)
        assertEquals(32000, model.maxOutput)
        assertTrue(model.reasoning)
        assertTrue(model.reasoningKnown)
        assertTrue(model.supportsImages)
        assertTrue(model.imagesKnown)
    }
}
