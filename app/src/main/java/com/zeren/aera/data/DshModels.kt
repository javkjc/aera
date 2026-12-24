package com.zeren.aera.data

import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Any DSH Web launch link: http/https, hostname / LAN IP / Tailscale name / cloud VM IP,
 * optional port and optional base path, with the per-process `token` query parameter.
 * Never log the token or the whole link.
 */
data class DshLink(
    val host: String,
    val port: Int,
    val token: String,
    /** scheme://host[:port] with no trailing path. */
    val origin: String,
    /** Encoded path prefix without a trailing slash, or "" for a root install. */
    val pathPrefix: String = "",
    val scheme: String = "http",
) {
    val baseUrl: String get() = origin + pathPrefix
    val wsBaseUrl: String
        get() = (if (scheme == "https") "wss" else "ws") + "://" + origin.removePrefix("$scheme://") + pathPrefix

    /** Text form to persist after a QR login: baseUrl with the launch token as a query param. */
    fun launchLinkText(): String {
        val encoded = runCatching {
            baseUrl.toHttpUrlOrNull()?.newBuilder()?.addQueryParameter("token", token)?.build()?.toString()
        }.getOrNull()
        return encoded ?: "$baseUrl/?token=$token"
    }

    companion object {
        private val URL_IN_TEXT = Regex("""https?://[^\s]+""")

        fun parse(text: String): DshLink? {
            val trimmed = text.trim()
            val candidates = listOfNotNull(
                trimmed.toHttpUrlOrNull(),
                URL_IN_TEXT.find(trimmed)?.value?.toHttpUrlOrNull(),
            )
            for (url in candidates) {
                if (url.scheme != "http" && url.scheme != "https") continue
                val token = url.queryParameter("token")?.takeIf { it.isNotBlank() } ?: continue
                val prefix = url.encodedPath.trimEnd('/')
                val origin = url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
                return DshLink(
                    host = url.host,
                    port = url.port,
                    token = token,
                    origin = origin,
                    pathPrefix = prefix,
                    scheme = url.scheme,
                )
            }
            return null
        }
    }
}

class DshException(message: String, val statusCode: Int? = null) : Exception(message)

data class SessionRow(
    val id: String,
    val title: String,
    val running: Boolean,
    val cwd: String? = null,
    val updatedAt: Long? = null,
    val lastPromptAt: Long? = null,
    val blank: Boolean = false,
) {
    val lastActivityAt: Long get() = maxOf(updatedAt ?: 0L, lastPromptAt ?: 0L)
}

data class AgentPreset(
    val id: String,
    val name: String,
    val description: String? = null,
    val isDefault: Boolean = false,
    val broken: String? = null,
)

data class CommandDescriptor(
    val name: String,
    val description: String,
    val hint: String? = null,
    val acceptsAttachments: Boolean = false,
)

data class CommandOutcome(val ok: Boolean, val text: String?)

data class FileReferenceCandidate(val path: String, val kind: String)

data class ActiveFileMention(val start: Int, val query: String, val quoted: Boolean)

data class ChatLine(
    val role: String,
    val text: String,
    val seq: Long = 0,
    val timeMs: Long? = null,
    /** Tool arguments (JSON string) for tool_call rows; null otherwise. */
    val detail: String? = null,
    /** Durable image attachments of a user message (refs only; bytes fetched lazily). */
    val images: List<ChatImage> = emptyList(),
    /** Durable file attachments of a user message. */
    val files: List<ChatFile> = emptyList(),
    /** Tool-call id shared by a tool_call row and its matching tool/result event. */
    val callId: String? = null,
    /** Flattened text of the matching tool result, once it has arrived. */
    val result: String? = null,
    val resultIsError: Boolean = false,
)

data class ChatImage(
    val attachmentId: String,
    val mediaType: String,
    val width: Int? = null,
    val height: Int? = null,
    val name: String? = null,
    /** The exact ImageAttachmentRef JSON object, for session/attachment requests. */
    val refJson: String,
)

data class ChatFile(
    val attachmentId: String,
    val name: String,
    val bytes: Long? = null,
)

/** Stable LazyColumn key independent of list index (so prepending history keeps the viewport). */
fun chatLineKey(line: ChatLine): String = buildString {
    append(line.seq).append('|').append(line.role).append('|').append(line.text.hashCode())
    append('|').append(line.detail?.hashCode() ?: 0)
    for (image in line.images) append('|').append(image.attachmentId)
    for (file in line.files) append('|').append(file.attachmentId)
    append('|').append(line.callId?.hashCode() ?: 0)
    append('|').append(line.result?.hashCode() ?: 0)
    append('|').append(line.resultIsError)
}

