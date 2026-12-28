package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Projection values may legitimately be JSON null (e.g. a blank/new session has
 * `modelSelection.next = null`). Never call `jsonObject` on those: it throws.
 */
fun parseSessionProjectionValues(values: JsonObject): SessionProjectionSnapshot {
    fun obj(key: String): JsonObject? = values[key] as? JsonObject
    fun text(value: JsonObject?, key: String): String? =
        (value?.get(key) as? JsonPrimitive)?.contentOrNull

    val next = obj("modelSelection")?.get("next") as? JsonObject
    val cp = obj("contextPressure")
    val stats = obj("sessionStats")
    val usage = obj("tokenUsage")
    fun flag(value: JsonObject?, key: String): Boolean? =
        (value?.get(key) as? JsonPrimitive)?.booleanOrNull
    val tokenBreakdown = usage?.let {
        TokenUsageView(
            uncachedInput = text(it, "uncachedInputTokens")?.toLongOrNull() ?: 0L,
            output = text(it, "outputTokens")?.toLongOrNull() ?: 0L,
            cacheRead = text(it, "cacheReadTokens")?.toLongOrNull() ?: 0L,
            cacheWrite = text(it, "cacheWriteTokens")?.toLongOrNull() ?: 0L,
        )
    }
    val goalView = (obj("goal")?.get("goal") as? JsonObject)?.let { g ->
        val objective = text(g, "objective") ?: return@let null
        GoalProjectionView(
            objective = objective,
            phase = text(g, "phase") ?: "unknown",
            roundsStarted = text(obj("goal"), "roundsStarted")?.toIntOrNull(),
            maxGoalRounds = text(g, "maxGoalRounds")?.toIntOrNull(),
            blockedReason = text((g["blockedReason"] as? JsonObject), "message"),
        )
    }
    val timing = obj("subagentTiming")
    val activeTiming = timing?.get("active") as? JsonObject
    val subagentTiming = timing?.let {
        SubagentTimingView(
            settledMs = text(it, "settledMs")?.toLongOrNull() ?: 0L,
            activeSince = text(activeTiming, "since")?.toLongOrNull(),
            activeThrough = text(activeTiming, "through")?.toLongOrNull(),
            lastTurnCompleted = flag(it, "lastTurnCompleted"),
            lastTurnEndedAt = text(it, "lastTurnEndedAt")?.toLongOrNull(),
        )
    }
    val subagents = (values["subagentCatalog"] as? JsonArray)?.mapNotNull { element ->
        val entry = element as? JsonObject ?: return@mapNotNull null
        val id = text(entry, "id") ?: return@mapNotNull null
        SubagentCatalogEntryView(
            id = id,
            mode = text(entry, "mode") ?: "unknown",
            label = text(entry, "label"),
            name = text(entry, "name"),
            createdAt = text(entry, "createdAt")?.toLongOrNull(),
        )
    } ?: emptyList()
    return SessionProjectionSnapshot(
        title = text(values, "title")?.takeIf { it.isNotBlank() },
        model = text(next, "model")?.takeIf { it.isNotBlank() },
        modelProvider = text(next, "provider")?.takeIf { it.isNotBlank() },
        reasoningEffort = text(next, "reasoningEffort")?.takeIf { it.isNotBlank() },
        contextUsed = text(cp, "pressureTokens")?.toIntOrNull(),
        contextWindow = text(cp, "contextWindow")?.toIntOrNull(),
        permission = text(obj("permissions"), "currentValue") ?: "",
        turns = text(stats, "turns")?.toIntOrNull(),
        steps = text(stats, "steps")?.toIntOrNull(),
        totalTokens = tokenBreakdown?.total,
        continuationSeq = text(values, "conversationContinuation")?.toLongOrNull(),
        agentPreset = text(values, "agentPreset"),
        workingDirectory = text(values, "workingDirectory"),
        turnOutline = (values["turnOutline"] as? JsonArray)?.mapNotNull { entry ->
            val turn = entry as? JsonObject ?: return@mapNotNull null
            val seq = text(turn, "seq")?.toLongOrNull() ?: return@mapNotNull null
            TurnOutlineEntry(
                turn = text(turn, "turn")?.toIntOrNull() ?: 0,
                seq = seq,
                prompt = text(turn, "prompt") ?: "",
                response = text(turn, "response") ?: "",
            )
        } ?: emptyList(),
        userQuestions = parseUserQuestionsProjection(values),
        goal = goalView,
        planActive = flag(obj("plan"), "active") == true,
        planPending = flag(obj("plan"), "pending") == true,
        subagents = subagents,
        subagentTiming = subagentTiming,
        tokenUsage = tokenBreakdown,
        llmMs = text(stats, "llmMs")?.toLongOrNull(),
        toolMs = text(stats, "toolMs")?.toLongOrNull(),
        ttftMs = text(stats, "ttftMs")?.toLongOrNull(),
        decodeMs = text(stats, "decodeMs")?.toLongOrNull(),
    )
}

