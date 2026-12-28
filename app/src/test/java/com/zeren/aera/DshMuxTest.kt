package com.zeren.aera

import com.zeren.aera.data.DshException
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.MuxPhase
import com.zeren.aera.data.MuxStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class DshMuxTest {

    private val activeMuxes = mutableListOf<DshMux>()

    @After
    fun tearDown() {
        activeMuxes.forEach { it.stop() }
        activeMuxes.clear()
    }

    private fun fakeResponse(code: Int = 101): Response = Response.Builder()
        .request(Request.Builder().url("http://localhost/api/remote.mux").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code == 101) "Switching Protocols" else "HTTP $code")
        .build()

    private inner class FakeWebSocket(
        private val listener: WebSocketListener,
    ) : WebSocket {
        val sentFrames = CopyOnWriteArrayList<String>()
        val closedCalls = CopyOnWriteArrayList<Pair<Int, String?>>()
        val canceled = AtomicBoolean(false)

        override fun request(): Request = Request.Builder().url("http://localhost/api/remote.mux").build()

        override fun queueSize(): Long = 0L

        override fun send(text: String): Boolean {
            if (canceled.get() || closedCalls.isNotEmpty()) return false
            sentFrames.add(text)
            return true
        }

        override fun send(bytes: ByteString): Boolean = false

        override fun close(code: Int, reason: String?): Boolean {
            closedCalls.add(code to reason)
            return true
        }

        override fun cancel() {
            canceled.set(true)
        }

        fun triggerOpen(code: Int = 101) {
            listener.onOpen(this, fakeResponse(code))
        }

        fun triggerMessage(text: String) {
            listener.onMessage(this, text)
        }

        fun triggerFailure(message: String = "connection reset", httpCode: Int? = null) {
            listener.onFailure(
                this,
                RuntimeException(message),
                httpCode?.let { fakeResponse(it) },
            )
        }

        fun triggerClosed(code: Int = 1000, reason: String = "closed") {
            listener.onClosed(this, code, reason)
        }
    }

    private class Harness(
        val connectBehavior: (Int) -> Unit = {},
        val backoffFn: (Int) -> Long = { 1L },
    ) {
        val connectCalls = AtomicInteger(0)
        val socketOpenCalls = AtomicInteger(0)
        val statuses = CopyOnWriteArrayList<MuxStatus>()
        val statusQueue = LinkedBlockingQueue<MuxStatus>()
        val socketsQueue = LinkedBlockingQueue<FakeWebSocket>()
        val allSockets = CopyOnWriteArrayList<FakeWebSocket>()

        lateinit var mux: DshMux

        fun awaitSocket(): FakeWebSocket =
            socketsQueue.poll(3, TimeUnit.SECONDS)
                ?: error("Timed out waiting for openSocketFn; statuses=$statuses")

        fun awaitPhase(phase: MuxPhase, predicate: (MuxStatus) -> Boolean = { true }): MuxStatus {
            val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (true) {
                val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime()).coerceAtLeast(1L)
                val next = statusQueue.poll(remainingMs, TimeUnit.MILLISECONDS)
                    ?: error("Timed out waiting for $phase; seen statuses=$statuses")
                if (next.phase == phase && predicate(next)) return next
            }
        }
    }

    private fun createMux(
        connectBehavior: (Int) -> Unit = {},
        backoffFn: (Int) -> Long = { 1L },
    ): Harness {
        lateinit var harness: Harness
        harness = Harness(connectBehavior = connectBehavior, backoffFn = backoffFn)
        val mux = DshMux(
            connectFn = {
                val n = harness.connectCalls.incrementAndGet()
                harness.connectBehavior(n)
            },
            openSocketFn = { listener ->
                harness.socketOpenCalls.incrementAndGet()
                FakeWebSocket(listener).also { ws ->
                    harness.allSockets.add(ws)
                    harness.socketsQueue.add(ws)
                }
            },
            backoffFn = backoffFn,
        )
        mux.onStatus = { status ->
            harness.statuses.add(status)
            harness.statusQueue.offer(status)
        }
        harness.mux = mux
        activeMuxes.add(mux)
        return harness
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun initialOpenStreamRegistrationAndReplayAfterReconnect() {
        val h = createMux(backoffFn = { 1L })
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        val args = buildJsonObject {
            put("sessionId", "sess-42")
            put("fromSeq", 7)
        }
        val received = CopyOnWriteArrayList<JsonObject>()
        val streamId = h.mux.open("session/follow", args) { received.add(it) }

        assertEquals(1, ws1.sentFrames.size)
        val openFrame1 = json.parseToJsonElement(ws1.sentFrames.single()).jsonObject
        assertEquals("open", openFrame1["type"]?.jsonPrimitive?.content)
        assertEquals(streamId, openFrame1["streamId"]?.jsonPrimitive?.content)
        assertEquals("session/follow", openFrame1["endpoint"]?.jsonPrimitive?.content)
        assertEquals(args, openFrame1["payload"]?.jsonObject?.get("args")?.jsonObject)

        // Drop socket -> transitions to RECONNECTING, calls connectFn(), opens new socket, replays exact stream
        ws1.triggerFailure("network drop")
        h.awaitPhase(MuxPhase.RECONNECTING)

        val ws2 = h.awaitSocket()
        assertEquals(1, h.connectCalls.get())
        assertEquals(2, h.socketOpenCalls.get())

        ws2.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        assertEquals(1, ws2.sentFrames.size)
        val openFrame2 = json.parseToJsonElement(ws2.sentFrames.single()).jsonObject
        assertEquals("open", openFrame2["type"]?.jsonPrimitive?.content)
        assertEquals(streamId, openFrame2["streamId"]?.jsonPrimitive?.content)
        assertEquals("session/follow", openFrame2["endpoint"]?.jsonPrimitive?.content)
        assertEquals(args, openFrame2["payload"]?.jsonObject?.get("args")?.jsonObject)
    }

    @Test
    fun http401StopsRetriesAndIgnoresRetryNow() {
        val h = createMux(
            connectBehavior = { throw DshException("unauthorized", statusCode = 401) },
            backoffFn = { 1L },
        )
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        ws1.triggerFailure("dropped")
        val authStatus = h.awaitPhase(MuxPhase.AUTH_REQUIRED)
        assertTrue(authStatus.message.orEmpty().contains("401"))
        assertEquals(1, h.connectCalls.get())
        assertEquals(1, h.socketOpenCalls.get())

        // retryNow() and setOffline() must be no-ops while AUTH_REQUIRED
        h.mux.retryNow()
        h.mux.setOffline(true)
        h.mux.setOffline(false)

        assertEquals(MuxPhase.AUTH_REQUIRED, h.mux.status.phase)
        assertEquals(1, h.connectCalls.get())
        assertEquals(1, h.socketOpenCalls.get())
    }

    @Test
    fun http403FromConnectAlsoStopsRetries() {
        val h = createMux(
            connectBehavior = { throw DshException("forbidden", statusCode = 403) },
            backoffFn = { 1L },
        )
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        ws1.triggerFailure("dropped")
        val authStatus = h.awaitPhase(MuxPhase.AUTH_REQUIRED)
        assertTrue(authStatus.message.orEmpty().contains("403"))
        assertEquals(1, h.connectCalls.get())
        assertEquals(1, h.socketOpenCalls.get())
    }

    @Test
    fun setOfflinePausesRetriesAndComingOnlineResumesImmediately() {
        // Large backoff ensures scheduled retry would not fire on its own during the test
        val h = createMux(backoffFn = { 60_000L })
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        ws1.triggerFailure("wifi lost")
        h.awaitPhase(MuxPhase.RECONNECTING) { it.retryInMs == 60_000L }

        h.mux.setOffline(true)
        val offlineStatus = h.awaitPhase(MuxPhase.RECONNECTING) { it.message == "Waiting for network…" }
        assertNull(offlineStatus.retryInMs)
        assertEquals(0, h.connectCalls.get())

        // Returning online triggers retryNow() immediately without waiting 60s
        h.mux.setOffline(false)
        val ws2 = h.awaitSocket()
        assertEquals(1, h.connectCalls.get())
        ws2.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)
    }

    @Test
    fun retryNowCancelsBackoffAndReconnectsImmediatelyAndIsNoOpWhenOpen() {
        val h = createMux(backoffFn = { 60_000L })
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        // No-op when already OPEN
        h.mux.retryNow()
        assertEquals(MuxPhase.OPEN, h.mux.status.phase)
        assertEquals(0, h.connectCalls.get())
        assertEquals(1, h.socketOpenCalls.get())

        // When RECONNECTING with a long backoff, retryNow() reconnects immediately
        ws1.triggerFailure("blip")
        h.awaitPhase(MuxPhase.RECONNECTING) { it.retryInMs == 60_000L }

        h.mux.retryNow()
        val manualStatus = h.awaitPhase(MuxPhase.RECONNECTING) { it.message == "Manual retry" }
        assertEquals(0L, manualStatus.retryInMs)

        val ws2 = h.awaitSocket()
        assertEquals(1, h.connectCalls.get())
        ws2.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)
    }

    @Test
    fun stopClosesActiveSocketCancelsRetriesAndIgnoresLateCallbacks() {
        val h = createMux(backoffFn = { 60_000L })
        h.mux.start()
        val ws1 = h.awaitSocket()
        ws1.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        val frames = CopyOnWriteArrayList<JsonObject>()
        val streamId = h.mux.open("session/follow", buildJsonObject {}) { frames.add(it) }

        h.mux.stop()
        assertEquals(MuxPhase.IDLE, h.mux.status.phase)
        assertEquals(listOf(1000 to "disconnect"), ws1.closedCalls.toList())

        // Late callbacks from stale socket generation must be ignored
        ws1.triggerMessage("""{"type":"item","streamId":"$streamId","item":{"text":"stale"}}""")
        ws1.triggerFailure("late failure")
        ws1.triggerClosed(1001, "late close")
        ws1.triggerOpen()

        assertTrue(frames.isEmpty())
        assertEquals(MuxPhase.IDLE, h.mux.status.phase)
        assertEquals(0, h.connectCalls.get())
        assertEquals(1, h.socketOpenCalls.get())
    }

    @Test
    fun frameRoutingDispatchesItemErrorEndToMatchingStreamAndCancelStopsDelivery() {
        val h = createMux()
        h.mux.start()
        val ws = h.awaitSocket()
        ws.triggerOpen()
        h.awaitPhase(MuxPhase.OPEN)

        val framesA = CopyOnWriteArrayList<JsonObject>()
        val framesB = CopyOnWriteArrayList<JsonObject>()
        val streamA = h.mux.open("session/follow", buildJsonObject { put("id", "A") }) { framesA.add(it) }
        val streamB = h.mux.open("session/follow", buildJsonObject { put("id", "B") }) { framesB.add(it) }

        ws.triggerMessage("""{"type":"item","streamId":"$streamA","seq":1}""")
        ws.triggerMessage("""{"type":"error","streamId":"$streamB","message":"boom"}""")
        ws.triggerMessage("""{"type":"end","streamId":"$streamA"}""")
        // Unknown stream and malformed JSON are safely ignored
        ws.triggerMessage("""{"type":"item","streamId":"unknown-id"}""")
        ws.triggerMessage("not-valid-json{{{")

        assertEquals(2, framesA.size)
        assertEquals("item", framesA[0]["type"]?.jsonPrimitive?.content)
        assertEquals("end", framesA[1]["type"]?.jsonPrimitive?.content)

        assertEquals(1, framesB.size)
        assertEquals("error", framesB[0]["type"]?.jsonPrimitive?.content)
        assertEquals("boom", framesB[0]["message"]?.jsonPrimitive?.content)

        // Cancel streamB sends cancel frame and ignores subsequent messages for streamB
        h.mux.cancel(streamB)
        val lastSent = json.parseToJsonElement(ws.sentFrames.last()).jsonObject
        assertEquals("cancel", lastSent["type"]?.jsonPrimitive?.content)
        assertEquals(streamB, lastSent["streamId"]?.jsonPrimitive?.content)

        ws.triggerMessage("""{"type":"item","streamId":"$streamB","seq":2}""")
        assertEquals(1, framesB.size)
        assertFalse(ws.canceled.get())
    }
}
