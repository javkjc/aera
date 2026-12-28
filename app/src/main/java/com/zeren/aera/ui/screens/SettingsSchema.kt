package com.zeren.aera

import com.zeren.aera.data.SettingsNamespace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

internal enum class FriendlyFieldKind { SWITCH, ENUM, TEXT, NUMBER, COMPLEX }

internal data class FriendlyChoice(val value: String, val label: String)

internal data class FriendlySettingField(
    val key: String,
    val title: String,
    val summary: String,
    val kind: FriendlyFieldKind,
    val choices: List<FriendlyChoice> = emptyList(),
    val defaultValue: JsonElement? = null,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val complexKind: String? = null,
)

private val NAMESPACE_TITLES = mapOf(
    "ui-chat" to "Chat presentation",
    "ui-theme" to "Theme & typography",
    "ui-conversation" to "Conversation behavior",
    "ui-settings-account" to "Account settings",
    "ui-settings-general" to "General settings",
    "ui-settings-models" to "Model settings",
    "agent-default-model" to "Default model",
    "agent-loop" to "Agent loop",
    "agent-preset-registry" to "Default agent preset",
    "session-log-deepseek" to "DeepSeek session log",
    "pwsh-sandbox" to "PowerShell sandbox",
    "llm-deepseek" to "DeepSeek provider",
    "llm-deepseek-account" to "DeepSeek account provider",
    "llm-pi-ai" to "Model providers",
    "web" to "Web tools",
    "web-search-deepseek" to "DeepSeek web search",
    "web-deepseek-api" to "DeepSeek web API",
    "speech-to-text" to "Speech recognition",
    "text-to-speech" to "Text-to-speech",
    "mcp-manager" to "MCP servers",
    "ui-cua" to "Computer use",
    "ui-sidebar-documentpreview" to "Document preview",
    "ui-workspace" to "Workspace",
    "ui-context-menu" to "Context menu",
    "ui-account-notifications" to "Account notifications",
    "plugin-market" to "Plugin marketplace",
    "action-cards" to "Action cards",
    "shortcuts" to "Shortcuts",
    "locale" to "Language",
    "permission" to "Default permission",
    "subagent" to "Subagents",
    "subagent-model-selection-settings" to "Subagent model selection",
    "system-prompt" to "System prompt",
    "connection" to "Connection recovery",
    "app-cast" to "App cast",
    "ui-settings" to "Settings visibility",
)

private val FIELD_COPY = mapOf(
    "ui-chat.transcriptView" to ("Work details" to "How much reasoning and tool activity Chat shows."),
    "ui-chat.collapseTiming" to ("Collapse timing" to "When a finished response folds back into a summary."),
    "ui-chat.foldedReplies" to ("Folded replies" to "Which finished replies start collapsed."),
    "ui-chat.performanceUsage" to ("Usage detail" to "How much timing and usage detail to show for a turn."),
    "ui-chat.linkOpening" to ("Open links" to "Where web links in a reply open."),
    "ui-theme.preference" to ("Appearance" to "Follow the system theme, or always use light or dark."),
    "ui-theme.fontSize" to ("Text size" to "Base reading size used by the interface."),
    "ui-theme.codeFontSize" to ("Code text size" to "Text size for fenced code blocks."),
    "ui-theme.terminalFontSize" to ("Terminal text size" to "Text size for terminal output."),
    "agent-default-model.reasoningEffort" to ("Default reasoning effort" to "How deeply new sessions think before answering."),
)

private val WORD_CASE = mapOf(
    "api" to "API", "url" to "URL", "urls" to "URLs", "id" to "ID", "ids" to "IDs",
    "json" to "JSON", "html" to "HTML", "http" to "HTTP", "llm" to "LLM", "ui" to "UI",
    "cwd" to "Folder", "pwsh" to "PowerShell", "ms" to "ms", "ai" to "AI",
)

