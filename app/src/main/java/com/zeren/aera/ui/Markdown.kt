package com.zeren.aera.ui

import com.zeren.aera.ui.DshPalette

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Tiny markdown block model for assistant prose, lists, tables, quotes and fenced code. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String, val depth: Int = 0) : MdBlock
    data class Ordered(val number: Int, val text: String, val depth: Int = 0) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object HorizontalRule : MdBlock
    data class Code(val text: String, val language: String? = null) : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val ORDERED = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val HORIZONTAL_RULE = Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$")
private val TABLE_DELIMITER_CELL = Regex("^:?-{3,}:?$")

private fun indentDepth(whitespace: String): Int =
    (whitespace.fold(0) { total, ch -> total + if (ch == '\t') 2 else 1 } / 2).coerceAtLeast(0)

private fun splitTableRow(line: String): List<String> {
    var value = line.trim()
    if (value.startsWith("|")) value = value.substring(1)
    if (value.endsWith("|")) value = value.dropLast(1)
    return value.split('|').map { it.trim() }
}

private fun isTableDelimiter(line: String): Boolean {
    if (!line.contains('|') || !line.contains('-')) return false
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { TABLE_DELIMITER_CELL.matches(it) }
}

fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    val paragraph = StringBuilder()

    fun flush() {
        val text = paragraph.toString().trim()
        if (text.isNotEmpty()) blocks.add(MdBlock.Paragraph(text))
        paragraph.clear()
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val language = line.trimStart().removePrefix("```").trim()
                    .substringBefore(' ').ifBlank { null }
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                blocks.add(MdBlock.Code(code.toString().trimEnd('\n'), language))
                i++
            }
            HEADING.matches(line) -> {
                flush()
                val m = HEADING.matchEntire(line)!!
                blocks.add(MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim()))
                i++
            }
            HORIZONTAL_RULE.matches(line) -> {
                flush()
                blocks.add(MdBlock.HorizontalRule)
                i++
            }
            line.contains('|') && i + 1 < lines.size && isTableDelimiter(lines[i + 1]) -> {
                flush()
                val headers = splitTableRow(line)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                    rows.add(splitTableRow(lines[i]))
                    i++
                }
                blocks.add(MdBlock.Table(headers, rows))
            }
            trimmed.startsWith(">") -> {
                flush()
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    quote.add(lines[i].trimStart().removePrefix(">").trimStart().trimEnd())
                    i++
                }
                blocks.add(MdBlock.Quote(quote.joinToString("\n").trim()))
            }
            BULLET.matches(line) -> {
                flush()
                val m = BULLET.matchEntire(line)!!
                blocks.add(MdBlock.Bullet(m.groupValues[2].trim(), indentDepth(m.groupValues[1])))
                i++
            }
            ORDERED.matches(line) -> {
                flush()
                val m = ORDERED.matchEntire(line)!!
                blocks.add(
                    MdBlock.Ordered(
                        number = m.groupValues[2].toIntOrNull() ?: 1,
                        text = m.groupValues[3].trim(),
                        depth = indentDepth(m.groupValues[1]),
                    ),
                )
                i++
            }
            line.isBlank() -> {
                flush()
                i++
            }
            else -> {
                paragraph.append(line).append('\n')
                i++
            }
        }
    }
    flush()
    return scopeOrderedListNumbers(blocks)
}

/**
 * Render sequence numbers per indent level (first source number, then previous + 1), resetting
 * deeper levels when returning to a parent and all levels at a block/list-type boundary.
 */
internal fun scopeOrderedListNumbers(blocks: List<MdBlock>): List<MdBlock> {
    val counters = mutableMapOf<Int, Int>()
    val out = mutableListOf<MdBlock>()
    for (block in blocks) {
        when (block) {
            is MdBlock.Ordered -> {
                val number = counters[block.depth]?.plus(1) ?: block.number
                counters[block.depth] = number
                counters.keys.removeAll { it > block.depth }
                out.add(block.copy(number = number))
            }
            is MdBlock.Bullet -> {
                counters.keys.removeAll { it >= block.depth }
                out.add(block)
            }
            else -> {
                counters.clear()
                out.add(block)
            }
        }
    }
    return out
}

