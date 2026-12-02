package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {
    private fun singleProviderCatalog(
        providerKey: String,
        modelId: String,
        capabilities: ModelCapabilities,
    ): Map<String, Map<String, ModelCapabilities>> = mapOf(
        ModelCatalog.normalizeCatalogKey(providerKey) to mapOf(
            ModelCatalog.normalizeCatalogKey(modelId) to capabilities,
        ),
    )

    @Test
    fun explicitFalseBeatsCatalogAndDropsReasoningOptions() {
        val catalog = singleProviderCatalog(
            "openai",
            "model-a",
            ModelCapabilities(
                contextWindow = 128000,
                maxOutput = 32000,
                reasoning = true,
                supportsImages = true,
                reasoningOptions = listOf(AiReasoningOption(type = "effort", values = listOf("none", "high"))),
            ),
        )
        val explicit = AiModelInfo(
            id = "model-a",
            reasoning = false,
            reasoningKnown = true,
            supportsImages = false,
            imagesKnown = true,
        )
        val filled = ModelCatalog.fillFromCatalog(explicit, catalog, "p1", "openai")
        assertEquals(128000, filled.contextWindow)
        assertEquals(32000, filled.maxOutput)
        assertFalse(filled.reasoning)
        assertFalse(filled.supportsImages)
        assertTrue(filled.reasoningOptions.isEmpty())
    }

    @Test
    fun unknownCapabilitiesAreCompletedFromCatalog() {
        val catalog = singleProviderCatalog(
            "openai",
            "model-a",
            ModelCapabilities(
                contextWindow = 128000,
                reasoning = true,
                supportsImages = true,
                reasoningOptions = listOf(AiReasoningOption(type = "effort", values = listOf("xhigh"))),
            ),
        )
        val filled = ModelCatalog.fillFromCatalog(AiModelInfo(id = "model-a"), catalog, "p1", "openai")
        assertEquals(128000, filled.contextWindow)
        assertTrue(filled.reasoning)
        assertTrue(filled.supportsImages)
        assertEquals(listOf("xhigh"), filled.reasoningOptions.firstOrNull()?.values)
    }

    @Test
    fun candidatesNormalizeProviderAndModelKeys() {
        val candidates = ModelCatalog.catalogCandidates("My_Model", "Provider_1", "OpenAI")
        assertTrue(candidates.contains("OpenAI/My_Model"))
        assertTrue(candidates.contains("openai/my-model"))
        assertTrue(candidates.contains("my-model"))
    }

    @Test
    fun resolvePrefersProviderKeyAndNormalizesId() {
        val catalog = singleProviderCatalog("openai", "my-model", ModelCapabilities(contextWindow = 4096))
        val resolved = ModelCatalog.resolve("My_Model", "p1", catalog, "OpenAI")
        assertEquals(4096, resolved?.contextWindow)
    }

    @Test
    fun resolveCrossProviderMergesAllMatches() {
        val option = AiReasoningOption(type = "effort", values = listOf("high"))
        val catalog: Map<String, Map<String, ModelCapabilities>> = mapOf(
            "openai" to mapOf("shared" to ModelCapabilities(contextWindow = 1000, reasoning = true)),
            "azure" to mapOf(
                "shared" to ModelCapabilities(
                    maxOutput = 500,
                    supportsImages = true,
                    reasoningOptions = listOf(option),
                ),
            ),
        )
        val resolved = ModelCatalog.resolve("shared", "unknown-provider", catalog)
        assertEquals(1000, resolved?.contextWindow)
        assertEquals(500, resolved?.maxOutput)
        assertEquals(true, resolved?.reasoning)
        assertEquals(true, resolved?.supportsImages)
        assertEquals(listOf("high"), resolved?.reasoningOptions?.firstOrNull()?.values)
    }
}

