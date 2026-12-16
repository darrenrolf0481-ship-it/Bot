package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.max

private const val MAX_PDF_BYTES = 15L * 1024L * 1024L // Stay well under Gemini 20MB inline limit
private const val MAX_TEXT_CHARS = 120_000
private const val MAX_ZIP_ARCHIVE_HARD_LIMIT_BYTES = 100L * 1024L * 1024L
internal const val MAX_ZIP_COMPRESSED_READ_BYTES = 8L * 1024L * 1024L
internal const val MAX_ZIP_TOTAL_DECOMPRESSED_BYTES = 4L * 1024L * 1024L
private const val MAX_ZIP_ENTRIES_VISITED = 250
private const val MAX_ZIP_MANIFEST_ENTRIES = 100
private const val MAX_ZIP_MANIFEST_CHARS = 8_000
private const val MAX_ZIP_ENTRY_NAME_CHARS = 240
private const val MAX_ZIP_ENTRIES_INSPECTED = 40
internal const val MAX_ZIP_ENTRY_BYTES = 64 * 1024
internal const val MAX_ZIP_TOTAL_CHARS = 120_000
private const val ZIP_IO_BUFFER_BYTES = 4096
private const val ZIP_STREAM_BUFFER_BYTES = 8192
private const val MAX_IMAGE_DIMENSION = 1024

private val READABLE_TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml",
    "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm",
    "css", "scss", "sql", "sh", "bash", "gradle", "properties", "toml",
    "ini", "cfg", "conf", "log", "c", "h", "cpp", "hpp", "cs", "go",
    "rs", "rb", "php", "swift", "dart", "r", "env", "gitignore",
)

enum class AttachmentKind {
    IMAGE,
    PDF,
    MARKDOWN,
    TEXT,
    ZIP,
    GITHUB,
}

sealed interface ChatAttachment {
    val uri: Uri
    val displayName: String
    val kind: AttachmentKind
    val badgeLabel: String

    data class Image(
        override val uri: Uri,
        override val displayName: String,
        val bitmap: Bitmap,
    ) : ChatAttachment {
        override val kind: AttachmentKind = AttachmentKind.IMAGE
        override val badgeLabel: String = "Photo · ${displayName.take(40)}"
    }

    data class Pdf(
        override val uri: Uri,
        override val displayName: String,
        val bytes: ByteArray,
        val sizeBytes: Long,
    ) : ChatAttachment {
        override val kind: AttachmentKind = AttachmentKind.PDF
        override val badgeLabel: String = "${displayName.take(64)} · ${formatByteSize(sizeBytes)}"
    }

    data class TextDocument(
        override val uri: Uri,
        override val displayName: String,
        override val kind: AttachmentKind,
        val textContent: String,
        val sizeBytes: Long,
        val truncated: Boolean,
    ) : ChatAttachment {
        override val badgeLabel: String = "${displayName.take(64)} · ${formatByteSize(sizeBytes)}"
    }

    data class ZipArchive(
        override val uri: Uri,
        override val displayName: String,
        val extractedPayload: String,
        val totalFiles: Int,
        val readableFiles: Int,
        val sizeBytes: Long,
        val isPartial: Boolean = false,
        val scanTruncated: Boolean = false,
    ) : ChatAttachment {
        override val kind: AttachmentKind = AttachmentKind.ZIP
        override val badgeLabel: String = when {
            scanTruncated ->
                "${displayName.take(44)} · $totalFiles+ files (partial)"
            isPartial ->
                "${displayName.take(44)} · $totalFiles ${if (totalFiles == 1) "file" else "files"} (partial)"
            else ->
                "${displayName.take(56)} · $totalFiles ${if (totalFiles == 1) "file" else "files"}"
        }
    }

    data class GitHubContext(
        override val uri: Uri,
        override val displayName: String,
        val repoFullName: String,
        val contextType: String,
        val contentPayload: String,
        val truncated: Boolean = false,
    ) : ChatAttachment {
        override val kind: AttachmentKind = AttachmentKind.GITHUB
        override val badgeLabel: String = "GitHub · ${displayName.take(56)}"
    }
}

