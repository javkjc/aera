package com.zeren.aera.data

const val GATEKEEPER_OFF = "off"
const val GATEKEEPER_RULES = "rules"
const val GATEKEEPER_AUTO = "auto"
const val DEFAULT_GATEKEEPER_MODE = GATEKEEPER_OFF

fun normalizeGatekeeperMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
    GATEKEEPER_RULES -> GATEKEEPER_RULES
    GATEKEEPER_AUTO -> GATEKEEPER_AUTO
    else -> GATEKEEPER_OFF
}

enum class LocalGatekeeperAction {
    STOP_TURN,
    PAUSE_VOICE,
    OPEN_COMPUTER_VIEW,
    CLOSE_COMPUTER_VIEW,
}

data class GatekeeperContext(
    val isVoice: Boolean,
    val connected: Boolean,
    val turnInProgress: Boolean,
    val computerViewOpen: Boolean,
    val hasAttachments: Boolean,
)

enum class VoiceReasoningTier {
    DEFAULT,
    FAST,
    DEEP,
}

sealed interface GatekeeperDecision {
    data class HandleLocal(val action: LocalGatekeeperAction, val feedback: String) : GatekeeperDecision
    data class ReplyLocally(
        val spokenReply: String,
        val feedback: String,
        val originalTranscript: String? = null,
    ) : GatekeeperDecision
    data class DropNoise(val reason: String) : GatekeeperDecision
    data class HoldForClarify(val rawText: String, val reason: String) : GatekeeperDecision
    data class CleanAndSend(
        val cleanedText: String,
        val originalText: String,
        val reasoningTier: VoiceReasoningTier = VoiceReasoningTier.DEFAULT,
    ) : GatekeeperDecision
    data class PassThrough(
        val text: String,
        val reasoningTier: VoiceReasoningTier = VoiceReasoningTier.DEFAULT,
    ) : GatekeeperDecision
}

interface OnDeviceGatekeeper {
    suspend fun evaluate(input: String, context: GatekeeperContext): GatekeeperDecision
}

interface VoicePresenter {
    fun presentForSpeech(markdown: String): String
    fun formatToolProgressCallout(toolName: String): String?
}

private val NON_ALPHA_SPACE_REGEX = Regex("[^a-z\\s]")
private val WHITESPACE_REGEX = Regex("\\s+")
private val PUNCT_OR_SPACE_REGEX = Regex("[\\p{P}\\p{S}\\s]+")
private val EDGE_PUNCT_REGEX = Regex("^[\\p{P}\\p{S}]+|[\\p{P}\\p{S}]+$")
private val PATH_SEPARATOR_REGEX = Regex("""(\w[/\\]|[/\\]\w)""")
private val CODE_EXTENSION_REGEX =
    Regex("""\.(kt|java|py|ts|js|json|md|yml|yaml|xml|sh)\b""", RegexOption.IGNORE_CASE)
private val STANDALONE_SELF_ABORT_REGEX =
    Regex("""^(wait\s+no|never\s*mind|forget\s+it|scratch\s+that)[.!?]*$""")
private val TRAILING_SELF_ABORT_REGEX =
    Regex("""(?:,|;|\.\.\.|…|--|—|\s-\s)\s*(wait\s+no|never\s*mind|forget\s+it|scratch\s+that)[.!?]*$""")
private val LEADING_FILLER_REGEX =
    Regex("""^(?:(?:um|uh|uhh|umm|erm)(?:[\s,]+|$)|like(?:,\s*|\s+))""", RegexOption.IGNORE_CASE)
private val MID_FILLER_REGEX =
    Regex("""(?:,\s*|\s+)\b(?:uh|um|uhh|umm|erm)\b(?:\s*,)?(?=[\s.!?]|$)""", RegexOption.IGNORE_CASE)
private val STUTTER_WORD_REGEX = Regex("""[A-Za-z']+""")
private val FENCED_CODE_REGEX = Regex("""```[\s\S]*?```""")
private val UNCLOSED_CODE_FENCE_REGEX = Regex("""```[\s\S]*$""")

private val PAUSE_VOICE_PHRASES = setOf(
    "pause",
    "pause voice",
    "pause live",
    "mute mic",
    "mute microphone",
)

private val CLOSE_COMPUTER_VIEW_PHRASES = setOf(
    "close computer view",
    "close the computer view",
    "hide computer view",
    "hide the computer view",
    "exit computer view",
    "leave computer view",
    "close screen",
    "hide screen",
)

