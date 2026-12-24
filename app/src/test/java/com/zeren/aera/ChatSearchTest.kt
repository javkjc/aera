package com.zeren.aera

import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.messageSearchMatches
import com.zeren.aera.data.searchSnippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchTest {
    private val lines = listOf(
        ChatLine("user", "Where is the release checklist?", seq = 1),
        ChatLine("assistant", "The release is ready", seq = 2),
        ChatLine("tool_call", "shell", seq = 3, detail = "grep release notes"),
        ChatLine("tool_call", "shell", seq = 4, result = "RELEASE_OK"),
    )

    @Test
    fun searchesTextToolDetailsAndResultsCaseInsensitively() {
        assertEquals(listOf(1L, 2L, 3L, 4L), messageSearchMatches(lines, "release").map { it.seq })
        assertTrue(messageSearchMatches(lines, "  ").isEmpty())
    }

    @Test
    fun snippetKeepsTheMatchInContext() {
        val snippet = searchSnippet("a ".repeat(100) + "release checklist " + "b ".repeat(100), "release", radius = 10)
        assertTrue(snippet.contains("release"))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
    }
}
