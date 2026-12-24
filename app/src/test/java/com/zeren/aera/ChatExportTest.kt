package com.zeren.aera

import com.zeren.aera.data.ChatFile
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.chatExportMarkdown
import com.zeren.aera.data.chatExportJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatExportTest {
    @Test
    fun markdownExportKeepsChronologyAttachmentsAndToolResults() {
        val session = SessionRow("s1", "Release notes", false, "/work/demo")
        val lines = listOf(
            ChatLine("assistant", "Second", seq = 2),
            ChatLine("user", "First", seq = 1, files = listOf(ChatFile("a1", "report.txt", 12))),
            ChatLine("tool_call", "shell", seq = 3, detail = """{"cmd":"ls"}""", result = "ok", callId = "t1"),
        )
        val text = chatExportMarkdown(session, lines, 1_785_000_000_000L)
        assertTrue(text.startsWith("# Release notes"))
        assertTrue(text.contains("- Directory: `/work/demo`"))
        assertTrue(text.indexOf("### User") < text.indexOf("### Assistant"))
        assertTrue(text.contains("_Files: report.txt_"))
        assertTrue(text.contains("```json\n{\"cmd\":\"ls\"}\n```"))
        assertTrue(text.contains("**Result**\n\nok"))
    }

    @Test
    fun jsonExportCarriesSchemaAndMessages() {
        val session = SessionRow("s1", "Release notes", false, "/work/demo")
        val lines = listOf(ChatLine("user", "Hello", seq = 1), ChatLine("assistant", "Hi", seq = 2))
        val root = Json.parseToJsonElement(chatExportJson(session, lines, 123L)).jsonObject
        assertTrue(root["schema"]!!.jsonPrimitive.content == "dsh-chat-export-v1")
        assertTrue(root["session"]!!.jsonObject["title"]!!.jsonPrimitive.content == "Release notes")
        assertTrue(root["messages"]!!.jsonArray.size == 2)
    }
}
