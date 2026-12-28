package com.zeren.aera

import com.zeren.aera.data.SessionLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishHelpersTest {
    @Test
    fun prettyJsonProducesMultiLineIndentedOutputAndFallsBackOnInvalidJson() {
        val formatted = prettyJson("""{"a":1,"nested":{"b":"two"}}""")
        assertTrue(formatted.contains("\n"))
        assertTrue(formatted.contains("    \"a\": 1"))
        assertTrue(formatted.contains("        \"b\": \"two\""))

        val invalid = "{not valid json"
        assertEquals(invalid, prettyJson(invalid))
    }

    @Test
    fun parseToolDetailEntriesHumanizesKeysMasksSecretsAndHandlesNestedValues() {
        val detail = """
            {
              "file_path": "/workspace/main.kt",
              "query": "settings",
              "apiKey": "sk-super-secret",
              "auth_token": "tok-123",
              "tags": ["a", "b"],
              "meta": {"retries": 2}
            }
        """.trimIndent()
        val entries = parseToolDetailEntries(detail)!!
        assertEquals(
            listOf(
                "File path" to "/workspace/main.kt",
                "Query" to "settings",
                "API key" to "••••••••",
                "Auth token" to "••••••••",
                "Tags" to "a, b",
                "Meta" to """{"retries":2}""",
            ),
            entries,
        )

        assertNull(parseToolDetailEntries(null))
        assertNull(parseToolDetailEntries("   "))
        assertNull(parseToolDetailEntries("{}"))
        assertNull(parseToolDetailEntries("[1, 2, 3]"))
        assertNull(parseToolDetailEntries("plain text"))
    }

    @Test
    fun sessionLogEntryPreviewExtractsHumanSummaryAndFallsBackCleanly() {
        val assistantEntry = SessionLogEntry(
            lineNumber = 1,
            type = "message",
            seq = 1L,
            time = 1000L,
            raw = """{"role":"assistant","text":"Done updating config."}""",
        )
        assertEquals("assistant · Done updating config.", sessionLogEntryPreview(assistantEntry))

        val toolEntry = SessionLogEntry(
            lineNumber = 2,
            type = "tool_call",
            seq = 2L,
            time = 1001L,
            raw = """{"tool":"bash","command":"./gradlew test"}""",
        )
        assertEquals("bash · ./gradlew test", sessionLogEntryPreview(toolEntry))

        val errorEntry = SessionLogEntry(
            lineNumber = 3,
            type = "error",
            seq = 3L,
            time = 1002L,
            raw = """{"status":"failed","error":"Connection timed out"}""",
        )
        assertEquals("failed · Connection timed out", sessionLogEntryPreview(errorEntry))

        val rawTextEntry = SessionLogEntry(
            lineNumber = 4,
            type = "raw",
            seq = null,
            time = null,
            raw = "line one\nline two",
        )
        assertEquals("line one line two", sessionLogEntryPreview(rawTextEntry))
    }
}