sealed interface AttachmentLoadResult {
    data class Success(val attachment: ChatAttachment) : AttachmentLoadResult
    data class Error(val message: String) : AttachmentLoadResult
}

object AttachmentProcessor {

    suspend fun loadPhoto(context: Context, uri: Uri): AttachmentLoadResult =
        withContext(Dispatchers.IO) {
            try {
                val (name, _) = queryFileMetadata(context, uri)
                val bitmap = decodeScaledBitmap(context, uri, MAX_IMAGE_DIMENSION)
                    ?: return@withContext AttachmentLoadResult.Error("Could not decode the selected image.")
                AttachmentLoadResult.Success(
                    ChatAttachment.Image(
                        uri = uri,
                        displayName = name.ifBlank { "Image" },
                        bitmap = bitmap,
                    ),
                )
            } catch (e: Exception) {
                AttachmentLoadResult.Error(e.localizedMessage ?: "Failed to read selected image.")
            }
        }

    suspend fun loadDocument(context: Context, uri: Uri): AttachmentLoadResult =
        withContext(Dispatchers.IO) {
            try {
                val (rawName, reportedSize) = queryFileMetadata(context, uri)
                val displayName = rawName.ifBlank { "document" }
                val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
                val extension = displayName.substringAfterLast('.', "").lowercase(Locale.US)

                when {
                    mimeType == "application/pdf" || extension == "pdf" -> {
                        loadPdf(context, uri, displayName, reportedSize)
                    }

                    mimeType == "application/zip" ||
                        mimeType == "application/x-zip-compressed" ||
                        extension == "zip" -> {
                        loadZip(context, uri, displayName, reportedSize)
                    }

                    mimeType == "text/markdown" || extension == "md" || extension == "markdown" -> {
                        loadText(context, uri, displayName, AttachmentKind.MARKDOWN, reportedSize)
                    }

                    mimeType.startsWith("text/") ||
                        mimeType == "application/json" ||
                        mimeType == "application/xml" ||
                        extension in READABLE_TEXT_EXTENSIONS -> {
                        loadText(context, uri, displayName, AttachmentKind.TEXT, reportedSize)
                    }

                    else -> {
                        AttachmentLoadResult.Error(
                            "Unsupported file type ($displayName). Please choose a PDF, TXT, Markdown (.md), or ZIP file.",
                        )
                    }
                }
            } catch (e: Exception) {
                AttachmentLoadResult.Error(e.localizedMessage ?: "Failed to read selected document.")
            }
        }

    private fun loadPdf(
        context: Context,
        uri: Uri,
        displayName: String,
        reportedSize: Long,
    ): AttachmentLoadResult {
        if (reportedSize > MAX_PDF_BYTES) {
            return AttachmentLoadResult.Error("PDF is too large (max 15 MB).")
        }
        val bytes = readBoundedBytes(context, uri, MAX_PDF_BYTES.toInt())
            ?: return AttachmentLoadResult.Error("PDF exceeds the 15 MB upload limit or could not be opened.")
        if (bytes.isEmpty()) {
            return AttachmentLoadResult.Error("Selected PDF file is empty.")
        }
        return AttachmentLoadResult.Success(
            ChatAttachment.Pdf(
                uri = uri,
                displayName = displayName,
                bytes = bytes,
                sizeBytes = bytes.size.toLong(),
            ),
        )
    }

