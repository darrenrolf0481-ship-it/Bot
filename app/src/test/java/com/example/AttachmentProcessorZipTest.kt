package com.example

import com.example.data.AttachmentProcessor
import com.example.data.MAX_ZIP_ENTRY_BYTES
import com.example.data.MAX_ZIP_TOTAL_DECOMPRESSED_BYTES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AttachmentProcessorZipTest {

    @Test
    fun extractZipPreview_readsTextFilesAndSkipsBinaryFilesWithoutDecoding() {
        val zipBytes = buildZip { zos ->
            zos.putNextEntry(ZipEntry("README.md"))
            zos.write("# Hello Orbit\n".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("assets/logo.png"))
            zos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01, 0x02))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("src/Main.kt"))
            zos.write("fun main() = println(\"ready\")".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val result = AttachmentProcessor.extractZipPreview(
            inputStream = ByteArrayInputStream(zipBytes),
            displayName = "sample.zip",
        )

        assertNull(result.errorMessage)
        assertEquals(3, result.totalFiles)
        assertEquals(2, result.readableFiles)
        assertFalse(result.isPartial)
        assertFalse(result.scanTruncated)
        assertTrue(result.payload.contains("# Hello Orbit"))
        assertTrue(result.payload.contains("fun main()"))
    }

    @Test
    fun extractZipPreview_stopsImmediatelyOnZipBombOrHugeDecompressedEntry() {
        // 12 MB highly-compressible entry (compresses to ~12 KB) to simulate a ZIP bomb / huge file.
        val twelveMbChunk = ByteArray(64 * 1024) { 'A'.code.toByte() }
        val zipBytes = buildZip { zos ->
            zos.putNextEntry(ZipEntry("intro.txt"))
            zos.write("Small intro file.".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("huge_log.txt"))
            repeat(192) { // 192 * 64 KB = 12 MB
                zos.write(twelveMbChunk)
            }
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("after_bomb.txt"))
            zos.write("Should not be reached after budget stops scan.".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val result = AttachmentProcessor.extractZipPreview(
            inputStream = ByteArrayInputStream(zipBytes),
            displayName = "bomb.zip",
        )

        assertNull(result.errorMessage)
        assertTrue(result.isPartial)
        assertTrue(result.scanTruncated)
        assertTrue(
            "Expected decompressed bytes (${result.decompressedBytesRead}) to stay within budget ($MAX_ZIP_TOTAL_DECOMPRESSED_BYTES)",
            result.decompressedBytesRead <= MAX_ZIP_TOTAL_DECOMPRESSED_BYTES + 16,
        )
        assertTrue(result.payload.contains("PARTIAL PREVIEW"))
        assertTrue(result.payload.contains("Small intro file."))
        assertFalse(result.payload.contains("Should not be reached"))
    }

    @Test
    fun extractZipPreview_capsEntryCountAndBoundsLargeArchiveManifest() {
        val zipBytes = buildZip { zos ->
            for (i in 1..400) {
                zos.putNextEntry(ZipEntry("files/file_$i.txt"))
                zos.write("Line $i\n".toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }

        val result = AttachmentProcessor.extractZipPreview(
            inputStream = ByteArrayInputStream(zipBytes),
            displayName = "many_files.zip",
        )

        assertNull(result.errorMessage)
        assertTrue(result.isPartial)
        assertTrue(result.scanTruncated)
        assertTrue(result.totalFiles < 400)
        assertTrue(result.payload.contains("additional files omitted"))
    }

    @Test
    fun trimTrailingIncompleteUtf8_trimsCutMultiByteCharacterCleanly() {
        // '🚀' is 4 UTF-8 bytes: F0 9F 9A 80
        val rocketBytes = "hi🚀".toByteArray(StandardCharsets.UTF_8)
        assertEquals(6, rocketBytes.size)
        // Full string kept intact
        assertEquals(6, AttachmentProcessor.trimTrailingIncompleteUtf8(rocketBytes, 6))
        // Cut after 2 bytes of the 4-byte emoji -> trims back to "hi" (length 2)
        assertEquals(2, AttachmentProcessor.trimTrailingIncompleteUtf8(rocketBytes, 4))
        // Cut right on the leading byte -> trims back to "hi" (length 2)
        assertEquals(2, AttachmentProcessor.trimTrailingIncompleteUtf8(rocketBytes, 3))
        // Entry size constant sanity
        assertEquals(65_536, MAX_ZIP_ENTRY_BYTES)
    }

    private fun buildZip(block: (ZipOutputStream) -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            block(zos)
        }
        return out.toByteArray()
    }
}
