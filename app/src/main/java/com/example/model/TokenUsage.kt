package com.example.model

import com.example.core.AiProvider
import com.example.core.AiProviderConfig
import com.example.data.ChatAttachment
import java.util.Locale
import kotlin.math.ceil

const val DEFAULT_GEMINI_PRIMARY_MODEL = "gemini-4-hydrogen"

/**
 * Raw token usage reported by an AI provider API (Firebase AI Logic, OpenRouter, or OmniRouter).
 */
data class ApiTokenUsage(
    val inputTokens: Int,
    val outputTokens: Int,
    val totalTokens: Int = inputTokens + outputTokens,
    val thoughtsTokens: Int = 0,
    val reportedCostUsd: Double? = null,
) {
    val isNonEmpty: Boolean get() = totalTokens > 0 || inputTokens > 0 || outputTokens > 0
}

/**
 * Per-1M-token USD pricing for a model.
 */
data class ModelPricing(
    val displayName: String,
    val inputPerMillionUsd: Double,
    val outputPerMillionUsd: Double,
    val isFreeTier: Boolean = false,
    val isEstimatedRate: Boolean = false,
) {
    fun estimateCostUsd(inputTokens: Int, outputTokens: Int): Double {
        if (isFreeTier) return 0.0
        val inCost = (inputTokens.coerceAtLeast(0) / 1_000_000.0) * inputPerMillionUsd
        val outCost = (outputTokens.coerceAtLeast(0) / 1_000_000.0) * outputPerMillionUsd
        return (inCost + outCost).coerceAtLeast(0.0)
    }
}

/**
 * A single completed turn's recorded consumption (exact API usage when available, else estimated).
 */
data class TurnUsageRecord(
    val threadId: String?,
    val provider: AiProvider,
    val modelId: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val thoughtsTokens: Int = 0,
    val estimatedCostUsd: Double,
    val isExactFromApi: Boolean,
    val timestampMillis: Long = System.currentTimeMillis(),
) {
    val totalTokens: Int get() = inputTokens + outputTokens + thoughtsTokens
}

/**
 * Aggregated consumption metrics displayed in the chat header and detail sheet.
 */
data class UsageSummary(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val thoughtsTokens: Int = 0,
    val estimatedCostUsd: Double = 0.0,
    val turnCount: Int = 0,
    val isExactFromApi: Boolean = false,
    val activeModelLabel: String = "Gemini",
    val activePricing: ModelPricing = TokenUsageEstimator.pricingFor(AiProviderConfig()),
) {
    val totalTokens: Int get() = inputTokens + outputTokens + thoughtsTokens
}

object TokenUsageEstimator {

    private const val IMAGE_ESTIMATED_TOKENS = 258
    private const val DEFAULT_SYSTEM_OVERHEAD_TOKENS = 110
    private const val MESSAGE_FRAMING_TOKENS = 4

    fun activeModelId(config: AiProviderConfig): String = when (config.provider) {
        AiProvider.GEMINI -> DEFAULT_GEMINI_PRIMARY_MODEL
        AiProvider.OPENROUTER -> config.resolvedModelId()
        AiProvider.OMNIROUTER -> config.resolvedOmniRouterModelId()
    }

    fun pricingFor(config: AiProviderConfig, modelOverride: String? = null): ModelPricing {
        val modelId = modelOverride?.trim()?.takeIf { it.isNotEmpty() } ?: activeModelId(config)
        return pricingForModel(provider = config.provider, modelId = modelId)
    }

    fun pricingForModel(provider: AiProvider, modelId: String): ModelPricing {
        val lower = modelId.trim().lowercase(Locale.US)

        if (isFreeModelId(lower)) {
            return ModelPricing(
                displayName = shortModelLabel(provider, modelId),
                inputPerMillionUsd = 0.0,
                outputPerMillionUsd = 0.0,
                isFreeTier = true,
            )
        }

        return when {
            lower.contains("gemini-3.5-flash-lite") || lower.contains("flash-lite") -> ModelPricing(
                displayName = "Gemini Flash-Lite",
                inputPerMillionUsd = 0.10,
                outputPerMillionUsd = 0.40,
            )

            lower.contains("gemini-4-hydrogen") || (provider == AiProvider.GEMINI && lower.contains("gemini")) -> ModelPricing(
                displayName = "Gemini 4",
                inputPerMillionUsd = 0.30,
                outputPerMillionUsd = 2.50,
                isEstimatedRate = true,
            )

            lower.contains("gemini-2.5-flash") -> ModelPricing(
                displayName = "Gemini 2.5 Flash",
                inputPerMillionUsd = 0.15,
                outputPerMillionUsd = 0.60,
            )

            lower.contains("grok-3-mini") -> ModelPricing(
                displayName = "Grok 3 Mini",
                inputPerMillionUsd = 0.30,
                outputPerMillionUsd = 0.50,
            )

            lower.contains("grok-3") -> ModelPricing(
                displayName = "Grok 3",
                inputPerMillionUsd = 3.00,
                outputPerMillionUsd = 15.00,
            )

            lower.contains("claude-sonnet-4") || lower.contains("claude-3.7-sonnet") -> ModelPricing(
                displayName = "Claude Sonnet 4",
                inputPerMillionUsd = 3.00,
                outputPerMillionUsd = 15.00,
            )

            lower.contains("claude-3.5-haiku") || lower.contains("claude-haiku") -> ModelPricing(
                displayName = "Claude Haiku",
                inputPerMillionUsd = 0.80,
                outputPerMillionUsd = 4.00,
            )

            lower.contains("gpt-4o-mini") -> ModelPricing(
                displayName = "GPT-4o Mini",
                inputPerMillionUsd = 0.15,
                outputPerMillionUsd = 0.60,
            )

            lower.contains("gpt-4o") -> ModelPricing(
                displayName = "GPT-4o",
                inputPerMillionUsd = 2.50,
                outputPerMillionUsd = 10.00,
            )

            lower.contains("deepseek-v4") || lower.contains("deepseek-chat") || lower.contains("deepseek-r1") -> ModelPricing(
                displayName = "DeepSeek",
                inputPerMillionUsd = 0.27,
                outputPerMillionUsd = 1.10,
            )

            else -> ModelPricing(
                displayName = shortModelLabel(provider, modelId),
                inputPerMillionUsd = 0.50,
                outputPerMillionUsd = 1.50,
                isEstimatedRate = true,
            )
        }
    }