    private fun loadText(
        context: Context,
        uri: Uri,
        displayName: String,
        kind: AttachmentKind,
        reportedSize: Long,
    ): AttachmentLoadResult {
        val byteLimit = MAX_TEXT_CHARS * 2
        val initialCap = if (reportedSize in 1L..byteLimit.toLong()) reportedSize.toInt() else 8192
        val (rawBytes, hitByteLimit) = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream(initialCap)
            val buffer = ByteArray(8192)
            var total = 0
            while (total < byteLimit) {
                val read = input.read(buffer, 0, minOf(buffer.size, byteLimit - total))
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            val extraByte = if (total >= byteLimit) input.read() else -1
            out.toByteArray() to (extraByte != -1)
        } ?: return AttachmentLoadResult.Error("Could not open $displayName.")

        val safeByteLen = if (hitByteLimit) trimTrailingIncompleteUtf8(rawBytes, rawBytes.size) else rawBytes.size
        val decoded = String(rawBytes, 0, safeByteLen, StandardCharsets.UTF_8)
        if (decoded.isBlank()) {
            return AttachmentLoadResult.Error("$displayName appears to be empty.")
        }
        val truncated = hitByteLimit ||
            decoded.length > MAX_TEXT_CHARS ||
            (reportedSize > 0 && reportedSize > rawBytes.size)
        val content = if (decoded.length > MAX_TEXT_CHARS) {
            decoded.substring(0, MAX_TEXT_CHARS)
        } else {
            decoded
        }
        val effectiveSize = if (reportedSize > 0) reportedSize else rawBytes.size.toLong()
        return AttachmentLoadResult.Success(
            ChatAttachment.TextDocument(
                uri = uri,
                displayName = displayName,
                kind = kind,
                textContent = content,
                sizeBytes = effectiveSize,
                truncated = truncated,
            ),
        )
    }

