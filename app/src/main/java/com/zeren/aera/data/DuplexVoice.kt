package com.zeren.aera.data

/**
 * Pure-Kotlin state machine & sentence chunker for Phase 4 orchestrated duplex voice.
 *
 * Designed to wrap normal DSH turns with on-device Android `SpeechRecognizer` + `TextToSpeech`
 * ($0 extra voice API cost), speaking completed sentences off streaming `liveText` deltas without
 * waiting for `turn/end`.
 */
enum class DuplexPhase {
    OFF,
    LISTENING,
    THINKING,
    SPEAKING,
    PAUSED,
}

/** Status label shown in the compact active duplex voice bar. */
fun duplexPhaseLabel(phase: DuplexPhase): String = when (phase) {
    DuplexPhase.OFF -> "Off"
    DuplexPhase.LISTENING -> "Listening…"
    DuplexPhase.THINKING -> "Thinking…"
    DuplexPhase.SPEAKING -> "Speaking…"
    DuplexPhase.PAUSED -> "Paused"
}

private val FENCED_CODE_BLOCK = Regex("```[\\s\\S]*?```")
private val INLINE_CODE = Regex("`([^`]+)`")
private val MARKDOWN_LINK = Regex("\\[([^]]+)]\\([^)]+\\)")
private val MARKDOWN_IMAGE = Regex("!\\[([^]]*)]\\([^)]+\\)")
private val BARE_URL = Regex("https?://\\S+")
private val WINDOWS_PATH = Regex("[A-Za-z]:\\\\(?:[^\\\\\\s]+\\\\)+([^\\\\\\s]+)")
private val POSIX_PATH = Regex("(?<![A-Za-z0-9:])/(?:[A-Za-z0-9._-]+/){2,}([A-Za-z0-9._-]+)")
private val HEADING_PREFIX = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
private val BULLET_PREFIX = Regex("(?m)^\\s*[-*+]\\s+")
private val BOLD_ITALIC = Regex("(\\*\\*|__|\\*|_|~~)")
private val TABLE_DIVIDER = Regex("(?m)^\\s*\\|?[\\s:-]+\\|[\\s|:-]+$")
private val DASH_PAUSE = Regex("\\s*[—–]\\s*")
private val MARKDOWN_LIST_LINE = Regex("""(?m)^\s*(?:[-*+]|\d+\.)\s+""")
private val MULTI_SPACE = Regex("\\s+")
private val ABBREVIATIONS = setOf("mr.", "mrs.", "ms.", "dr.", "prof.", "sr.", "jr.", "vs.", "etc.", "e.g.", "i.e.")

const val DEFAULT_VOICE_SPEECH_RATE = 1.06f
const val DEFAULT_VOICE_PITCH = 1.0f
const val VOICE_STYLE_HINT =
    "(Live voice mode: respond warmly, directly, and concisely like a sharp human co-pilot in 1-2 short sentences. " +
        "No markdown, bullets, em-dashes, or raw URLs. Build naturally on what the user says; only give a brief progress update when something meaningful changes, never narrate every click.)"

fun normalizeVoiceSpeechRate(rate: Float): Float =
    if (rate.isFinite()) rate.coerceIn(0.75f, 1.50f) else DEFAULT_VOICE_SPEECH_RATE

fun normalizeVoicePitch(pitch: Float): Float =
    if (pitch.isFinite()) pitch.coerceIn(0.75f, 1.25f) else DEFAULT_VOICE_PITCH

private val STOP_COMMAND_PHRASES = setOf(
    "stop",
    "cancel",
    "abort",
    "halt",
    "never mind",
    "nevermind",
    "stop it",
    "stop that",
    "cancel that",
    "hold on",
    "wait stop",
)

/**
 * Returns `true` when the user's spoken interruption is an explicit stop/cancel command rather
 * than a mid-task steering instruction.
 */
fun isVoiceStopCommand(transcript: String): Boolean {
    val cleaned = transcript.trim().lowercase().replace(Regex("[^a-z\\s]"), "").replace(MULTI_SPACE, " ").trim()
    return cleaned in STOP_COMMAND_PHRASES
}

private val ECHO_STRIP_REGEX = Regex("[^a-z0-9\\s]")

private fun normalizeForEchoComparison(text: String): String =
    text.lowercase().replace(ECHO_STRIP_REGEX, "").replace(MULTI_SPACE, " ").trim()

