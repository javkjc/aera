package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class DshEventTest {
    private val client = DshClient(DshLink("host", 3080, "t", "http://host:3080"))

    @Test
    fun userMessageWithImageAndTextParsesBoth() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":5,"time":123,"data":{"content":[
                {"type":"image","attachment":{"attachmentId":"sha256:abc","mediaType":"image/jpeg",
                 "width":10,"height":20,"bytes":3,"name":"x.jpg"}},
                {"type":"text","text":"hello"}]}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals("user", lines[0].role)
        assertEquals("hello", lines[0].text)
        assertEquals(1, lines[0].images.size)
        val image = lines[0].images[0]
        assertEquals("sha256:abc", image.attachmentId)
        assertEquals("image/jpeg", image.mediaType)
        assertEquals(10, image.width)
        assertEquals(20, image.height)
        assertEquals("x.jpg", image.name)
        assertNotNull(Json.parseToJsonElement(image.refJson).jsonObject["attachmentId"])
    }

    @Test
    fun imageOnlyUserMessageStillProducesALine() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":6,"time":124,"data":{"content":[
                {"type":"image","attachment":{"attachmentId":"sha256:def","mediaType":"image/png"}}]}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals("", lines[0].text)
        assertEquals(1, lines[0].images.size)
        assertEquals("sha256:def", lines[0].images[0].attachmentId)
    }

    @Test
    fun textOnlyUserMessageHasNoImages() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":7,"data":{"content":[{"type":"text","text":"hi"}]}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals(0, lines[0].images.size)
    }

    @Test
    fun filePartParsesIntoChatFile() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":8,"time":125,"data":{"source":{"kind":"user"},"content":[
                {"type":"file","attachment":{"attachmentId":"sha256:file1","name":"note.txt","bytes":237}},
                {"type":"text","text":"see file"}]}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals("see file", lines[0].text)
        assertEquals(1, lines[0].files.size)
        assertEquals("note.txt", lines[0].files[0].name)
        assertEquals(237L, lines[0].files[0].bytes)
    }

    @Test
    fun timeContextSystemMessageIsNotShownAsBlankBubble() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":9,"data":{"source":{"kind":"time-context"},"content":[
                {"type":"text","text":"<system-reminder>time</system-reminder>"}]}}""",
        ).jsonObject
        assertEquals(0, client.parseEvent(event).size)
    }

    @Test
    fun systemReminderOnlyUserMessageIsSkipped() {
        val event = Json.parseToJsonElement(
            """{"type":"user/message","seq":10,"data":{"source":{"kind":"user"},"content":[
                {"type":"text","text":"<system-reminder>time</system-reminder>"}]}}""",
        ).jsonObject
        assertEquals(0, client.parseEvent(event).size)
    }

    @Test
    fun toolResultFoldsIntoItsToolCallByCallId() {
        val callEvent = Json.parseToJsonElement(
            """{"type":"assistant/message","seq":11,"time":126,"data":{"message":{"content":[
                {"type":"tool-call","id":"call_1","name":"pwsh","arguments":"{\"command\":\"echo hi\"}"}]}}}""",
        ).jsonObject
        val resultEvent = Json.parseToJsonElement(
            """{"type":"tool/result","seq":12,"time":127,"data":{"message":{
                "role":"tool","toolCallId":"call_1","isError":false,
                "content":[{"type":"text","text":"hi\n[exit code: 0]"}]}}}""",
        ).jsonObject
        val call = client.parseEvent(callEvent).single()
        assertEquals("call_1", call.callId)
        val result = client.parseEvent(resultEvent).single()
        assertEquals("tool_result", result.role)
        assertEquals("call_1", result.callId)
        val folded = client.foldToolResults(listOf(call, result))
        assertEquals(1, folded.size)
        assertEquals("hi\n[exit code: 0]", folded.single().result)
        assertFalse(folded.single().resultIsError)
    }

    @Test
    fun assistantMessageWithTextAndImageAttachmentParsesBoth() {
        val event = Json.parseToJsonElement(
            """{"type":"assistant/message","seq":13,"time":128,"data":{"message":{"content":[
                {"type":"text","text":"Here is the chart:"},
                {"type":"image","attachment":{"attachmentId":"sha256:img1","mediaType":"image/png",
                 "width":320,"height":240,"name":"chart.png"}}]}}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals("assistant", lines[0].role)
        assertEquals("Here is the chart:", lines[0].text)
        assertEquals(1, lines[0].images.size)
        assertEquals("sha256:img1", lines[0].images[0].attachmentId)
        assertEquals("image/png", lines[0].images[0].mediaType)
        assertEquals(320, lines[0].images[0].width)
        assertEquals(240, lines[0].images[0].height)
        assertEquals("chart.png", lines[0].images[0].name)
    }

    @Test
    fun assistantMessageImageOnlyProducesAssistantLineWithImages() {
        val event = Json.parseToJsonElement(
            """{"type":"assistant/message","seq":14,"time":129,"data":{"message":{"content":[
                {"type":"image","mediaType":"image/jpeg","data":"AQID"}]}}}""",
        ).jsonObject
        val lines = client.parseEvent(event)
        assertEquals(1, lines.size)
        assertEquals("assistant", lines[0].role)
        assertEquals("", lines[0].text)
        assertEquals(1, lines[0].images.size)
        assertEquals("image/jpeg", lines[0].images[0].mediaType)
    }
}
