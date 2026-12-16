package com.example.data

import android.util.Log
import com.example.core.AiProvider
import com.example.core.AiProviderConfig
import com.example.model.AgentSkill
import com.example.model.ApiTokenUsage
import com.example.model.BotPersona
import com.example.model.ChatMessage
import com.example.model.MessageRole
import com.example.model.TokenUsageEstimator
import com.example.model.TurnUsageRecord
import com.example.model.formatActiveSkillsBlock
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GrokAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_HISTORY_TURNS = 16

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class StreamReplyResult(
    val text: String,
    val usage: TurnUsageRecord,
)

class GrokAiService(
    private val openRouterClient: OpenRouterClient = OpenRouterClient(),
    private val omniRouterClient: OmniRouterClient = OmniRouterClient(openRouterTransport = openRouterClient),
) {

    suspend fun verifyOpenRouterKey(apiKey: String): Result<String> =
        openRouterClient.verifyApiKey(apiKey)

    suspend fun fetchLiveOpenRouterFreeModels(): Result<List<com.example.core.RouterModelPreset>> =
        openRouterClient.fetchLiveFreeModels()

    suspend fun verifyOmniRouterKey(baseUrl: String, apiKey: String): Result<String> =
        omniRouterClient.verifyApiKey(baseUrl = baseUrl, apiKey = apiKey)

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content {
            text(systemPrompt)
        },
    )

    private fun buildSystemPrompt(
        persona: BotPersona,
        customInstructions: String,
        activeSkills: List<AgentSkill> = emptyList(),
        memoryContext: String = "",
    ): String {
        val parts = mutableListOf(persona.systemPrompt)
        val extra = customInstructions.trim()
        if (extra.isNotEmpty()) {
            parts.add("User custom preferences: $extra")
        }
        val skillsBlock = formatActiveSkillsBlock(activeSkills)
        if (skillsBlock.isNotEmpty()) {
            parts.add(skillsBlock)
        }
        val memory = memoryContext.trim()
        if (memory.isNotEmpty()) {
            parts.add(memory)
        }
        return parts.joinToString("\n\n")
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: () -> GenerativeModel,
        fallback: () -> GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary()) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback()) }
    }

    suspend fun streamReply(
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        persona: BotPersona,
        customInstructions: String,
        providerConfig: AiProviderConfig = AiProviderConfig(),
        activeSkills: List<AgentSkill> = emptyList(),
        memoryContext: String = "",
        threadId: String? = null,
        onStreamChunk: (accumulatedText: String) -> Unit,
    ): StreamReplyResult {
        val systemPrompt = buildSystemPrompt(persona, customInstructions, activeSkills, memoryContext)

        when (providerConfig.provider) {
            AiProvider.OPENROUTER -> {
                var apiUsage: ApiTokenUsage? = null
                val usedModel = providerConfig.resolvedModelId()
                val text = openRouterClient.streamChatCompletion(
                    apiKey = providerConfig.resolveEffectiveOpenRouterKey(),
                    modelId = usedModel,
                    systemPrompt = systemPrompt,
                    historyMessages = historyMessages,
                    userPrompt = userPrompt,
                    attachment = attachment,
                    onUsageReported = { apiUsage = it },
                    onStreamChunk = onStreamChunk,
                )
                return StreamReplyResult(
                    text = text,
                    usage = TokenUsageEstimator.buildTurnRecord(
                        threadId = threadId,
                        providerConfig = providerConfig,
                        usedModelId = usedModel,
                        systemPrompt = systemPrompt,
                        historyMessages = historyMessages,
                        userPrompt = userPrompt,
                        attachment = attachment,
                        assistantReply = text,
                        apiUsage = apiUsage,
                    ),
                )
            }

            AiProvider.OMNIROUTER -> {
                var apiUsage: ApiTokenUsage? = null
                val usedModel = providerConfig.resolvedOmniRouterModelId()
                val text = omniRouterClient.streamChatCompletion(
                    baseUrl = providerConfig.resolvedOmniRouterBaseUrl(),
                    apiKey = providerConfig.resolveEffectiveOmniRouterKey(),
                    modelId = usedModel,
                    systemPrompt = systemPrompt,
                    historyMessages = historyMessages,
                    userPrompt = userPrompt,
                    attachment = attachment,
                    onUsageReported = { apiUsage = it },
                    onStreamChunk = onStreamChunk,
                )
                return StreamReplyResult(
                    text = text,
                    usage = TokenUsageEstimator.buildTurnRecord(
                        threadId = threadId,
                        providerConfig = providerConfig,
                        usedModelId = usedModel,
                        systemPrompt = systemPrompt,
                        historyMessages = historyMessages,
                        userPrompt = userPrompt,
                        attachment = attachment,
                        assistantReply = text,
                        apiUsage = apiUsage,
                    ),
                )
            }

            AiProvider.GEMINI -> Unit
        }

        val primaryModel by lazy {
            // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL; LOW minimizes latency safely.
            createModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemPrompt)
        }
        val fallbackModel by lazy {
            createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemPrompt)
        }

        val chatHistory: List<Content> = historyMessages
            .takeLast(MAX_HISTORY_TURNS)
            .filter { it.content.isNotBlank() }
            .map { message ->
                val sdkRole = if (message.resolvedRole() == MessageRole.USER) "user" else "model"
                content(sdkRole) { text(message.content) }
            }

        val userContent = content("user") {
            when (attachment) {
                is ChatAttachment.Image -> {
                    image(attachment.bitmap)
                    text(userPrompt.ifBlank { "Analyze this image and explain what stands out." })
                }

                is ChatAttachment.Pdf -> {
                    inlineData(attachment.bytes, "application/pdf")
                    text(
                        userPrompt.ifBlank {
                            "Analyze this PDF document (${attachment.displayName}) and summarize the key points."
                        },
                    )
                }

                is ChatAttachment.TextDocument -> {
                    val truncationNote = if (attachment.truncated) " (truncated for size)" else ""
                    val promptLine = userPrompt.ifBlank {
                        "Analyze and summarize this document (${attachment.displayName})."
                    }
                    text(
                        "$promptLine\n\n[Attached Document: ${attachment.displayName}$truncationNote]\n\n${attachment.textContent}",
                    )
                }

                is ChatAttachment.ZipArchive -> {
                    val promptLine = userPrompt.ifBlank {
                        "Inspect this ZIP archive (${attachment.displayName}) and summarize its structure and key files."
                    }
                    text("$promptLine\n\n${attachment.extractedPayload}")
                }

                is ChatAttachment.GitHubContext -> {
                    val truncationNote = if (attachment.truncated) " (truncated for length)" else ""
                    val promptLine = userPrompt.ifBlank {
                        "Analyze this GitHub ${attachment.contextType.lowercase()} from ${attachment.repoFullName} (${attachment.displayName})."
                    }
                    text(
                        "$promptLine\n\n[GitHub ${attachment.contextType}: ${attachment.displayName}$truncationNote]\n\n${attachment.contentPayload}",
                    )
                }

                null -> {
                    text(userPrompt)
                }
            }
        }

        var usedModelName = PRIMARY_MODEL
        var capturedUsage: ApiTokenUsage? = null
        val replyText = runWithFallback(
            primary = {
                usedModelName = PRIMARY_MODEL
                primaryModel
            },
            fallback = {
                usedModelName = FALLBACK_MODEL
                fallbackModel
            },
        ) { model ->
            val accumulated = StringBuilder()
            val chat = model.startChat(history = chatHistory)
            chat.sendMessageStream(userContent).collect { chunk ->
                val meta = chunk.usageMetadata
                if (meta != null) {
                    capturedUsage = ApiTokenUsage(
                        inputTokens = meta.promptTokenCount,
                        outputTokens = meta.candidatesTokenCount ?: 0,
                        totalTokens = meta.totalTokenCount,
                        thoughtsTokens = meta.thoughtsTokenCount,
                    )
                }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onStreamChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }

        return StreamReplyResult(
            text = replyText,
            usage = TokenUsageEstimator.buildTurnRecord(
                threadId = threadId,
                providerConfig = providerConfig,
                usedModelId = usedModelName,
                systemPrompt = systemPrompt,
                historyMessages = historyMessages,
                userPrompt = userPrompt,
                attachment = attachment,
                assistantReply = replyText,
                apiUsage = capturedUsage,
            ),
        )
    }

    /**
     * Transcribes a recorded audio message into clean, punctuated chat input text.
     * Uses gemini-3.5-flash-lite (MINIMAL thinking) for low latency, with automatic
     * failover to gemini-4-hydrogen (LOW thinking) on transient errors or timeouts.
     */
    suspend fun transcribeAudio(
        audioBytes: ByteArray,
        mimeType: String,
    ): String {
        val transcriptionSystemPrompt =
            "You are a fast, accurate speech-to-text transcriber. " +
                "Transcribe the user's spoken audio faithfully into natural text with proper punctuation and capitalization. " +
                "Preserve the speaker's language. Return ONLY the verbatim transcript without quotes, timestamps, explanations, or extra commentary. " +
                "If the audio contains only silence, background noise, or no discernible speech, return an empty string."

        val fastTranscriber by lazy {
            createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, transcriptionSystemPrompt)
        }
        val backupTranscriber by lazy {
            createModel(PRIMARY_MODEL, ThinkingLevel.LOW, transcriptionSystemPrompt)
        }

        val audioContent = content("user") {
            inlineData(audioBytes, mimeType)
            text("Transcribe the spoken words in this audio recording.")
        }

        val rawTranscript = runWithFallback(
            primary = { fastTranscriber },
            fallback = { backupTranscriber },
        ) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(audioContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                }
            }
            accumulated.toString()
        }

        return rawTranscript.trim()
    }
}
