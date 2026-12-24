package com.zeren.aera

import com.zeren.aera.data.CHAT_BACKUP_SCHEMA
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.buildChatBackupArchive
import com.zeren.aera.data.chatLinesFromSessionLog
import com.zeren.aera.data.readChatBackupArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ChatBackupTest {
    @Test
    fun backupArchiveRoundTripsSessionsAndMessages() {
        val root = Files.createTempDirectory("dsh-chat-backup-test").toFile()
        try {
            val log = listOf(
                """{"type":"session","id":"s1","version":4}""",
                """{"type":"user/message","seq":1,"time":5,"data":{"source":{"kind":"user"},"content":[{"type":"text","text":"hello"}]}}""",
                """{"type":"assistant/message","seq":2,"data":{"message":{"content":[{"type":"text","text":"hi there"}]}}}""",
            ).joinToString("\n")
            val archive = File(root, "backup.zip")
            buildChatBackupArchive(
                sessions = listOf(SessionRow("s1", "Release notes", false, "/work/demo")),
                output = archive,
                exportSession = { _, file ->
                    ZipOutputStream(file.outputStream()).use { zip ->
                        zip.putNextEntry(ZipEntry("session.v4.jsonl"))
                        zip.write(log.toByteArray())
                        zip.closeEntry()
                    }
                },
            )
            ZipFile(archive).use { zip ->
                val manifest = zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().readText()
                assertTrue(manifest.contains(CHAT_BACKUP_SCHEMA))
                assertTrue(manifest.contains("sessions/0.zip"))
            }
            val restored = readChatBackupArchive(archive)
            assertEquals(1, restored.size)
            assertEquals("s1", restored[0].session.id)
            assertEquals("Release notes", restored[0].session.title)
            assertEquals(listOf("user", "assistant"), restored[0].history.lines.map { it.role })
            assertEquals("hello", restored[0].history.lines[0].text)
            assertEquals("hi there", restored[0].history.lines[1].text)
            assertEquals(2, chatLinesFromSessionLog(log).size)
        } finally {
            root.deleteRecursively()
        }
    }
}