internal fun humanizeSettingName(raw: String): String {
    val words = raw.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replace('_', ' ').replace('-', ' ').split(' ').filter { it.isNotBlank() }
    return words.joinToString(" ") { word ->
        WORD_CASE[word.lowercase()] ?: word.replaceFirstChar { it.uppercaseChar() }
    }
}

internal fun friendlyNamespaceTitle(ns: String): String =
    NAMESPACE_TITLES[ns] ?: humanizeSettingName(ns.removePrefix("ui-"))

private fun numberOrNull(element: JsonElement?): Double? =
    (element as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

private fun defaultValueSummary(value: JsonElement?): String = when (value) {
    null -> ""
    is JsonPrimitive -> value.contentOrNull?.takeIf { it.isNotBlank() }?.let { " Default: $it." } ?: ""
    else -> ""
}

private fun rangeSummary(min: Double?, max: Double?, step: Double?): String {
    val whole = step == 1.0
    val noun = if (whole) "Whole number" else "Number"
    val minShown = min?.takeIf { it > 0.0001 && !it.isInfinite() }
    val maxShown = max?.takeIf { it < 1_000_000_000_000.0 && !it.isInfinite() }
    return when {
        minShown != null && maxShown != null -> "$noun between ${trimNumber(minShown)} and ${trimNumber(maxShown)}."
        minShown != null -> "$noun, at least ${trimNumber(minShown)}."
        maxShown != null -> "$noun, up to ${trimNumber(maxShown)}."
        else -> "$noun."
    }
}

private fun trimNumber(value: Double): String =
    if (abs(value - value.toLong()) < 0.00001) value.toLong().toString() else value.toString()

internal fun friendlyOptionLabel(value: String): String = humanizeSettingName(value)

private fun unionChoices(node: JsonObject, refs: JsonObject): List<FriendlyChoice>? {
    val list = node["list"] as? JsonArray ?: return null
    val choices = list.map { item ->
        val id = item.jsonPrimitive.contentOrNull ?: return null
        val ref = refs[id] as? JsonObject ?: return null
        if (ref["type"]?.jsonPrimitive?.contentOrNull != "const") return null
        val value = ref["value"]?.jsonPrimitive?.contentOrNull ?: return null
        FriendlyChoice(value, friendlyOptionLabel(value))
    }
    return choices.takeIf { it.isNotEmpty() }
}

internal fun friendlySettingsFields(settings: SettingsNamespace): List<FriendlySettingField> {
    val schema = settings.schema ?: return emptyList()
    val refs = schema["refs"] as? JsonObject ?: return emptyList()
    val root = schema["uid"]?.jsonPrimitive?.contentOrNull?.let { refs[it] as? JsonObject } ?: return emptyList()
    val dict = root["dict"] as? JsonObject ?: return emptyList()
    return dict.entries.mapNotNull { (key, idElement) ->
        val id = idElement.jsonPrimitive.contentOrNull ?: return@mapNotNull null
        val node = refs[id] as? JsonObject ?: return@mapNotNull null
        val type = node["type"]?.jsonPrimitive?.contentOrNull ?: "any"
        val meta = node["meta"] as? JsonObject
        val default = meta?.get("default")
        val choices = if (type == "union") unionChoices(node, refs) else null
        val kind = when {
            type == "boolean" -> FriendlyFieldKind.SWITCH
            type == "number" -> FriendlyFieldKind.NUMBER
            type == "string" -> FriendlyFieldKind.TEXT
            choices != null -> FriendlyFieldKind.ENUM
            else -> FriendlyFieldKind.COMPLEX
        }
        val title = FIELD_COPY["${settings.ns}.$key"]?.first ?: humanizeSettingName(key)
        val range = if (kind == FriendlyFieldKind.NUMBER) {
            rangeSummary(numberOrNull(meta?.get("min")), numberOrNull(meta?.get("max")), numberOrNull(meta?.get("step")))
        } else ""
        val generatedSummary = when (kind) {
            FriendlyFieldKind.SWITCH -> "Turn this on or off." + defaultValueSummary(default)
            FriendlyFieldKind.ENUM ->
                "Choose one of: " + choices.orEmpty().joinToString(", ") { it.label } + "." + defaultValueSummary(default)
            FriendlyFieldKind.TEXT -> "Text value." + defaultValueSummary(default)
            FriendlyFieldKind.NUMBER -> range + defaultValueSummary(default)
            FriendlyFieldKind.COMPLEX -> "Structured setting — edit with { } Raw JSON."
        }
        FriendlySettingField(
            key = key,
            title = title,
            summary = FIELD_COPY["${settings.ns}.$key"]?.second ?: generatedSummary,
            kind = kind,
            choices = choices.orEmpty(),
            defaultValue = default,
            min = numberOrNull(meta?.get("min")),
            max = numberOrNull(meta?.get("max")),
            step = numberOrNull(meta?.get("step")),
            complexKind = if (kind == FriendlyFieldKind.COMPLEX) type else null,
        )
    }
}

internal val ADVANCED_SETTINGS_CATEGORIES = listOf(
    "Models & AI",
    "Agent & Tools",
    "Interface & Theme",
    "Connection & System",
    "Other",
)

internal fun advancedSettingsCategory(ns: String): String = when {
    ns.startsWith("llm-") ||
        ns == "agent-default-model" ||
        ns == "ui-settings-models" ||
        ns == "session-log-deepseek" -> "Models & AI"
    ns.startsWith("agent-") ||
        ns.startsWith("mcp") ||
        ns.startsWith("web") ||
        ns.startsWith("pwsh") ||
        ns.startsWith("tool") ||
        ns.startsWith("computer") ||
        ns.startsWith("cua") ||
        ns.startsWith("action-cards") ||
        ns.startsWith("job") -> "Agent & Tools"
    ns.startsWith("ui-") || ns == "locale" -> "Interface & Theme"
    ns.startsWith("connection") ||
        ns.startsWith("app-cast") ||
        ns.startsWith("remote") ||
        ns.startsWith("auth") ||
        ns.startsWith("security") ||
        ns.startsWith("update") -> "Connection & System"
    else -> "Other"
}

internal fun isStructuredNamespace(ns: SettingsNamespace): Boolean {
    if (friendlySettingsFields(ns).any { it.kind == FriendlyFieldKind.COMPLEX }) return true
    val obj = runCatching { Json.parseToJsonElement(ns.value) as? JsonObject }.getOrNull() ?: return false
    return obj.values.any { it is JsonObject || it is JsonArray }
}

internal fun namespaceHasEditableForm(ns: SettingsNamespace): Boolean {
    if (friendlySettingsFields(ns).isNotEmpty()) return true
    val obj = runCatching { Json.parseToJsonElement(ns.value) as? JsonObject }.getOrNull() ?: return false
    return obj.isNotEmpty()
}

internal fun settingsSearchText(ns: SettingsNamespace): String =
    "${friendlyNamespaceTitle(ns.ns)} ${ns.ns} ${friendlySettingsFields(ns).joinToString(" ") { "${it.title} ${it.summary}" }}"

internal fun settingsFieldTitleSearchText(ns: SettingsNamespace): String =
    "${friendlyNamespaceTitle(ns.ns)} ${ns.ns} ${friendlySettingsFields(ns).joinToString(" ") { it.title }}"

internal fun settingsNamespacePreview(settings: SettingsNamespace): String {
    val fields = friendlySettingsFields(settings)
    if (fields.isEmpty()) {
        val keys = runCatching { (Json.parseToJsonElement(settings.value) as? JsonObject)?.keys?.toList() }
            .getOrNull()
            .orEmpty()
        if (keys.isEmpty()) return "Host settings namespace"
        val names = keys.take(4).joinToString(", ") { humanizeSettingName(it) }
        return if (keys.size > 4) "$names, …" else names
    }
    val names = fields.take(4).joinToString(", ") { it.title }
    return if (fields.size > 4) "$names, …" else names
}