data class QueueItem(val id: String, val placement: String, val text: String)

data class HistoryPage(val lines: List<ChatLine>, val hasMore: Boolean)

data class TurnOutlineEntry(val turn: Int, val seq: Long, val prompt: String, val response: String)

data class GoalProjectionView(
    val objective: String,
    val phase: String,
    val roundsStarted: Int? = null,
    val maxGoalRounds: Int? = null,
    val blockedReason: String? = null,
)

data class SubagentCatalogEntryView(
    val id: String,
    val mode: String,
    val label: String? = null,
    val name: String? = null,
    val createdAt: Long? = null,
)

data class SubagentTimingView(
    val settledMs: Long = 0L,
    val activeSince: Long? = null,
    val activeThrough: Long? = null,
    val lastTurnCompleted: Boolean? = null,
    val lastTurnEndedAt: Long? = null,
)

data class TokenUsageView(
    val uncachedInput: Long = 0L,
    val output: Long = 0L,
    val cacheRead: Long = 0L,
    val cacheWrite: Long = 0L,
) {
    val total: Long get() = uncachedInput + output + cacheRead + cacheWrite
}

/** The small subset of session projections the chat header reads. */
data class SessionProjectionSnapshot(
    val title: String? = null,
    val model: String? = null,
    val modelProvider: String? = null,
    val reasoningEffort: String? = null,
    val contextUsed: Int? = null,
    val contextWindow: Int? = null,
    val permission: String = "",
    val turns: Int? = null,
    val steps: Int? = null,
    val totalTokens: Long? = null,
    val continuationSeq: Long? = null,
    val agentPreset: String? = null,
    val workingDirectory: String? = null,
    val turnOutline: List<TurnOutlineEntry> = emptyList(),
    val userQuestions: UserQuestionsProjectionView = UserQuestionsProjectionView(),
    val goal: GoalProjectionView? = null,
    val planActive: Boolean = false,
    val planPending: Boolean = false,
    val subagents: List<SubagentCatalogEntryView> = emptyList(),
    val subagentTiming: SubagentTimingView? = null,
    val tokenUsage: TokenUsageView? = null,
    val llmMs: Long? = null,
    val toolMs: Long? = null,
    val ttftMs: Long? = null,
    val decodeMs: Long? = null,
)

/** A file uploaded to the host; only its one-use receipt goes into the prompt. */
data class UploadedFile(val receiptId: String, val name: String, val sizeBytes: Long?)

data class ModelChoice(
    val provider: String,
    val providerName: String,
    val model: String,
    val name: String,
    val efforts: List<String>,
    val defaultEffort: String?,
)

data class ModelGroup(val id: String, val name: String, val models: List<ModelChoice>)

data class PermissionOption(val value: String, val name: String, val description: String?)

data class SettingsNamespace(
    val ns: String,
    val value: String,
    val revision: Int,
    val applies: String?,
    val schema: JsonObject? = null,
)

data class SettingsSnapshot(val writable: Boolean, val namespaces: List<SettingsNamespace>)

data class PromptImage(val mediaType: String, val base64: String, val name: String?)

private val MENTION_QUOTED_RE = Regex("(?:^|\\s)(@\"([^\"]*))$")
private val MENTION_PLAIN_RE = Regex("(?:^|\\s)(@([^\\s]*))$")

/** Port of DSH's activeAtToken grammar for the text ending at the cursor. */
fun activeAtTokenEnd(text: String): ActiveFileMention? {
    val quoted = MENTION_QUOTED_RE.find(text)
    if (quoted != null) {
        val start = quoted.groups[1]?.range?.first ?: return null
        return ActiveFileMention(start, quoted.groupValues[2], true)
    }
    val plain = MENTION_PLAIN_RE.find(text) ?: return null
    val start = plain.groups[1]?.range?.first ?: return null
    return ActiveFileMention(start, plain.groupValues[2], false)
}

/** Port of DSH's formatFileMention: quoted path for whitespace, quoted directories stay open. */
fun formatFileMention(candidate: FileReferenceCandidate, preserveQuote: Boolean): String? {
    val path = if (candidate.kind == "directory") "${candidate.path}/" else candidate.path
    if (path.any { it.code < 0x20 || it.code in 0x7f..0x9f || it == '"' }) return null
    val quoted = preserveQuote || path.any { it.isWhitespace() }
    if (!quoted) return "@$path"
    return if (candidate.kind == "directory") "@\"$path" else "@\"$path\""
}
