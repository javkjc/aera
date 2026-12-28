package com.zeren.aera.ui.dialogs

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.zeren.aera.data.ComputerViewDefaults
import com.zeren.aera.data.ComputerViewEvent
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.computeComputerViewFps
import com.zeren.aera.data.computeComputerViewReconnectDelayMs
import com.zeren.aera.data.isFatalComputerViewHttpStatus
import com.zeren.aera.data.parseComputerViewLine
import com.zeren.aera.data.selectComputerViewFrameMs
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class DecodedDesktopFrame(
    val imageBitmap: ImageBitmap,
    val width: Int,
    val height: Int,
)

@Stable
internal class ComputerViewStreamState(
    initialFrameMs: Int,
) {
    var paused by mutableStateOf(false)
    var retryTick by mutableIntStateOf(0)
    var decodedFrame by mutableStateOf<DecodedDesktopFrame?>(null)
    var frameApp by mutableStateOf("The whole desktop")
    var frameReceivedAtMs by mutableStateOf<Long?>(null)
    var measuredFps by mutableStateOf<Float?>(null)
    var pointerFx by mutableStateOf<Float?>(null)
    var pointerFy by mutableStateOf<Float?>(null)
    var streamError by mutableStateOf<String?>(null)
    var reconnectingStream by mutableStateOf(false)
    var waitingForFirstFrame by mutableStateOf(true)
    var frameMs by mutableIntStateOf(initialFrameMs)

    fun togglePaused() {
        paused = !paused
    }

    fun retry() {
        retryTick++
    }
}

