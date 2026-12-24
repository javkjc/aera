package com.zeren.aera.data

fun messageSearchMatches(lines: List<ChatLine>, query: String): List<ChatLine> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return lines.filter { line ->
        line.text.contains(q, ignoreCase = true) ||
            line.detail?.contains(q, ignoreCase = true) == true ||
            line.result?.contains(q, ignoreCase = true) == true
    }
}

fun searchSnippet(text: String, query: String, radius: Int = 70): String {
    val index = text.indexOf(query, ignoreCase = true)
    if (index < 0) return text.take(radius * 2).trim()
    val start = (index - radius).coerceAtLeast(0)
    val end = (index + query.length + radius).coerceAtMost(text.length)
    return (if (start > 0) "…" else "") + text.substring(start, end).replace('\n', ' ').trim() +
        (if (end < text.length) "…" else "")
}