/**
 * Returns `true` when [heard] closely matches [recentSpoken] (substring or high word overlap),
 * indicating acoustic TTS self-echo rather than genuine user speech. Never suppresses explicit
 * stop/cancel commands or short single-word affirmations like "yes" / "next".
 */
fun isLikelySelfEcho(heard: String, recentSpoken: String): Boolean {
    if (heard.isBlank() || recentSpoken.isBlank()) return false
    if (isVoiceStopCommand(heard)) return false
    val heardNorm = normalizeForEchoComparison(heard)
    val recentNorm = normalizeForEchoComparison(recentSpoken)
    if (heardNorm.isEmpty() || recentNorm.isEmpty()) return false
    if (heardNorm.length >= 6 && recentNorm.contains(heardNorm)) return true
    val heardWords = heardNorm.split(' ').filter { it.isNotEmpty() }
    val recentWordSet = recentNorm.split(' ').filter { it.isNotEmpty() }.toSet()
    if (heardWords.size >= 2) {
        val overlap = heardWords.count { it in recentWordSet }.toDouble() / heardWords.size
        return overlap >= 0.65
    }
    return false
}

const val BARGE_IN_HANDS_FREE = "hands_free"
const val BARGE_IN_WAKE = "wake"
const val BARGE_IN_TAP_ONLY = "tap"
const val DEFAULT_BARGE_IN_MODE = BARGE_IN_HANDS_FREE

fun normalizeBargeInMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    BARGE_IN_WAKE -> BARGE_IN_WAKE
    BARGE_IN_TAP_ONLY -> BARGE_IN_TAP_ONLY
    else -> BARGE_IN_HANDS_FREE
}

private val WAKE_PREFIX_REGEX =
    Regex("^\\s*(?:(?:hey|ok|okay)\\s+)?(?:aera|aria|hera)\\b[,:;.!?\\s]*", RegexOption.IGNORE_CASE)

/**
 * Filter a post-barge-in transcript according to [mode]:
 * - In [BARGE_IN_WAKE] mode, returns the command with the wake prefix stripped only when
 *   addressed to Aera (or an explicit stop phrase), returning `null` for side conversations.
 * - Otherwise returns the trimmed transcript (or `null` if blank).
 */
fun extractAddressedVoiceCommand(transcript: String, mode: String): String? {
    val trimmed = transcript.trim()
    if (trimmed.isEmpty()) return null
    if (normalizeBargeInMode(mode) != BARGE_IN_WAKE) return trimmed
    if (isVoiceStopCommand(trimmed)) return trimmed
    val match = WAKE_PREFIX_REGEX.find(trimmed) ?: return null
    val remainder = trimmed.substring(match.range.last + 1).trim()
    return remainder.takeIf { it.isNotEmpty() }
}

/** Format a short proactive spoken callout when DSH pauses for approval or a user question. */
fun formatNeedsInputCallout(reason: String): String {
    val lower = reason.trim().lowercase()
    return when {
        lower.contains("approv") || lower.contains("permission") ->
            "Quick check — I need your approval to continue."
        lower.contains("question") || lower.contains("answer") ->
            "Quick question for you on screen."
        else -> "Need your input on screen."
    }
}

/**
 * Attach a lightweight voice-style hint for Live/Duplex turns so DSH replies concisely
 * and conversationally without needing a separate model or extra API cost.
 */
fun formatVoiceTurnPrompt(transcript: String, conciseReplies: Boolean = true): String {
    val clean = transcript.trim()
    if (clean.isEmpty() || !conciseReplies) return clean
    return "$clean\n$VOICE_STYLE_HINT"
}

/**
 * Remove the appended [VOICE_STYLE_HINT] instruction when rendering, copying, or editing
 * user messages so internal Live voice guidance never clutters the chat UI.
 */
fun stripVoiceStyleHint(text: String): String {
    if (!text.contains(VOICE_STYLE_HINT)) return text
    return text.replace(VOICE_STYLE_HINT, "").trimEnd()
}

/**
 * Strip markdown/code/URL/path noise so on-device TTS reads replies naturally instead of spelling syntax.
 */
