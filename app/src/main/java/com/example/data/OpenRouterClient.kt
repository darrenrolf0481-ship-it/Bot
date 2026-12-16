package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import com.example.core.RouterModelPreset
import com.example.core.isValidOpenRouterModelId
import com.example.model.ApiTokenUsage
import com.example.model.ChatMessage
import com.example.model.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
private const val OPENROUTER_KEY_INFO_URL = "https://openrouter.ai/api/v1/auth/key"
private const val OPENROUTER_MODELS_URL = "https://openrouter.ai/api/v1/models"
private const val OPENROUTER_REFERER = "https://grokbot.aistudio.app"
private const val OPENROUTER_TITLE = "GrokBot"
private const val MAX_HISTORY_TURNS = 16
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Streaming HTTP client for OpenRouter's OpenAI-compatible Chat Completions API
 * and live API key verification endpoint. Never logs API keys or authorization headers.
 */
class OpenRouterClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build(),
) {

    suspend fun verifyApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an OpenRouter API key first."))
        }

        val request = Request.Builder()
            .url(OPENROUTER_KEY_INFO_URL)
            .header("Authorization", "Bearer $cleanKey")
            .header("HTTP-Referer", OPENROUTER_REFERER)
            .header("X-Title", OPENROUTER_TITLE)
            .get()
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(bodyString)
                    val message = when (response.code) {
                        401, 403 -> detail ?: "Invalid or revoked OpenRouter API key (HTTP ${response.code})."
                        429 -> detail ?: "OpenRouter rate limit reached (HTTP 429). Try again shortly."
                        else -> detail ?: "OpenRouter key check failed (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IOException(message))
                }

                val summary = parseKeyVerificationSummary(bodyString)
                Result.success(summary)
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Network error while checking OpenRouter key.", e))
        }
    }

    /**
     * Fetches the live OpenRouter public model catalog and returns currently available
     * zero-cost (`:free` or `prompt == "0" && completion == "0"`) models.
     */
    suspend fun fetchLiveFreeModels(): Result<List<RouterModelPreset>> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(OPENROUTER_MODELS_URL)
            .header("Accept", "application/json")
            .header("HTTP-Referer", OPENROUTER_REFERER)
            .header("X-Title", OPENROUTER_TITLE)
            .get()
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(bodyString)
                    return@withContext Result.failure(
                        IOException(detail ?: "Could not load OpenRouter models (HTTP ${response.code})."),
                    )
                }
                val models = parseFreeModelsCatalog(bodyString)
                if (models.isEmpty()) {
                    Result.failure(IOException("No free models were returned by OpenRouter right now."))
                } else {
                    Result.success(models)
                }
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Network error loading OpenRouter free models.", e))
        }
    }

    suspend fun streamChatCompletion(
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        onUsageReported: (ApiTokenUsage) -> Unit = {},
        onStreamChunk: (accumulatedText: String) -> Unit,
    ): String = streamOpenAiCompatibleCompletion(
        providerName = "OpenRouter",
        chatCompletionsUrl = OPENROUTER_CHAT_URL,
        extraHeaders = mapOf(
            "HTTP-Referer" to OPENROUTER_REFERER,
            "X-Title" to OPENROUTER_TITLE,
        ),
        includeOpenRouterUsage = true,
        apiKey = apiKey,
        modelId = modelId,
        systemPrompt = systemPrompt,
        historyMessages = historyMessages,
        userPrompt = userPrompt,
        attachment = attachment,
        onUsageReported = onUsageReported,
        onStreamChunk = onStreamChunk,
    )

    internal suspend fun streamOpenAiCompatibleCompletion(
        providerName: String,
        chatCompletionsUrl: String,
        extraHeaders: Map<String, String> = emptyMap(),
        includeOpenRouterUsage: Boolean = false,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        onUsageReported: (ApiTokenUsage) -> Unit = {},
        onStreamChunk: (accumulatedText: String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw IllegalStateException(
                "$providerName API key is missing. Open Settings to enter your key or switch back to Built-in Gemini.",
            )
        }

        val cleanModel = modelId.trim()
        if (!isValidOpenRouterModelId(cleanModel)) {
            throw IllegalArgumentException(
                "Invalid $providerName model ID \"$cleanModel\". Check the model slug in Settings.",
            )
        }

        val payloadJson = buildRequestPayload(
            modelId = cleanModel,
            systemPrompt = systemPrompt,
            historyMessages = historyMessages,
            userPrompt = userPrompt,
            attachment = attachment,
            includeOpenRouterUsage = includeOpenRouterUsage,
        )

        val requestBuilder = Request.Builder()
            .url(chatCompletionsUrl)
            .header("Authorization", "Bearer $cleanKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
        extraHeaders.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        val request = requestBuilder
            .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(request)
        try {
            call.execute().use { response ->
                val body = response.body
                if (!response.isSuccessful) {
                    val errorBody = body?.string().orEmpty()
                    val detail = extractErrorMessage(errorBody)
                    val friendly = when (response.code) {
                        401 -> detail ?: "Invalid $providerName API key (HTTP 401). Check your key in Settings."
                        402 -> detail ?: "Insufficient $providerName credits (HTTP 402)."
                        404 -> detail ?: "$providerName model \"$cleanModel\" was not found (HTTP 404)."
                        429 -> detail ?: "$providerName rate limit reached (HTTP 429). Please retry shortly."
                        else -> detail ?: "$providerName request failed (HTTP ${response.code})."
                    }
                    throw IOException(friendly)
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("application/json")) {
                    val rawJson = body?.string().orEmpty()
                    parseUsageFromPayload(rawJson)?.let(onUsageReported)
                    val unaryReply = parseNonStreamingReply(providerName, rawJson)
                    if (unaryReply.isNotEmpty()) {
                        onStreamChunk(unaryReply)
                    }
                    return@withContext unaryReply
                }

                val reader = body?.charStream()?.buffered()
                    ?: throw IOException("$providerName returned an empty response body.")

                val accumulated = StringBuilder()
                var reportedUsage: ApiTokenUsage? = null
                reader.use { buffered ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val rawLine = buffered.readLine() ?: break
                        parseUsageFromSseLine(rawLine)?.let { reportedUsage = it }
                        val parsed = parseSseLine(rawLine)
                        when (parsed) {
                            is SseParseResult.Ignore -> continue
                            is SseParseResult.Done -> break
                            is SseParseResult.Error -> throw IOException("$providerName stream error: ${parsed.message}")
                            is SseParseResult.Delta -> {
                                accumulated.append(parsed.text)
                                onStreamChunk(accumulated.toString())
                            }
                        }
                    }
                }
                reportedUsage?.let(onUsageReported)
                accumulated.toString()
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        }
    }

    private fun buildRequestPayload(
        modelId: String,
        systemPrompt: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachment: ChatAttachment?,
        includeOpenRouterUsage: Boolean,
    ): JSONObject {
        val messages = JSONArray()
        messages.put(
            JSONObject()
                .put("role", "system")
                .put("content", systemPrompt),
        )

        historyMessages
            .takeLast(MAX_HISTORY_TURNS)
            .filter { it.content.isNotBlank() }
            .forEach { msg ->
                val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
                messages.put(
                    JSONObject()
                        .put("role", role)
                        .put("content", msg.content),
                )
            }

        val currentUserMessage = JSONObject().put("role", "user")
        when (attachment) {
            is ChatAttachment.Image -> {
                val base64Jpeg = encodeBitmapToBase64Jpeg(attachment.bitmap)
                val parts = JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "text")
                            .put("text", userPrompt.ifBlank { "Analyze this image and explain what stands out." }),
                    )
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put(
                                "image_url",
                                JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg"),
                            ),
                    )
                currentUserMessage.put("content", parts)
            }

            is ChatAttachment.Pdf -> {
                val base64Pdf = Base64.encodeToString(attachment.bytes, Base64.NO_WRAP)
                val parts = JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "text")
                            .put(
                                "text",
                                userPrompt.ifBlank {
                                    "Analyze this PDF document (${attachment.displayName}) and summarize the key points."
                                },
                            ),
                    )
                    .put(
                        JSONObject()
                            .put("type", "file")
                            .put(
                                "file",
                                JSONObject()
                                    .put("filename", attachment.displayName)
                                    .put("file_data", "data:application/pdf;base64,$base64Pdf"),
                            ),
                    )
                currentUserMessage.put("content", parts)
            }

            is ChatAttachment.TextDocument -> {
                val truncationNote = if (attachment.truncated) " (truncated for size)" else ""
                val promptLine = userPrompt.ifBlank {
                    "Analyze and summarize this document (${attachment.displayName})."
                }
                currentUserMessage.put(
                    "content",
                    "$promptLine\n\n[Attached Document: ${attachment.displayName}$truncationNote]\n\n${attachment.textContent}",
                )
            }

            is ChatAttachment.ZipArchive -> {
                val promptLine = userPrompt.ifBlank {
                    "Inspect this ZIP archive (${attachment.displayName}) and summarize its structure and key files."
                }
                currentUserMessage.put("content", "$promptLine\n\n${attachment.extractedPayload}")
            }

            is ChatAttachment.GitHubContext -> {
                val truncationNote = if (attachment.truncated) " (truncated for length)" else ""
                val promptLine = userPrompt.ifBlank {
                    "Analyze this GitHub ${attachment.contextType.lowercase()} from ${attachment.repoFullName} (${attachment.displayName})."
                }
                currentUserMessage.put(
                    "content",
                    "$promptLine\n\n[GitHub ${attachment.contextType}: ${attachment.displayName}$truncationNote]\n\n${attachment.contentPayload}",
                )
            }

            null -> {
                currentUserMessage.put("content", userPrompt)
            }
        }

        messages.put(currentUserMessage)

        val root = JSONObject()
            .put("model", modelId)
            .put("stream", true)
            .put("messages", messages)
        if (includeOpenRouterUsage) {
            root.put("usage", JSONObject().put("include", true))
        }
        return root
    }

    private fun encodeBitmapToBase64Jpeg(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    internal fun extractErrorMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return runCatching {
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optNonNullString("message")?.takeIf { it.isNotBlank() }
                ?: json.optNonNullString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun parseKeyVerificationSummary(rawBody: String): String {
        return runCatching {
            val data = JSONObject(rawBody).optJSONObject("data")
            val label = data?.optNonNullString("label").orEmpty().trim()
            val isFreeTier = data?.optBoolean("is_free_tier", false) ?: false
            when {
                label.isNotBlank() -> "Verified OpenRouter key ($label)."
                isFreeTier -> "Verified OpenRouter key (Free tier)."
                else -> "OpenRouter API key verified."
            }
        }.getOrDefault("OpenRouter API key verified.")
    }

    private fun parseNonStreamingReply(providerName: String, rawBody: String): String {
        if (rawBody.isBlank()) return ""
        val json = runCatching { JSONObject(rawBody) }.getOrNull() ?: return ""
        val err = json.optJSONObject("error")?.optNonNullString("message")
        if (!err.isNullOrBlank()) {
            throw IOException("$providerName error: $err")
        }
        val choices = json.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""
        val message = choices.optJSONObject(0)?.optJSONObject("message") ?: return ""
        return message.optNonNullString("content").orEmpty()
    }

    internal sealed interface SseParseResult {
        data object Ignore : SseParseResult
        data object Done : SseParseResult
        data class Delta(val text: String) : SseParseResult
        data class Error(val message: String) : SseParseResult
    }

    companion object {
        internal fun parseSseLine(rawLine: String): SseParseResult {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(":") || !line.startsWith("data:")) {
                return SseParseResult.Ignore
            }
            val data = line.removePrefix("data:").trim()
            if (data == "[DONE]") {
                return SseParseResult.Done
            }
            val chunkJson = runCatching { JSONObject(data) }.getOrNull()
                ?: return SseParseResult.Ignore
            val streamError = chunkJson.optJSONObject("error")?.optNonNullString("message")
            if (!streamError.isNullOrBlank()) {
                return SseParseResult.Error(streamError)
            }
            val choices = chunkJson.optJSONArray("choices") ?: return SseParseResult.Ignore
            if (choices.length() == 0) return SseParseResult.Ignore
            val delta = choices.optJSONObject(0)?.optJSONObject("delta")
                ?: return SseParseResult.Ignore
            val token = delta.optNonNullString("content")
            return if (!token.isNullOrEmpty()) {
                SseParseResult.Delta(token)
            } else {
                SseParseResult.Ignore
            }
        }

        internal fun parseUsageFromSseLine(rawLine: String): ApiTokenUsage? {
            val line = rawLine.trim()
            if (!line.startsWith("data:")) return null
            val data = line.removePrefix("data:").trim()
            if (data.isEmpty() || data == "[DONE]") return null
            return parseUsageFromPayload(data)
        }

        internal fun parseUsageFromPayload(rawJson: String): ApiTokenUsage? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val usage = root.optJSONObject("usage") ?: return null
            val promptTokens = usage.optInt("prompt_tokens", -1)
                .takeIf { it >= 0 }
                ?: usage.optInt("input_tokens", 0).coerceAtLeast(0)
            val completionTokens = usage.optInt("completion_tokens", -1)
                .takeIf { it >= 0 }
                ?: usage.optInt("output_tokens", 0).coerceAtLeast(0)
            val totalTokens = usage.optInt("total_tokens", promptTokens + completionTokens)
                .coerceAtLeast(promptTokens + completionTokens)
            if (totalTokens <= 0 && promptTokens <= 0 && completionTokens <= 0) return null

            val reportedCost = if (usage.has("cost") && !usage.isNull("cost")) {
                usage.optDouble("cost", Double.NaN).takeIf { !it.isNaN() && it >= 0.0 }
            } else {
                null
            }
            return ApiTokenUsage(
                inputTokens = promptTokens,
                outputTokens = completionTokens,
                totalTokens = totalTokens,
                reportedCostUsd = reportedCost,
            )
        }

        internal fun parseFreeModelsCatalog(rawBody: String, maxCount: Int = 18): List<RouterModelPreset> {
            val data = runCatching { JSONObject(rawBody).optJSONArray("data") }.getOrNull()
                ?: return emptyList()
            val results = LinkedHashMap<String, RouterModelPreset>()
            results["openrouter/free"] = RouterModelPreset(
                id = "openrouter/free",
                label = "Auto Free Router",
                isFree = true,
            )

            for (i in 0 until data.length()) {
                if (results.size >= maxCount) break
                val item = data.optJSONObject(i) ?: continue
                val id = item.optNonNullString("id")?.trim().orEmpty()
                if (id.isEmpty() || !isValidOpenRouterModelId(id) || results.containsKey(id)) continue

                val pricing = item.optJSONObject("pricing")
                val promptPrice = pricing?.optNonNullString("prompt")?.trim()?.toDoubleOrNull()
                val completionPrice = pricing?.optNonNullString("completion")?.trim()?.toDoubleOrNull()
                val isZeroPriced = promptPrice == 0.0 && completionPrice == 0.0
                if (!id.endsWith(":free", ignoreCase = true) && !isZeroPriced) continue

                val rawName = item.optNonNullString("name")?.trim().orEmpty()
                val cleanLabel = formatShortModelLabel(id, rawName)
                results[id] = RouterModelPreset(id = id, label = cleanLabel, isFree = true)
            }
            return results.values.toList()
        }

        private fun formatShortModelLabel(id: String, rawName: String): String {
            val base = rawName
                .substringAfter(": ", rawName)
                .replace("(free)", "", ignoreCase = true)
                .trim()
                .ifBlank { id.substringAfter('/').removeSuffix(":free") }
            return if (base.length <= 26) base else "${base.take(24).trimEnd()}…"
        }
    }
}

private fun JSONObject.optNonNullString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "")
}
