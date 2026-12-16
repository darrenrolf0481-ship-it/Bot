package com.example

import com.example.core.NeuralMemoryDepth
import com.example.core.NeuralMemoryType
import com.example.core.isValidNeuralBrainId
import com.example.core.normalizeNeuralMemoryBaseUrl
import com.example.data.NeuralMemoryBrainStats
import com.example.data.NeuralMemoryClient
import com.example.data.NeuralMemoryQueryResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralMemoryClientTest {

    private val client = NeuralMemoryClient()

    @Test
    fun normalizeNeuralMemoryBaseUrl_acceptsPublicHttpsAndPorts() {
        assertEquals(
            "https://nmem.example.com:8000",
            normalizeNeuralMemoryBaseUrl("https://nmem.example.com:8000/"),
        )
        assertEquals(
            "https://brain.myteam.io/api",
            normalizeNeuralMemoryBaseUrl("  https://BRAIN.MyTeam.io:443/api/ "),
        )
    }

    @Test
    fun normalizeNeuralMemoryBaseUrl_rejectsCleartextPrivateAndMalformedUrls() {
        assertNull(normalizeNeuralMemoryBaseUrl("http://nmem.example.com:8000"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://localhost:8000"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://127.0.0.1:8000"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://10.0.0.5:8000"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://169.254.169.254"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://user:secret@nmem.example.com"))
        assertNull(normalizeNeuralMemoryBaseUrl("https://nmem.example.com?key=abc"))
        assertNull(normalizeNeuralMemoryBaseUrl(""))
    }

    @Test
    fun brainIdValidation_enforcesSafeIdentifierCharset() {
        assertTrue(isValidNeuralBrainId("default"))
        assertTrue(isValidNeuralBrainId("grokbot_prod-01.v2"))
        assertFalse(isValidNeuralBrainId(""))
        assertFalse(isValidNeuralBrainId("brain with spaces"))
        assertFalse(isValidNeuralBrainId("../escape"))
    }

    @Test
    fun parseHealthAndBrainStats_buildsRichSummary() {
        val stats = client.parseBrainStatsResponse(
            brainId = "work",
            rawBody = """{"brain_id":"work","neuron_count":148,"synapse_count":412,"fiber_count":37}""",
        )
        assertEquals(NeuralMemoryBrainStats("work", 148, 412, 37), stats)

        val health = client.parseHealthResponse(
            rawBody = """{"status":"healthy","version":"0.9.4"}""",
            brainId = "work",
            stats = stats,
        )
        assertEquals("healthy", health.status)
        assertEquals("0.9.4", health.version)
        assertTrue(health.summary.contains("148 neurons"))
        assertTrue(health.summary.contains("412 synapses"))
        assertTrue(health.summary.contains("37 fibers"))
    }

    @Test
    fun buildAndParseQuery_handlesSpreadingActivationSchema() {
        val payload = client.buildQueryPayload(
            query = "Why did the deployment fail yesterday?",
            depth = NeuralMemoryDepth.DEEP,
            maxTokens = 600,
        )
        assertEquals("Why did the deployment fail yesterday?", payload.getString("query"))
        assertEquals(3, payload.getInt("depth"))
        assertEquals(600, payload.getInt("max_tokens"))
        assertFalse(payload.getBoolean("include_subgraph"))

        val responseJson = """
            {
              "answer": "Deployment failed because the OAuth callback URL was mismatched.",
              "context": "Yesterday's release hit HTTP 401 due to OAuth callback mismatch on staging.",
              "confidence": 0.87,
              "neurons_activated": 14,
              "fibers_matched": ["fiber_auth_01", {"id": "fiber_deploy_02", "summary": "Staging deploy note"}],
              "latency_ms": 11.4
            }
        """.trimIndent()

        val parsed = client.parseQueryResponse(
            query = "Why did the deployment fail yesterday?",
            depth = NeuralMemoryDepth.DEEP,
            rawBody = responseJson,
        )
        assertEquals(14, parsed.neuronsActivated)
        assertEquals(0.87, parsed.confidence ?: 0.0, 0.001)
        assertEquals(11.4, parsed.latencyMs ?: 0.0, 0.01)
        assertEquals(listOf("fiber_auth_01", "Staging deploy note"), parsed.fibersMatched)
        assertTrue(parsed.effectiveMemoryText.contains("OAuth callback"))
    }

    @Test
    fun formatRecallContextBlock_includesMetricsAndCapsLength() {
        val bigResult = NeuralMemoryQueryResult(
            query = "architecture",
            depth = NeuralMemoryDepth.HABIT,
            answer = "A".repeat(5000),
            context = "B".repeat(5000),
            confidence = 0.92,
            neuronsActivated = 22,
            fibersMatched = listOf("f1"),
            latencyMs = 9.2,
        )
        val formatted = client.formatRecallContextBlock(bigResult)
        assertTrue(formatted.contains("[NeuralMemory Associative Recall (depth=2, neurons=22, confidence=92%)]"))
        assertTrue(formatted.length <= 4_000)
    }

    @Test
    fun buildAndParseEncode_handlesTypedMemoryAndTags() {
        val payload = client.buildEncodePayload(
            content = "Always run ./gradlew tests sequentially before compile_applet.",
            memoryType = NeuralMemoryType.WORKFLOW,
            tags = listOf("Android", "Gradle", "gradle"),
            sessionId = "thread_42",
        )
        assertEquals("Always run ./gradlew tests sequentially before compile_applet.", payload.getString("content"))
        val tags = payload.getJSONArray("tags")
        assertEquals(2, tags.length())
        assertEquals("android", tags.getString(0))
        assertEquals("gradle", tags.getString(1))
        val meta = payload.getJSONObject("metadata")
        assertEquals("workflow", meta.getString("type"))
        assertEquals("grokbot-android", meta.getString("source"))
        assertEquals("thread_42", meta.getString("session_id"))

        val parsed = client.parseEncodeResponse(
            """{"fiber_id":"fib_9876543210ab","neurons_created":6,"synapses_created":11}""",
        )
        assertEquals("fib_9876543210ab", parsed.fiberId)
        assertEquals(6, parsed.neuronsCreated)
        assertEquals(11, parsed.synapsesCreated)
        assertTrue(parsed.message.contains("+6 neurons"))
        assertTrue(parsed.message.contains("+11 synapses"))
    }
}
