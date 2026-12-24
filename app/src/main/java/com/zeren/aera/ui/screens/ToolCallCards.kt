package com.zeren.aera

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.ChatLine
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal enum class DiffLineKind { ADDED, REMOVED, CONTEXT, HUNK }

internal data class DiffLine(val text: String, val kind: DiffLineKind)
internal data class FileDiff(val path: String, val lines: List<DiffLine>)

private val PATCH_TOOL_NAMES = setOf(
    "apply_patch", "patch", "edit_file", "edit", "write_file", "write",
    "create_file", "replace_file_content", "str_replace_editor",
)

private val SHELL_TOOL_NAMES = setOf(
    "pwsh", "powershell", "bash", "shell", "sh", "zsh", "cmd", "terminal", "command", "run_command",
)

private fun argObject(detail: String?): JsonObject? = try {
    detail?.let { Json.parseToJsonElement(it).jsonObject }
} catch (t: Throwable) {
    null
}

internal fun patchDiffForTool(toolName: String, detail: String?): List<FileDiff>? {
    if (toolName.lowercase(Locale.ROOT) !in PATCH_TOOL_NAMES) return null
    val args = argObject(detail) ?: return null
    for (key in listOf("input", "patch", "diff")) {
        val text = (args[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: continue
        val parsed = parseApplyPatchText(text) ?: parseUnifiedDiffText(text)
        if (parsed != null) return parsed
    }
    val old = (args["old_string"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    val new = (args["new_string"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
    if (old != null && new != null) {
        val path = (args["file_path"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (args["path"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: "file"
        return listOf(FileDiff(path, old.lines().map { DiffLine(it, DiffLineKind.REMOVED) } +
            new.lines().map { DiffLine(it, DiffLineKind.ADDED) }))
    }
    return null
}

internal fun parseApplyPatchText(text: String): List<FileDiff>? {
    if (!text.contains("*** Begin Patch")) return null
    val files = mutableListOf<FileDiff>()
    var path: String? = null
    val lines = mutableListOf<DiffLine>()
    fun flush() {
        val current = path
        if (current != null) files.add(FileDiff(current, lines.toList()))
        lines.clear()
        path = null
    }
    for (raw in text.lineSequence()) {
        when {
            raw.startsWith("*** Begin Patch") -> Unit
            raw.startsWith("*** End Patch") -> flush()
            raw.startsWith("*** Update File: ") -> {
                flush()
                path = raw.removePrefix("*** Update File: ").trim()
            }
            raw.startsWith("*** Add File: ") -> {
                flush()
                path = raw.removePrefix("*** Add File: ").trim()
            }
            raw.startsWith("*** Delete File: ") -> {
                flush()
                path = raw.removePrefix("*** Delete File: ").trim()
            }
            raw.startsWith("*** Move to: ") -> {
                val moved = raw.removePrefix("*** Move to: ").trim()
                if (path != null && moved.isNotEmpty()) {
                    files.add(FileDiff(moved, lines.toList()))
                    lines.clear()
                    path = moved
                }
            }
            raw.startsWith("@@") -> lines.add(DiffLine(raw, DiffLineKind.HUNK))
            raw.startsWith("***") -> Unit
            path != null -> {
                val withoutPrefix = raw.drop(1)
                when (raw.firstOrNull()) {
                    '+' -> lines.add(DiffLine(withoutPrefix, DiffLineKind.ADDED))
                    '-' -> lines.add(DiffLine(withoutPrefix, DiffLineKind.REMOVED))
                    ' ' -> lines.add(DiffLine(withoutPrefix, DiffLineKind.CONTEXT))
                    null -> lines.add(DiffLine("", DiffLineKind.CONTEXT))
                    else -> lines.add(DiffLine(raw, DiffLineKind.CONTEXT))
                }
            }
        }
    }
    flush()
    return files.takeIf { it.isNotEmpty() }
}

internal fun parseUnifiedDiffText(text: String): List<FileDiff>? {
    val lines = text.replace("\r\n", "\n").split("\n")
    val files = mutableListOf<FileDiff>()
    var i = 0
    while (i < lines.size) {
        if (!lines[i].startsWith("--- ") || i + 1 >= lines.size || !lines[i + 1].startsWith("+++ ")) {
            i++
            continue
        }
        val path = lines[i + 1].removePrefix("+++ ").substringBefore('\t').trim().removePrefix("b/")
        i += 2
        val body = mutableListOf<DiffLine>()
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("diff --git ") || (line.startsWith("--- ") && i + 1 < lines.size && lines[i + 1].startsWith("+++ "))) break
            when {
                line.startsWith("@@") -> body.add(DiffLine(line, DiffLineKind.HUNK))
                line.startsWith("+") -> body.add(DiffLine(line.drop(1), DiffLineKind.ADDED))
                line.startsWith("-") -> body.add(DiffLine(line.drop(1), DiffLineKind.REMOVED))
                line.startsWith(" ") -> body.add(DiffLine(line.drop(1), DiffLineKind.CONTEXT))
                line.startsWith("\\") -> body.add(DiffLine(line, DiffLineKind.HUNK))
                line.isNotEmpty() -> body.add(DiffLine(line, DiffLineKind.CONTEXT))
            }
            i++
        }
        files.add(FileDiff(path.ifBlank { "file" }, body))
    }
    return files.takeIf { it.isNotEmpty() }
}

internal fun isShellToolName(toolName: String): Boolean =
    toolName.lowercase(Locale.ROOT) in SHELL_TOOL_NAMES

internal fun shellCommandFromArgs(detail: String?): String? {
    val args = argObject(detail) ?: return null
    return listOf("command", "cmd", "script").firstNotNullOfOrNull {
        (args[it] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.takeIf { value -> value.isNotBlank() }
    }
}

internal data class ShellResultView(val output: String, val exitCode: Int?, val isError: Boolean)

private val ANSI_ESCAPE = Regex(
    "\u001B(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007]*(?:\u0007|\u001B\\\\)|[@-_])",
)
private val EXIT_CODE_SUFFIX = Regex("(?:\\[exit code:\\s*(-?\\d+)]|\\bexit code:\\s*(-?\\d+))\\s*$")

internal fun stripAnsi(text: String): String = ANSI_ESCAPE.replace(text, "")

internal fun parseShellResult(raw: String?, isError: Boolean): ShellResultView {
    var text = (raw ?: "").replace("\r\n", "\n").replace('\r', '\n')
    text = stripAnsi(text)
    val marker = EXIT_CODE_SUFFIX.find(text)
    val code = marker?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
    if (marker != null) text = text.substring(0, marker.range.first).trimEnd()
    return ShellResultView(text.trimEnd(), code, isError)
}

@Composable
private fun ExitCodeBadge(result: ShellResultView) {
    val code = result.exitCode ?: if (result.isError) null else 0
    val label = if (code != null) "exit $code" else "error"
    val tint = when {
        code == 0 -> DshPalette.Success
        code != null -> DshPalette.Danger
        else -> DshPalette.Danger
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
    }
}

@Composable
private fun ToolCardHeader(
    title: String,
    summary: String,
    expanded: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (title == "Shell") Icons.Filled.Terminal else Icons.Filled.Build,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(
            summary,
            Modifier.weight(1f),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = description,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PatchToolCallCard(line: ChatLine, files: List<FileDiff>, startExpanded: Boolean = false) {
    var expanded by remember(line.seq, line.detail, startExpanded) { mutableStateOf(startExpanded) }
    val added = remember(files) { files.sumOf { file -> file.lines.count { it.kind == DiffLineKind.ADDED } } }
    val removed = remember(files) { files.sumOf { file -> file.lines.count { it.kind == DiffLineKind.REMOVED } } }
    val summary = "${files.size} file${if (files.size == 1) "" else "s"} · +$added −$removed"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).clip(RoundedCornerShape(12.dp))
            .clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).animateContentSize()) {
            ToolCardHeader(
                title = "Patch",
                summary = summary,
                expanded = expanded,
                description = if (expanded) "Collapse patch" else "Expand patch",
                onClick = { expanded = !expanded },
            )
            if (expanded) {
                Column(
                    Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (file in files) DiffFileView(file)
                }
            }
        }
    }
}

@Composable
private fun DiffFileView(file: FileDiff) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = DshPalette.ToolBackground,
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                file.path,
                Modifier.fillMaxWidth().background(DshPalette.SurfaceHigh).padding(horizontal = 9.dp, vertical = 6.dp),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = DshPalette.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            for (line in file.lines) {
                val color = when (line.kind) {
                    DiffLineKind.ADDED -> DshPalette.Success
                    DiffLineKind.REMOVED -> DshPalette.Danger
                    DiffLineKind.HUNK -> DshPalette.Amber
                    DiffLineKind.CONTEXT -> DshPalette.TextSecondary
                }
                val background = when (line.kind) {
                    DiffLineKind.ADDED -> DshPalette.SuccessContainer.copy(alpha = 0.55f)
                    DiffLineKind.REMOVED -> DshPalette.Danger.copy(alpha = 0.10f)
                    else -> DshPalette.ToolBackground
                }
                val marker = when (line.kind) {
                    DiffLineKind.ADDED -> "+"
                    DiffLineKind.REMOVED -> "-"
                    DiffLineKind.HUNK -> " "
                    DiffLineKind.CONTEXT -> " "
                }
                Row(
                    Modifier.fillMaxWidth().background(background).padding(horizontal = 9.dp, vertical = 1.dp),
                ) {
                    Text(marker, Modifier.width(12.dp), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = color)
                    Text(
                        line.text,
                        Modifier.weight(1f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = color,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ShellToolCallCard(line: ChatLine, startExpanded: Boolean = false) {
    var expanded by remember(line.seq, line.detail, line.result, startExpanded) { mutableStateOf(startExpanded) }
    val command = remember(line.detail) { shellCommandFromArgs(line.detail) }
    val result = remember(line.result, line.resultIsError) { parseShellResult(line.result, line.resultIsError) }
    val summary = remember(line.detail) {
        toolSummary(line.detail) ?: command?.lineSequence()?.firstOrNull()?.take(110) ?: line.text
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).clip(RoundedCornerShape(12.dp))
            .clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).animateContentSize()) {
            ToolCardHeader(
                title = "Shell",
                summary = summary,
                expanded = expanded,
                description = if (expanded) "Collapse terminal output" else "Expand terminal output",
                onClick = { expanded = !expanded },
            )
            if (expanded) {
                if (!command.isNullOrBlank()) {
                    Text(
                        "$ $command",
                        Modifier.padding(top = 6.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = DshPalette.TextSecondary,
                    )
                }
                if (line.result == null) {
                    Text(
                        "Waiting for output…",
                        Modifier.padding(top = 6.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("TERMINAL", style = DshType.Caption.copy(color = DshPalette.TextMuted), modifier = Modifier.weight(1f))
                        ExitCodeBadge(result)
                    }
                    Surface(
                        color = DshPalette.ToolBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().padding(10.dp)) {
                            Text(
                                result.output.ifEmpty { "(no output)" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = DshPalette.CodeText,
                            )
                        }
                    }
                }
            }
        }
    }
}
