package com.zeren.aera.data

import java.io.File

data class CachedAttachment(
    val path: String,
    val name: String,
    val bytes: Long,
)

fun listCachedAttachments(root: File): List<CachedAttachment> {
    if (!root.isDirectory) return emptyList()
    return root.walkTopDown()
        .filter { it.isFile }
        .map { CachedAttachment(it.absolutePath, it.name, it.length()) }
        .sortedWith(compareByDescending<CachedAttachment> { it.bytes }.thenBy { it.name })
        .toList()
}

/** Delete only files inside [root]; leave the directory for subsequent downloads. */
fun deleteCachedAttachmentFiles(root: File, paths: Set<String>): Int {
    if (!root.isDirectory) return 0
    val prefix = root.canonicalPath + File.separator
    var deleted = 0
    for (path in paths) {
        val file = File(path)
        if (!file.canonicalPath.startsWith(prefix)) continue
        if (file.isFile && file.delete()) deleted += 1
    }
    root.walkBottomUp()
        .filter { it.isDirectory && it != root }
        .forEach { if (it.list()?.isEmpty() == true) it.delete() }
    return deleted
}