private val BARE_URL = Regex("https?://[^\\s<>()\\[\\]]+")

internal fun inline(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        if (text.startsWith("![", i)) {
            val closeBracket = text.indexOf(']', i + 2)
            if (closeBracket > i + 2 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val alt = text.substring(i + 2, closeBracket).trim().ifBlank { "image" }
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        withLink(
                            LinkAnnotation.Url(
                                url,
                                TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                            ),
                        ) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                                append("Image · ")
                                append(alt)
                            }
                        }
                    } else {
                        append("Image · ")
                        append(alt)
                    }
                    i = closeParen + 1
                    continue
                }
            }
        }
        if (text.startsWith("~~", i)) {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
            } else {
                append(text[i]); i++
            }
        } else if (text.startsWith("**", i)) {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                i = end + 2
            } else {
                append(text[i]); i++
            }
        } else if (text[i] == '*' || text[i] == '_') {
            val marker = text[i]
            val canOpen = i == 0 || !text[i - 1].isLetterOrDigit()
            val end = text.indexOf(marker, i + 1)
            if (canOpen && end > i + 1 && !text[i + 1].isWhitespace() && text[end - 1] != ' ') {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
            } else {
                append(text[i]); i++
            }
        } else if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = DshPalette.InlineCodeBackground)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
            } else {
                append(text[i]); i++
            }
        } else if (text[i] == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val label = text.substring(i + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
                            append(label)
                        }
                    } else {
                        append(label)
                    }
                    i = closeParen + 1
                    continue
                }
            }
            append(text[i]); i++
        } else if (text.startsWith("http://", i) || text.startsWith("https://", i)) {
            val m = BARE_URL.find(text, i)
            if (m != null && m.range.first == i) {
                val url = m.value.trimEnd('.', ',', ';', ':')
                val path = url.substringBefore('?').substringBefore('#')
                val display = if (path.endsWith(".apk", ignoreCase = true)) path.substringAfterLast('/') else url
                withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))) {
                    append(display)
                }
                i += url.length
                continue
            }
            append(text[i]); i++
        } else {
            append(text[i]); i++
        }
    }
}

private data class InlineSegment(val text: String, val code: Boolean)

internal data class InlinePiece(val text: String, val code: Boolean, val trailing: String = "")

private fun splitInlineCode(text: String): List<InlineSegment> {
    val out = mutableListOf<InlineSegment>()
    val plain = StringBuilder()
    var i = 0
    while (i < text.length) {
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                if (plain.isNotEmpty()) {
                    out.add(InlineSegment(plain.toString(), false))
                    plain.clear()
                }
                out.add(InlineSegment(text.substring(i + 1, end), true))
                i = end + 1
                continue
            }
        }
        plain.append(text[i])
        i++
    }
    if (plain.isNotEmpty()) out.add(InlineSegment(plain.toString(), false))
    return out
}

/** Attach sentence punctuation immediately after code to the same chip item so it cannot orphan. */
internal fun inlinePieces(text: String): List<InlinePiece> {
    val raw = splitInlineCode(text)
    val out = mutableListOf<InlinePiece>()
    var i = 0
    while (i < raw.size) {
        val piece = raw[i]
        if (!piece.code) {
            out.add(InlinePiece(piece.text, false))
            i++
            continue
        }
        val following = raw.getOrNull(i + 1)?.takeIf { !it.code }?.text
        if (following != null) {
            val cut = following.indexOfFirst { it !in ".,;:!?)]}" }.let { if (it == -1) following.length else it }
            out.add(InlinePiece(piece.text, true, following.substring(0, cut)))
            val rest = following.substring(cut)
            if (rest.isNotEmpty()) out.add(InlinePiece(rest, false))
            i += 2
        } else {
            out.add(InlinePiece(piece.text, true))
            i++
        }
    }
    return out
}