    fun isFreeModelId(modelIdLower: String): Boolean {
        if (modelIdLower.endsWith(":free")) return true
        if (modelIdLower == "openrouter/free") return true
        if (modelIdLower == "auto/best-free" || modelIdLower == "auto/fast" || modelIdLower == "auto/coding") {
            return true
        }
        if (modelIdLower.endsWith("-free")) return true
        return false
    }

    fun shortModelLabel(provider: AiProvider, modelId: String): String {
        val clean = modelId.trim()
        if (clean.isEmpty()) {
            return when (provider) {
                AiProvider.GEMINI -> "Gemini"
                AiProvider.OPENROUTER -> "OpenRouter"
                AiProvider.OMNIROUTER -> "OmniRouter"
            }
        }
        val tail = clean.substringAfterLast('/').removeSuffix(":free")
        return when {
            tail.equals(DEFAULT_GEMINI_PRIMARY_MODEL, ignoreCase = true) -> "Gemini 4"
            tail.equals("gemini-3.5-flash-lite", ignoreCase = true) -> "Flash-Lite"
            tail.equals("free", ignoreCase = true) -> "Auto Free"
            tail.length <= 18 -> tail
            else -> "${tail.take(16).trimEnd()}…"
        }
    }

    /**
     * Estimates token count for text (~4 chars/token for prose, ~3.4 chars/token for code/JSON).
     */
    fun estimateTextTokens(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        val codeLikeChars = trimmed.count { it == '{' || it == '}' || it == '(' || it == ')' || it == ';' || it == '=' }
        val charsPerToken = if (codeLikeChars > trimmed.length / 18) 3.4 else 4.0
        return ceil(trimmed.length / charsPerToken).toInt().coerceAtLeast(1)
    }

    fun estimateAttachmentTokens(attachment: ChatAttachment?): Int = when (attachment) {
        null -> 0
        is ChatAttachment.Image -> IMAGE_ESTIMATED_TOKENS
        is ChatAttachment.Pdf -> (attachment.bytes.size / 120).coerceIn(120, 12_000)
        is ChatAttachment.TextDocument -> estimateTextTokens(attachment.textContent)
        is ChatAttachment.ZipArchive -> estimateTextTokens(attachment.extractedPayload)
        is ChatAttachment.GitHubContext -> estimateTextTokens(attachment.contentPayload)
    }

