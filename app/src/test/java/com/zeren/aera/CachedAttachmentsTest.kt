package com.zeren.aera

import com.zeren.aera.data.deleteCachedAttachmentFiles
import com.zeren.aera.data.listCachedAttachments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CachedAttachmentsTest {
    @Test
    fun listsAndDeletesOnlyFilesInsideAttachmentCache() {
        val root = Files.createTempDirectory("dsh-cached-attachments").toFile()
        val outside = Files.createTempFile("dsh-outside-attachment", ".txt").toFile()
        try {
            File(root, "digest").mkdirs()
            val nested = File(root, "digest/nested.txt").apply { writeText("hello") }
            val other = File(root, "other.bin").apply { writeBytes(ByteArray(7)) }
            outside.writeText("keep")
            val listed = listCachedAttachments(root)
            assertEquals(2, listed.size)
            assertEquals(7L, listed.first().bytes)

            assertTrue(deleteCachedAttachmentFiles(root, setOf(nested.absolutePath, outside.absolutePath)) >= 1)
            assertFalse(nested.exists())
            assertFalse(File(root, "digest").exists())
            assertTrue(other.exists())
            assertTrue(outside.exists())
            assertEquals(listOf(other.absolutePath), listCachedAttachments(root).map { it.path })
        } finally {
            root.deleteRecursively()
            outside.delete()
        }
    }
}
