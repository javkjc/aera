package com.zeren.aera.data

import java.io.File
import java.util.zip.ZipFile

fun sessionExportAttachmentEntryName(entryNames: Sequence<String>, attachmentId: String): String? {
    val digest = attachmentId.removePrefix("sha256:")
    return entryNames.firstOrNull { name ->
        val parts = name.split('/')
        parts.size >= 4 && parts[0] == "files" && parts[2] == digest
    }
}

fun safeAttachmentFileName(name: String): String {
    val leaf = name.substringAfterLast('/').substringAfterLast('\\')
        .replace(Regex("""[<>:"/\\|?*\u0000-\u001f]"""), "_")
        .trim().trimEnd('.')
    return leaf.ifBlank { "attachment" }
}

/** Extract one generic file attachment from a session-export ZIP into [directory]. */
fun extractChatFileFromSessionExport(zip: File, file: ChatFile, directory: File): File {
    ZipFile(zip).use { archive ->
        val names = archive.entries().asSequence().map { it.name }
        val entryName = sessionExportAttachmentEntryName(names, file.attachmentId)
            ?: throw DshException("Attachment was not included in the session export")
        val entry = archive.getEntry(entryName)
            ?: throw DshException("Attachment entry could not be read")
        directory.mkdirs()
        val destination = File(directory, safeAttachmentFileName(file.name))
        var complete = false
        try {
            archive.getInputStream(entry).use { input ->
                destination.outputStream().buffered().use { input.copyTo(it) }
            }
            complete = true
            return destination
        } finally {
            if (!complete) destination.delete()
        }
    }
}
