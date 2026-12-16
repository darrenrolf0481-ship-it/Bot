package com.example.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ChatExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val subtitle: String,
) {
    MARKDOWN(
        label = "Markdown",
        extension = "md",
        mimeType = "text/markdown",
        subtitle = "Clean formatted notes for reading & sharing",
    ),
    JSON(
        label = "JSON",
        extension = "json",
        mimeType = "application/json",
        subtitle = "Structured archive for backup & tooling",
    ),
}

enum class ChatExportScope(val apiValue: String) {
    SINGLE_THREAD("single_thread"),
    ALL_THREADS("all_threads"),
}

data class ExportableThread(
    val thread: ChatThread,
    val messages: List<ChatMessage>,
)

data class PreparedChatExport(
    val scope: ChatExportScope,
    val format: ChatExportFormat,
    val fileName: String,
    val content: String,
    val threadCount: Int,
    val messageCount: Int,
    val targetThreadTitle: String?,
) {
    val byteSize: Int get() = content.toByteArray(StandardCharsets.UTF_8).size
}

object ChatHistoryExporter {

    private const val EXPORT_SCHEMA_VERSION = 1
    private const val EXPORT_CACHE_SUBDIR = "exports"
    private const val MAX_CACHED_EXPORT_FILES = 6

    fun prepareExport(
        threads: List<ExportableThread>,
        scope: ChatExportScope,
        format: ChatExportFormat,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): PreparedChatExport {
        val targetTitle = if (scope == ChatExportScope.SINGLE_THREAD) {
            threads.firstOrNull()?.thread?.title?.ifBlank { "Conversation" }
        } else {
            null
        }
        val content = when (format) {
            ChatExportFormat.MARKDOWN -> formatAsMarkdown(threads, scope, exportedAtMillis)
            ChatExportFormat.JSON -> formatAsJson(threads, scope, exportedAtMillis)
        }
        val fileName = buildSuggestedFileName(
            scope = scope,
            threadTitle = targetTitle,
            format = format,
            exportedAtMillis = exportedAtMillis,
        )
        val totalMessages = threads.sumOf { it.messages.size }
        return PreparedChatExport(
            scope = scope,
            format = format,
            fileName = fileName,
            content = content,
            threadCount = threads.size,
            messageCount = totalMessages,
            targetThreadTitle = targetTitle,
        )
    }