fun sanitizeForSpeech(markdown: String): String {
    if (markdown.isBlank()) return ""
    return markdown
        .replace(FENCED_CODE_BLOCK, " code block omitted. ")
        .replace(TABLE_DIVIDER, " ")
        .replace(MARKDOWN_IMAGE, "$1 ")
        .replace(MARKDOWN_LINK, "$1")
        .replace(BARE_URL, "link")
        .replace(WINDOWS_PATH, "$1")
        .replace(POSIX_PATH, "$1")
        .replace(INLINE_CODE, "$1")
        .replace(HEADING_PREFIX, "")
        .replace(BULLET_PREFIX, "")
        .replace(BOLD_ITALIC, "")
        .replace(DASH_PAUSE, ", ")
        .replace('|', ' ')
        .replace(MULTI_SPACE, " ")
        .trim()
}

fun needsConciseSpeechSummary(markdown: String): Boolean =
    markdown.length > 220 ||
        markdown.contains("```") ||
        MARKDOWN_LIST_LINE.containsMatchIn(markdown) ||
        markdown.contains("|---")

internal fun limitSpeechSentences(
    text: String,
    maxSentences: Int = 2,
    maxChars: Int = 220,
): String {
    val clean = text.trim()
    if (clean.isEmpty()) return ""
    val chunker = SentenceSpeechChunker()
    val sentences = (chunker.consume(clean) + chunker.flush()).filter { it.isNotBlank() }
    if (sentences.isEmpty()) return ""
    val picked = StringBuilder()
    var count = 0
    for (sentence in sentences) {
        if (count >= maxSentences) break
        if (picked.isEmpty()) {
            if (sentence.length <= maxChars) {
                picked.append(sentence)
                count++
            } else {
                val clipped = sentence.take((maxChars - 1).coerceAtLeast(1))
                val wordBound = clipped.substringBeforeLast(' ', clipped).trimEnd(',', ';', ':', ' ')
                return if (wordBound.isNotEmpty()) "$wordBound." else sentence.take(maxChars)
            }
        } else if (picked.length + 1 + sentence.length <= maxChars) {
            picked.append(' ').append(sentence)
            count++
        } else {
            break
        }
    }
    return picked.toString()
}

/**
 * Incrementally extracts complete, speech-ready sentences from a growing streaming reply buffer.
 *
 * Call [consume] with each new snapshot of `controller.liveText` (never re-emitting prior text),
 * [flush] when the turn completes, and [reset] when a new turn starts or the user interrupts.
 */
class SentenceSpeechChunker {
    private var consumedLength = 0
    private var pendingRaw = StringBuilder()

    /** Feed the latest full streaming reply text and return any newly completed sentences. */
    fun consume(fullText: String): List<String> {
        if (fullText.length < consumedLength) {
            // Stream buffer restarted for a new turn.
            reset()
        }
        if (fullText.length == consumedLength) return emptyList()
        val delta = fullText.substring(consumedLength)
        consumedLength = fullText.length
        pendingRaw.append(delta)
        return drainCompleteSentences()
    }

    /** Emit any remaining buffered text when the turn finishes. */
    fun flush(): List<String> {
        if (pendingRaw.isEmpty()) return emptyList()
        val cleaned = sanitizeForSpeech(pendingRaw.toString())
        pendingRaw.setLength(0)
        return if (cleaned.isNotEmpty()) listOf(cleaned) else emptyList()
    }

    /** Discard buffered text and cursor (on interrupt, stop, or new turn). */
    fun reset() {
        consumedLength = 0
        pendingRaw.setLength(0)
    }

    private fun drainCompleteSentences(): List<String> {
        val out = mutableListOf<String>()
        while (true) {
            val splitAt = findSentenceBoundary(pendingRaw)
            if (splitAt < 0) break
            val rawSlice = pendingRaw.substring(0, splitAt)
            pendingRaw.delete(0, splitAt)
            val cleaned = sanitizeForSpeech(rawSlice)
            if (cleaned.isNotEmpty()) out.add(cleaned)
        }
        return out
    }

    private fun findSentenceBoundary(buf: CharSequence): Int {
        var inCodeFence = false
        var i = 0
        while (i < buf.length) {
            if (i + 2 < buf.length && buf[i] == '`' && buf[i + 1] == '`' && buf[i + 2] == '`') {
                inCodeFence = !inCodeFence
                i += 3
                continue
            }
            if (!inCodeFence) {
                val ch = buf[i]
                if (ch == '\n' && i > 0) {
                    return i + 1
                }
                if ((ch == '.' || ch == '!' || ch == '?') && i + 1 < buf.length && buf[i + 1].isWhitespace()) {
                    if (ch == '.' && isDecimalOrAbbreviation(buf, i)) {
                        i++
                        continue
                    }
                    return i + 2
                }
            }
            i++
        }
        return -1
    }

