package com.zeren.aera

import com.zeren.aera.data.PendingSend
import com.zeren.aera.data.PromptImage
import com.zeren.aera.data.UploadedFile
import com.zeren.aera.data.decodeOutbox
import com.zeren.aera.data.encodeOutbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxTest {
    @Test
    fun outboxRoundTripsTextImagesAndFiles() {
        val pending = PendingSend(
            requestId = "req-1",
            sessionId = "s1",
            text = "hello",
            images = listOf(PromptImage("image/png", "AAEC", "shot.png")),
            files = listOf(UploadedFile("receipt-1", "notes.txt", 12L)),
        )
        val back = decodeOutbox(encodeOutbox(mapOf("s1" to pending)))
        assertEquals(pending, back["s1"])
        assertTrue(decodeOutbox("not json").isEmpty())
    }
}
