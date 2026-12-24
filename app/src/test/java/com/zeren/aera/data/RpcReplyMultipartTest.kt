package com.zeren.aera.data

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class RpcReplyMultipartTest {
    @Test
    fun parsesMultipartBinaryAttachmentAndJsonReplies() {
        val boundary = "dsh-boundary"
        val metadata = """{"type":"server-response","rpcId":"r1","result":{"ok":true,"value":{"absolutePath":"/w/a.bin","version":"v1","data":null,"offset":0,"eof":true},"attachments":[{"path":["data"],"codec":"bytes","part":"bytes-0"}]}}"""
        val binary = byteArrayOf(0, 1, 2, 127, -128, -1)
        val prefix = "--$boundary\r\nContent-Disposition: form-data; name=\"metadata\"\r\n\r\n$metadata\r\n--$boundary\r\nContent-Disposition: form-data; name=\"bytes-0\"\r\n\r\n"
            .toByteArray()
        val suffix = "\r\n--$boundary--\r\n".toByteArray()
        val out = ByteArrayOutputStream().apply {
            write(prefix)
            write(binary)
            write(suffix)
        }
        val body = out.toByteArray().toResponseBody("multipart/form-data; boundary=$boundary".toMediaType())
        val reply = parseRpcReply("workspaceFiles/readBytes", body)
        assertTrue(binary.contentEquals(reply.bytesAt("data")))
        assertEquals("v1", reply.value.jsonObject["version"]!!.jsonPrimitive.content)

        val jsonBody = """{"type":"server-response","rpcId":"r2","result":{"ok":true,"value":{"x":1}}}"""
            .toResponseBody("application/json".toMediaType())
        val jsonReply = parseRpcReply("test", jsonBody)
        assertEquals("1", jsonReply.value.jsonObject["x"]!!.jsonPrimitive.content)
        assertTrue(jsonReply.attachments.isEmpty())
    }
}