    private fun isDecimalOrAbbreviation(buf: CharSequence, dotIndex: Int): Boolean {
        if (dotIndex > 0 && dotIndex + 1 < buf.length &&
            buf[dotIndex - 1].isDigit() && buf[dotIndex + 1].isDigit()
        ) {
            return true
        }
        var start = dotIndex - 1
        while (start >= 0 && !buf[start].isWhitespace()) start--
        val token = buf.substring(start + 1, dotIndex + 1).lowercase()
        return token in ABBREVIATIONS
    }
}

/** Normalized RMS energy (`0.0..1.0`) of a 16-bit PCM mono buffer. */
fun computePcmRms(samples: ShortArray, count: Int = samples.size): Double {
    val n = count.coerceIn(0, samples.size)
    if (n == 0) return 0.0
    var sumSq = 0.0
    for (i in 0 until n) {
        val norm = samples[i].toDouble() / 32768.0
        sumSq += norm * norm
    }
    return kotlin.math.sqrt(sumSq / n)
}

const val BARGE_IN_SENSITIVITY_LOW = "low"
const val BARGE_IN_SENSITIVITY_MEDIUM = "medium"
const val BARGE_IN_SENSITIVITY_HIGH = "high"
const val DEFAULT_BARGE_IN_SENSITIVITY = BARGE_IN_SENSITIVITY_MEDIUM

fun normalizeBargeInSensitivity(raw: String?): String = when (raw?.trim()?.lowercase()) {
    BARGE_IN_SENSITIVITY_LOW -> BARGE_IN_SENSITIVITY_LOW
    BARGE_IN_SENSITIVITY_HIGH -> BARGE_IN_SENSITIVITY_HIGH
    else -> DEFAULT_BARGE_IN_SENSITIVITY
}

/**
 * Consecutive-frame energy VAD with cooldown window and adaptive post-AEC speaker floor for
 * hands-free barge-in during `THINKING` / `SPEAKING`. Uses a lower threshold when a headset is
 * connected and adapts above the warm-up echo floor on loudspeaker to avoid false triggers.
 */
class BargeInDetector(
    private val speakerThreshold: Double = 0.11,
    private val headsetThreshold: Double = 0.08,
    private val requiredFrames: Int = 9,
    private val cooldownMs: Long = 500L,
    private val silentThreshold: Double = 0.045,
    private val silentRequiredFrames: Int = 8,
    private val standbyRequiredFrames: Int = 5,
    private val standbyCooldownMs: Long = 250L,
) {
    private var armedAtMs = 0L
    private var hotFrames = 0
    private var baselineRms = 0.0
    private var baselineSamples = 0

    fun arm(nowMs: Long) {
        armedAtMs = nowMs
        hotFrames = 0
        baselineRms = 0.0
        baselineSamples = 0
    }

    fun reset() {
        hotFrames = 0
        baselineRms = 0.0
        baselineSamples = 0
    }

    /** Feed one frame's normalized RMS energy. Returns `true` when sustained speech is detected. */
    fun onFrame(
        rms: Double,
        nowMs: Long,
        headsetConnected: Boolean,
        silentMode: Boolean = false,
        sensitivity: String = DEFAULT_BARGE_IN_SENSITIVITY,
        standbyMode: Boolean = false,
    ): Boolean {
        val effectiveCooldownMs = if (standbyMode) standbyCooldownMs else cooldownMs
        if (nowMs - armedAtMs < effectiveCooldownMs) {
            hotFrames = 0
            if (!silentMode && !standbyMode && !headsetConnected) {
                baselineRms = if (baselineSamples == 0) {
                    rms
                } else {
                    baselineRms * 0.8 + rms * 0.2
                }
                baselineSamples++
            }
            return false
        }
        val (baseMult, baselineMult) = when (normalizeBargeInSensitivity(sensitivity)) {
            BARGE_IN_SENSITIVITY_HIGH -> 0.78 to 1.55
            BARGE_IN_SENSITIVITY_LOW -> 1.30 to 2.20
            else -> 1.0 to 1.85
        }
        val threshold = when {
            silentMode || standbyMode -> silentThreshold * baseMult
            headsetConnected -> headsetThreshold * baseMult
            else -> {
                val scaledBase = speakerThreshold * baseMult
                if (baselineSamples >= 3) {
                    maxOf(scaledBase, baselineRms * baselineMult)
                } else {
                    scaledBase
                }
            }
        }
        val neededFrames = when {
            standbyMode -> standbyRequiredFrames
            silentMode -> silentRequiredFrames
            else -> requiredFrames
        }
        if (rms >= threshold) {
            hotFrames++
            if (hotFrames >= neededFrames) {
                hotFrames = 0
                return true
            }
        } else {
            hotFrames = (hotFrames - 1).coerceAtLeast(0)
        }
        return false
    }
}

