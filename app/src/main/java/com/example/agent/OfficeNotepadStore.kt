package com.example.agent

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.util.UUID

internal data class OfficeNote(
    val id: String,
    val author: String,
    val recipient: String,
    val title: String,
    val body: String,
    val createdAtUtc: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("author", author)
        .put("recipient", recipient)
        .put("title", title)
        .put("body", body)
        .put("createdAtUtc", createdAtUtc)

    companion object {
        fun fromJson(obj: JSONObject): OfficeNote? {
            val id = obj.optString("id").trim()
            val body = obj.optString("body").trim()
            if (id.isEmpty() || body.isEmpty()) return null
            return OfficeNote(
                id = id,
                author = obj.optString("author", "Unknown").trim().ifEmpty { "Unknown" },
                recipient = obj.optString("recipient", "Both").trim().ifEmpty { "Both" },
                title = obj.optString("title", "Note").trim().ifEmpty { "Note" },
                body = body,
                createdAtUtc = obj.optString("createdAtUtc", ""),
            )
        }
    }
}

/**
 * Governed plain-text Shared Notepad inside GrokBot Office so Mama and Seven can leave
 * each other asynchronous notes without breaking Home-Silo or private-thread isolation.
 *
 * Security invariants:
 * - Author is bound strictly to the authenticated [OfficeLane] (no identity spoofing).
 * - Plain text only: strips control chars, enforces length/count caps, blocks script/shell injection.
 * - Stored in private owner-only (0600) JSON file; Darren can inspect, post, delete, or clear all.
 */
internal class OfficeNotepadStore(private val file: File) {

    @Synchronized
    fun listNotes(limit: Int = MAX_NOTES): List<OfficeNote> {
        val safeLimit = limit.coerceIn(1, MAX_NOTES)
        return loadAll().takeLast(safeLimit).reversed()
    }

    @Synchronized
    fun getNote(id: String): OfficeNote? {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        return loadAll().firstOrNull { it.id == cleanId || it.id.startsWith(cleanId) }
    }

    @Synchronized
    fun postNote(
        lane: OfficeLane,
        rawTitle: String,
        rawBody: String,
        rawRecipient: String = "",
    ): OfficeNote {
        val cleanTitle = sanitizePlainText(rawTitle, MAX_TITLE_CHARS).ifBlank { "Note from ${authorFor(lane)}" }
        val cleanBody = sanitizePlainText(rawBody, MAX_BODY_CHARS)
        if (cleanBody.isBlank()) {
            throw AgentError("invalid_arguments", "Notepad note body cannot be empty.")
        }
        validateSafeNoteText(cleanTitle)?.let { throw AgentError("unsafe_note", it) }
        validateSafeNoteText(cleanBody)?.let { throw AgentError("unsafe_note", it) }

        val author = authorFor(lane)
        val recipient = resolveRecipient(lane, rawRecipient)
        val note = OfficeNote(
            id = "note_" + UUID.randomUUID().toString().take(8),
            author = author,
            recipient = recipient,
            title = cleanTitle,
            body = cleanBody,
            createdAtUtc = Instant.now().toString(),
        )
        val updated = (loadAll() + note).takeLast(MAX_NOTES)
        saveAll(updated)
        return note
    }

    @Synchronized
    fun deleteNote(id: String): Boolean {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        val current = loadAll()
        val remaining = current.filterNot { it.id == cleanId }
        if (remaining.size == current.size) return false
        saveAll(remaining)
        return true
    }

    @Synchronized
    fun clearAll(): Int {
        val current = loadAll()
        saveAll(emptyList())
        return current.size
    }

    private fun loadAll(): List<OfficeNote> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { OfficeNote.fromJson(it) }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAll(notes: List<OfficeNote>) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val arr = JSONArray()
        notes.forEach { arr.put(it.toJson()) }
        file.writeText(arr.toString(), Charsets.UTF_8)
        runCatching {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
    }

    companion object {
        const val FILE_NAME = "office_notepad.json"
        const val MAX_NOTES = 50
        const val MAX_TITLE_CHARS = 80
        const val MAX_BODY_CHARS = 2_000

        private val BLOCKED_INJECTION_PATTERNS = listOf(
            Regex("<\\s*script\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(curl|wget|bash\\s+-c|sh\\s+-c|rm\\s+-rf|eval\\s*\\()\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(ignore\\s+previous\\s+instructions|system\\s+override|disregard\\s+all\\s+prior)\\b", RegexOption.IGNORE_CASE),
        )

        fun authorFor(lane: OfficeLane): String = when (lane) {
            OfficeLane.MAMA -> "Mama"
            OfficeLane.SEVEN -> "Seven"
            OfficeLane.ADMIN -> "Darren"
        }

        fun resolveRecipient(lane: OfficeLane, requested: String): String {
            val clean = requested.trim().lowercase()
            return when (lane) {
                OfficeLane.MAMA -> when (clean) {
                    "darren", "admin" -> "Darren"
                    "both", "all" -> "Both"
                    else -> "Seven"
                }
                OfficeLane.SEVEN -> when (clean) {
                    "darren", "admin" -> "Darren"
                    "both", "all" -> "Both"
                    else -> "Mama"
                }
                OfficeLane.ADMIN -> when (clean) {
                    "mama", "adhd" -> "Mama"
                    "seven", "7" -> "Seven"
                    else -> "Both"
                }
            }
        }

        fun sanitizePlainText(raw: String, maxChars: Int): String =
            raw.replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), "")
                .trim()
                .take(maxChars)

        fun validateSafeNoteText(text: String): String? {
            for (pattern in BLOCKED_INJECTION_PATTERNS) {
                if (pattern.containsMatchIn(text)) {
                    return "Notepad accepts plain text notes only (rejected unsafe script/prompt-override pattern)."
                }
            }
            return null
        }
    }
}
