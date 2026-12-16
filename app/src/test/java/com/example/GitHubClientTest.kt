package com.example

import com.example.data.GitHubClient
import com.example.data.GitHubRepoRef
import com.example.data.parseGitHubRepoRef
import com.example.data.sanitizeGitHubPathSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class GitHubClientTest {

    @Test
    fun parseGitHubRepoRef_acceptsSlugsAndGitHubUrls() {
        assertEquals(
            GitHubRepoRef("kotlin", "kotlinx.coroutines"),
            parseGitHubRepoRef("kotlin/kotlinx.coroutines"),
        )
        assertEquals(
            GitHubRepoRef("TroveXsc", "grok-bot-free"),
            parseGitHubRepoRef("https://github.com/TroveXsc/grok-bot-free.git"),
        )
        assertEquals(
            GitHubRepoRef("square", "okhttp"),
            parseGitHubRepoRef("https://www.github.com/square/okhttp/blob/master/README.md"),
        )
        assertEquals(
            GitHubRepoRef("android", "compose-samples"),
            parseGitHubRepoRef("github.com/android/compose-samples"),
        )
    }

    @Test
    fun parseGitHubRepoRef_rejectsNonGitHubHostsAndUnsafeInputs() {
        assertNull(parseGitHubRepoRef("https://evil.example.com/owner/repo"))
        assertNull(parseGitHubRepoRef("jetpack compose chat"))
        assertNull(parseGitHubRepoRef("owner/.."))
        assertNull(parseGitHubRepoRef("../repo"))
        assertNull(parseGitHubRepoRef(""))
    }

    @Test
    fun sanitizeGitHubPathSegments_blocksTraversalAndInjection() {
        assertEquals(listOf("app", "src", "MainActivity.kt"), sanitizeGitHubPathSegments("/app/src/MainActivity.kt/"))
        assertEquals(emptyList<String>(), sanitizeGitHubPathSegments(""))
        assertNull(sanitizeGitHubPathSegments("../secret.env"))
        assertNull(sanitizeGitHubPathSegments("src/../../etc/passwd"))
        assertNull(sanitizeGitHubPathSegments("README.md?ref=evil"))
        assertNull(sanitizeGitHubPathSegments("src\\main\\App.kt"))
    }

    @Test
    fun decodeBase64AndBinaryDetection_workAsExpected() {
        val decoded = GitHubClient.decodeGitHubBase64("SGVsbG8g\nR2l0SHViIQ==\n")
        assertEquals("Hello GitHub!", decoded?.toString(StandardCharsets.UTF_8))
        assertFalse(GitHubClient.looksBinary("fun main() = println(\"hi\")\n".toByteArray(StandardCharsets.UTF_8)))
        assertTrue(GitHubClient.looksBinary(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x0D)))
    }
}