private val DESKTOP_ACTION_PATTERNS = listOf(
    Regex("\\b(on|in)\\s+(the|my)\\s+(pc|computer|desktop|laptop|windows|screen)\\b"),
    Regex("\\b(show|open|view|watch)\\s+(the|my)\\s+(desktop|screen|computer)\\b"),
    Regex("\\b(open|launch|close|minimize|maximize)\\s+(google\\s+)?(chrome|edge|firefox|browser|notepad|explorer|terminal|powershell|cmd|vs\\s*code|vscode|telegram|obsidian|spotify|steam|excel|word)\\b"),
    Regex("\\b(click|double[-\\s]?click|right[-\\s]?click|scroll\\s+(up|down)|type\\s+into|press\\s+enter|take\\s+a\\s+screenshot|computer\\s+use)\\b"),
)

/**
 * Returns `true` when a spoken Live command clearly targets the Windows desktop, so Aera can
 * auto-open Computer View on demand instead of streaming the screen for ordinary conversation.
 */
fun shouldOpenComputerViewForVoice(transcript: String): Boolean {
    val normalized = transcript.trim().lowercase()
    if (normalized.isEmpty()) return false
    return DESKTOP_ACTION_PATTERNS.any { it.containsMatchIn(normalized) }
}

/**
 * Returns `true` when the currently running turn has an in-flight `cua` / `computer_use` tool call.
 */
fun isActiveComputerUseTool(lines: List<ChatLine>, sending: Boolean): Boolean {
    if (!sending) return false
    val latest = lines.lastOrNull { it.role == "tool_call" && it.result == null } ?: return false
    val name = latest.text.trim().lowercase()
    return name.contains("cua") || name.contains("computer_use") || name.contains("computer-use")
}

const val MAX_TRANSIENT_SPEECH_ERRORS = 6

/** Calm capped backoff for quiet empty-listen retries in continuous hands-free mode. */
fun computeEmptyListenRetryDelayMs(attempt: Int): Long {
    val shift = (attempt - 1).coerceIn(0, 3)
    return minOf(400L * (1L shl shift), 2_500L)
}

/** Backoff for transient SpeechRecognizer errors (busy, network, server, audio). */
fun computeTransientSpeechErrorRetryDelayMs(attempt: Int): Long = when (attempt.coerceAtLeast(1)) {
    1 -> 800L
    2 -> 1_500L
    3 -> 2_500L
    else -> 3_000L
}

data class TurnEndSpeechPlan(
    val effectiveText: String,
    val shouldMarkFinalKeySpoken: Boolean,
    val allowConciseSummary: Boolean,
)

/**
 * Resolve what (if anything) still needs to be spoken when `sending` transitions `true -> false`,
 * ensuring multi-step turns speak the final assistant message without re-speaking stale messages
 * from earlier turns.
 */
