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
                imageSupport = AiImageInputSupport.Supported,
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
        assertTrue(filled.imagesResolved)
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
                imageSupport = AiImageInputSupport.Supported,
                reasoningOptions = listOf(AiReasoningOption(type = "effort", values = listOf("xhigh"))),
            ),
        )
        val filled = ModelCatalog.fillFromCatalog(AiModelInfo(id = "model-a"), catalog, "p1", "openai")
        assertEquals(128000, filled.contextWindow)
        assertTrue(filled.reasoning)
        assertTrue(filled.supportsImages)
        assertTrue(filled.imagesResolved)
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
            "openai" to mapOf(
                "shared" to ModelCapabilities(
                    contextWindow = 1000,
                    reasoning = true,
                    imageSupport = AiImageInputSupport.Supported,
                ),
            ),
            "azure" to mapOf(
                "shared" to ModelCapabilities(
                    maxOutput = 500,
                    imageSupport = AiImageInputSupport.Supported,
                    reasoningOptions = listOf(option),
                ),
            ),
        )
        val resolved = ModelCatalog.resolve("shared", "unknown-provider", catalog)
        assertEquals(1000, resolved?.contextWindow)
        assertEquals(500, resolved?.maxOutput)
        assertEquals(true, resolved?.reasoning)
        assertEquals(AiImageInputSupport.Supported, resolved?.imageSupport)
        assertEquals(listOf("high"), resolved?.reasoningOptions?.firstOrNull()?.values)
    }

    @Test
    fun resolveCrossProviderStaysUnknownWhenAnyMatchIsUnknown() {
        val catalog: Map<String, Map<String, ModelCapabilities>> = mapOf(
            "openai" to mapOf("shared" to ModelCapabilities(reasoning = true)),
            "azure" to mapOf(
                "shared" to ModelCapabilities(imageSupport = AiImageInputSupport.Supported),
            ),
        )
        val resolved = ModelCatalog.resolve("shared", "unknown-provider", catalog)
        assertEquals(AiImageInputSupport.Unknown, resolved?.imageSupport)
    }

    @Test
    fun resolveCrossProviderUnsupportedWins() {
        val catalog: Map<String, Map<String, ModelCapabilities>> = mapOf(
            "openai" to mapOf(
                "shared" to ModelCapabilities(imageSupport = AiImageInputSupport.Unsupported),
            ),
            "azure" to mapOf(
                "shared" to ModelCapabilities(imageSupport = AiImageInputSupport.Supported),
            ),
        )
        val resolved = ModelCatalog.resolve("shared", "unknown-provider", catalog)
        assertEquals(AiImageInputSupport.Unsupported, resolved?.imageSupport)
    }

    @Test
    fun openAiModalitiesDecideImageInput() {
        val body = """
            {
              "data": [
                { "id": "vision", "modalities": { "input": ["text", "image"] } },
                { "id": "text-only", "modalities": { "input": ["text"] } },
                { "id": "output-only", "modalities": { "output": ["text"] } },
                { "id": "unknown" }
              ]
            }
        """.trimIndent()
        val models = ModelCatalog.parseOpenAiModels(body)
        assertEquals(4, models.size)
        assertTrue(models[0].imagesKnown)
        assertTrue(models[0].supportsImages)
        assertTrue(models[1].imagesKnown)
        assertFalse(models[1].supportsImages)
        assertFalse(models[2].imagesKnown)
        assertFalse(models[2].supportsImages)
        assertFalse(models[3].imagesKnown)
        assertFalse(models[3].supportsImages)
    }
}
