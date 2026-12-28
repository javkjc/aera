package com.zeren.aera.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.zeren.aera.data.AudioFocusAction
import com.zeren.aera.data.AudioFocusEvent
import com.zeren.aera.data.BARGE_IN_TAP_ONLY
import com.zeren.aera.data.BargeInDetector
import com.zeren.aera.data.DEFAULT_BARGE_IN_MODE
import com.zeren.aera.data.DEFAULT_BARGE_IN_SENSITIVITY
import com.zeren.aera.data.DEFAULT_VOICE_PITCH
import com.zeren.aera.data.DEFAULT_VOICE_SPEECH_RATE
import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.IdleListenAction
import com.zeren.aera.data.MidTurnSpeechAction
import com.zeren.aera.data.RulesVoicePresenter
import com.zeren.aera.data.SentenceSpeechChunker
import com.zeren.aera.data.TransientSpeechErrorAction
import com.zeren.aera.data.computeEmptyListenRetryDelayMs
import com.zeren.aera.data.computePcmRms
import com.zeren.aera.data.extractAddressedVoiceCommand
import com.zeren.aera.data.isLikelySelfEcho
import com.zeren.aera.data.isVoiceStopCommand
import com.zeren.aera.data.normalizeBargeInMode
import com.zeren.aera.data.normalizeVoicePitch
import com.zeren.aera.data.normalizeVoiceSpeechRate
import com.zeren.aera.data.needsConciseSpeechSummary
import com.zeren.aera.data.resolveAudioFocusChange
import com.zeren.aera.data.resolveIdleListenAction
import com.zeren.aera.data.resolveMidTurnSpeechDecision
import com.zeren.aera.data.resolvePauseState
import com.zeren.aera.data.resolveTransientSpeechError
import com.zeren.aera.data.resolveTurnEndSpeechPlan
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Orchestrated on-device duplex voice loop ($0 extra voice API cost):
 * - Uses Android `SpeechRecognizer` (`RECORD_AUDIO`) to listen and auto-send or steer prompts.
 * - Uses Android `TextToSpeech` with `SentenceSpeechChunker` to speak completed sentences off
 *   streaming `liveText` deltas without waiting for `turn/end`.
 * - Manages transient audio focus to avoid TTS ducking/feedback loops, selects the best installed
 *   on-device voice with configurable speed/pitch, and supports configurable barge-in modes.
 */
