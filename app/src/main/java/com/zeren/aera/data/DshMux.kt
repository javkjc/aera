package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

enum class MuxPhase { IDLE, CONNECTING, OPEN, RECONNECTING, AUTH_REQUIRED }

data class MuxStatus(
    val phase: MuxPhase,
    val attempt: Int = 0,
    val retryInMs: Long? = null,
    val message: String? = null,
)

const val MUX_BACKOFF_INITIAL_MS = 1_000L
const val MUX_BACKOFF_MAX_MS = 30_000L

/** Exponential backoff with ±20% jitter. [randomFraction] is in 0..1 (injectable for tests). */
fun muxBackoffDelayMs(attempt: Int, randomFraction: Double = Math.random()): Long {
    val steps = (attempt.coerceAtLeast(1) - 1).coerceAtMost(30)
    var base = MUX_BACKOFF_INITIAL_MS
    repeat(steps) { base = minOf(MUX_BACKOFF_MAX_MS, base * 2) }
    val jitter = 0.8 + randomFraction.coerceIn(0.0, 1.0) * 0.4
    return (base * jitter).toLong().coerceAtLeast(1L)
}

fun isAuthFailureStatus(code: Int?): Boolean = code == 401 || code == 403

/**
 * One WebSocket on /api/remote.mux, shared by every screen.
 *
 * The host allows ONE mux socket per API peer: closing it revokes the cookie. So the app keeps
 * this socket for its lifetime and multiplexes streams by streamId (frames: item / end / error).
 * When the socket is lost (phone slept, network changed) the cookie is dead too: we re-run
 * `client.connect()` for a fresh API peer, open a new socket, and replay every registered
 * stream (same streamId/payload) — the session/follow snapshot then re-syncs the screen.
 *
 * Reconnect uses exponential backoff + jitter. HTTP 401/403 stops the retry loop and raises
 * [MuxPhase.AUTH_REQUIRED] so the UI can send the user back to onboarding for a fresh link.
 */
