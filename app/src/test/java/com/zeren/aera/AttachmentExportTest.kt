package com.zeren.aera

import com.zeren.aera.data.ChatFile
import com.zeren.aera.data.DshException
import com.zeren.aera.data.extractChatFileFromSessionExport
import com.zeren.aera.data.safeAttachmentFileName
import com.zeren.aera.data.sessionExportAttachmentEntryName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class AttachmentExportTest {
    private val digest = "ab" + "c".repeat(62)

    @Test
    fun extractsChatFileFromSessionExportZip() {
        val root = Files.createTempDirectory("dsh-attachment-export").toFile()
        try {
            val zip = File(root, "session.zip")
            ZipOutputStream(zip.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("files/ab/$digest/notes.txt"))
                out.write("hello".toByteArray())
                out.closeEntry()
            }
            val names = ZipFile(zip).use { archive -> archive.entries().asSequence().map { entry -> entry.name }.toList() }
            assertEquals("files/ab/$digest/notes.txt", sessionExportAttachmentEntryName(names.asSequence(), "sha256:$digest"))
            val extracted = extractChatFileFromSessionExport(
                zip,
                ChatFile("sha256:$digest", "notes.txt", 5),
                File(root, "out"),
            )
            assertEquals("hello", extracted.readText())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun missingAttachmentAndUnsafeNamesAreHandled() {
        val root = Files.createTempDirectory("dsh-attachment-missing").toFile()
        try {
            val zip = File(root, "session.zip")
            ZipOutputStream(zip.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("session.jsonl"))
                out.closeEntry()
            }
            val failed = runCatching {
                extractChatFileFromSessionExport(zip, ChatFile("sha256:$digest", "missing.bin"), root)
            }.exceptionOrNull()
            assertTrue(failed is DshException)
            assertNull(sessionExportAttachmentEntryName(sequenceOf("session.jsonl"), "sha256:$digest"))
            assertEquals("notes.txt", safeAttachmentFileName("../notes.txt"))
        } finally {
            root.deleteRecursively()
        }
    }
}