class DuplexVoiceManager(
    context: Context,
    private val localeTagProvider: () -> String,
    private val speechRateProvider: () -> Float = { DEFAULT_VOICE_SPEECH_RATE },
    private val pitchProvider: () -> Float = { DEFAULT_VOICE_PITCH },
    private val bargeInModeProvider: () -> String = { DEFAULT_BARGE_IN_MODE },
    private val bargeInSensitivityProvider: () -> String = { DEFAULT_BARGE_IN_SENSITIVITY },
    private val loudspeakerBargeInProvider: () -> Boolean = { true },
    private val conciseLongSpeechProvider: () -> Boolean = { false },
    private val gatekeeperActiveProvider: () -> Boolean = { false },
    private val speechScope: CoroutineScope? = null,
    private val conciseSpeechSummarizer: (suspend (String) -> String)? = null,
    private val onTranscript: (String) -> Unit,
    private val onInterruptTurn: () -> Unit,
    private val onHaptic: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val chunker = SentenceSpeechChunker()
    private val utteranceCounter = AtomicInteger(0)
    private val pendingUtterances = mutableSetOf<String>()

    var phase by mutableStateOf(DuplexPhase.OFF)
        private set
    var partialTranscript by mutableStateOf("")
        private set
    var statusError by mutableStateOf<String?>(null)
        private set
    var pausedByUser by mutableStateOf(false)
        private set
    var pausedForAudioFocus by mutableStateOf(false)
        private set
    var inStandby by mutableStateOf(false)
        private set

    val isActive: Boolean
        get() = phase != DuplexPhase.OFF
    val isAutoPaused: Boolean
        get() = phase == DuplexPhase.PAUSED && !pausedByUser
    val hasSpokenInCurrentTurn: Boolean
        get() = spokenInTurnAny

    private data class TtsConfigKey(
        val localeTag: String,
        val speechRate: Float,
        val pitch: Float,
        val loudspeakerBargeIn: Boolean,
    )

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsFailed = false
    private var appliedTtsConfig: TtsConfigKey? = null
    private val queuedBeforeTtsReady = mutableListOf<String>()
    private var recognizer: SpeechRecognizer? = null
    private var pendingStartListen: Runnable? = null
    private var turnInProgress = false
    private var spokeInCurrentTurn = false
    private var spokenInTurnAny = false
    private var lastMidTurnSpeechAtMs = 0L
    private var lastStreamedLiveText = ""
    private var lastSpokenFinalKey: String? = null
    private var focusRequest: AudioFocusRequest? = null
    private val bargeInDetector = BargeInDetector()
    private val bargeInRunning = AtomicBoolean(false)
    private val activeBargeInRecord = AtomicReference<AudioRecord?>(null)
    private var bargeInThread: Thread? = null
    private var consecutiveEmptyListens = 0
    private var consecutiveTransientErrors = 0
    private var pendingSummaryJob: Job? = null
    private var speechGeneration = 0L
    private var commAudioActive = false
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var lastSpokenText = ""
    private var lastSpokenAtMs = 0L

    private fun isHeadsetConnected(): Boolean {
        val devices = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return false
        return devices.any {
            when (it.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_BLE_HEADSET -> true
                else -> false
            }
        }
    }

    private fun enterCommunicationAudioIfNeeded() {
        if (!loudspeakerBargeInProvider()) {
            exitCommunicationAudio()
            return
        }
        if (!commAudioActive) {
            runCatching {
                previousAudioMode = audioManager.mode
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                commAudioActive = true
            }
        }
        if (isHeadsetConnected()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager.clearCommunicationDevice() }
            } else {
                runCatching {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = false
                }
            }
        } else {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) audioManager.setCommunicationDevice(speaker)
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                }
            }
        }
    }

    private fun exitCommunicationAudio() {
        if (!commAudioActive) return
        commAudioActive = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
        }
        runCatching { audioManager.mode = previousAudioMode }
    }

    private fun isEchoUtterance(heard: String): Boolean =
        loudspeakerBargeInProvider() &&
            !isHeadsetConnected() &&
            System.currentTimeMillis() - lastSpokenAtMs <= 8_000L &&
            isLikelySelfEcho(heard, lastSpokenText)

    private fun startBargeInMonitor() {
        val tapOnly = normalizeBargeInMode(bargeInModeProvider()) == BARGE_IN_TAP_ONLY
        val allowed = when (phase) {
            // Enable during SPEAKING when a headset is connected or loudspeaker hardware AEC is active.
            DuplexPhase.SPEAKING -> !tapOnly && (isHeadsetConnected() || loudspeakerBargeInProvider())
            // During silent THINKING (no TTS playing/queued), there is zero speaker echo risk.
            DuplexPhase.THINKING -> !tapOnly && hasNoPendingSpeech()
            // Quiet standby in LISTENING stays armed even for Tap-only users to avoid idle chimes.
            DuplexPhase.LISTENING -> inStandby && hasNoPendingSpeech()
            else -> false
        }
        if (!allowed) {
            stopBargeInMonitor()
            return
        }
        if (ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) return
        if (!bargeInRunning.compareAndSet(false, true)) return

        val sampleRate = 16_000
        val frameSamples = 320 // 20 ms
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            bargeInRunning.set(false)
            return
        }
        bargeInDetector.arm(System.currentTimeMillis())
        val thread = Thread({
            var record: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            try {
                val created = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, frameSamples * 4),
                )
                if (created.state != AudioRecord.STATE_INITIALIZED) {
                    created.release()
                    return@Thread
                }
                record = created
                activeBargeInRecord.set(created)
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = runCatching {
                        AcousticEchoCanceler.create(created.audioSessionId)?.apply { enabled = true }
                    }.getOrNull()
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns = runCatching {
                        NoiseSuppressor.create(created.audioSessionId)?.apply { enabled = true }
                    }.getOrNull()
                }
                created.startRecording()
                val buf = ShortArray(frameSamples)
                var headset = isHeadsetConnected()
                var lastHeadsetCheckMs = System.currentTimeMillis()
                while (bargeInRunning.get()) {
                    val read = created.read(buf, 0, buf.size)
                    if (read <= 0) continue
                    val now = System.currentTimeMillis()
                    if (now - lastHeadsetCheckMs >= 1_000L) {
                        headset = isHeadsetConnected()
                        lastHeadsetCheckMs = now
                    }
                    val rms = computePcmRms(buf, read)
                    val isStandbyMode = phase == DuplexPhase.LISTENING && inStandby
                    val isSilentMode = phase == DuplexPhase.THINKING || isStandbyMode
                    if (
                        bargeInDetector.onFrame(
                            rms = rms,
                            nowMs = now,
                            headsetConnected = headset,
                            silentMode = isSilentMode,
                            sensitivity = bargeInSensitivityProvider(),
                            standbyMode = isStandbyMode,
                        )
                    ) {
                        bargeInRunning.set(false)
                        mainHandler.post {
                            if (phase == DuplexPhase.THINKING || phase == DuplexPhase.SPEAKING) {
                                interrupt(fromBargeIn = true)
                            } else if (phase == DuplexPhase.LISTENING && inStandby) {
                                wakeFromStandby()
                            }
                        }
                        break
                    }
                }
            } catch (_: Throwable) {
                // Gracefully fall back to tap-to-interrupt if AudioRecord is busy/unavailable.
            } finally {
                bargeInRunning.set(false)
                activeBargeInRecord.compareAndSet(record, null)
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching {
                    record?.stop()
                    record?.release()
                }
            }
        }, "duplex-barge-in").apply { isDaemon = true }
        bargeInThread = thread
        thread.start()
    }

    /** Stops the barge-in AudioRecord immediately; returns `true` if a monitor was active. */
    private fun stopBargeInMonitor(): Boolean {
        val wasRunning = bargeInRunning.getAndSet(false)
        bargeInDetector.reset()
        bargeInThread = null
        val rec = activeBargeInRecord.getAndSet(null)
        runCatching { rec?.stop() }
        return wasRunning || rec != null
    }

    private val sendStartWatchdog = Runnable {
        if (phase == DuplexPhase.THINKING && !turnInProgress && hasNoPendingSpeech()) {
            statusError = "Message did not start — listening again."
            phase = DuplexPhase.LISTENING
            startListening()
        }
    }

    private val retryListenRunnable = Runnable {
        if (phase == DuplexPhase.LISTENING && !inStandby) {
            startListening()
        }
    }

    private fun cancelSendWatchdog() {
        mainHandler.removeCallbacks(sendStartWatchdog)
    }

    private fun hasNoPendingSpeech(): Boolean = synchronized(pendingUtterances) {
        pendingUtterances.isEmpty() && queuedBeforeTtsReady.isEmpty()
    }

    private fun cancelPendingSummary() {
        speechGeneration++
        pendingSummaryJob?.cancel()
        pendingSummaryJob = null
    }

    private fun cancelPendingStartListen() {
        pendingStartListen?.let { mainHandler.removeCallbacks(it) }
        pendingStartListen = null
    }

    fun start() {
        cancelPendingSummary()
        statusError = null
        partialTranscript = ""
        inStandby = false
        consecutiveEmptyListens = 0
        consecutiveTransientErrors = 0
        pausedByUser = false
        pausedForAudioFocus = false
        spokeInCurrentTurn = false
        spokenInTurnAny = false
        lastMidTurnSpeechAtMs = 0L
        lastStreamedLiveText = ""
        chunker.reset()
        cancelSendWatchdog()
        mainHandler.removeCallbacks(retryListenRunnable)
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            statusError = "Speech recognition unavailable on this device."
            phase = DuplexPhase.OFF
            return
        }
        enterCommunicationAudioIfNeeded()
        ensureTts()
        phase = DuplexPhase.LISTENING
        startListening()
    }

    fun pause(reason: String? = null, automatic: Boolean = false) {
        val next = resolvePauseState(
            currentPhase = phase,
            pausedByUser = pausedByUser,
            pausedForAudioFocus = pausedForAudioFocus,
            automatic = automatic,
        )
        if (next.phase == DuplexPhase.OFF) return
        inStandby = false
        cancelPendingStartListen()
        pausedByUser = next.pausedByUser
        pausedForAudioFocus = next.pausedForAudioFocus
        if (!next.shouldStopRuntime) return
        cancelPendingSummary()
        cancelSendWatchdog()
        mainHandler.removeCallbacks(retryListenRunnable)
        stopBargeInMonitor()
        stopListening()
        stopSpeaking()
        if (next.shouldAbandonAudioFocus) {
            abandonAudioFocus()
        }
        exitCommunicationAudio()
        if (reason != null) statusError = reason
        phase = next.phase
    }

    fun resume() {
        if (phase != DuplexPhase.PAUSED) return
        mainHandler.removeCallbacks(retryListenRunnable)
        statusError = null
        inStandby = false
        pausedByUser = false
        pausedForAudioFocus = false
        consecutiveEmptyListens = 0
        consecutiveTransientErrors = 0
        abandonAudioFocus()
        enterCommunicationAudioIfNeeded()
        if (turnInProgress) {
            phase = DuplexPhase.THINKING
            startBargeInMonitor()
        } else {
            phase = DuplexPhase.LISTENING
            startListening()
        }
    }

    /**
     * Return to LISTENING immediately when an on-device gatekeeper drops, holds, or locally
     * handles a transcript without sending a turn to DSH.
     */
    fun resumeListeningAfterFilter() {
        if (phase == DuplexPhase.OFF || phase == DuplexPhase.PAUSED) return
        cancelPendingSummary()
        cancelSendWatchdog()
        if (turnInProgress) {
            phase = DuplexPhase.THINKING
            startBargeInMonitor()
        } else {
            phase = DuplexPhase.LISTENING
            startListening()
        }
    }

    /**
     * Wake immediately from silent `AudioRecord` standby into `SpeechRecognizer` when speech
     * onset is detected or the user taps the standby pill/bar.
     */
    fun wakeFromStandby() {
        if (phase == DuplexPhase.LISTENING && inStandby) {
            inStandby = false
            consecutiveEmptyListens = 0
            onHaptic()
            startListening(delayMs = 60L)
        }
    }

    /**
     * Barge-in / interrupt: stops TTS immediately and opens the mic so the user can either
     * steer the active turn or say "stop"/"cancel" to halt it.
     */
    fun interrupt(fromBargeIn: Boolean = false) {
        if (phase == DuplexPhase.OFF) return
        cancelPendingSummary()
        cancelPendingStartListen()
        statusError = null
        inStandby = false
        pausedByUser = false
        pausedForAudioFocus = false
        consecutiveEmptyListens = 0
        consecutiveTransientErrors = 0
        spokeInCurrentTurn = false
        spokenInTurnAny = false
        lastMidTurnSpeechAtMs = 0L
        lastStreamedLiveText = ""
        cancelSendWatchdog()
        mainHandler.removeCallbacks(retryListenRunnable)
        val wasMonitoring = stopBargeInMonitor()
        chunker.reset()
        stopSpeaking()
        abandonAudioFocus()
        onHaptic()
        phase = DuplexPhase.LISTENING
        partialTranscript = ""
        startListening(delayMs = if (wasMonitoring || fromBargeIn) 80L else 0L)
    }

    /** Speak a short proactive callout (e.g. approval/question alert) while Live is active. */
    fun speakCallout(message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        if (phase == DuplexPhase.OFF || phase == DuplexPhase.PAUSED) return
        // Don't cut off an utterance the user is currently speaking.
        if (phase == DuplexPhase.LISTENING && partialTranscript.isNotBlank()) return
        enqueueSpeech(listOf(clean))
    }

    /** Speak an instant local reply (e.g. gatekeeper social wrap-up) and return to LISTENING. */
    fun speakLocalReply(message: String) {
        val clean = message.trim()
        cancelPendingSummary()
        cancelSendWatchdog()
        inStandby = false
        if (phase == DuplexPhase.OFF || phase == DuplexPhase.PAUSED) return
        if (clean.isEmpty() || !enqueueSpeech(listOf(clean))) {
            resumeListeningAfterFilter()
        }
    }

    /** Stop any active local TTS playback when escalating a local reply to DeepSeek. */
    fun stopLocalSpeech() {
        cancelPendingSummary()
        stopSpeaking()
        abandonAudioFocus()
        if (phase == DuplexPhase.SPEAKING) {
            phase = DuplexPhase.THINKING
            if (hasNoPendingSpeech()) {
                startBargeInMonitor()
            }
        }
    }

    fun stop() {
        cancelPendingSummary()
        cancelPendingStartListen()
        phase = DuplexPhase.OFF
        partialTranscript = ""
        inStandby = false
        turnInProgress = false
        spokeInCurrentTurn = false
        spokenInTurnAny = false
        lastMidTurnSpeechAtMs = 0L
        lastStreamedLiveText = ""
        pausedByUser = false
        pausedForAudioFocus = false
        consecutiveTransientErrors = 0
        cancelSendWatchdog()
        mainHandler.removeCallbacks(retryListenRunnable)
        stopBargeInMonitor()
        chunker.reset()
        stopListening()
        stopSpeaking()
        abandonAudioFocus()
        exitCommunicationAudio()
    }

    fun release() {
        cancelPendingStartListen()
        stop()
        exitCommunicationAudio()
        mainHandler.post {
            recognizer?.destroy()
            recognizer = null
            tts?.shutdown()
            tts = null
            ttsReady = false
            ttsFailed = false
            appliedTtsConfig = null
        }
    }

    /** Sync active turn state and streaming text deltas into sentence-by-sentence TTS. */
    fun onTurnState(
        sending: Boolean,
        liveText: String,
        finalAssistantText: String = "",
        finalAssistantKey: String? = null,
    ) {
        if (phase == DuplexPhase.OFF || phase == DuplexPhase.PAUSED) {
            cancelPendingSummary()
            if (sending && !turnInProgress) {
                spokeInCurrentTurn = false
                spokenInTurnAny = false
                lastMidTurnSpeechAtMs = 0L
                lastStreamedLiveText = ""
                lastSpokenFinalKey = finalAssistantKey
                chunker.reset()
            }
            turnInProgress = sending
            if (!sending) {
                spokeInCurrentTurn = false
                spokenInTurnAny = false
                lastMidTurnSpeechAtMs = 0L
                lastStreamedLiveText = ""
                lastSpokenFinalKey = finalAssistantKey
                chunker.reset()
            }
            return
        }

        if (sending && !turnInProgress) {
            cancelPendingSummary()
            cancelSendWatchdog()
            inStandby = false
            turnInProgress = true
            spokeInCurrentTurn = false
            spokenInTurnAny = false
            lastMidTurnSpeechAtMs = 0L
            lastStreamedLiveText = ""
            lastSpokenFinalKey = finalAssistantKey
            chunker.reset()
            stopListening()
            if (phase != DuplexPhase.SPEAKING) {
                phase = DuplexPhase.THINKING
            }
        }

        if (sending) {
            if (liveText.isNotBlank()) {
                lastStreamedLiveText = liveText
                val sentences = chunker.consume(liveText)
                if (sentences.isNotEmpty() && enqueueSpeech(sentences)) {
                    spokeInCurrentTurn = true
                }
            } else {
                val nowMs = System.currentTimeMillis()
                val decision = resolveMidTurnSpeechDecision(
                    finalAssistantText = finalAssistantText,
                    finalAssistantKey = finalAssistantKey,
                    lastSpokenFinalKey = lastSpokenFinalKey,
                    lastStreamedLiveText = lastStreamedLiveText,
                    spokeInCurrentTurn = spokeInCurrentTurn,
                    hasNoPendingSpeech = hasNoPendingSpeech(),
                    lastMidTurnSpeechAtMs = lastMidTurnSpeechAtMs,
                    nowMs = nowMs,
                )
                if (decision.shouldMarkFinalKeySpoken) {
                    lastSpokenFinalKey = finalAssistantKey
                }
                when (decision.action) {
                    MidTurnSpeechAction.FLUSH_CHUNKER_TAIL -> {
                        val tail = chunker.flush()
                        if (tail.isNotEmpty()) {
                            enqueueSpeech(tail)
                        }
                    }
                    MidTurnSpeechAction.SPEAK_CRISP -> {
                        if (enqueueSpeech(listOf(decision.textToSpeak))) {
                            lastMidTurnSpeechAtMs = nowMs
                        }
                    }
                    MidTurnSpeechAction.SKIP -> Unit
                }
                chunker.reset()
                spokeInCurrentTurn = false
            }
            if (phase == DuplexPhase.THINKING && hasNoPendingSpeech()) {
                startBargeInMonitor()
            }
        } else if (turnInProgress) {
            cancelSendWatchdog()
            turnInProgress = false
            // ChatFrameReducer clears liveText on assistant/message and turn/end before Compose
            // necessarily observes the final chunk; fall back to the completed assistant message.
            val plan = resolveTurnEndSpeechPlan(
                liveText = liveText,
                finalAssistantText = finalAssistantText,
                finalAssistantKey = finalAssistantKey,
                lastSpokenFinalKey = lastSpokenFinalKey,
                lastStreamedLiveText = lastStreamedLiveText,
                spokeInCurrentTurn = spokeInCurrentTurn,
            )
            val effectiveText = plan.effectiveText
            if (plan.shouldMarkFinalKeySpoken) {
                lastSpokenFinalKey = finalAssistantKey
            }
            val useConciseSummary = conciseLongSpeechProvider() &&
                plan.allowConciseSummary &&
                needsConciseSpeechSummary(effectiveText)
            spokeInCurrentTurn = false
            lastStreamedLiveText = ""
            if (useConciseSummary && speechScope != null && conciseSpeechSummarizer != null) {
                chunker.reset()
                cancelPendingSummary()
                val generation = speechGeneration
                pendingSummaryJob = speechScope.launch {
                    val summary = try {
                        conciseSpeechSummarizer.invoke(effectiveText)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        RulesVoicePresenter.presentForSpeech(effectiveText)
                    }
                    mainHandler.post {
                        if (generation != speechGeneration ||
                            phase == DuplexPhase.OFF ||
                            phase == DuplexPhase.PAUSED ||
                            phase == DuplexPhase.LISTENING ||
                            turnInProgress
                        ) {
                            return@post
                        }
                        pendingSummaryJob = null
                        val queued = if (summary.isNotBlank()) enqueueSpeech(listOf(summary)) else false
                        if (!queued && hasNoPendingSpeech() && phase != DuplexPhase.LISTENING) {
                            val wasMonitoring = stopBargeInMonitor()
                            abandonAudioFocus()
                            phase = DuplexPhase.LISTENING
                            startListening(delayMs = if (wasMonitoring) 120L else 0L)
                        }
                    }
                }
                return
            }
            cancelPendingSummary()
            val toSpeak = if (useConciseSummary) {
                chunker.reset()
                val summary = RulesVoicePresenter.presentForSpeech(effectiveText)
                if (summary.isNotBlank()) listOf(summary) else emptyList()
            } else {
                chunker.consume(effectiveText) + chunker.flush()
            }
            val queued = if (toSpeak.isNotEmpty()) enqueueSpeech(toSpeak) else false
            if (!queued && hasNoPendingSpeech() && phase != DuplexPhase.LISTENING) {
                val wasMonitoring = stopBargeInMonitor()
                abandonAudioFocus()
                phase = DuplexPhase.LISTENING
                startListening(delayMs = if (wasMonitoring) 120L else 0L)
            }
        } else {
            lastSpokenFinalKey = finalAssistantKey
        }
    }

    private fun ensureTts() {
        if (tts != null) return
        ttsFailed = false
        appliedTtsConfig = null
        val instance = TextToSpeech(appContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    ttsFailed = false
                    applyTtsLocale(force = true)
                    val buffered = synchronized(pendingUtterances) {
                        val copy = queuedBeforeTtsReady.toList()
                        queuedBeforeTtsReady.clear()
                        copy
                    }
                    if (buffered.isNotEmpty() && phase != DuplexPhase.OFF && phase != DuplexPhase.PAUSED) {
                        enqueueSpeech(buffered)
                    }
                } else {
                    ttsReady = false
                    ttsFailed = true
                    synchronized(pendingUtterances) { queuedBeforeTtsReady.clear() }
                    statusError = "Text-to-speech unavailable on this device."
                    if (!turnInProgress && hasNoPendingSpeech() && phase == DuplexPhase.THINKING) {
                        abandonAudioFocus()
                        phase = DuplexPhase.LISTENING
                        startListening()
                    }
                }
            }
        }
        instance.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post {
                    if (phase != DuplexPhase.OFF && phase != DuplexPhase.PAUSED) {
                        phase = DuplexPhase.SPEAKING
                    }
                }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post { onUtteranceFinished(utteranceId) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { onUtteranceFinished(utteranceId) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post { onUtteranceFinished(utteranceId) }
            }
        })
        tts = instance
    }

    private fun buildSpeechAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(
            if (loudspeakerBargeInProvider()) AudioAttributes.USAGE_VOICE_COMMUNICATION
            else AudioAttributes.USAGE_ASSISTANT,
        )
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun applyTtsLocale(force: Boolean = false) {
        val engine = tts ?: return
        val tag = localeTagProvider().ifBlank { Locale.getDefault().toLanguageTag() }
        val speechRate = normalizeVoiceSpeechRate(speechRateProvider())
        val pitch = normalizeVoicePitch(pitchProvider())
        val loudspeakerBargeIn = loudspeakerBargeInProvider()
        val currentKey = TtsConfigKey(
            localeTag = tag,
            speechRate = speechRate,
            pitch = pitch,
            loudspeakerBargeIn = loudspeakerBargeIn,
        )
        if (!force && appliedTtsConfig == currentKey) return
        val locale = Locale.forLanguageTag(tag)
        runCatching {
            engine.setAudioAttributes(buildSpeechAudioAttributes())
            engine.language = locale
            val bestVoice = engine.voices
                ?.asSequence()
                ?.filter {
                    it.locale?.language.equals(locale.language, ignoreCase = true) &&
                        (locale.country.isBlank() || it.locale?.country.equals(locale.country, ignoreCase = true))
                }
                ?.sortedWith(
                    compareByDescending<android.speech.tts.Voice> { it.quality }
                        .thenBy { it.isNetworkConnectionRequired }
                )
                ?.firstOrNull()
            if (bestVoice != null) {
                engine.voice = bestVoice
            }
            engine.setSpeechRate(speechRate)
            engine.setPitch(pitch)
            appliedTtsConfig = currentKey
        }
    }

    private fun enqueueSpeech(sentences: List<String>): Boolean {
        val clean = sentences.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return false
        ensureTts()
        if (ttsFailed) return false
        if (!ttsReady) {
            synchronized(pendingUtterances) { queuedBeforeTtsReady.addAll(clean) }
            if (turnInProgress) {
                spokenInTurnAny = true
            }
            return true
        }
        val startingBurst = synchronized(pendingUtterances) { pendingUtterances.isEmpty() }
        val engine = tts ?: return false
        if (startingBurst) {
            inStandby = false
            stopListening()
            if (loudspeakerBargeInProvider()) {
                enterCommunicationAudioIfNeeded()
            }
            requestAudioFocus()
            applyTtsLocale(force = false)
            phase = DuplexPhase.SPEAKING
            bargeInDetector.arm(System.currentTimeMillis())
            startBargeInMonitor()
        }
        val merged = clean.joinToString(" ")
        val id = "duplex-${utteranceCounter.incrementAndGet()}"
        synchronized(pendingUtterances) { pendingUtterances.add(id) }
        lastSpokenText = merged
        lastSpokenAtMs = System.currentTimeMillis()
        if (turnInProgress) {
            spokenInTurnAny = true
        }
        engine.speak(merged, TextToSpeech.QUEUE_ADD, null, id)
        return true
    }

    private fun onUtteranceFinished(utteranceId: String?) {
        val remaining = synchronized(pendingUtterances) {
            if (utteranceId != null) pendingUtterances.remove(utteranceId)
            pendingUtterances.size + queuedBeforeTtsReady.size
        }
        if (remaining == 0 && phase != DuplexPhase.OFF && phase != DuplexPhase.PAUSED) {
            abandonAudioFocus()
            if (turnInProgress) {
                phase = DuplexPhase.THINKING
                startBargeInMonitor()
            } else {
                val wasMonitoring = stopBargeInMonitor()
                phase = DuplexPhase.LISTENING
                startListening(delayMs = if (wasMonitoring) 100L else 0L)
            }
        }
    }

    private fun stopSpeaking() {
        synchronized(pendingUtterances) {
            pendingUtterances.clear()
            queuedBeforeTtsReady.clear()
        }
        runCatching { tts?.stop() }
    }

    private fun startListening(delayMs: Long = 0L) {
        inStandby = false
        cancelPendingStartListen()
        if (loudspeakerBargeInProvider()) {
            enterCommunicationAudioIfNeeded()
        }
        val wasMonitoring = stopBargeInMonitor()
        val effectiveDelay = if (delayMs > 0L) delayMs else if (wasMonitoring) 80L else 0L
        val startAction = Runnable {
            pendingStartListen = null
            if (phase != DuplexPhase.LISTENING || inStandby) return@Runnable
            try {
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                        setRecognitionListener(listener)
                    }
                }
                val localeTag = localeTagProvider().ifBlank { Locale.getDefault().toLanguageTag() }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    // Snappy end-of-speech timeouts while keeping natural mid-sentence pauses intact.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_200L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2_000L)
                }
                recognizer?.startListening(intent)
            } catch (t: Throwable) {
                pause("Mic error: ${t.message ?: t.javaClass.simpleName}", automatic = false)
            }
        }
        pendingStartListen = startAction
        if (effectiveDelay > 0L) {
            mainHandler.postDelayed(startAction, effectiveDelay)
        } else {
            mainHandler.post(startAction)
        }
    }

    private fun stopListening() {
        cancelPendingStartListen()
        mainHandler.removeCallbacks(retryListenRunnable)
        mainHandler.post {
            runCatching { recognizer?.cancel() }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val event = when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> AudioFocusEvent.LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusEvent.LOSS_TRANSIENT
            AudioManager.AUDIOFOCUS_GAIN -> AudioFocusEvent.GAIN
            else -> AudioFocusEvent.OTHER
        }
        val decision = resolveAudioFocusChange(
            event = event,
            phase = phase,
            pausedByUser = pausedByUser,
            pausedForAudioFocus = pausedForAudioFocus,
        )
        when (decision.action) {
            AudioFocusAction.PAUSE_PERMANENT -> {
                pausedForAudioFocus = decision.pausedForAudioFocus
                pause("Paused for another audio app", automatic = false)
            }
            AudioFocusAction.PAUSE_TRANSIENT -> {
                pausedForAudioFocus = decision.pausedForAudioFocus
                pause("Paused for another audio app", automatic = true)
            }
            AudioFocusAction.RESUME -> resume()
            AudioFocusAction.NONE -> Unit
        }
    }

    private fun requestAudioFocus() {
        val attrs = buildSpeechAudioAttributes()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }

    private fun scheduleEmptyListenRetry() {
        val hasMicPerm = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!turnInProgress) {
            consecutiveEmptyListens++
        }
        when (resolveIdleListenAction(turnInProgress, consecutiveEmptyListens, canUseStandby = hasMicPerm)) {
            IdleListenAction.RETURN_TO_THINKING -> {
                consecutiveEmptyListens = 0
                phase = DuplexPhase.THINKING
                startBargeInMonitor()
            }
            IdleListenAction.ENTER_SILENT_STANDBY -> {
                inStandby = true
                stopListening()
                startBargeInMonitor()
            }
            IdleListenAction.RETRY_RECOGNIZER -> {
                val delayMs = computeEmptyListenRetryDelayMs(consecutiveEmptyListens)
                mainHandler.removeCallbacks(retryListenRunnable)
                mainHandler.postDelayed(retryListenRunnable, delayMs)
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            statusError = null
            consecutiveTransientErrors = 0
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            if (phase != DuplexPhase.LISTENING || inStandby) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    consecutiveTransientErrors = 0
                    scheduleEmptyListenRetry()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER,
                SpeechRecognizer.ERROR_AUDIO -> {
                    consecutiveTransientErrors++
                    val decision = resolveTransientSpeechError(consecutiveTransientErrors)
                    when (decision.action) {
                        TransientSpeechErrorAction.CANCEL_AND_RETRY -> {
                            runCatching { recognizer?.cancel() }
                            mainHandler.removeCallbacks(retryListenRunnable)
                            mainHandler.postDelayed(retryListenRunnable, decision.delayMs)
                        }
                        TransientSpeechErrorAction.DESTROY_AND_RETRY -> {
                            runCatching { recognizer?.destroy() }
                            recognizer = null
                            mainHandler.removeCallbacks(retryListenRunnable)
                            mainHandler.postDelayed(retryListenRunnable, decision.delayMs)
                        }
                        TransientSpeechErrorAction.PAUSE_WITH_ERROR -> {
                            pause("Voice error ($error) — tap Pause/Resume to retry.", automatic = false)
                        }
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    pause("Microphone permission required.", automatic = false)
                }
                SpeechRecognizer.ERROR_CLIENT -> Unit
                else -> {
                    pause("Voice error ($error) — tap Pause/Resume to retry.", automatic = false)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            val heard = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            partialTranscript = ""
            if (phase != DuplexPhase.LISTENING || inStandby) return
            consecutiveTransientErrors = 0
            if (heard.isNotEmpty()) {
                if (isEchoUtterance(heard)) {
                    if (turnInProgress) {
                        phase = DuplexPhase.THINKING
                        startBargeInMonitor()
                    } else {
                        phase = DuplexPhase.LISTENING
                        startListening()
                    }
                    return
                }
                consecutiveEmptyListens = 0
                val command = if (turnInProgress) {
                    extractAddressedVoiceCommand(heard, bargeInModeProvider())
                } else {
                    heard
                }
                if (command == null) {
                    // Side conversation ignored in Wake mode — resume watching without disturbing DSH.
                    phase = if (turnInProgress) DuplexPhase.THINKING else DuplexPhase.LISTENING
                    if (turnInProgress) startBargeInMonitor() else startListening()
                    return
                }
                onHaptic()
                if (isVoiceStopCommand(command) && (turnInProgress || !gatekeeperActiveProvider())) {
                    cancelSendWatchdog()
                    if (turnInProgress) {
                        turnInProgress = false
                        onInterruptTurn()
                    }
                    if (!enqueueSpeech(listOf("Stopped."))) {
                        startListening()
                    }
                    return
                }
                val steering = turnInProgress
                phase = DuplexPhase.THINKING
                if (!steering) {
                    cancelSendWatchdog()
                    mainHandler.postDelayed(sendStartWatchdog, 5_000L)
                }
                startBargeInMonitor()
                onTranscript(command)
            } else {
                scheduleEmptyListenRetry()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (phase != DuplexPhase.LISTENING || inStandby) return
            val heard = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            partialTranscript = heard
            if (heard.isNotEmpty()) consecutiveEmptyListens = 0
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