fun resolveTurnEndSpeechPlan(
    liveText: String,
    finalAssistantText: String,
    finalAssistantKey: String?,
    lastSpokenFinalKey: String?,
    lastStreamedLiveText: String,
    spokeInCurrentTurn: Boolean,
): TurnEndSpeechPlan = when {
    liveText.isNotBlank() -> TurnEndSpeechPlan(
        effectiveText = liveText,
        shouldMarkFinalKeySpoken = false,
        allowConciseSummary = !spokeInCurrentTurn,
    )
    !spokeInCurrentTurn &&
        finalAssistantText.isNotBlank() &&
        finalAssistantKey != lastSpokenFinalKey -> TurnEndSpeechPlan(
        effectiveText = finalAssistantText,
        shouldMarkFinalKeySpoken = true,
        allowConciseSummary = true,
    )
    finalAssistantText.isNotBlank() &&
        finalAssistantKey != lastSpokenFinalKey &&
        finalAssistantText.trim() != lastStreamedLiveText.trim() -> TurnEndSpeechPlan(
        effectiveText = finalAssistantText,
        shouldMarkFinalKeySpoken = true,
        allowConciseSummary = true,
    )
    else -> TurnEndSpeechPlan(
        effectiveText = "",
        shouldMarkFinalKeySpoken = false,
        allowConciseSummary = false,
    )
}

enum class AudioFocusEvent {
    GAIN,
    LOSS,
    LOSS_TRANSIENT,
    OTHER,
}

enum class AudioFocusAction {
    NONE,
    PAUSE_PERMANENT,
    PAUSE_TRANSIENT,
    RESUME,
}

data class AudioFocusDecision(
    val action: AudioFocusAction,
    val pausedForAudioFocus: Boolean,
)

data class DuplexPauseState(
    val phase: DuplexPhase,
    val pausedByUser: Boolean,
    val pausedForAudioFocus: Boolean,
    val shouldAbandonAudioFocus: Boolean,
    val shouldStopRuntime: Boolean,
)

fun resolvePauseState(
    currentPhase: DuplexPhase,
    pausedByUser: Boolean,
    pausedForAudioFocus: Boolean,
    automatic: Boolean,
): DuplexPauseState {
    if (currentPhase == DuplexPhase.OFF) {
        return DuplexPauseState(
            phase = DuplexPhase.OFF,
            pausedByUser = pausedByUser,
            pausedForAudioFocus = pausedForAudioFocus,
            shouldAbandonAudioFocus = false,
            shouldStopRuntime = false,
        )
    }
    val nextPausedByUser = if (!automatic) true else pausedByUser
    val nextPausedForAudioFocus = if (!automatic) false else pausedForAudioFocus
    val shouldStop = currentPhase != DuplexPhase.PAUSED
    return DuplexPauseState(
        phase = DuplexPhase.PAUSED,
        pausedByUser = nextPausedByUser,
        pausedForAudioFocus = nextPausedForAudioFocus,
        shouldAbandonAudioFocus = shouldStop && !nextPausedForAudioFocus,
        shouldStopRuntime = shouldStop,
    )
}

fun canAutoResume(
    phase: DuplexPhase,
    pausedByUser: Boolean,
    pausedForAudioFocus: Boolean,
): Boolean = phase == DuplexPhase.PAUSED && !pausedByUser && !pausedForAudioFocus

fun resolveAudioFocusChange(
    event: AudioFocusEvent,
    phase: DuplexPhase,
    pausedByUser: Boolean,
    pausedForAudioFocus: Boolean,
): AudioFocusDecision = when (event) {
    AudioFocusEvent.LOSS -> {
        if (phase != DuplexPhase.OFF) {
            AudioFocusDecision(
                action = AudioFocusAction.PAUSE_PERMANENT,
                pausedForAudioFocus = false,
            )
        } else {
            AudioFocusDecision(AudioFocusAction.NONE, pausedForAudioFocus)
        }
    }
    AudioFocusEvent.LOSS_TRANSIENT -> {
        if (phase != DuplexPhase.OFF && phase != DuplexPhase.PAUSED) {
            AudioFocusDecision(
                action = AudioFocusAction.PAUSE_TRANSIENT,
                pausedForAudioFocus = true,
            )
        } else {
            AudioFocusDecision(AudioFocusAction.NONE, pausedForAudioFocus)
        }
    }
    AudioFocusEvent.GAIN -> {
        if (phase == DuplexPhase.PAUSED && pausedForAudioFocus && !pausedByUser) {
            AudioFocusDecision(
                action = AudioFocusAction.RESUME,
                pausedForAudioFocus = false,
            )
        } else {
            AudioFocusDecision(AudioFocusAction.NONE, pausedForAudioFocus)
        }
    }
    AudioFocusEvent.OTHER -> AudioFocusDecision(AudioFocusAction.NONE, pausedForAudioFocus)
}

