package com.zeren.aera

import com.zeren.aera.data.parseSessionLogEntries
import com.zeren.aera.data.prettySessionLogEntry
import com.zeren.aera.data.readRootSessionLogFromExportZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SessionLogTest {
    @Test
    fun parsesEntriesAndReadsRootLogOnlyFromExportZip() {
        val root = Files.createTempDirectory("dsh-session-log-test").toFile()
        try {
            val zip = File(root, "session.zip")
            ZipOutputStream(zip.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("subagents/child/session.v4.jsonl"))
                out.write("""{"type":"session","id":"child"}""".toByteArray())
                out.closeEntry()
                out.putNextEntry(ZipEntry("session.v4.jsonl"))
                out.write(("""{"type":"session","id":"root"}""" + "\n" + """{"type":"user/message","seq":2,"data":{"content":[]}}""").toByteArray())
                out.closeEntry()
            }
            val raw = readRootSessionLogFromExportZip(zip)
            val entries = parseSessionLogEntries(raw)
            assertEquals(2, entries.size)
            assertEquals("session", entries[0].type)
            assertEquals("user/message", entries[1].type)
            assertEquals(2L, entries[1].seq)
            assertTrue(prettySessionLogEntry(entries[0]).contains("\n"))
        } finally {
            root.deleteRecursively()
        }
    }
}