class DshMux private constructor(
    private val connectFn: () -> Unit,
    private val openSocketFn: (WebSocketListener) -> WebSocket,
    private val backoffFn: (Int) -> Long,
) {
    constructor(client: DshClient) : this(
        connectFn = { client.connect() },
        openSocketFn = { listener -> client.openMux(listener) },
        backoffFn = { attempt -> muxBackoffDelayMs(attempt) },
    )

    internal constructor(
        client: DshClient? = null,
        connectFn: () -> Unit = { checkNotNull(client) { "DshClient required" }.connect() },
        openSocketFn: (WebSocketListener) -> WebSocket = { listener -> checkNotNull(client) { "DshClient required" }.openMux(listener) },
        backoffFn: (Int) -> Long = { attempt -> muxBackoffDelayMs(attempt) },
    ) : this(connectFn, openSocketFn, backoffFn)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private data class Stream(val endpoint: String, val args: JsonObject, val onFrame: (JsonObject) -> Unit)

    private val streams = ConcurrentHashMap<String, Stream>()
    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var current = MuxStatus(MuxPhase.IDLE)
    val status: MuxStatus get() = current

    var onStatus: ((MuxStatus) -> Unit)? = null

    @Volatile
    private var generation = 0
    @Volatile
    private var stopped = false
    @Volatile
    private var offline = false
    private val lock = Any()
    private var retryAttempt = 0
    private var pendingRetry: ScheduledFuture<*>? = null

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "dsh-mux").also { it.isDaemon = true }
    }

    private fun setStatus(next: MuxStatus) {
        current = next
        try {
            onStatus?.invoke(next)
        } catch (t: Throwable) {
            // a UI callback must never kill the socket thread
        }
    }

    fun start() {
        synchronized(lock) {
            if (stopped || socket != null) return
            if (pendingRetry?.isDone == false) return
            retryAttempt = 0
            openSocket()
        }
    }

    /** Must be called with [lock] held (or from a thread that is already serialized). */
    private fun openSocket() {
        val gen = ++generation
        setStatus(MuxStatus(MuxPhase.CONNECTING, attempt = retryAttempt))
        try {
            socket = openSocketFn(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    synchronized(lock) {
                        if (gen != generation) return
                        retryAttempt = 0
                        pendingRetry?.cancel(false)
                        pendingRetry = null
                        setStatus(MuxStatus(MuxPhase.OPEN))
                        replayStreams()
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (gen == generation) dispatch(text)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onSocketLost(gen, null, "closed")
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onSocketLost(gen, response?.code, "failed: ${t.message ?: t.javaClass.simpleName}")
                }
            })
        } catch (t: Throwable) {
            socket = null
            handleConnectFailure(t)
        }
    }

    private fun onSocketLost(gen: Int, httpCode: Int?, reason: String?) {
        synchronized(lock) {
            if (gen != generation) return
            generation++
            socket = null
            if (isAuthFailureStatus(httpCode)) {
                pendingRetry?.cancel(false)
                pendingRetry = null
                retryAttempt = 0
                setStatus(MuxStatus(MuxPhase.AUTH_REQUIRED, message = "Session rejected (HTTP $httpCode) — sign in again"))
            } else {
                scheduleReconnectLocked(reason)
            }
        }
    }

    private fun handleConnectFailure(t: Throwable) {
        val code = (t as? DshException)?.statusCode
        if (isAuthFailureStatus(code)) {
            pendingRetry?.cancel(false)
            pendingRetry = null
            retryAttempt = 0
            setStatus(MuxStatus(MuxPhase.AUTH_REQUIRED, message = "Session rejected (HTTP $code) — sign in again"))
        } else {
            scheduleReconnectLocked(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun scheduleReconnect(reason: String?) {
        synchronized(lock) { scheduleReconnectLocked(reason) }
    }

    /** Must be called with [lock] held. */
    private fun scheduleReconnectLocked(reason: String?) {
        if (stopped || current.phase == MuxPhase.AUTH_REQUIRED) return
        if (offline) {
            pendingRetry?.cancel(false)
            pendingRetry = null
            setStatus(MuxStatus(MuxPhase.RECONNECTING, retryAttempt, null, "Waiting for network…"))
            return
        }
        if (pendingRetry?.isDone == false) return
        retryAttempt = (retryAttempt + 1).coerceAtMost(30)
        val delay = backoffFn(retryAttempt)
        pendingRetry = try {
            scheduler.schedule({ retryTick() }, delay, TimeUnit.MILLISECONDS)
        } catch (t: RejectedExecutionException) {
            null
        }
        if (pendingRetry != null) {
            setStatus(MuxStatus(MuxPhase.RECONNECTING, retryAttempt, delay, reason))
        }
    }

    private fun retryTick() {
        synchronized(lock) {
            pendingRetry = null
            if (stopped || offline || current.phase == MuxPhase.AUTH_REQUIRED) return
        }
        try {
            // the old credential died with its socket: exchange the launch token again
            connectFn()
        } catch (t: Throwable) {
            synchronized(lock) {
                if (stopped) return
                if (isAuthFailureStatus((t as? DshException)?.statusCode)) {
                    retryAttempt = 0
                    setStatus(MuxStatus(MuxPhase.AUTH_REQUIRED, message = "Session rejected (HTTP ${(t as? DshException)?.statusCode}) — sign in again"))
                } else {
                    scheduleReconnectLocked(t.message ?: t.javaClass.simpleName)
                }
            }
            return
        }
        synchronized(lock) {
            if (stopped) return
            openSocket()
        }
    }

    /** Pause reconnect retries while the device has no internet connection, resuming on return. */
    fun setOffline(isOffline: Boolean) {
        val shouldRetry: Boolean
        synchronized(lock) {
            if (offline == isOffline) return
            offline = isOffline
            if (stopped || current.phase == MuxPhase.AUTH_REQUIRED) return
            if (isOffline) {
                pendingRetry?.cancel(false)
                pendingRetry = null
                if (current.phase != MuxPhase.OPEN) {
                    setStatus(MuxStatus(MuxPhase.RECONNECTING, retryAttempt, null, "Waiting for network…"))
                }
                shouldRetry = false
            } else {
                shouldRetry = current.phase != MuxPhase.OPEN
            }
        }
        if (shouldRetry) retryNow()
    }

    /** Manual retry: cancel the pending backoff wait and try now. No-op while open/auth-expired. */
    fun retryNow() {
        synchronized(lock) {
            if (stopped || current.phase == MuxPhase.AUTH_REQUIRED || current.phase == MuxPhase.OPEN) return
            pendingRetry?.cancel(false)
            pendingRetry = null
            val old = socket
            if (old != null) {
                generation++
                socket = null
                try {
                    old.cancel()
                } catch (t: Throwable) {
                    // already gone
                }
            }
            retryAttempt = 1
            setStatus(MuxStatus(MuxPhase.RECONNECTING, attempt = 1, retryInMs = 0, message = "Manual retry"))
            pendingRetry = try {
                scheduler.schedule({ retryTick() }, 0, TimeUnit.MILLISECONDS)
            } catch (t: RejectedExecutionException) {
                null
            }
        }
    }

    private fun sendOpen(id: String, stream: Stream): Boolean {
        val frame = buildJsonObject {
            put("type", "open")
            put("streamId", id)
            put("endpoint", stream.endpoint)
            put("payload", buildJsonObject { put("args", stream.args) })
        }
        return try {
            socket?.send(frame.toString()) ?: false
        } catch (t: Throwable) {
            false
        }
    }

    private fun replayStreams() {
        for ((id, stream) in streams) sendOpen(id, stream)
    }

    private fun dispatch(text: String) {
        val frame = try {
            json.parseToJsonElement(text).jsonObject
        } catch (t: Throwable) {
            return
        }
        val streamId = frame["streamId"]?.jsonPrimitive?.contentOrNull ?: return
        streams[streamId]?.onFrame?.invoke(frame)
    }

    /** Open a stream. The callback runs on an OkHttp thread — post to the main thread yourself. */
    fun open(endpoint: String, args: JsonObject, onFrame: (JsonObject) -> Unit): String {
        val id = UUID.randomUUID().toString()
        val stream = Stream(endpoint, args, onFrame)
        streams[id] = stream
        if (!sendOpen(id, stream)) {
            // socket is still connecting or died without its listener firing: the replay on
            // the next open, or the reconnect, will send this open frame.
            scheduleReconnect(null)
        }
        return id
    }

    fun cancel(streamId: String) {
        streams.remove(streamId)
        try {
            socket?.send(buildJsonObject {
                put("type", "cancel")
                put("streamId", streamId)
            }.toString())
        } catch (t: Throwable) {
            // socket already gone: the credential died with it
        }
    }

    /** Close the mux and stop reconnects — used when disconnecting / changing host. */
    fun stop() {
        synchronized(lock) {
            if (stopped) return
            stopped = true
            pendingRetry?.cancel(false)
            pendingRetry = null
            generation++
            val old = socket
            socket = null
            try {
                old?.close(1000, "disconnect")
            } catch (t: Throwable) {
                // ignore
            }
            setStatus(MuxStatus(MuxPhase.IDLE))
        }
        scheduler.shutdownNow()
    }
}
