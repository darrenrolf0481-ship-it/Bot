package com.example.data

import com.example.core.DEFAULT_NEURAL_MEMORY_BRAIN_ID
import com.example.core.NeuralMemoryConfig
import com.example.core.NeuralMemoryDepth
import com.example.core.NeuralMemoryType
import com.example.core.isValidNeuralBrainId
import com.example.core.normalizeNeuralMemoryBaseUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

private val NEURAL_JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private const val MAX_NEURAL_CONTEXT_CHARS = 4_000
private const val MAX_ENCODE_CONTENT_CHARS = 16_000

data class NeuralMemoryBrainStats(
    val brainId: String,
    val neuronCount: Int,
    val synapseCount: Int,
    val fiberCount: Int,
)

data class NeuralMemoryHealth(
    val status: String,
    val version: String?,
    val brainStats: NeuralMemoryBrainStats?,
    val summary: String,
)

data class NeuralMemoryQueryResult(
    val query: String,
    val depth: NeuralMemoryDepth,
    val answer: String?,
    val context: String?,
    val confidence: Double?,
    val neuronsActivated: Int,
    val fibersMatched: List<String>,
    val latencyMs: Double?,
) {
    val effectiveMemoryText: String
        get() = listOfNotNull(
            context?.trim()?.takeIf { it.isNotEmpty() },
            answer?.trim()?.takeIf { it.isNotEmpty() && it != context?.trim() },
        ).joinToString("\n\n")

    val isEmpty: Boolean
        get() = effectiveMemoryText.isBlank() && fibersMatched.isEmpty()
}

data class NeuralMemoryEncodeResult(
    val fiberId: String?,
    val neuronsCreated: Int,
    val synapsesCreated: Int,
    val message: String,
)

/**
 * HTTP client for NeuralMemory (`nhadaututtheky/neural-memory`, `nmem serve` FastAPI server):
 * - GET  /health
 * - GET  /brain/{brain_id}/stats
 * - POST /memory/query   (Spreading-activation recall with depth 0..3)
 * - POST /memory/encode  (Neuron, synapse, and fiber encoding)
 *
 * Scopes operations via `X-Brain-ID` and optionally authenticates with
 * `Authorization: Bearer <NEURAL_MEMORY_API_KEY>`. Never logs API keys.
 */
class NeuralMemoryClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build(),
) {

    suspend fun checkHealthAndStats(
        baseUrl: String,
        brainId: String,
        apiKey: String = "",
    ): Result<NeuralMemoryHealth> = withContext(Dispatchers.IO) {
        val safeUrl = normalizeNeuralMemoryBaseUrl(baseUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid public HTTPS NeuralMemory server URL."),
            )
        val safeBrain = brainId.trim().takeIf(::isValidNeuralBrainId) ?: DEFAULT_NEURAL_MEMORY_BRAIN_ID

        val healthReqBuilder = Request.Builder()
            .url("$safeUrl/health")
            .header("Accept", "application/json")
            .header("X-Brain-ID", safeBrain)
            .get()
        val cleanKey = apiKey.trim()
        if (cleanKey.isNotEmpty()) {
            healthReqBuilder.header("Authorization", "Bearer $cleanKey")
        }

        val healthCall = httpClient.newCall(healthReqBuilder.build())
        try {
            val healthBody = healthCall.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)
                    val message = when (response.code) {
                        401, 403 -> detail ?: "NeuralMemory server rejected auth (HTTP ${response.code})."
                        404 -> detail ?: "Health endpoint not found at $safeUrl/health (HTTP 404)."
                        else -> detail ?: "NeuralMemory health check failed (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IOException(message))
                }
                body
            }

            // Best-effort live brain stats check (some deployments lazy-create brains on first encode)
            val stats = fetchBrainStatsInternal(safeUrl, safeBrain, cleanKey).getOrNull()
            Result.success(parseHealthResponse(healthBody, safeBrain, stats))
        } catch (e: CancellationException) {
            healthCall.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(
                IOException(e.localizedMessage ?: "Network error contacting NeuralMemory server.", e),
            )
        }
    }

    suspend fun fetchBrainStats(config: NeuralMemoryConfig): Result<NeuralMemoryBrainStats> =
        withContext(Dispatchers.IO) {
            val safeUrl = config.normalizedBaseUrl
                ?: return@withContext Result.failure(
                    IllegalArgumentException("NeuralMemory server URL is not configured."),
                )
            fetchBrainStatsInternal(
                safeUrl = safeUrl,
                brainId = config.resolvedBrainId(),
                apiKey = config.resolveEffectiveApiKey(),
            )
        }

    private fun fetchBrainStatsInternal(
        safeUrl: String,
        brainId: String,
        apiKey: String,
    ): Result<NeuralMemoryBrainStats> {
        val encodedBrain = URLEncoder.encode(brainId, StandardCharsets.UTF_8.name())
        val reqBuilder = Request.Builder()
            .url("$safeUrl/brain/$encodedBrain/stats")
            .header("Accept", "application/json")
            .header("X-Brain-ID", brainId)
            .get()
        if (apiKey.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        val call = httpClient.newCall(reqBuilder.build())
        return try {
            call.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)
                    return Result.failure(IOException(detail ?: "Could not load brain stats (HTTP ${response.code})."))
                }
                Result.success(parseBrainStatsResponse(brainId, body))
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Failed loading brain stats.", e))
        }
    }

    suspend fun query(
        config: NeuralMemoryConfig,
        query: String,
        depthOverride: NeuralMemoryDepth? = null,
    ): Result<NeuralMemoryQueryResult> = withContext(Dispatchers.IO) {
        val safeUrl = config.normalizedBaseUrl
            ?: return@withContext Result.failure(
                IllegalArgumentException("NeuralMemory server URL is not configured."),
            )
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a query to activate memories."))
        }

        val depth = depthOverride ?: config.recallDepth
        val payload = buildQueryPayload(
            query = trimmedQuery,
            depth = depth,
            maxTokens = config.resolvedMaxTokens(),
        )

        val requestBuilder = Request.Builder()
            .url("$safeUrl/memory/query")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("X-Brain-ID", config.resolvedBrainId())
            .post(payload.toString().toRequestBody(NEURAL_JSON_MEDIA_TYPE))

        val apiKey = config.resolveEffectiveApiKey()
        if (apiKey.isNotEmpty()) {
            requestBuilder.header("Authorization", "Bearer $apiKey")
        }

        val call = httpClient.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)
                    val message = when (response.code) {
                        401, 403 -> detail ?: "NeuralMemory authentication failed (HTTP ${response.code})."
                        else -> detail ?: "NeuralMemory query failed (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IOException(message))
                }
                Result.success(parseQueryResponse(trimmedQuery, depth, body))
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Network error querying NeuralMemory.", e))
        }
    }

    suspend fun encode(
        config: NeuralMemoryConfig,
        content: String,
        memoryType: NeuralMemoryType = NeuralMemoryType.FACT,
        tags: List<String> = emptyList(),
        sessionId: String? = null,
    ): Result<NeuralMemoryEncodeResult> = withContext(Dispatchers.IO) {
        val safeUrl = config.normalizedBaseUrl
            ?: return@withContext Result.failure(
                IllegalArgumentException("NeuralMemory server URL is not configured."),
            )
        val cleanContent = content.trim().take(MAX_ENCODE_CONTENT_CHARS)
        if (cleanContent.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter memory content to encode."))
        }

        val payload = buildEncodePayload(
            content = cleanContent,
            memoryType = memoryType,
            tags = tags,
            sessionId = sessionId,
        )

        val requestBuilder = Request.Builder()
            .url("$safeUrl/memory/encode")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("X-Brain-ID", config.resolvedBrainId())
            .post(payload.toString().toRequestBody(NEURAL_JSON_MEDIA_TYPE))

        val apiKey = config.resolveEffectiveApiKey()
        if (apiKey.isNotEmpty()) {
            requestBuilder.header("Authorization", "Bearer $apiKey")
        }

        val call = httpClient.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)
                    val message = when (response.code) {
                        401, 403 -> detail ?: "NeuralMemory authentication failed (HTTP ${response.code})."
                        else -> detail ?: "NeuralMemory encode failed (HTTP ${response.code})."
                    }
                    return@withContext Result.failure(IOException(message))
                }
                Result.success(parseEncodeResponse(body))
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: Exception) {
            Result.failure(IOException(e.localizedMessage ?: "Network error encoding into NeuralMemory.", e))
        }
    }

    internal fun buildQueryPayload(
        query: String,
        depth: NeuralMemoryDepth,
        maxTokens: Int,
    ): JSONObject = JSONObject().apply {
        put("query", query)
        put("depth", depth.level)
        put("max_tokens", maxTokens)
        put("include_subgraph", false)
    }

    internal fun buildEncodePayload(
        content: String,
        memoryType: NeuralMemoryType,
        tags: List<String>,
        sessionId: String?,
    ): JSONObject = JSONObject().apply {
        put("content", content)
        val cleanTags = tags.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.distinct()
        if (cleanTags.isNotEmpty()) {
            val tagArray = JSONArray()
            cleanTags.forEach { tagArray.put(it) }
            put("tags", tagArray)
        }
        put(
            "metadata",
            JSONObject().apply {
                put("type", memoryType.apiValue)
                put("source", "grokbot-android")
                if (!sessionId.isNullOrBlank()) {
                    put("session_id", sessionId.trim())
                }
            },
        )
    }

    internal fun parseHealthResponse(
        rawBody: String,
        brainId: String,
        stats: NeuralMemoryBrainStats?,
    ): NeuralMemoryHealth {
        val statusAndVersion = runCatching {
            val root = JSONObject(rawBody)
            val status = root.optStringNonNull("status") ?: "healthy"
            val version = root.optStringNonNull("version")
            status to version
        }.getOrElse { "healthy" to null }

        val (status, version) = statusAndVersion
        val summary = buildString {
            append("NeuralMemory online (")
            append(status)
            if (!version.isNullOrBlank()) {
                append(" v").append(version)
            }
            if (stats != null) {
                append(" • brain '").append(stats.brainId).append("': ")
                append(stats.neuronCount).append(" neurons, ")
                append(stats.synapseCount).append(" synapses, ")
                append(stats.fiberCount).append(" fibers")
            } else {
                append(" • brain '").append(brainId).append("'")
            }
            append(")")
        }

        return NeuralMemoryHealth(
            status = status,
            version = version,
            brainStats = stats,
            summary = summary,
        )
    }

    internal fun parseBrainStatsResponse(brainId: String, rawBody: String): NeuralMemoryBrainStats {
        if (rawBody.isBlank()) {
            return NeuralMemoryBrainStats(brainId, 0, 0, 0)
        }
        return runCatching {
            val root = JSONObject(rawBody)
            val data = root.optJSONObject("data") ?: root
            val resolvedId = data.optStringNonNull("brain_id") ?: brainId
            val neurons = data.optIntOrNull("neuron_count") ?: data.optIntOrNull("neurons") ?: 0
            val synapses = data.optIntOrNull("synapse_count") ?: data.optIntOrNull("synapses") ?: 0
            val fibers = data.optIntOrNull("fiber_count") ?: data.optIntOrNull("fibers") ?: 0
            NeuralMemoryBrainStats(
                brainId = resolvedId,
                neuronCount = neurons.coerceAtLeast(0),
                synapseCount = synapses.coerceAtLeast(0),
                fiberCount = fibers.coerceAtLeast(0),
            )
        }.getOrElse {
            NeuralMemoryBrainStats(brainId, 0, 0, 0)
        }
    }

    internal fun parseQueryResponse(
        query: String,
        depth: NeuralMemoryDepth,
        rawBody: String,
    ): NeuralMemoryQueryResult {
        if (rawBody.isBlank()) {
            return NeuralMemoryQueryResult(query, depth, null, null, null, 0, emptyList(), null)
        }
        return runCatching {
            val root = JSONObject(rawBody)
            val data = root.optJSONObject("data") ?: root
            val answer = data.optStringNonNull("answer")
            val context = data.optStringNonNull("context")
            val confidence = data.optDoubleOrNull("confidence")
            val neuronsActivated = data.optIntOrNull("neurons_activated") ?: 0
            val latencyMs = data.optDoubleOrNull("latency_ms")

            val fibers = mutableListOf<String>()
            val fibersArr = data.optJSONArray("fibers_matched") ?: data.optJSONArray("fibers")
            if (fibersArr != null) {
                for (i in 0 until fibersArr.length()) {
                    val item = fibersArr.opt(i) ?: continue
                    val label = when (item) {
                        is String -> item.trim()
                        is JSONObject -> item.optStringNonNull("summary")
                            ?: item.optStringNonNull("content")
                            ?: item.optStringNonNull("id")
                            ?: ""
                        else -> ""
                    }
                    if (label.isNotEmpty() && label != "null") {
                        fibers.add(label)
                    }
                }
            }

            NeuralMemoryQueryResult(
                query = query,
                depth = depth,
                answer = answer,
                context = context,
                confidence = confidence,
                neuronsActivated = neuronsActivated.coerceAtLeast(0),
                fibersMatched = fibers,
                latencyMs = latencyMs,
            )
        }.getOrElse {
            NeuralMemoryQueryResult(query, depth, null, null, null, 0, emptyList(), null)
        }
    }

    internal fun parseEncodeResponse(rawBody: String): NeuralMemoryEncodeResult {
        if (rawBody.isBlank()) {
            return NeuralMemoryEncodeResult(
                fiberId = null,
                neuronsCreated = 0,
                synapsesCreated = 0,
                message = "Encoded into NeuralMemory.",
            )
        }
        return runCatching {
            val root = JSONObject(rawBody)
            val data = root.optJSONObject("data") ?: root
            val fiberId = data.optStringNonNull("fiber_id") ?: data.optStringNonNull("id")
            val neuronsCreated = data.optIntOrNull("neurons_created") ?: 0
            val synapsesCreated = data.optIntOrNull("synapses_created") ?: 0
            val message = buildString {
                append("Encoded into NeuralMemory")
                if (neuronsCreated > 0 || synapsesCreated > 0) {
                    append(" (+").append(neuronsCreated).append(" neurons, +")
                    append(synapsesCreated).append(" synapses)")
                }
                if (!fiberId.isNullOrBlank()) {
                    append(" • fiber ").append(fiberId.take(12))
                }
            }
            NeuralMemoryEncodeResult(
                fiberId = fiberId,
                neuronsCreated = neuronsCreated.coerceAtLeast(0),
                synapsesCreated = synapsesCreated.coerceAtLeast(0),
                message = message,
            )
        }.getOrElse {
            NeuralMemoryEncodeResult(
                fiberId = null,
                neuronsCreated = 0,
                synapsesCreated = 0,
                message = "Encoded into NeuralMemory.",
            )
        }
    }

    internal fun formatRecallContextBlock(result: NeuralMemoryQueryResult): String {
        val body = result.effectiveMemoryText
        if (body.isBlank()) return ""

        val headerMeta = buildList {
            add("depth=${result.depth.level}")
            if (result.neuronsActivated > 0) add("neurons=${result.neuronsActivated}")
            result.confidence?.let {
                add(String.format(Locale.US, "confidence=%.0f%%", (it * 100.0).coerceIn(0.0, 100.0)))
            }
        }.joinToString(", ")

        val sb = StringBuilder()
        sb.appendLine("[NeuralMemory Associative Recall ($headerMeta)]")
        sb.appendLine(body)
        sb.append("Use this associative memory context only when directly relevant to the user's request.")
        val formatted = sb.toString().trim()
        return if (formatted.length > MAX_NEURAL_CONTEXT_CHARS) {
            formatted.take(MAX_NEURAL_CONTEXT_CHARS - 1) + "…"
        } else {
            formatted
        }
    }

    internal fun extractErrorMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        return runCatching {
            val json = JSONObject(rawBody)
            val errObj = json.optJSONObject("error")
            errObj?.optStringNonNull("message")
                ?: json.optStringNonNull("detail")
                ?: json.optStringNonNull("message")
                ?: json.optStringNonNull("error")
        }.getOrNull()
    }

    private fun JSONObject.optStringNonNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val raw = optString(key, "").trim()
        return raw.takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
    }
}