    private fun loadZip(
        context: Context,
        uri: Uri,
        displayName: String,
        reportedSize: Long,
    ): AttachmentLoadResult {
        if (reportedSize > MAX_ZIP_ARCHIVE_HARD_LIMIT_BYTES) {
            return AttachmentLoadResult.Error(
                "$displayName is too large (${formatByteSize(reportedSize)}). Max ZIP archive size is ${formatByteSize(MAX_ZIP_ARCHIVE_HARD_LIMIT_BYTES)}.",
            )
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: return AttachmentLoadResult.Error("Could not open archive $displayName.")

        val extraction = inputStream.use { raw ->
            extractZipPreview(
                inputStream = raw,
                displayName = displayName,
                reportedSize = reportedSize,
            )
        }

        if (extraction.errorMessage != null) {
            return AttachmentLoadResult.Error(extraction.errorMessage)
        }

        return AttachmentLoadResult.Success(
            ChatAttachment.ZipArchive(
                uri = uri,
                displayName = displayName,
                extractedPayload = extraction.payload,
                totalFiles = extraction.totalFiles,
                readableFiles = extraction.readableFiles,
                sizeBytes = extraction.sizeBytes,
                isPartial = extraction.isPartial,
                scanTruncated = extraction.scanTruncated,
            ),
        )
    }

    internal data class ZipExtractionResult(
        val payload: String = "",
        val totalFiles: Int = 0,
        val readableFiles: Int = 0,
        val sizeBytes: Long = 0L,
        val isPartial: Boolean = false,
        val scanTruncated: Boolean = false,
        val decompressedBytesRead: Long = 0L,
        val compressedBytesRead: Long = 0L,
        val errorMessage: String? = null,
    )

    /**
     * Streams a ZIP archive with strictly bounded heap allocations and decompression budgets:
     * - Reuses a single fixed scratch buffer and a single lazily-allocated entry buffer
     *   (no per-entry ByteArrayOutputStream / toByteArray / copyOf churn).
     * - Detects binary NUL bytes before decoding UTF-8 Strings.
     * - Manually drains skipped/unread entry bytes against [maxDecompressedBytes] and
     *   [maxCompressedBytes] so large binary entries or ZIP bombs stop immediately without
     *   triggering unbounded `ZipInputStream.closeEntry()` decompression.
     */
    internal fun extractZipPreview(
        inputStream: InputStream,
        displayName: String,
        reportedSize: Long = -1L,
        maxCompressedBytes: Long = MAX_ZIP_COMPRESSED_READ_BYTES,
        maxDecompressedBytes: Long = MAX_ZIP_TOTAL_DECOMPRESSED_BYTES,
    ): ZipExtractionResult {
        val manifestLines = ArrayList<String>(minOf(MAX_ZIP_MANIFEST_ENTRIES, 32))
        val extractedSections = StringBuilder(4096)
        val scratchBuffer = ByteArray(ZIP_IO_BUFFER_BYTES)
        var reusableEntryBuffer: ByteArray? = null

        var entriesVisited = 0
        var totalFiles = 0
        var readableFiles = 0
        var totalChars = 0
        var manifestChars = 0
        var totalDecompressedBytes = 0L
        var scanTruncated = false
        var manifestTruncated = false
        var textTruncated = false

        val countingStream = CountingInputStream(BufferedInputStream(inputStream, ZIP_STREAM_BUFFER_BYTES))

        ZipInputStream(countingStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val extractionCapReached = readableFiles >= MAX_ZIP_ENTRIES_INSPECTED ||
                    totalChars >= MAX_ZIP_TOTAL_CHARS
                val manifestCapReached = manifestLines.size >= MAX_ZIP_MANIFEST_ENTRIES ||
                    manifestChars >= MAX_ZIP_MANIFEST_CHARS
                val ioBudgetExhausted = countingStream.bytesRead >= maxCompressedBytes ||
                    totalDecompressedBytes >= maxDecompressedBytes

                if (entriesVisited >= MAX_ZIP_ENTRIES_VISITED ||
                    ioBudgetExhausted ||
                    (extractionCapReached && manifestCapReached)
                ) {
                    scanTruncated = true
                    break
                }

                entriesVisited++
                var entryReachedEof = entry.isDirectory

                if (!entry.isDirectory) {
                    totalFiles++
                    val rawEntryName = entry.name
                    val safeEntryName = if (rawEntryName.length > MAX_ZIP_ENTRY_NAME_CHARS) {
                        "${rawEntryName.substring(0, MAX_ZIP_ENTRY_NAME_CHARS)}…"
                    } else {
                        rawEntryName
                    }
                    val ext = rawEntryName.substringAfterLast('.', "").lowercase(Locale.US)
                    val isHiddenMeta = rawEntryName.startsWith("__MACOSX/") ||
                        rawEntryName.substringAfterLast('/').startsWith("._")

                    if (!isHiddenMeta) {
                        val manifestLine = "- $safeEntryName"
                        if (manifestLines.size < MAX_ZIP_MANIFEST_ENTRIES &&
                            manifestChars + manifestLine.length <= MAX_ZIP_MANIFEST_CHARS
                        ) {
                            manifestLines.add(manifestLine)
                            manifestChars += manifestLine.length + 1
                        } else {
                            manifestTruncated = true
                        }

                        val isReadableCandidate = ext in READABLE_TEXT_EXTENSIONS ||
                            rawEntryName.endsWith("README", ignoreCase = true)
                        if (isReadableCandidate) {
                            val remainingChars = MAX_ZIP_TOTAL_CHARS - totalChars
                            val remainingDecomp = (maxDecompressedBytes - totalDecompressedBytes).coerceAtLeast(0L)
                            if (readableFiles < MAX_ZIP_ENTRIES_INSPECTED &&
                                remainingChars > 0 &&
                                remainingDecomp > 0L
                            ) {
                                // Bound bytes read by entry limit, remaining decompression budget,
                                // and worst-case UTF-8 byte expansion for remaining character budget.
                                val charByteCap = remainingChars.toLong().coerceAtMost(MAX_ZIP_ENTRY_BYTES.toLong()) * 4L
                                val maxReadForEntry = minOf(
                                    MAX_ZIP_ENTRY_BYTES.toLong(),
                                    remainingDecomp,
                                    charByteCap,
                                ).toInt()

                                val entryBuf = reusableEntryBuffer ?: ByteArray(MAX_ZIP_ENTRY_BYTES).also {
                                    reusableEntryBuffer = it
                                }
                                var bytesRead = 0
                                while (bytesRead < maxReadForEntry) {
                                    val read = zip.read(entryBuf, bytesRead, maxReadForEntry - bytesRead)
                                    if (read <= 0) {
                                        entryReachedEof = true
                                        break
                                    }
                                    bytesRead += read
                                    totalDecompressedBytes += read
                                    if (countingStream.bytesRead >= maxCompressedBytes) {
                                        scanTruncated = true
                                        break
                                    }
                                }

                                var entryClipped = false
                                if (!entryReachedEof && !scanTruncated) {
                                    // Peek a single byte to check if the entry actually continues past the cap.
                                    val peek = zip.read()
                                    if (peek == -1) {
                                        entryReachedEof = true
                                    } else {
                                        totalDecompressedBytes += 1L
                                        entryClipped = true
                                    }
                                }

                                if (bytesRead > 0 && !containsBinaryNull(entryBuf, bytesRead)) {
                                    val safeUtf8Len = if (entryClipped) {
                                        trimTrailingIncompleteUtf8(entryBuf, bytesRead)
                                    } else {
                                        bytesRead
                                    }
                                    if (safeUtf8Len > 0) {
                                        val text = String(entryBuf, 0, safeUtf8Len, StandardCharsets.UTF_8)
                                        if (text.isNotBlank()) {
                                            extractedSections.append("\n--- FILE: ")
                                                .append(safeEntryName)
                                                .append(" ---\n")
                                            if (text.length > remainingChars) {
                                                textTruncated = true
                                                extractedSections.append(text, 0, remainingChars)
                                                extractedSections.append("\n...[truncated]\n")
                                                totalChars += remainingChars
                                            } else if (entryClipped) {
                                                textTruncated = true
                                                extractedSections.append(text)
                                                extractedSections.append("\n...[entry truncated]\n")
                                                totalChars += text.length
                                            } else {
                                                extractedSections.append(text)
                                                extractedSections.append('\n')
                                                totalChars += text.length
                                            }
                                            readableFiles++
                                        }
                                    }
                                }
                            } else {
                                textTruncated = true
                            }
                        }
                    }
                }

                // Drain remaining bytes of this entry only within the remaining decompression/compressed
                // budgets. If draining would exceed the budget (e.g., huge binary asset or ZIP bomb),
                // stop immediately without calling closeEntry() so ZipInputStream doesn't decompress the rest.
                if (!entryReachedEof) {
                    if (scanTruncated) {
                        break
                    }
                    val drainedCleanly = drainZipEntryWithinBudget(
                        zip = zip,
                        scratchBuffer = scratchBuffer,
                        countingStream = countingStream,
                        maxCompressedBytes = maxCompressedBytes,
                        remainingDecompressedBytes = maxDecompressedBytes - totalDecompressedBytes,
                        onBytesDrained = { drained -> totalDecompressedBytes += drained },
                    )
                    if (!drainedCleanly) {
                        scanTruncated = true
                        break
                    }
                }

                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        if (totalFiles == 0) {
            return ZipExtractionResult(errorMessage = "$displayName contains no files.")
        }

        val isPartial = scanTruncated || manifestTruncated || textTruncated
        val estimatedCapacity = 512 + manifestChars + extractedSections.length
        val payloadBuilder = StringBuilder(estimatedCapacity)
        payloadBuilder.append("[Attached ZIP Archive: ").append(displayName)
        if (isPartial) payloadBuilder.append(" — PARTIAL PREVIEW")
        payloadBuilder.append("]\n")
        if (scanTruncated) {
            payloadBuilder.append("Scanned files: ").append(totalFiles)
            payloadBuilder.append("+ (stopped early after reaching preview scan limits)")
        } else {
            payloadBuilder.append("Total files: ").append(totalFiles)
        }
        payloadBuilder.append(" | Extracted text/code files: ").append(readableFiles).append('\n')
        if (isPartial) {
            payloadBuilder.append("Note: This is a partial preview of the archive due to size/entry limits.\n")
        }
        payloadBuilder.append("\nArchive contents:\n")
        for (i in 0 until manifestLines.size) {
            payloadBuilder.append(manifestLines[i]).append('\n')
        }
        if (scanTruncated || manifestTruncated) {
            payloadBuilder.append("...additional files omitted (partial archive preview)\n")
        }
        if (extractedSections.isNotEmpty()) {
            payloadBuilder.append("\nExtracted file contents:\n")
            payloadBuilder.append(extractedSections)
        } else {
            payloadBuilder.append(
                "\nNote: No plain-text or code files were found in the scanned portion; only the file manifest above is available.",
            )
        }

        // Release intermediate buffer memory before allocating the final payload String.
        extractedSections.setLength(0)
        extractedSections.trimToSize()

        val effectiveSize = when {
            reportedSize > 0L -> reportedSize
            countingStream.bytesRead > 0L -> countingStream.bytesRead
            else -> 0L
        }

        return ZipExtractionResult(
            payload = payloadBuilder.toString(),
            totalFiles = totalFiles,
            readableFiles = readableFiles,
            sizeBytes = effectiveSize,
            isPartial = isPartial,
            scanTruncated = scanTruncated,
            decompressedBytesRead = totalDecompressedBytes,
            compressedBytesRead = countingStream.bytesRead,
        )
    }

    private inline fun drainZipEntryWithinBudget(
        zip: ZipInputStream,
        scratchBuffer: ByteArray,
        countingStream: CountingInputStream,
        maxCompressedBytes: Long,
        remainingDecompressedBytes: Long,
        onBytesDrained: (Long) -> Unit,
    ): Boolean {
        var remaining = remainingDecompressedBytes
        while (remaining > 0L && countingStream.bytesRead < maxCompressedBytes) {
            val toRead = minOf(scratchBuffer.size.toLong(), remaining).toInt()
            val read = zip.read(scratchBuffer, 0, toRead)
            if (read <= 0) {
                return true
            }
            remaining -= read
            onBytesDrained(read.toLong())
        }
        if (countingStream.bytesRead >= maxCompressedBytes) {
            return false
        }
        // Check if we happened to land right on EOF without exceeding budget.
        return zip.read() == -1
    }

    internal fun containsBinaryNull(buffer: ByteArray, length: Int): Boolean {
        for (i in 0 until length) {
            if (buffer[i] == 0.toByte()) return true
        }
        return false
    }

    /**
     * Trims up to 3 trailing bytes if a UTF-8 buffer was cut mid-sequence so decoding
     * doesn't produce trailing replacement characters.
     */
    internal fun trimTrailingIncompleteUtf8(buffer: ByteArray, length: Int): Int {
        if (length <= 0) return 0
        var idx = length - 1
        var continuationCount = 0
        while (idx >= 0 && continuationCount < 3 && (buffer[idx].toInt() and 0xC0) == 0x80) {
            idx--
            continuationCount++
        }
        if (idx < 0) return 0
        val lead = buffer[idx].toInt() and 0xFF
        val expectedLength = when {
            (lead and 0x80) == 0 -> 1
            (lead and 0xE0) == 0xC0 -> 2
            (lead and 0xF0) == 0xE0 -> 3
            (lead and 0xF8) == 0xF0 -> 4
            else -> return idx // Invalid leading byte at cut boundary
        }
        val available = length - idx
        return if (available < expectedLength) idx else length
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun queryFileMetadata(context: Context, uri: Uri): Pair<String, Long> {
        var name = ""
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx).orEmpty()
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun decodeScaledBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int,
    ): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
            val maxSide = max(boundsOptions.outWidth, boundsOptions.outHeight)
            if (maxSide <= 0) return null
            var sampleSize = 1
            while (maxSide / sampleSize > maxDimension) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        } catch (_: Exception) {
            null
        }
    }
}

private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    var bytesRead: Long = 0L
        private set

    override fun read(): Int {
        val value = super.read()
        if (value != -1) bytesRead += 1L
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) bytesRead += count.toLong()
        return count
    }

    override fun skip(n: Long): Long {
        val skipped = super.skip(n)
        if (skipped > 0L) bytesRead += skipped
        return skipped
    }
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1.0) return "$bytes B"
    val mb = kb / 1024.0
    if (mb < 1.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.1f MB", mb)
}
