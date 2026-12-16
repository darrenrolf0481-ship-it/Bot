package com.example

import com.example.data.ChatExportFormat
import com.example.data.ChatExportScope
import com.example.data.ChatHistoryExporter
import com.example.data.ExportableThread
import com.example.model.BotPersona
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.MessageRole
import com.google.firebase.Timestamp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ChatHistoryExporterTest {

    private val fixedExportMillis = 1_765_365_600_000L // 2025-12-10T11:20:00Z

    private fun sampleThreadOne(): ExportableThread {
        val t1 = Timestamp(Date(1_765_362_000_000L))
        val t2 = Timestamp(Date(1_765_362_060_000L))
        val thread = ChatThread(
            id = "thread_1",
            userId = "user_1",
            title = "Kotlin Coroutines Retry",
            persona = BotPersona.CODER.name,
            pinned = true,
            messageCount = 2,
            createdAt = t1,
            updatedAt = t2,
        )
        val messages = listOf(
            ChatMessage(
                id = "msg_1",
                userId = "user_1",
                threadId = "thread_1",
                role = MessageRole.USER.name,
                content = "Review this retry helper with \"exponential\" backoff.",
                persona = BotPersona.CODER.name,
                hasAttachment = true,
                attachmentLabel = "Retry.kt",
                createdAt = t1,
            ),
            ChatMessage(
                id = "msg_2",
                userId = "user_1",
                threadId = "thread_1",
                role = MessageRole.ASSISTANT.name,
                content = "```kotlin\nsuspend fun retry() {}\n```",
                persona = BotPersona.CODER.name,
                hasAttachment = false,
                createdAt = t2,
            ),
        )
        return ExportableThread(thread = thread, messages = messages)
    }

    private fun sampleThreadTwo(): ExportableThread {
        val thread = ChatThread(
            id = "thread_2",
            userId = "user_1",
            title = "Orbital Mechanics",
            persona = BotPersona.DEEP.name,
            pinned = false,
            messageCount = 1,
        )
        val messages = listOf(
            ChatMessage(
                id = "msg_3",
                userId = "user_1",
                threadId = "thread_2",
                role = MessageRole.USER.name,
                content = "Why do rockets pitch sideways?",
                persona = BotPersona.DEEP.name,
            ),
        )
        return ExportableThread(thread = thread, messages = messages)
    }

    @Test
    fun singleThreadMarkdownContainsTitleMetadataAttachmentsAndRoles() {
        val bundle = ChatHistoryExporter.prepareExport(
            threads = listOf(sampleThreadOne()),
            scope = ChatExportScope.SINGLE_THREAD,
            format = ChatExportFormat.MARKDOWN,
            exportedAtMillis = fixedExportMillis,
        )

        assertEquals(1, bundle.threadCount)
        assertEquals(2, bundle.messageCount)
        assertTrue(bundle.fileName.endsWith(".md"))
        assertTrue(bundle.content.startsWith("# Kotlin Coroutines Retry"))
        assertTrue(bundle.content.contains("- **Persona**: Code Engine"))
        assertTrue(bundle.content.contains("- **Pinned**: Yes"))
        assertTrue(bundle.content.contains("### You · `"))
        assertTrue(bundle.content.contains("> **Attachment**: Retry.kt"))
        assertTrue(bundle.content.contains("### GrokBot (Code Engine) · `"))
        assertTrue(bundle.content.contains("suspend fun retry() {}"))
    }

    @Test
    fun multiThreadMarkdownIncludesBackupHeaderAndSeparators() {
        val bundle = ChatHistoryExporter.prepareExport(
            threads = listOf(sampleThreadOne(), sampleThreadTwo()),
            scope = ChatExportScope.ALL_THREADS,
            format = ChatExportFormat.MARKDOWN,
            exportedAtMillis = fixedExportMillis,
        )

        assertEquals(2, bundle.threadCount)
        assertEquals(3, bundle.messageCount)
        assertTrue(bundle.fileName.startsWith("grokbot-chat-backup-"))
        assertTrue(bundle.fileName.endsWith(".md"))
        assertTrue(bundle.content.contains("# GrokBot Chat History Backup"))
        assertTrue(bundle.content.contains("- **Conversations**: 2"))
        assertTrue(bundle.content.contains("- **Total Messages**: 3"))
        assertTrue(bundle.content.contains("## 1. Kotlin Coroutines Retry"))
        assertTrue(bundle.content.contains("## 2. Orbital Mechanics"))
        assertTrue(bundle.content.contains("\n---\n"))
    }

    @Test
    fun jsonExportProducesValidStructuredSchemaWithEscaping() {
        val bundle = ChatHistoryExporter.prepareExport(
            threads = listOf(sampleThreadOne(), sampleThreadTwo()),
            scope = ChatExportScope.ALL_THREADS,
            format = ChatExportFormat.JSON,
            exportedAtMillis = fixedExportMillis,
        )

        assertTrue(bundle.fileName.endsWith(".json"))
        val root = JSONObject(bundle.content)
        assertEquals(1, root.getInt("schemaVersion"))
        assertEquals("GrokBot", root.getString("app"))
        assertEquals("all_threads", root.getString("scope"))
        assertEquals(2, root.getInt("threadCount"))
        assertEquals(3, root.getInt("totalMessages"))

        val threads = root.getJSONArray("threads")
        assertEquals(2, threads.length())

        val firstThread = threads.getJSONObject(0)
        assertEquals("thread_1", firstThread.getString("id"))
        assertEquals("Kotlin Coroutines Retry", firstThread.getString("title"))
        assertTrue(firstThread.getBoolean("pinned"))

        val messages = firstThread.getJSONArray("messages")
        assertEquals(2, messages.length())
        val firstMsg = messages.getJSONObject(0)
        assertEquals("user", firstMsg.getString("role"))
        assertEquals("Retry.kt", firstMsg.getString("attachmentLabel"))
        assertTrue(firstMsg.getString("content").contains("\"exponential\""))

        val secondMsg = messages.getJSONObject(1)
        assertEquals("assistant", secondMsg.getString("role"))
        assertFalse(secondMsg.getBoolean("hasAttachment"))
    }

    @Test
    fun filenameSanitizationStripsUnsafeCharsAndPreservesExtensions() {
        val fileName = ChatHistoryExporter.buildSuggestedFileName(
            scope = ChatExportScope.SINGLE_THREAD,
            threadTitle = "../../Weird: Title / With * Symbols?!",
            format = ChatExportFormat.JSON,
            exportedAtMillis = fixedExportMillis,
        )

        assertFalse(fileName.contains(".."))
        assertFalse(fileName.contains("/"))
        assertFalse(fileName.contains(":"))
        assertTrue(fileName.startsWith("grokbot-weird-title-with-symbols-"))
        assertTrue(fileName.endsWith(".json"))
    }

    @Test
    fun formatByteSizeScalesUnitsCleanly() {
        assertEquals("512 B", ChatHistoryExporter.formatByteSize(512))
        assertEquals("2.0 KB", ChatHistoryExporter.formatByteSize(2048))
        assertEquals("1.50 MB", ChatHistoryExporter.formatByteSize(1_572_864))
    }
}