    fun formatAsMarkdown(
        threads: List<ExportableThread>,
        scope: ChatExportScope = if (threads.size <= 1) ChatExportScope.SINGLE_THREAD else ChatExportScope.ALL_THREADS,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String = buildString {
        val exportedIso = formatIsoUtc(exportedAtMillis)
        val totalMessages = threads.sumOf { it.messages.size }

        if (scope == ChatExportScope.SINGLE_THREAD && threads.size == 1) {
            val single = threads.first()
            val title = single.thread.title.trim().ifBlank { "GrokBot Conversation" }
            appendLine("# $title")
            appendLine()
            appendLine("- **Exported**: $exportedIso")
            appendLine("- **Persona**: ${single.thread.resolvedPersona().label}")
            appendLine("- **Messages**: ${single.messages.size}")
            if (single.thread.pinned) {
                appendLine("- **Pinned**: Yes")
            }
            appendLine()
            appendLine("---")
            appendLine()
            appendMessagesMarkdown(single.messages)
        } else {
            appendLine("# GrokBot Chat History Backup")
            appendLine()
            appendLine("- **Exported**: $exportedIso")
            appendLine("- **Conversations**: ${threads.size}")
            appendLine("- **Total Messages**: $totalMessages")
            appendLine()
            threads.forEachIndexed { index, item ->
                if (index > 0) {
                    appendLine()
                    appendLine("---")
                    appendLine()
                }
                val title = item.thread.title.trim().ifBlank { "Conversation ${index + 1}" }
                appendLine("## ${index + 1}. $title")
                appendLine()
                val createdStr = item.thread.createdAt?.toDate()?.time?.let(::formatIsoUtc)
                val metaParts = buildList {
                    add("Persona: ${item.thread.resolvedPersona().label}")
                    add("Messages: ${item.messages.size}")
                    if (item.thread.pinned) add("Pinned")
                    if (createdStr != null) add("Created: $createdStr")
                }
                appendLine("_${metaParts.joinToString(" · ")}_")
                appendLine()
                appendMessagesMarkdown(item.messages)
            }
        }
    }.trimEnd() + "\n"

    fun formatAsJson(
        threads: List<ExportableThread>,
        scope: ChatExportScope = if (threads.size <= 1) ChatExportScope.SINGLE_THREAD else ChatExportScope.ALL_THREADS,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", EXPORT_SCHEMA_VERSION)
        root.put("app", "GrokBot")
        root.put("scope", scope.apiValue)
        root.put("exportedAt", formatIsoUtc(exportedAtMillis))
        root.put("threadCount", threads.size)
        root.put("totalMessages", threads.sumOf { it.messages.size })

        val threadsArray = JSONArray()
        threads.forEach { item ->
            val thread = item.thread
            val threadObj = JSONObject()
            threadObj.put("id", thread.id)
            threadObj.put("title", thread.title.ifBlank { "Conversation" })
            threadObj.put("persona", thread.resolvedPersona().name)
            threadObj.put("personaLabel", thread.resolvedPersona().label)
            threadObj.put("pinned", thread.pinned)
            thread.createdAt?.toDate()?.time?.let { threadObj.put("createdAt", formatIsoUtc(it)) }
            thread.updatedAt?.toDate()?.time?.let { threadObj.put("updatedAt", formatIsoUtc(it)) }
            threadObj.put("messageCount", item.messages.size)

            val messagesArray = JSONArray()
            item.messages.forEach { msg ->
                val msgObj = JSONObject()
                msgObj.put("id", msg.id)
                msgObj.put("role", msg.resolvedRole().name.lowercase(Locale.US))
                msgObj.put("persona", msg.resolvedPersona().name)
                msgObj.put("content", msg.content)
                msgObj.put("hasAttachment", msg.hasAttachment)
                if (msg.attachmentLabel.isNotBlank()) {
                    msgObj.put("attachmentLabel", msg.attachmentLabel)
                }
                msg.createdAt?.toDate()?.time?.let { msgObj.put("createdAt", formatIsoUtc(it)) }
                messagesArray.put(msgObj)
            }
            threadObj.put("messages", messagesArray)
            threadsArray.put(threadObj)
        }
        root.put("threads", threadsArray)
        return root.toString(2) + "\n"
    }

    fun buildSuggestedFileName(
        scope: ChatExportScope,
        threadTitle: String?,
        format: ChatExportFormat,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): String {
        val dateStamp = formatFileDateStamp(exportedAtMillis)
        val baseSlug = if (scope == ChatExportScope.ALL_THREADS) {
            "grokbot-chat-backup"
        } else {
            val sanitizedTitle = sanitizeFileSlug(threadTitle.orEmpty())
            if (sanitizedTitle.isEmpty()) "grokbot-chat" else "grokbot-$sanitizedTitle"
        }
        return "$baseSlug-$dateStamp.${format.extension}"
    }

    fun sanitizeFileSlug(raw: String): String {
        val cleaned = raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return cleaned.take(40).trimEnd('-')
    }

    fun formatByteSize(bytes: Int): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    suspend fun writeToDocumentUri(
        context: Context,
        uri: Uri,
        content: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: throw IOException("Could not open destination file for writing.")
            stream.use { output ->
                output.write(content.toByteArray(StandardCharsets.UTF_8))
                output.flush()
            }
        }
    }

    suspend fun createShareableFileUri(
        context: Context,
        fileName: String,
        content: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, EXPORT_CACHE_SUBDIR)
            if (!exportDir.exists() && !exportDir.mkdirs()) {
                throw IOException("Could not prepare export cache directory.")
            }
            pruneOldCacheFiles(exportDir)

            val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
                .ifBlank { "grokbot-export.txt" }
            val outFile = File(exportDir, safeName)
            outFile.writeText(content, StandardCharsets.UTF_8)

            val authority = "${context.packageName}.fileprovider"
            FileProvider.getUriForFile(context, authority, outFile)
        }
    }

    private fun StringBuilder.appendMessagesMarkdown(messages: List<ChatMessage>) {
        if (messages.isEmpty()) {
            appendLine("_No messages in this conversation._")
            return
        }
        messages.forEachIndexed { idx, msg ->
            if (idx > 0) appendLine()
            val roleHeading = when (msg.resolvedRole()) {
                MessageRole.USER -> "You"
                MessageRole.ASSISTANT -> "GrokBot (${msg.resolvedPersona().label})"
            }
            val timestamp = msg.createdAt?.toDate()?.time?.let(::formatIsoUtc)
            if (timestamp != null) {
                appendLine("### $roleHeading · `$timestamp`")
            } else {
                appendLine("### $roleHeading")
            }
            appendLine()
            if (msg.hasAttachment) {
                val label = msg.attachmentLabel.trim().ifBlank { "Attachment" }
                appendLine("> **Attachment**: $label")
                appendLine()
            }
            appendLine(msg.content.trim())
        }
    }

    private fun pruneOldCacheFiles(exportDir: File) {
        val existing = exportDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (existing.size >= MAX_CACHED_EXPORT_FILES) {
            existing.drop(MAX_CACHED_EXPORT_FILES - 1).forEach { file ->
                runCatching { file.delete() }
            }
        }
    }

    private fun formatIsoUtc(millis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }

    private fun formatFileDateStamp(millis: Long): String {
        val formatter = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }
}
