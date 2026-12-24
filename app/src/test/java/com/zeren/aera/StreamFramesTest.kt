package com.zeren.aera

import com.zeren.aera.data.muxErrorMessage
import com.zeren.aera.data.muxItemValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamFramesTest {
    @Test
    fun extractsMuxItemValuesAndErrorMessages() {
        val item = Json.parseToJsonElement("""{"type":"item","streamId":"s","value":[{"name":"fs"}]}""").jsonObject
        assertEquals("fs", muxItemValue(item)!!.toString().substringAfter("\"name\":\"").substringBefore("\""))
        assertNull(muxItemValue(Json.parseToJsonElement("""{"type":"end","streamId":"s"}""").jsonObject))
        assertNull(muxErrorMessage(item))

        val error = Json.parseToJsonElement("""{"type":"error","streamId":"s","error":{"message":"stream failed"}}""").jsonObject
        assertEquals("stream failed", muxErrorMessage(error))
        assertEquals("plain error", muxErrorMessage(Json.parseToJsonElement("""{"type":"error","message":"plain error"}""").jsonObject))
    }
}