private val OPEN_COMPUTER_VIEW_PHRASES = setOf(
    "open computer view",
    "open the computer view",
    "show computer view",
    "show the computer view",
    "show screen",
    "show my screen",
    "watch screen",
    "watch my screen",
)

private val FORGOT_PHRASES = setOf(
    "i forgot",
    "forgot",
    "never mind i forgot",
    "i forgot what i was going to say",
    "lost my train of thought",
)

private val THANKS_PHRASES = setOf(
    "thanks",
    "thank you",
    "thanks aera",
    "thank you aera",
    "appreciate it",
    "awesome thanks",
    "great thanks",
    "okay thanks",
    "ok thanks",
)

private val WRAP_UP_PHRASES = setOf(
    "all good",
    "thats all",
    "im good",
    "were good",
    "nothing else",
)

private val IDLE_NEVER_MIND_PHRASES = setOf(
    "never mind",
    "nevermind",
)

private fun resolveLocalSocialReply(normalizedPhrase: String): GatekeeperDecision.ReplyLocally? = when (normalizedPhrase) {
    in FORGOT_PHRASES -> GatekeeperDecision.ReplyLocally(
        spokenReply = "No worries at all, just let me know whenever it comes back to you.",
        feedback = "Standing by",
    )
    in THANKS_PHRASES -> GatekeeperDecision.ReplyLocally(
        spokenReply = "Anytime! Let me know if you need anything else.",
        feedback = "You're welcome",
    )
    in WRAP_UP_PHRASES -> GatekeeperDecision.ReplyLocally(
        spokenReply = "Sounds good, I'm here whenever you need me.",
        feedback = "Standing by",
    )
    in IDLE_NEVER_MIND_PHRASES -> GatekeeperDecision.ReplyLocally(
        spokenReply = "No problem, standing by.",
        feedback = "Standing by",
    )
    else -> null
}

internal val PURE_NOISE_WORDS = setOf(
    "uh",
    "um",
    "umm",
    "uhh",
    "erm",
    "er",
    "hmm",
    "hmmm",
    "hm",
    "ah",
    "ahh",
    "oh",
    "mm",
    "mhm",
    "huh",
)

private val DANGLING_FILLERS = setOf("uh", "um", "uhh", "umm", "erm")

private val DANGLING_LEADERS = setOf(
    "a",
    "an",
    "the",
    "to",
    "for",
    "of",
    "in",
    "on",
    "at",
    "with",
    "from",
    "by",
    "into",
    "onto",
    "about",
    "my",
    "our",
    "your",
    "this",
    "that",
)

private val SPEECH_ABBREVIATIONS = setOf(
    "mr.",
    "mrs.",
    "ms.",
    "dr.",
    "prof.",
    "sr.",
    "jr.",
    "vs.",
    "etc.",
    "e.g.",
    "i.e.",
)

internal fun containsTechnicalContent(text: String): Boolean {
    if ('`' in text) return true
    if (text.contains("http://", ignoreCase = true) || text.contains("https://", ignoreCase = true)) {
        return true
    }
    if (PATH_SEPARATOR_REGEX.containsMatchIn(text)) return true
    if (CODE_EXTENSION_REGEX.containsMatchIn(text)) return true
    if (text.startsWith("--") || text.contains(" --")) return true
    if (text.any { it.isDigit() }) return true
    return false
}

private val LOCAL_REPLY_BLOCKED_WORDS = setOf(
    "weather", "forecast", "news", "headline", "headlines", "price", "prices",
    "stock", "stocks", "today", "tonight", "yesterday", "tomorrow", "now",
    "time", "date", "current", "latest",
    "search", "google", "chrome", "browser", "tab", "tabs", "window", "windows",
    "screen", "desktop", "computer", "pc", "laptop", "app", "apps",
    "obsidian", "vscode", "terminal", "powershell", "explorer", "notepad",
    "spotify", "slack", "discord", "telegram", "email", "emails", "gmail", "calendar",
    "file", "files", "folder", "folders", "directory", "path",
    "code", "git", "github", "commit", "commits", "push", "pull", "branch", "repo",
    "test", "tests", "build", "builds", "run", "runs",
    "open", "close", "click", "scroll", "type", "send", "edit", "write",
    "delete", "restart", "install", "deploy", "debug", "error", "errors", "bug", "bugs",
    "log", "logs",
    "remember", "earlier", "previous", "previously", "above", "before", "last",
    "that", "this", "it", "its", "those", "these", "they", "them",
)

private val LOCAL_REPLY_TOKEN_SPLIT_REGEX = Regex("[^a-z]+")

