package com.example

import com.example.core.AiProvider
import com.example.core.AiProviderConfig
import com.example.data.OpenRouterClient
import com.example.model.ApiTokenUsage
import com.example.model.BotPersona
import com.example.model.ChatMessage
import com.example.model.MessageRole
import com.example.model.TokenUsageEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenUsageEstimatorTest {

    @Test
    fun estimateTextTokensHandlesEmptyProseAndCode() {
        assertEquals(0, TokenUsageEstimator.estimateTextTokens(""))
        assertEquals(0, TokenUsageEstimator.estimateTextTokens("   "))

        val proseTokens = TokenUsageEstimator.estimateTextTokens(
            "Explain orbital mechanics clearly from first principles in simple steps.",
        )
        assertTrue("Expected realistic prose token count, got $proseTokens", proseTokens in 14..24)

        val codeTokens = TokenUsageEstimator.estimateTextTokens(
            "fun main() { val x = listOf(1, 2, 3); println(x.map { it * 2 }) }",
        )
        assertTrue("Expected realistic code token count, got $codeTokens", codeTokens in 15..28)
    }

    @Test
    fun pricingCatalogIdentifiesFreeAndPaidModelsAccurately() {
        val freePricing = TokenUsageEstimator.pricingForModel(
            provider = AiProvider.OPENROUTER,
            modelId = "google/gemma-4-31b-it:free",
        )
        assertTrue(freePricing.isFreeTier)
        assertEquals(0.0, freePricing.estimateCostUsd(50_000, 10_000), 1e-9)

        val claudePricing = TokenUsageEstimator.pricingForModel(
            provider = AiProvider.OPENROUTER,
            modelId = "anthropic/claude-sonnet-4",
        )
        assertFalse(claudePricing.isFreeTier)
        // 1M input ($3) + 1M output ($15) = $18
        assertEquals(18.0, claudePricing.estimateCostUsd(1_000_000, 1_000_000), 1e-6)
    }

    @Test
    fun buildTurnRecordUsesExactApiUsageAndReportedCostWhenAvailable() {
        val cfg = AiProviderConfig(
            provider = AiProvider.OPENROUTER,
            modelId = "openai/gpt-4o-mini",
        )
        val record = TokenUsageEstimator.buildTurnRecord(
            threadId = "t1",
            providerConfig = cfg,
            usedModelId = "openai/gpt-4o-mini",
            systemPrompt = "You are GrokBot.",
            historyMessages = emptyList(),
            userPrompt = "Hello",
            attachment = null,
            assistantReply = "Hi there!",
            apiUsage = ApiTokenUsage(
                inputTokens = 120,
                outputTokens = 45,
                totalTokens = 165,
                reportedCostUsd = 0.00042,
            ),
        )

        assertTrue(record.isExactFromApi)
        assertEquals(120, record.inputTokens)
        assertEquals(45, record.outputTokens)
        assertEquals(165, record.totalTokens)
        assertEquals(0.00042, record.estimatedCostUsd, 1e-9)
    }

    @Test
    fun estimateConversationUsageCombinesRecordedTurnsAndLiveStreamingText() {
        val cfg = AiProviderConfig(provider = AiProvider.OPENROUTER, modelId = "openai/gpt-4o-mini")
        val messages = listOf(
            ChatMessage(id = "u1", role = MessageRole.USER.name, content = "Hi", persona = BotPersona.REGULAR.name),
            ChatMessage(id = "a1", role = MessageRole.ASSISTANT.name, content = "Hello!", persona = BotPersona.REGULAR.name),
        )
        val exactTurn = TokenUsageEstimator.buildTurnRecord(
            threadId = "t1",
            providerConfig = cfg,
            usedModelId = "openai/gpt-4o-mini",
            systemPrompt = "System",
            historyMessages = emptyList(),
            userPrompt = "Hi",
            attachment = null,
            assistantReply = "Hello!",
            apiUsage = ApiTokenUsage(inputTokens = 200, outputTokens = 50),
        )

        val idleSummary = TokenUsageEstimator.estimateConversationUsage(
            messages = messages,
            providerConfig = cfg,
            streamingText = "",
            recordedTurnsForThread = listOf(exactTurn),
        )
        assertTrue(idleSummary.isExactFromApi)
        assertEquals(200, idleSummary.inputTokens)
        assertEquals(50, idleSummary.outputTokens)

        val streamingSummary = TokenUsageEstimator.estimateConversationUsage(
            messages = messages,
            providerConfig = cfg,
            streamingText = "Streaming live output tokens right now in real time.",
            recordedTurnsForThread = listOf(exactTurn),
        )
        assertFalse(streamingSummary.isExactFromApi)
        assertTrue(streamingSummary.outputTokens > 50)
    }

    @Test
    fun openRouterSseUsageParserExtractsTokensAndCost() {
        val usageLine =
            """data: {"id":"gen-9","choices":[],"usage":{"prompt_tokens":340,"completion_tokens":128,"total_tokens":468,"cost":0.00125}}"""
        val parsed = OpenRouterClient.parseUsageFromSseLine(usageLine)
        assertNotNull(parsed)
        assertEquals(340, parsed?.inputTokens)
        assertEquals(128, parsed?.outputTokens)
        assertEquals(468, parsed?.totalTokens)
        assertEquals(0.00125, parsed?.reportedCostUsd ?: -1.0, 1e-9)

        assertNull(OpenRouterClient.parseUsageFromSseLine("data: [DONE]"))
        assertNull(OpenRouterClient.parseUsageFromSseLine("""data: {"choices":[{"delta":{"content":"hi"}}]}"""))
    }

    @Test
    fun compactTokenAndCostFormattersAreReadable() {
        assertEquals("0", TokenUsageEstimator.formatCompactTokens(0))
        assertEquals("850", TokenUsageEstimator.formatCompactTokens(850))
        assertEquals("1.4k", TokenUsageEstimator.formatCompactTokens(1_420))
        assertEquals("24k", TokenUsageEstimator.formatCompactTokens(24_500))
        assertEquals("1.25M", TokenUsageEstimator.formatCompactTokens(1_250_000))

        assertEquals("Free", TokenUsageEstimator.formatCostUsd(0.0, isFreeTier = true))
        assertEquals("<~$0.0001", TokenUsageEstimator.formatCostUsd(0.00002, isFreeTier = false, exact = false))
        assertEquals("$0.0042", TokenUsageEstimator.formatCostUsd(0.0042, isFreeTier = false, exact = true))
        assertEquals("~$0.125", TokenUsageEstimator.formatCostUsd(0.125, isFreeTier = false, exact = false))
        assertEquals("$1.50", TokenUsageEstimator.formatCostUsd(1.5, isFreeTier = false, exact = true))
    }
}
