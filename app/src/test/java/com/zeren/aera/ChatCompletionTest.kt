package com.zeren.aera

import com.zeren.aera.data.formatQuestionWait
import com.zeren.aera.data.parseAttachWaitFrame
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatCompletionTest {
    @Test
    fun attachWaitAcceptsValueEnvelopeAndTopLevelFrame() {
        val nested = Json.parseToJsonElement("""{"type":"item","value":{"remainingMs":65000}}""").jsonObject
        val flat = Json.parseToJsonElement("""{"remainingMs":1200}""").jsonObject
        assertEquals(65000L, parseAttachWaitFrame(nested))
        assertEquals(1200L, parseAttachWaitFrame(flat))
        assertNull(parseAttachWaitFrame(Json.parseToJsonElement("{}").jsonObject))
    }

    @Test
    fun remainingWaitFormatsAsReadableCountdown() {
        assertEquals("0s remaining", formatQuestionWait(0L))
        assertEquals("1s remaining", formatQuestionWait(1000L))
        assertEquals("1m 05s remaining", formatQuestionWait(65000L))
    }
}