    /**
     * Estimates cumulative token & cost usage for a loaded conversation (or combines it with live
     * streaming output tokens while a reply is being generated).
     */
    fun estimateConversationUsage(
        messages: List<ChatMessage>,
        providerConfig: AiProviderConfig,
        streamingText: String = "",
        recordedTurnsForThread: List<TurnUsageRecord> = emptyList(),
    ): UsageSummary {
        val pricing = pricingFor(providerConfig)
        val modelLabel = pricing.displayName
        val liveOutputTokens = estimateTextTokens(streamingText)

        // If every assistant turn in the current thread was captured during this session, prefer
        // the higher-fidelity recorded turn stats (which hold real API metadata when reported).
        val assistantCount = messages.count { it.resolvedRole() == MessageRole.ASSISTANT }
        if (recordedTurnsForThread.isNotEmpty() && recordedTurnsForThread.size >= assistantCount && assistantCount > 0) {
            val baseIn = recordedTurnsForThread.sumOf { it.inputTokens }
            val baseOut = recordedTurnsForThread.sumOf { it.outputTokens } + liveOutputTokens
            val baseThoughts = recordedTurnsForThread.sumOf { it.thoughtsTokens }
            val liveExtraCost = pricing.estimateCostUsd(0, liveOutputTokens)
            val totalCost = recordedTurnsForThread.sumOf { it.estimatedCostUsd } + liveExtraCost
            val allExact = recordedTurnsForThread.all { it.isExactFromApi } && liveOutputTokens == 0
            return UsageSummary(
                inputTokens = baseIn,
                outputTokens = baseOut,
                thoughtsTokens = baseThoughts,
                estimatedCostUsd = totalCost,
                turnCount = recordedTurnsForThread.size,
                isExactFromApi = allExact,
                activeModelLabel = modelLabel,
                activePricing = pricing,
            )
        }

        if (messages.isEmpty() && liveOutputTokens == 0) {
            return UsageSummary(
                activeModelLabel = modelLabel,
                activePricing = pricing,
            )
        }

        // Estimate input tokens sent across each assistant turn (sliding context window of recent history)
        var estimatedInput = 0
        var estimatedOutput = liveOutputTokens
        var runningHistoryTokens = 0
        var turns = 0

        messages.forEach { msg ->
            val msgTokens = estimateTextTokens(msg.content) + MESSAGE_FRAMING_TOKENS +
                if (msg.hasAttachment) IMAGE_ESTIMATED_TOKENS else 0
            when (msg.resolvedRole()) {
                MessageRole.USER -> {
                    runningHistoryTokens += msgTokens
                }

                MessageRole.ASSISTANT -> {
                    turns++
                    estimatedInput += DEFAULT_SYSTEM_OVERHEAD_TOKENS + runningHistoryTokens
                    estimatedOutput += msgTokens
                    runningHistoryTokens += msgTokens
                }
            }
        }

        if (turns == 0 && (runningHistoryTokens > 0 || liveOutputTokens > 0)) {
            estimatedInput = DEFAULT_SYSTEM_OVERHEAD_TOKENS + runningHistoryTokens
        }

        val estimatedCost = pricing.estimateCostUsd(estimatedInput, estimatedOutput)
        return UsageSummary(
            inputTokens = estimatedInput,
            outputTokens = estimatedOutput,
            thoughtsTokens = 0,
            estimatedCostUsd = estimatedCost,
            turnCount = turns,
            isExactFromApi = false,
            activeModelLabel = modelLabel,
            activePricing = pricing,
        )
    }

    fun buildTurnRecord(
        threadId: String?,
        providerConfig: AiProviderConfig,
        usedModelId: String,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        assistantReply: String,
        apiUsage: ApiTokenUsage?,
    ): TurnUsageRecord {
        val pricing = pricingForModel(provider = providerConfig.provider, modelId = usedModelId)
        val hasApiCounts = apiUsage != null && apiUsage.isNonEmpty
        val inputTokens = if (apiUsage != null && apiUsage.isNonEmpty && apiUsage.inputTokens > 0) {
            apiUsage.inputTokens
        } else {
            val historyTokens = historyMessages.takeLast(16).sumOf {
                estimateTextTokens(it.content) + MESSAGE_FRAMING_TOKENS
            }
            estimateTextTokens(systemPrompt) +
                historyTokens +
                estimateTextTokens(userPrompt) +
                estimateAttachmentTokens(attachment) +
                MESSAGE_FRAMING_TOKENS
        }
        val outputTokens = if (apiUsage != null && apiUsage.isNonEmpty && apiUsage.outputTokens > 0) {
            apiUsage.outputTokens
        } else {
            estimateTextTokens(assistantReply)
        }
        val thoughtsTokens = apiUsage?.thoughtsTokens?.coerceAtLeast(0) ?: 0
        val costUsd = apiUsage?.reportedCostUsd?.takeIf { it >= 0.0 }
            ?: pricing.estimateCostUsd(inputTokens, outputTokens + thoughtsTokens)

        return TurnUsageRecord(
            threadId = threadId,
            provider = providerConfig.provider,
            modelId = usedModelId,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            thoughtsTokens = thoughtsTokens,
            estimatedCostUsd = costUsd,
            isExactFromApi = hasApiCounts,
        )
    }

    fun formatCompactTokens(tokens: Int): String = when {
        tokens < 1_000 -> "$tokens"
        tokens < 10_000 -> String.format(Locale.US, "%.1fk", tokens / 1_000.0)
        tokens < 1_000_000 -> "${tokens / 1_000}k"
        else -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
    }

    fun formatCostUsd(costUsd: Double, isFreeTier: Boolean = false, exact: Boolean = false): String {
        if (isFreeTier && costUsd <= 0.0) return "Free"
        val prefix = if (exact) "$" else "~$"
        return when {
            costUsd <= 0.0 -> "$0.00"
            costUsd < 0.0001 -> "<${prefix}0.0001"
            costUsd < 0.01 -> String.format(Locale.US, "%s%.4f", prefix, costUsd)
            costUsd < 1.0 -> String.format(Locale.US, "%s%.3f", prefix, costUsd)
            else -> String.format(Locale.US, "%s%.2f", prefix, costUsd)
        }
    }
}
