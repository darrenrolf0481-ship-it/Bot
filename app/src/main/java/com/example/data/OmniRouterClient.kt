package com.example.data

import com.example.core.DEFAULT_OMNIROUTER_BASE_URL
import com.example.core.normalizeOmniRouterBaseUrl
import com.example.model.ApiTokenUsage
import com.example.model.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Streaming HTTP client for OmniRouter's OpenAI-compatible Chat Completions API
 * and live `/models` verification endpoint. Enforces public HTTPS endpoints and
 * never logs API keys or Authorization headers.
 */
class OmniRouterClient(
    private val openRouterTransport: OpenRouterClient = OpenRouterClient(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build(),
) {

    suspend fun verifyApiKey(
        baseUrl: String,
        apiKey: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an OmniRouter API key first."))
        }
        val normalizedBase = normalizeOmniRouterBaseUrl(baseUrl.ifBlank { DEFAULT_OMNIROUTER_BASE_URL })
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid HTTPS OmniRouter base URL (e.g., https://omnirouter.app/api/v1)."),
            )

        val request = Request.Builder()
            .url("$normalizedBase/models")
            .header("Authorization", "Bearer $cleanKey")
            .header("Accept", "application/json")
            .get()
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = openRouterTransport.extractErrorMessage(bodyString)
                    val message = when (response.code) {
                        401, 403 -> detail ?: "Invalid or revoked OmniRouter API key (HTTP ${response.code})."
                        404 -> detail ?: "OmniRouter /models endpoint not found (HTTP 404). Check your Base URL."
                        429 -> detail ?: "OmniRouter rate limit reached (HTTP 429). Try again shortly."
                        else -> detail ?: "OmniRouter key check failed (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IOException(message))
                }
                Result.success(parseModelsVerificationSummary(bodyString))
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(
                IOException(e.localizedMessage ?: "Network error while checking OmniRouter key.", e),
            )
        }
    }

    suspend fun streamChatCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        onUsageReported: (ApiTokenUsage) -> Unit = {},
        onStreamChunk: (accumulatedText: String) -> Unit,
    ): String {
        val normalizedBase = normalizeOmniRouterBaseUrl(baseUrl.ifBlank { DEFAULT_OMNIROUTER_BASE_URL })
            ?: throw IllegalArgumentException(
                "Invalid OmniRouter base URL. Use a public HTTPS endpoint such as https://omnirouter.app/api/v1.",
            )

        return openRouterTransport.streamOpenAiCompatibleCompletion(
            providerName = "OmniRouter",
            chatCompletionsUrl = "$normalizedBase/chat/completions",
            apiKey = apiKey,
            modelId = modelId,
            systemPrompt = systemPrompt,
            historyMessages = historyMessages,
            userPrompt = userPrompt,
            attachment = attachment,
            onUsageReported = onUsageReported,
            onStreamChunk = onStreamChunk,
        )
    }

    companion object {
        internal fun parseModelsVerificationSummary(rawBody: String): String {
            return runCatching {
                val json = JSONObject(rawBody)
                val modelsArray = json.optJSONArray("data")
                val count = modelsArray?.length() ?: 0
                when {
                    count == 1 -> "Verified OmniRouter key (1 model available)."
                    count > 1 -> "Verified OmniRouter key ($count models available)."
                    else -> "OmniRouter API key verified."
                }
            }.getOrDefault("OmniRouter API key verified.")
        }
    }
}