/** Text of a content part list (user or assistant message content). */
internal fun extractContentTexts(content: JsonElement?, allowedTypes: Set<String>): String {
    val array = content as? JsonArray ?: return ""
    return array.mapNotNull { part ->
        val obj = part as? JsonObject ?: return@mapNotNull null
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        if (type !in allowedTypes) return@mapNotNull null
        obj["text"]?.jsonPrimitive?.contentOrNull
    }.joinToString("\n").trim()
}

private fun parseImageAttachmentPart(part: JsonObject): ChatImage? {
    if (part["type"]?.jsonPrimitive?.contentOrNull != "image") return null
    val attachment = (part["attachment"] as? JsonObject) ?: part
    val inlineData = attachment["data"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    val id = attachment["attachmentId"]?.jsonPrimitive?.contentOrNull
        ?: inlineData?.let { "inline:${it.hashCode().toUInt().toString(16)}" }
        ?: return null
    return ChatImage(
        attachmentId = id,
        mediaType = attachment["mediaType"]?.jsonPrimitive?.contentOrNull ?: "image/jpeg",
        width = attachment["width"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        height = attachment["height"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        name = attachment["name"]?.jsonPrimitive?.contentOrNull,
        refJson = attachment.toString(),
    )
}

/** Durable event -> chat lines: user/assistant text, reasoning rows and tool-call rows. */
fun parseEvent(event: JsonObject): List<ChatLine> {
    val type = event["type"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
    val data = event["data"] as? JsonObject ?: return emptyList()
    val seq = event["seq"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
    val timeMs = event["time"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
    fun visibleUser(text: String): String =
        if (text.contains("<system-reminder>")) text.substringBefore("<system-reminder>").trim() else text
    return when (type) {
        "user/message" -> {
            val sourceKind = ((data["source"] as? JsonObject)?.get("kind") as? JsonPrimitive)?.contentOrNull
            if (sourceKind != null && sourceKind != "user") return emptyList()
            val text = extractContentTexts(data["content"], setOf("text"))
            val content = data["content"]?.jsonArray ?: emptyList<JsonElement>()
            val images = content.mapNotNull { partElement ->
                val part = partElement as? JsonObject ?: return@mapNotNull null
                if (part["attachment"] !is JsonObject) return@mapNotNull null
                parseImageAttachmentPart(part)
            }
            val files = content.mapNotNull { partElement ->
                val part = partElement as? JsonObject ?: return@mapNotNull null
                if (part["type"]?.jsonPrimitive?.contentOrNull != "file") return@mapNotNull null
                val attachment = part["attachment"] as? JsonObject ?: return@mapNotNull null
                val id = attachment["attachmentId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                ChatFile(
                    attachmentId = id,
                    name = attachment["name"]?.jsonPrimitive?.contentOrNull ?: "file",
                    bytes = attachment["bytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                )
            }
            val visible = visibleUser(text)
            if (visible.isBlank() && images.isEmpty() && files.isEmpty()) emptyList() else listOf(
                ChatLine("user", visible, seq, timeMs, images = images, files = files),
            )
        }
        "assistant/message" -> {
            val content = (data["message"] as? JsonObject)?.get("content") as? JsonArray ?: return emptyList()
            val out = mutableListOf<ChatLine>()
            val assistantImages = mutableListOf<ChatImage>()
            for (partElement in content) {
                val part = partElement as? JsonObject ?: continue
                val partType = part["type"]?.jsonPrimitive?.contentOrNull ?: continue
                when (partType) {
                    "text" -> {
                        val text = part["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (text.isNotBlank()) out.add(ChatLine("assistant", text, seq, timeMs))
                    }
                    "reasoning" -> {
                        val text = part["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (text.isNotBlank()) out.add(ChatLine("reasoning", text, seq, timeMs))
                    }
                    "tool-call" -> {
                        val name = part["name"]?.jsonPrimitive?.contentOrNull ?: "tool"
                        val arguments = part["arguments"]?.jsonPrimitive?.contentOrNull
                        out.add(
                            ChatLine(
                                "tool_call", name, seq, timeMs,
                                detail = arguments,
                                callId = part["id"]?.jsonPrimitive?.contentOrNull,
                            ),
                        )
                    }
                    "image" -> parseImageAttachmentPart(part)?.let(assistantImages::add)
                }
            }
            if (assistantImages.isNotEmpty()) {
                val assistantIndex = out.indexOfLast { it.role == "assistant" }
                if (assistantIndex >= 0) {
                    out[assistantIndex] = out[assistantIndex].copy(
                        images = out[assistantIndex].images + assistantImages,
                    )
                } else {
                    out.add(ChatLine("assistant", "", seq, timeMs, images = assistantImages))
                }
            }
            out
        }
        "tool/result" -> {
            val message = data["message"] as? JsonObject ?: return emptyList()
            val callId = message["toolCallId"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
            listOf(
                ChatLine(
                    "tool_result",
                    extractContentTexts(message["content"], setOf("text")),
                    seq,
                    timeMs,
                    callId = callId,
                    resultIsError = (message["isError"] as? JsonPrimitive)?.booleanOrNull == true,
                ),
            )
        }
        else -> emptyList()
    }
}

/** Attach tool/result rows by call id, then hide the transport-only result rows. */
internal fun foldToolResults(lines: List<ChatLine>): List<ChatLine> {
    val out = lines.toMutableList()
    for (line in lines) {
        if (line.role != "tool_result" || line.callId == null) continue
        val index = out.indexOfLast { it.role == "tool_call" && it.callId == line.callId }
        if (index >= 0 && out[index].result == null) {
            out[index] = out[index].copy(result = line.text, resultIsError = line.resultIsError)
        }
    }
    return out.filterNot { it.role == "tool_result" }
}

internal fun parseEventRecords(records: JsonArray): List<ChatLine> =
    foldToolResults(
        records.flatMap { record ->
            ((record as? JsonObject)?.get("event") as? JsonObject)?.let { parseEvent(it) } ?: emptyList()
        },
    )

internal fun parseSessionList(value: JsonElement): List<SessionRow> {
    val items = value.jsonObject["items"]?.jsonArray ?: return emptyList()
    return items.mapNotNull { element ->
        val obj = element.jsonObject
        val id = obj["sessionId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val projections = obj["projections"]?.jsonObject?.get("values")?.jsonObject
        val title = projections?.get("title")?.jsonPrimitive?.contentOrNull ?: "Untitled"
        SessionRow(
            id, title,
            obj["running"]?.jsonPrimitive?.booleanOrNull == true,
            cwd = obj["cwd"]?.jsonPrimitive?.contentOrNull,
            updatedAt = obj["updatedAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            lastPromptAt = (projections?.get("sessionListMetadata") as? JsonObject)
                ?.get("lastPromptAt")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            blank = obj["blank"]?.jsonPrimitive?.booleanOrNull == true,
        )
    }.sortedWith(compareByDescending<SessionRow> { it.running }.thenByDescending { it.lastActivityAt })
}

internal fun parseAgentPresets(value: JsonElement): List<AgentPreset> =
    value.jsonObject["presets"]?.jsonArray?.mapNotNull { element ->
        val preset = element.jsonObject
        val id = preset["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        AgentPreset(
            id = id,
            name = preset["name"]?.jsonPrimitive?.contentOrNull ?: id,
            description = preset["description"]?.jsonPrimitive?.contentOrNull,
            isDefault = preset["isDefault"]?.jsonPrimitive?.booleanOrNull == true,
            broken = preset["broken"]?.jsonPrimitive?.contentOrNull,
        )
    } ?: emptyList()

internal fun parseModelCatalog(value: JsonElement): List<ModelGroup> {
    val groups = value.jsonObject["groups"]?.jsonArray ?: return emptyList()
    return groups.mapNotNull { groupElement ->
        val group = groupElement.jsonObject
        val id = group["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val name = group["name"]?.jsonPrimitive?.contentOrNull ?: id
        val models = group["models"]?.jsonArray?.mapNotNull { modelElement ->
            val model = modelElement.jsonObject
            val modelId = model["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val modelName = model["name"]?.jsonPrimitive?.contentOrNull ?: modelId
            val reasoning = model["reasoning"]?.jsonObject
            val efforts = reasoning?.get("efforts")?.jsonArray?.mapNotNull {
                it.jsonObject["id"]?.jsonPrimitive?.contentOrNull
            } ?: emptyList()
            val defaultEffort = reasoning?.get("defaultEffort")?.jsonPrimitive?.contentOrNull
            ModelChoice(id, name, modelId, modelName, efforts, defaultEffort)
        } ?: emptyList()
        ModelGroup(id, name, models)
    }
}

internal fun parseQueueItems(state: JsonObject): List<QueueItem> {
    val queue = state["queue"]?.jsonArray ?: return emptyList()
    return queue.mapNotNull { element ->
        val item = element.jsonObject
        val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        QueueItem(
            id = id,
            placement = item["placement"]?.jsonPrimitive?.contentOrNull ?: "queued",
            text = extractContentTexts(item["content"], setOf("text")),
        )
    }
}

internal fun parseCommandDescriptors(value: JsonElement): List<CommandDescriptor> {
    val array = value as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val input = obj["input"] as? JsonObject
        CommandDescriptor(
            name = name,
            description = (obj["description"] as? JsonPrimitive)?.contentOrNull ?: "",
            hint = (input?.get("hint") as? JsonPrimitive)?.contentOrNull,
            acceptsAttachments = (input?.get("attachments") as? JsonPrimitive)?.booleanOrNull == true,
        )
    }
}

internal fun parseCommandOutcome(value: JsonElement): CommandOutcome {
    val result = (value as? JsonObject)?.get("result") as? JsonObject
        ?: return CommandOutcome(true, null)
    val kind = (result["kind"] as? JsonPrimitive)?.contentOrNull
    return CommandOutcome(kind != "error", (result["text"] as? JsonPrimitive)?.contentOrNull)
}

internal fun parseFileReferenceCandidates(value: JsonElement): List<FileReferenceCandidate> {
    val array = value as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val path = (obj["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull ?: "file"
        FileReferenceCandidate(path, kind)
    }
}

internal fun parsePermissionCatalog(value: JsonElement): List<PermissionOption> =
    value.jsonObject["options"]?.jsonArray?.mapNotNull { element ->
        val option = element.jsonObject
        val optionValue = option["value"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        PermissionOption(
            value = optionValue,
            name = option["name"]?.jsonPrimitive?.contentOrNull ?: optionValue,
            description = option["description"]?.jsonPrimitive?.contentOrNull,
        )
    } ?: emptyList()

internal fun parseSettingsSnapshot(value: JsonElement): SettingsSnapshot {
    val obj = value.jsonObject
    val namespaces = obj["namespaces"]?.jsonArray?.mapNotNull { element ->
        val ns = element.jsonObject
        val name = ns["ns"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        SettingsNamespace(
            ns = name,
            value = ns["value"]?.toString() ?: "null",
            revision = ns["revision"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
            applies = ns["applies"]?.jsonPrimitive?.contentOrNull,
            schema = ns["schema"] as? JsonObject,
        )
    } ?: emptyList()
    return SettingsSnapshot(
        writable = obj["writable"]?.jsonPrimitive?.booleanOrNull == true,
        namespaces = namespaces,
    )
}