fun resolveTargetEffortForTier(
    tier: VoiceReasoningTier,
    availableEfforts: List<String>,
): String? {
    val preferredOrder = when (tier) {
        VoiceReasoningTier.DEFAULT -> return null
        VoiceReasoningTier.FAST -> listOf("low", "off", "none", "minimal")
        VoiceReasoningTier.DEEP -> listOf("high", "medium")
    }
    for (candidate in preferredOrder) {
        val match = availableEfforts.firstOrNull { it.trim().equals(candidate, ignoreCase = true) }
        if (match != null) return match
    }
    return null
}

fun canAllowLocalAiReply(utterance: String, context: GatekeeperContext): Boolean {
    if (!context.isVoice || context.turnInProgress || context.computerViewOpen || context.hasAttachments) {
        return false
    }
    val trimmed = utterance.trim()
    if (trimmed.isEmpty()) return false
    if (containsTechnicalContent(trimmed)) return false
    if (shouldOpenComputerViewForVoice(trimmed)) return false
    val words = trimmed.lowercase().split(LOCAL_REPLY_TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
    if (words.any { it in LOCAL_REPLY_BLOCKED_WORDS }) return false
    return true
}

internal fun cleanVoiceFiller(text: String): String {
    var current = text.trim()
    while (current.isNotEmpty()) {
        val stripped = current.replaceFirst(LEADING_FILLER_REGEX, "").trimStart()
        if (stripped == current) break
        current = stripped
    }
    if (current.isEmpty()) return ""
    current = current.replace(MID_FILLER_REGEX, "")
    val tokens = current.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return ""
    val deduped = mutableListOf<String>()
    var i = 0
    while (i < tokens.size) {
        if (i + 3 < tokens.size &&
            isStutterWord(tokens[i]) &&
            isStutterWord(tokens[i + 1]) &&
            tokens[i].equals(tokens[i + 2], ignoreCase = true) &&
            tokens[i + 1].equals(tokens[i + 3], ignoreCase = true)
        ) {
            deduped.add(tokens[i])
            deduped.add(tokens[i + 1])
            i += 4
            continue
        }
        if (i + 1 < tokens.size &&
            isStutterWord(tokens[i]) &&
            tokens[i].equals(tokens[i + 1], ignoreCase = true)
        ) {
            deduped.add(tokens[i])
            var next = i + 2
            while (next < tokens.size && tokens[i].equals(tokens[next], ignoreCase = true)) {
                next++
            }
            i = next
            continue
        }
        deduped.add(tokens[i])
        i++
    }
    return deduped.joinToString(" ").trim()
}

private fun isStutterWord(token: String): Boolean = STUTTER_WORD_REGEX.matches(token)

object RulesGatekeeper : OnDeviceGatekeeper {
    override suspend fun evaluate(input: String, context: GatekeeperContext): GatekeeperDecision =
        evaluateSync(input, context)

    fun evaluateSync(input: String, context: GatekeeperContext): GatekeeperDecision {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return GatekeeperDecision.DropNoise("Empty input")

        val normalizedPhrase = trimmed
            .lowercase()
            .replace(NON_ALPHA_SPACE_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

        // Instant local replies for standalone social/wrap-up remarks when idle (voice only)
        if (context.isVoice && !context.turnInProgress) {
            resolveLocalSocialReply(normalizedPhrase)?.let { return it }
        }

        // Local commands (checked first)
        if (context.isVoice && isVoiceStopCommand(trimmed)) {
            return GatekeeperDecision.HandleLocal(LocalGatekeeperAction.STOP_TURN, "Stopped")
        }
        if (context.isVoice && normalizedPhrase in PAUSE_VOICE_PHRASES) {
            return GatekeeperDecision.HandleLocal(LocalGatekeeperAction.PAUSE_VOICE, "Live voice paused")
        }
        if (context.isVoice && normalizedPhrase in CLOSE_COMPUTER_VIEW_PHRASES) {
            return GatekeeperDecision.HandleLocal(
                LocalGatekeeperAction.CLOSE_COMPUTER_VIEW,
                if (context.computerViewOpen) "Closed Computer View" else "Computer View already closed",
            )
        }
        if (context.isVoice && normalizedPhrase in OPEN_COMPUTER_VIEW_PHRASES) {
            return GatekeeperDecision.HandleLocal(
                LocalGatekeeperAction.OPEN_COMPUTER_VIEW,
                if (!context.computerViewOpen) "Opened Computer View" else "Computer View already open",
            )
        }

        // Mid-turn safety: never delay or drop steering instructions.
        if (context.turnInProgress) {
            return GatekeeperDecision.PassThrough(trimmed)
        }

        // Typed text safety: never alter or drop typed messages.
        if (!context.isVoice) {
            return GatekeeperDecision.PassThrough(trimmed)
        }

        // Pure noise drop (voice)
        val compacted = trimmed.replace(PUNCT_OR_SPACE_REGEX, "")
        val noiseWords = trimmed
            .lowercase()
            .split(WHITESPACE_REGEX)
            .map { it.replace(EDGE_PUNCT_REGEX, "") }
            .filter { it.isNotEmpty() }
        if (compacted.isEmpty() ||
            compacted.length <= 1 ||
            (noiseWords.isNotEmpty() && noiseWords.all { it in PURE_NOISE_WORDS })
        ) {
            return GatekeeperDecision.DropNoise("Ignored background noise")
        }

        // Technical / visual / attachment guard
        if (context.hasAttachments || context.computerViewOpen || containsTechnicalContent(trimmed)) {
            return GatekeeperDecision.PassThrough(trimmed)
        }

        // Cut-off / self-abort heuristic (voice)
        val lowerTrimmed = trimmed.lowercase()
        if (lowerTrimmed.endsWith("...") ||
            lowerTrimmed.endsWith("…") ||
            STANDALONE_SELF_ABORT_REGEX.containsMatchIn(lowerTrimmed) ||
            TRAILING_SELF_ABORT_REGEX.containsMatchIn(lowerTrimmed)
        ) {
            return GatekeeperDecision.HoldForClarify(trimmed, "Voice turn sounded incomplete")
        }
        val rawTokens = lowerTrimmed.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (rawTokens.size >= 2) {
            val lastWord = rawTokens.last().replace(EDGE_PUNCT_REGEX, "")
            val prevWord = rawTokens[rawTokens.size - 2].replace(EDGE_PUNCT_REGEX, "")
            if (lastWord in DANGLING_FILLERS && prevWord in DANGLING_LEADERS) {
                return GatekeeperDecision.HoldForClarify(trimmed, "Voice turn sounded cut off")
            }
        }

        // Safe deterministic filler/stutter cleanup (voice, non-technical)
        val cleaned = cleanVoiceFiller(trimmed)
        if (cleaned.isBlank()) {
            return GatekeeperDecision.DropNoise("Ignored background noise")
        }
        if (cleaned != trimmed) {
            return GatekeeperDecision.CleanAndSend(cleaned, trimmed)
        }
        return GatekeeperDecision.PassThrough(trimmed)
    }
}

object RulesVoicePresenter : VoicePresenter {
    private const val SHORT_SPEECH_MAX_CHARS = 420
    private const val SUMMARY_MAX_CHARS = 240
    private const val ON_SCREEN_SUFFIX = "Full details are on screen."

    override fun presentForSpeech(markdown: String): String {
        if (!markdown.contains("```") && markdown.length <= SHORT_SPEECH_MAX_CHARS) {
            return sanitizeForSpeech(markdown)
        }
        val withoutFences = markdown
            .replace(FENCED_CODE_REGEX, " ")
            .replace(UNCLOSED_CODE_FENCE_REGEX, " ")
        val sanitized = sanitizeForSpeech(withoutFences)
        if (sanitized.isBlank()) {
            return "Done. $ON_SCREEN_SUFFIX"
        }
        val summary = extractSummarySentences(sanitized, maxSentences = 2, maxChars = SUMMARY_MAX_CHARS)
        if (summary.isBlank()) {
            return "Done. $ON_SCREEN_SUFFIX"
        }
        val endsWithTerminal = summary.endsWith(".") ||
            summary.endsWith("!") ||
            summary.endsWith("?") ||
            summary.endsWith(":")
        return if (endsWithTerminal) {
            "$summary $ON_SCREEN_SUFFIX"
        } else {
            "$summary. $ON_SCREEN_SUFFIX"
        }
    }

    override fun formatToolProgressCallout(toolName: String): String? {
        val lower = toolName.trim().lowercase()
        if (lower.isEmpty()) return null
        return when {
            lower.contains("bash") ||
                lower.contains("shell") ||
                lower.contains("exec") ||
                lower.contains("run_command") -> "Running a command…"
            lower.contains("read") ||
                lower.contains("view") ||
                lower.contains("cat") ||
                lower.contains("grep") ||
                lower.contains("search") ||
                lower.contains("find") ||
                lower.contains("glob") -> "Checking files…"
            lower.contains("edit") ||
                lower.contains("write") ||
                lower.contains("patch") ||
                lower.contains("replace") -> "Updating files…"
            lower.contains("cua") ||
                lower.contains("computer") ||
                lower.contains("desktop") ||
                lower.contains("browser") ||
                lower.contains("click") ||
                lower.contains("type") -> "Working on the screen…"
            else -> null
        }
    }

    /**
     * Build a brief, natural spoken acknowledgement for a voice command before DSH starts working
     * (e.g. "open a new tab in obsidian" -> "Okay, opening a new tab in obsidian now.").
     */
    fun formatVoiceAcknowledgement(transcript: String): String {
        val cleaned = transcript.trim().trimEnd('.', '!', '?').replace(WHITESPACE_REGEX, " ")
        if (cleaned.isEmpty() || containsTechnicalContent(cleaned) || cleaned.length > 72) {
            return "Got it, working on that."
        }
        val lower = cleaned.lowercase()
        val actionVerbs = listOf(
            "open " to "opening ",
            "close " to "closing ",
            "check " to "checking ",
            "find " to "finding ",
            "search " to "searching ",
            "create " to "creating ",
            "start " to "starting ",
            "run " to "running ",
            "send " to "sending ",
            "read " to "reading ",
            "show " to "showing ",
            "switch " to "switching ",
        )
        for ((prefix, gerund) in actionVerbs) {
            if (lower.startsWith(prefix)) {
                val rest = cleaned.substring(prefix.length).trim()
                if (rest.isNotEmpty()) {
                    return "Okay, $gerund$rest now."
                }
            }
        }
        if (lower.startsWith("can you ") || lower.startsWith("could you ") || lower.startsWith("please ")) {
            val stripped = cleaned.replaceFirst(Regex("(?i)^(?:can you|could you|please)\\s+"), "")
            val strippedLower = stripped.lowercase()
            for ((prefix, gerund) in actionVerbs) {
                if (strippedLower.startsWith(prefix)) {
                    val rest = stripped.substring(prefix.length).trim()
                    if (rest.isNotEmpty()) {
                        return "Okay, $gerund$rest now."
                    }
                }
            }
        }
        return "Got it, working on that."
    }

    private fun extractSummarySentences(text: String, maxSentences: Int, maxChars: Int): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        val sentences = splitSentences(clean)
        if (sentences.isEmpty()) return truncateAtWordBoundary(clean, maxChars)
        val picked = StringBuilder()
        var count = 0
        for (sentence in sentences) {
            if (count >= maxSentences) break
            if (picked.isEmpty()) {
                if (sentence.length <= maxChars) {
                    picked.append(sentence)
                    count++
                } else {
                    return truncateAtWordBoundary(sentence, maxChars)
                }
            } else {
                if (picked.length + 1 + sentence.length <= maxChars) {
                    picked.append(' ').append(sentence)
                    count++
                } else {
                    break
                }
            }
        }
        return picked.toString().trim()
    }

    private fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?') {
                val atEnd = i == text.length - 1
                val followedBySpace = i + 1 < text.length && text[i + 1].isWhitespace()
                if (atEnd || followedBySpace) {
                    if (ch == '.' && isDecimalOrAbbreviation(text, i)) {
                        i++
                        continue
                    }
                    val slice = text.substring(start, i + 1).trim()
                    if (slice.isNotEmpty()) result.add(slice)
                    i++
                    while (i < text.length && text[i].isWhitespace()) i++
                    start = i
                    continue
                }
            }
            i++
        }
        if (start < text.length) {
            val tail = text.substring(start).trim()
            if (tail.isNotEmpty()) result.add(tail)
        }
        return result
    }

    private fun isDecimalOrAbbreviation(text: String, dotIndex: Int): Boolean {
        if (dotIndex > 0 && dotIndex + 1 < text.length &&
            text[dotIndex - 1].isDigit() && text[dotIndex + 1].isDigit()
        ) {
            return true
        }
        var start = dotIndex - 1
        while (start >= 0 && !text[start].isWhitespace()) start--
        val token = text.substring(start + 1, dotIndex + 1).lowercase()
        return token in SPEECH_ABBREVIATIONS
    }

    private fun truncateAtWordBoundary(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val slice = text.substring(0, maxChars)
        val lastSpace = slice.lastIndexOf(' ')
        val cut = if (lastSpace > maxChars / 3) slice.substring(0, lastSpace) else slice
        return cut.trimEnd(' ', ',', ';', ':', '-', '—')
    }
}