@Composable
internal fun rememberComputerViewStreamState(
    client: DshClient,
    sessionId: String,
    connected: Boolean,
    isForeground: Boolean,
    takenOver: Boolean,
    liveActive: Boolean,
    computerUseActive: Boolean,
    refreshPreset: String,
    onStreamError: ((String) -> Unit)? = null,
): ComputerViewStreamState {
    val targetFrameMs = selectComputerViewFrameMs(
        takenOver = takenOver,
        liveActive = liveActive,
        computerUseActive = computerUseActive,
        preset = refreshPreset,
    )
    val state = remember(sessionId) { ComputerViewStreamState(targetFrameMs) }
    val latestOnStreamError by rememberUpdatedState(onStreamError)

    LaunchedEffect(targetFrameMs) {
        if (targetFrameMs <= state.frameMs) {
            state.frameMs = targetFrameMs
        } else {
            // Debounce stepping down so brief gaps between CUA tool calls don't restart the stream.
            delay(2_500L)
            state.frameMs = targetFrameMs
        }
    }

    // Two-slot ping-pong pool so we never mutate the Bitmap currently drawn by Compose.
    val bitmapPool = remember(sessionId) { arrayOfNulls<Bitmap>(2) }
    var lastWrittenSlot by remember(sessionId) { mutableIntStateOf(-1) }
    val recentFrameTimes = remember(sessionId) { ArrayDeque<Long>(6) }
    var notifiedError by remember(sessionId) { mutableStateOf<String?>(null) }

    DisposableEffect(sessionId) {
        onDispose {
            bitmapPool[0] = null
            bitmapPool[1] = null
        }
    }

    val shouldStream = isForeground && connected && !state.paused

    // Long-lived NDJSON desktop capture stream with automatic transient reconnect.
    LaunchedEffect(client, sessionId, shouldStream, state.frameMs, state.retryTick) {
        if (!shouldStream) {
            state.reconnectingStream = false
            recentFrameTimes.clear()
            state.measuredFps = null
            return@LaunchedEffect
        }
        var streamReconnectAttempt = 0
        state.reconnectingStream = false
        state.streamError = null
        notifiedError = null
        if (state.decodedFrame == null) state.waitingForFirstFrame = true

        while (isActive && shouldStream) {
            if (streamReconnectAttempt == 0) {
                state.streamError = null
            }
            var nextPoolSlot = if (lastWrittenSlot == 0) 1 else 0
            var fatalError = false
            var shouldRetry = false
            var lastErrorMsg: String? = null

            val call = runCatching {
                client.openComputerViewStream(
                    sessionId = sessionId,
                    frameMs = state.frameMs,
                    maxFrames = ComputerViewDefaults.DEFAULT_MAX_FRAMES,
                )
            }.getOrElse { err ->
                lastErrorMsg = err.message ?: "Unable to connect to desktop capture"
                shouldRetry = true
                null
            }

            if (call != null) {
                try {
                    withContext(Dispatchers.IO) {
                        call.execute().use { response ->
                            if (!response.isSuccessful) {
                                val fatal = isFatalComputerViewHttpStatus(response.code)
                                val hint = when (response.code) {
                                    401 -> "Session expired — reconnect to DSH first."
                                    404 -> "Computer View plugin not found on this DSH host."
                                    else -> "Desktop capture HTTP ${response.code}"
                                }
                                if (fatal) {
                                    fatalError = true
                                    withContext(Dispatchers.Main) {
                                        state.reconnectingStream = false
                                        state.streamError = hint
                                        state.waitingForFirstFrame = false
                                        if (notifiedError != hint) {
                                            notifiedError = hint
                                            latestOnStreamError?.invoke(hint)
                                        }
                                    }
                                } else {
                                    lastErrorMsg = hint
                                    shouldRetry = true
                                }
                                return@withContext
                            }
                            val body = response.body ?: run {
                                lastErrorMsg = "Empty capture stream"
                                shouldRetry = true
                                return@withContext
                            }
                            val frameChannel = Channel<ComputerViewEvent.Frame>(Channel.CONFLATED)
                            val decoderJob = launch {
                                val decodeOptions = BitmapFactory.Options().apply {
                                    inMutable = true
                                    inPreferredConfig = Bitmap.Config.RGB_565
                                }
                                var fallbackOptions: BitmapFactory.Options? = null
                                for (event in frameChannel) {
                                    val reusable = bitmapPool[nextPoolSlot]
                                    decodeOptions.inBitmap = if (reusable != null && !reusable.isRecycled) reusable else null
                                    val decoded = runCatching {
                                        BitmapFactory.decodeByteArray(
                                            event.frame.jpegBytes,
                                            0,
                                            event.frame.jpegBytes.size,
                                            decodeOptions,
                                        )
                                    }.getOrNull() ?: run {
                                        val opts = fallbackOptions ?: BitmapFactory.Options().apply {
                                            inMutable = true
                                            inPreferredConfig = Bitmap.Config.RGB_565
                                        }.also { fallbackOptions = it }
                                        BitmapFactory.decodeByteArray(
                                            event.frame.jpegBytes,
                                            0,
                                            event.frame.jpegBytes.size,
                                            opts,
                                        )
                                    }
                                    if (decoded != null) {
                                        bitmapPool[nextPoolSlot] = decoded
                                        val writtenSlot = nextPoolSlot
                                        nextPoolSlot = 1 - nextPoolSlot
                                        val imageBitmap = decoded.asImageBitmap()
                                        val width = decoded.width
                                        val height = decoded.height
                                        withContext(Dispatchers.Main) {
                                            lastWrittenSlot = writtenSlot
                                            state.decodedFrame = DecodedDesktopFrame(imageBitmap, width, height)
                                            state.frameApp = event.frame.app
                                            state.frameReceivedAtMs = event.frame.receivedAtMs
                                            recentFrameTimes.addLast(event.frame.receivedAtMs)
                                            while (recentFrameTimes.size > 6) {
                                                recentFrameTimes.removeFirst()
                                            }
                                            state.measuredFps = computeComputerViewFps(recentFrameTimes)
                                            state.pointerFx = event.frame.pointerFx
                                            state.pointerFy = event.frame.pointerFy
                                            streamReconnectAttempt = 0
                                            state.reconnectingStream = false
                                            state.waitingForFirstFrame = false
                                            state.streamError = null
                                            notifiedError = null
                                        }
                                    }
                                }
                            }
                            try {
                                BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                                    while (isActive) {
                                        val line = reader.readLine() ?: break
                                        when (val event = parseComputerViewLine(line, System.currentTimeMillis())) {
                                            is ComputerViewEvent.Frame -> frameChannel.trySend(event)
                                            is ComputerViewEvent.Error -> {
                                                if (event.fatal) {
                                                    fatalError = true
                                                    withContext(Dispatchers.Main) {
                                                        state.reconnectingStream = false
                                                        state.streamError = event.reason
                                                        state.waitingForFirstFrame = false
                                                        if (notifiedError != event.reason) {
                                                            notifiedError = event.reason
                                                            latestOnStreamError?.invoke(event.reason)
                                                        }
                                                    }
                                                    break
                                                } else {
                                                    withContext(Dispatchers.Main) {
                                                        state.streamError = event.reason
                                                    }
                                                }
                                            }
                                            null -> Unit
                                        }
                                    }
                                }
                            } catch (ce: CancellationException) {
                                decoderJob.cancel()
                                throw ce
                            } finally {
                                frameChannel.close()
                            }
                            decoderJob.join()
                            if (!call.isCanceled() && !fatalError) {
                                lastErrorMsg = if (state.decodedFrame == null) {
                                    "Capture stream ended before delivering a frame."
                                } else {
                                    "Stream disconnected"
                                }
                                shouldRetry = true
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    state.reconnectingStream = false
                    throw ce
                } catch (err: Throwable) {
                    if (!call.isCanceled()) {
                        lastErrorMsg = err.message ?: "Stream disconnected"
                        shouldRetry = true
                    }
                } finally {
                    call.cancel()
                }
            }

            if (fatalError || !shouldRetry || !isActive || !shouldStream) break
            if (streamReconnectAttempt >= ComputerViewDefaults.MAX_STREAM_RECONNECT_ATTEMPTS) {
                val finalMsg = lastErrorMsg ?: "Stream disconnected"
                state.reconnectingStream = false
                state.streamError = finalMsg
                state.waitingForFirstFrame = false
                if (notifiedError != finalMsg) {
                    notifiedError = finalMsg
                    latestOnStreamError?.invoke(finalMsg)
                }
                break
            }
            streamReconnectAttempt++
            state.reconnectingStream = true
            state.streamError = "Reconnecting stream…"
            delay(computeComputerViewReconnectDelayMs(streamReconnectAttempt))
        }
    }

    return state
}
