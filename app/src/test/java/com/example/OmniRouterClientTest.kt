package com.example

import com.example.core.isValidOmniRouterBaseUrl
import com.example.core.isValidOmniRouterModelId
import com.example.core.normalizeOmniRouterBaseUrl
import com.example.data.OmniRouterClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniRouterClientTest {

    @Test
    fun baseUrlValidation_acceptsPublicHttpsEndpointsAndNormalizesTrailingSlash() {
        assertEquals(
            "https://omnirouter.app/api/v1",
            normalizeOmniRouterBaseUrl("  https://OmniRouter.App/api/v1/  "),
        )
        assertEquals(
            "https://omnirouter-api.cc/v1",
            normalizeOmniRouterBaseUrl("https://omnirouter-api.cc/v1/"),
        )
        assertEquals(
            "https://gateway.example.com:8443/v1",
            normalizeOmniRouterBaseUrl("https://gateway.example.com:8443/v1/"),
        )
        assertTrue(isValidOmniRouterBaseUrl("https://omnirouter.app/api/v1"))
    }

    @Test
    fun baseUrlValidation_rejectsCleartextAndRestrictedHostsAndUnsafeUrls() {
        assertFalse(isValidOmniRouterBaseUrl("http://omnirouter.app/api/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://localhost/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://127.0.0.1/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://10.0.0.5/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://172.16.0.1/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://192.168.1.10/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(isValidOmniRouterBaseUrl("https://user:pass@omnirouter.app/api/v1"))
        assertFalse(isValidOmniRouterBaseUrl("https://omnirouter.app/api/v1?foo=bar"))
        assertFalse(isValidOmniRouterBaseUrl("javascript:alert(1)"))
        assertNull(normalizeOmniRouterBaseUrl("https://internal.local/v1"))
    }

    @Test
    fun modelIdValidation_acceptsValidOmniRouterSlugsAndRejectsInvalidOnes() {
        assertTrue(isValidOmniRouterModelId("deepseek-v4-pro"))
        assertTrue(isValidOmniRouterModelId("gpt-4o-mini"))
        assertTrue(isValidOmniRouterModelId("anthropic/claude-sonnet-4"))
        assertFalse(isValidOmniRouterModelId(""))
        assertFalse(isValidOmniRouterModelId("bad model name"))
        assertFalse(isValidOmniRouterModelId("model?x=1"))
    }

    @Test
    fun parseModelsVerificationSummary_formatsAvailableModelCounts() {
        val twoModels = """{"object":"list","data":[{"id":"deepseek-v4-pro"},{"id":"gpt-4o-mini"}]}"""
        assertEquals(
            "Verified OmniRouter key (2 models available).",
            OmniRouterClient.parseModelsVerificationSummary(twoModels),
        )

        val oneModel = """{"object":"list","data":[{"id":"deepseek-v4-pro"}]}"""
        assertEquals(
            "Verified OmniRouter key (1 model available).",
            OmniRouterClient.parseModelsVerificationSummary(oneModel),
        )

        assertEquals(
            "OmniRouter API key verified.",
            OmniRouterClient.parseModelsVerificationSummary("""{"object":"list","data":[]}"""),
        )
    }
}