/** Long hashes/URLs inside an inline-code chip need break opportunities that are not spaces. */
private fun softBreakCode(text: String): String {
    if (text.length <= 24 || text.any { it.isWhitespace() }) return text
    val out = StringBuilder()
    var run = 0
    for (ch in text) {
        out.append(ch)
        run++
        if (run >= 12) {
            out.append('\u200B')
            run = 0
        }
    }
    return out.toString()
}

@Composable
private fun InlineCodePill(text: String) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = DshPalette.InlineCodeBackground,
    ) {
        Text(
            softBreakCode(text),
            Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = DshPalette.CodeText,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineMarkdown(
    text: String,
    linkColor: Color,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val pieces = remember(text) { inlinePieces(text) }
    if (pieces.none { it.code }) {
        Text(inline(text, linkColor), modifier = modifier, style = style.copy(color = color))
        return
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        pieces.forEach { piece ->
            if (piece.code) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InlineCodePill(piece.text)
                    if (piece.trailing.isNotEmpty()) {
                        Text(piece.trailing, style = style.copy(color = color))
                    }
                }
            } else if (piece.text.isNotEmpty()) {
                Text(inline(piece.text, linkColor), style = style.copy(color = color))
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(block.text) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Surface(color = DshPalette.CodeBackground, shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    block.language?.uppercase(Locale.getDefault()) ?: "CODE",
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(block.text))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 30.dp),
                ) {
                    Icon(
                        if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = if (copied) DshPalette.Success else DshPalette.Amber,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (copied) "Copied" else "Copy",
                        fontSize = 11.sp,
                        color = if (copied) DshPalette.Success else DshPalette.Amber,
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(bottom = 10.dp),
            ) {
                Text(
                    block.text,
                    Modifier.padding(horizontal = 12.dp),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = DshPalette.CodeText,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun MarkdownTable(block: MdBlock.Table, linkColor: Color, color: Color) {
    val columns = block.headers.size
    if (columns == 0) return
    val cellWidth = when (columns) {
        1 -> 260.dp
        2 -> 160.dp
        3 -> 128.dp
        else -> 108.dp
    }
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = DshPalette.SurfaceRaised,
            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.6f)),
        ) {
            Column {
                Row(Modifier.background(DshPalette.SurfaceHigh)) {
                    block.headers.forEach { cell ->
                        Box(Modifier.width(cellWidth).padding(horizontal = 9.dp, vertical = 7.dp)) {
                            InlineMarkdown(
                                cell,
                                linkColor,
                                color,
                                DshType.BodySmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
                block.rows.forEachIndexed { index, row ->
                    HorizontalDivider(color = DshPalette.Divider)
                    Row(Modifier.background(if (index % 2 == 0) DshPalette.SurfaceRaised else DshPalette.SurfaceVariant)) {
                        for (column in 0 until columns) {
                            Box(Modifier.width(cellWidth).padding(horizontal = 9.dp, vertical = 7.dp)) {
                                val cell = row.getOrNull(column).orEmpty()
                                if (cell.isNotEmpty()) {
                                    InlineMarkdown(cell, linkColor, color, DshType.BodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    artifactHosts: Set<String> = emptySet(),
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val linkColor = MaterialTheme.colorScheme.primary
    val apkUrls = remember(text) {
        BARE_URL.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':') }
            .filter { it.substringBefore('?').substringBefore('#').endsWith(".apk", ignoreCase = true) }
            .distinct()
            .toList()
    }
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (block in blocks) {
                when (block) {
                    is MdBlock.Heading -> InlineMarkdown(
                        block.text,
                        linkColor,
                        color,
                        TextStyle(
                            fontSize = when (block.level) { 1 -> 20.sp; 2 -> 18.sp; 3 -> 16.sp; else -> 15.sp },
                            lineHeight = when (block.level) { 1 -> 26.sp; 2 -> 24.sp; 3 -> 22.sp; else -> 21.sp },
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    is MdBlock.Paragraph -> InlineMarkdown(block.text, linkColor, color, DshType.Body)
                    is MdBlock.Bullet -> Row(Modifier.padding(start = (block.depth.coerceIn(0, 4) * 14).dp)) {
                        Text(if (block.depth == 0) "•" else "◦", style = DshType.Body, color = color)
                        Spacer(Modifier.width(6.dp))
                        InlineMarkdown(
                            block.text,
                            linkColor,
                            color,
                            DshType.Body,
                            Modifier.weight(1f),
                        )
                    }
                    is MdBlock.Ordered -> Row(Modifier.padding(start = (block.depth.coerceIn(0, 4) * 14).dp)) {
                        Text(
                            "${block.number}.",
                            Modifier.width(24.dp),
                            style = DshType.Body,
                            color = color,
                        )
                        InlineMarkdown(block.text, linkColor, color, DshType.Body, Modifier.weight(1f))
                    }
                    is MdBlock.Quote -> Row {
                        Box(
                            Modifier.width(3.dp).heightIn(min = 22.dp)
                                .background(DshPalette.Amber.copy(alpha = 0.55f)),
                        )
                        Spacer(Modifier.width(9.dp))
                        InlineMarkdown(block.text, linkColor, color, DshType.Body, Modifier.weight(1f))
                    }
                    is MdBlock.Table -> MarkdownTable(block, linkColor, color)
                    MdBlock.HorizontalRule -> HorizontalDivider(color = DshPalette.Divider)
                    is MdBlock.Code -> CodeBlock(block)
                }
            }
            for (url in apkUrls) ApkArtifactCard(url, artifactHosts)
        }
    }
}

private val artifactHttp by lazy {
    OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
}

private fun fetchContentLength(url: String): Long? = try {
    val request = Request.Builder().url(url).head().build()
    artifactHttp.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.header("Content-Length")?.toLongOrNull() else null
    }
} catch (t: Throwable) {
    null
}

private val artifactSizeCache = mutableMapOf<String, Long?>()

internal fun artifactProbeAllowed(url: String, allowedHosts: Set<String>): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    if (!parsed.encodedPath.endsWith(".apk", ignoreCase = true)) return false
    return allowedHosts.any { it.equals(parsed.host, ignoreCase = true) }
}

/** Only same-host / configured update-host APKs are HEAD-probed; positive and negative results are cached. */
internal fun probeArtifactSize(
    url: String,
    allowedHosts: Set<String>,
    fetch: (String) -> Long?,
): Long? {
    if (!artifactProbeAllowed(url, allowedHosts)) return null
    synchronized(artifactSizeCache) {
        if (artifactSizeCache.containsKey(url)) return artifactSizeCache[url]
        val size = fetch(url)
        artifactSizeCache[url] = size
        return size
    }
}

private fun formatArtifactSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1_000.0)
    else -> "$bytes B"
}

@Composable
private fun ApkArtifactCard(url: String, allowedHosts: Set<String>) {
    val uriHandler = LocalUriHandler.current
    val filename = remember(url) {
        url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { "artifact.apk" }
    }
    val canProbe = remember(url, allowedHosts) { artifactProbeAllowed(url, allowedHosts) }
    var sizeBytes by remember(url) { mutableStateOf<Long?>(null) }
    LaunchedEffect(url, canProbe) {
        if (canProbe) {
            sizeBytes = withContext(Dispatchers.IO) {
                probeArtifactSize(url, allowedHosts) { fetchContentLength(url) }
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { uriHandler.openUri(url) },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Download,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    filename,
                    fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                )
                val detail = buildString {
                    append("APK")
                    sizeBytes?.let { append(" · ${formatArtifactSize(it)}") }
                }
                Text(detail, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
                Text(
                    "Install",
                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}
