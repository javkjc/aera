package com.zeren.aera.data

import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressRequestBodyTest {
    @Test
    fun reportsMonotonicProgressAndWritesExactBytes() {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val reports = mutableListOf<Long>()
        val body = ProgressRequestBody(bytes, "application/json".toMediaType()) { written, total ->
            assertEquals(bytes.size.toLong(), total)
            reports.add(written)
        }
        val sink = Buffer()
        body.writeTo(sink)
        assertEquals(bytes.size.toLong(), body.contentLength())
        assertEquals(bytes.size.toLong(), sink.size)
        assertTrue(reports.isNotEmpty())
        assertEquals(bytes.size.toLong(), reports.last())
        assertTrue(reports.zipWithNext().all { (first, second) -> second >= first })
    }
}
