package com.example

import com.example.core.OmniRouterPresetModels
import com.example.core.OpenRouterPresetModels
import com.example.core.isValidOmniRouterModelId
import com.example.core.isValidOpenRouterModelId
import com.example.data.OpenRouterClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterClientTest {

    @Test
    fun parseSseLine_ignoresNullDeltaContentInsteadOfEmittingLiteralNull() {
        val roleOnlyChunk =
            """data: {"id":"gen-1","choices":[{"index":0,"delta":{"role":"assistant","content":null}}]}"""
        val result = OpenRouterClient.parseSseLine(roleOnlyChunk)
        assertEquals(OpenRouterClient.SseParseResult.Ignore, result)
    }

    @Test
    fun parseSseLine_extractsDeltaContentAndDoneAndErrors() {
        val comment = ": OPENROUTER PROCESSING"
        assertEquals(OpenRouterClient.SseParseResult.Ignore, OpenRouterClient.parseSseLine(comment))

        val deltaChunk =
            """data: {"choices":[{"delta":{"content":"Hello, orbit!"}}]}"""
        assertEquals(
            OpenRouterClient.SseParseResult.Delta("Hello, orbit!"),
            OpenRouterClient.parseSseLine(deltaChunk),
        )

        assertEquals(
            OpenRouterClient.SseParseResult.Done,
            OpenRouterClient.parseSseLine("data: [DONE]"),
        )

        val errChunk = """data: {"error":{"message":"Provider returned error"}}"""
        assertEquals(
            OpenRouterClient.SseParseResult.Error("Provider returned error"),
            OpenRouterClient.parseSseLine(errChunk),
        )
    }

    @Test
    fun modelIdValidation_acceptsValidOpenRouterSlugsAndRejectsInvalidOnes() {
        assertTrue(isValidOpenRouterModelId("x-ai/grok-3-mini"))
        assertTrue(isValidOpenRouterModelId("openrouter/free"))
        assertTrue(isValidOpenRouterModelId("meta-llama/llama-4-maverick:free"))
        assertFalse(isValidOpenRouterModelId(""))
        assertFalse(isValidOpenRouterModelId("bad model with spaces"))
        assertFalse(isValidOpenRouterModelId("model?inject=1"))

        assertTrue(OpenRouterPresetModels.count { it.isFree } >= 8)
        assertTrue(OpenRouterPresetModels.all { isValidOpenRouterModelId(it.id) })
        assertTrue(OmniRouterPresetModels.count { it.isFree } >= 5)
        assertTrue(OmniRouterPresetModels.all { isValidOmniRouterModelId(it.id) })
    }

    @Test
    fun parseFreeModelsCatalog_filtersOnlyZeroCostAndFreeSuffixModels() {
        val sampleCatalog = """
            {
              "data": [
                {"id": "openai/gpt-4o", "name": "OpenAI: GPT-4o", "pricing": {"prompt": "0.0000025", "completion": "0.00001"}},
                {"id": "google/gemma-4-31b-it:free", "name": "Google: Gemma 4 31B (free)", "pricing": {"prompt": "0", "completion": "0"}},
                {"id": "nvidia/nemotron-3-ultra-550b-a55b:free", "name": "NVIDIA: Nemotron 3 Ultra (free)", "pricing": {"prompt": "0", "completion": "0"}}
              ]
            }
        """.trimIndent()

        val parsed = OpenRouterClient.parseFreeModelsCatalog(sampleCatalog)
        val ids = parsed.map { it.id }
        assertTrue(ids.contains("openrouter/free"))
        assertTrue(ids.contains("google/gemma-4-31b-it:free"))
        assertTrue(ids.contains("nvidia/nemotron-3-ultra-550b-a55b:free"))
        assertFalse(ids.contains("openai/gpt-4o"))
        assertEquals("Gemma 4 31B", parsed.first { it.id == "google/gemma-4-31b-it:free" }.label)
    }
}