enum class TransientSpeechErrorAction {
    CANCEL_AND_RETRY,
    DESTROY_AND_RETRY,
    PAUSE_WITH_ERROR,
}

data class TransientSpeechErrorDecision(
    val action: TransientSpeechErrorAction,
    val delayMs: Long = 0L,
)

fun resolveTransientSpeechError(attempt: Int): TransientSpeechErrorDecision {
    val normalized = attempt.coerceAtLeast(1)
    return when {
        normalized > MAX_TRANSIENT_SPEECH_ERRORS -> TransientSpeechErrorDecision(
            action = TransientSpeechErrorAction.PAUSE_WITH_ERROR,
            delayMs = 0L,
        )
        normalized >= 2 -> TransientSpeechErrorDecision(
            action = TransientSpeechErrorAction.DESTROY_AND_RETRY,
            delayMs = computeTransientSpeechErrorRetryDelayMs(normalized),
        )
        else -> TransientSpeechErrorDecision(
            action = TransientSpeechErrorAction.CANCEL_AND_RETRY,
            delayMs = computeTransientSpeechErrorRetryDelayMs(normalized),
        )
    }
}

const val MID_TURN_SPEECH_COOLDOWN_MS = 8_000L

enum class MidTurnSpeechAction {
    SKIP,
    FLUSH_CHUNKER_TAIL,
    SPEAK_CRISP,
}

data class MidTurnSpeechDecision(
    val action: MidTurnSpeechAction,
    val textToSpeak: String = "",
    val shouldMarkFinalKeySpoken: Boolean = false,
)

fun resolveMidTurnSpeechDecision(
    finalAssistantText: String,
    finalAssistantKey: String?,
    lastSpokenFinalKey: String?,
    lastStreamedLiveText: String,
    spokeInCurrentTurn: Boolean,
    hasNoPendingSpeech: Boolean,
    lastMidTurnSpeechAtMs: Long,
    nowMs: Long,
): MidTurnSpeechDecision {
    if (finalAssistantText.isBlank() || finalAssistantKey == lastSpokenFinalKey) {
        return MidTurnSpeechDecision(action = MidTurnSpeechAction.SKIP)
    }
    if (spokeInCurrentTurn && finalAssistantText.trim() == lastStreamedLiveText.trim()) {
        return MidTurnSpeechDecision(
            action = MidTurnSpeechAction.FLUSH_CHUNKER_TAIL,
            shouldMarkFinalKeySpoken = true,
        )
    }
    if (spokeInCurrentTurn) {
        return MidTurnSpeechDecision(action = MidTurnSpeechAction.SKIP)
    }
    val cooldownElapsed =
        lastMidTurnSpeechAtMs == 0L || nowMs - lastMidTurnSpeechAtMs >= MID_TURN_SPEECH_COOLDOWN_MS
    if (!hasNoPendingSpeech || !cooldownElapsed) {
        return MidTurnSpeechDecision(
            action = MidTurnSpeechAction.SKIP,
            shouldMarkFinalKeySpoken = true,
        )
    }
    val condensed = if (needsConciseSpeechSummary(finalAssistantText)) {
        RulesVoicePresenter.presentForSpeech(finalAssistantText)
    } else {
        sanitizeForSpeech(finalAssistantText)
    }
    val crisp = limitSpeechSentences(condensed, maxSentences = 2, maxChars = 220)
    return if (crisp.isNotBlank()) {
        MidTurnSpeechDecision(
            action = MidTurnSpeechAction.SPEAK_CRISP,
            textToSpeak = crisp,
            shouldMarkFinalKeySpoken = true,
        )
    } else {
        MidTurnSpeechDecision(
            action = MidTurnSpeechAction.SKIP,
            shouldMarkFinalKeySpoken = true,
        )
    }
}

enum class IdleListenAction {
    RETURN_TO_THINKING,
    ENTER_SILENT_STANDBY,
    RETRY_RECOGNIZER,
}

fun resolveIdleListenAction(
    turnInProgress: Boolean,
    consecutiveEmptyListens: Int,
    canUseStandby: Boolean,
): IdleListenAction = when {
    turnInProgress -> IdleListenAction.RETURN_TO_THINKING
    canUseStandby && consecutiveEmptyListens >= 1 -> IdleListenAction.ENTER_SILENT_STANDBY
    else -> IdleListenAction.RETRY_RECOGNIZER
}
