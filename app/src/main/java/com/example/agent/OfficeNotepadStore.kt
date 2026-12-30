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
        if (rawBody.trim().length > MAX_BODY_CHARS) {
            throw AgentError("invalid_arguments", "Note exceeds $MAX_BODY_CHARS characters. Shorten it or split into titled parts.")
        }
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
        synchronized(fileLock) {
            val current = loadAll(strict = true)
            if (current.size >= MAX_NOTES) throw AgentError("full", "Notepad full. No notes removed. Ask Darren to archive or remove notes.")
            saveAll(current + note)
        }
        return note
    }

    @Synchronized
    fun deleteNote(id: String): Boolean = synchronized(fileLock) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return false
        val current = loadAll(strict = true)
        val remaining = current.filterNot { it.id == cleanId }
        if (remaining.size == current.size) return false
        saveAll(remaining)
        true
    }

    @Synchronized
    fun clearAll(): Int = synchronized(fileLock) {
        val current = loadAll()
        saveAll(emptyList())
        current.size
    }

    private fun loadAll(strict: Boolean = false): List<OfficeNote> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText(Charsets.UTF_8).trim()
            if (raw.isEmpty()) return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i)?.let { OfficeNote.fromJson(it) }
                    if (strict && entry == null) error("Unreadable note")
                    if (entry != null) add(entry)
                }
            }
        }.getOrElse {
            if (strict) throw AgentError("storage_error", "Could not read notepad safely. No changes made.")
            emptyList()
        }
    }

    private fun saveAll(notes: List<OfficeNote>) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val arr = JSONArray()
        notes.forEach { arr.put(it.toJson()) }
        val temp = File(file.parentFile, file.name + ".pending")
        try {
            temp.outputStream().use { out ->
                out.write(arr.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        runCatching {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
    }

    companion object {
        private val fileLock = Any()
        const val FILE_NAME = "office_notepad.json"
        const val MAX_NOTES = 250
        const val MAX_TITLE_CHARS = 80
        const val MAX_BODY_CHARS = 12_000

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

/** Disposable, non-executable text. Separate bounded buckets, no disk or memory-vault writes. */
internal class ReviewScratch {
    private val buckets = mutableMapOf<OfficeLane, MutableMap<String, LinkedHashMap<String, String>>>()

    @Synchronized fun flush(lane: OfficeLane) { buckets.remove(lane) }

    @Synchronized fun access(lane: OfficeLane, repo: String, operation: String, id: String, body: String): JSONObject {
        if (!lane.isCompanionOffice || !Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo) ||
            repo.split('/').any { it == "." || it == ".." }) throw AgentError("invalid_arguments", "Use an exact owner/repo.")
        val folders = buckets.getOrPut(lane) { mutableMapOf() }
        val key = repo.lowercase(java.util.Locale.ROOT)
        val result = JSONObject().put("repo", repo).put("private", true).put("ephemeral", true)
        when (operation) {
            "save" -> {
                if (body.isBlank() || body.length > 14000) throw AgentError("invalid_arguments", "Use 1-14000 characters.")
                if (key !in folders && folders.size >= 8) throw AgentError("full", "Eight scratch folders in use. Flush the session to reset.")
                val entries = folders.getOrPut(key) { linkedMapOf() }
                var removed = 0
                while (entries.size >= 64 || entries.values.sumOf { it.length } + body.length > 512000) {
                    entries.remove(entries.keys.first())
                    removed++
                }
                val entryId = UUID.randomUUID().toString()
                entries[entryId] = body
                result.put("id", entryId).put("discardedOldest", removed)
            }
            "list" -> result.put("entries", JSONArray(folders[key].orEmpty().entries.toList().asReversed().map {
                JSONObject().put("id", it.key).put("preview", it.value.take(80))
            }))
            "read" -> result.put("body", folders[key]?.get(id) ?: throw AgentError("not_found", "No private scratch entry here."))
            else -> throw AgentError("invalid_arguments", "Use save, list or read.")
        }
        return result
    }
}
