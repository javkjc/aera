package com.zeren.aera.data

private val WHITESPACE_RE = Regex("\\s+")

private val IMAGE_GENERATION_PATTERNS = listOf(
    "generate an image",
    "generate image",
    "generate a picture",
    "generate picture",
    "generate a photo",
    "generate a logo",
    "generate logo",
    "generate an illustration",
    "generate illustration",
    "generate artwork",
    "create an image",
    "create image",
    "create a picture",
    "create picture",
    "create a photo",
    "create a logo",
    "create logo",
    "create an illustration",
    "create illustration",
    "create artwork",
    "make an image",
    "make image",
    "make a picture",
    "make a logo",
    "make a mock image",
    "make an illustration",
    "draw a",
    "draw an",
    "draw me",
    "render an image",
    "render image",
    "design a logo",
    "design an illustration",
    "design an image",
).map { phrase -> Regex("\\b" + Regex.escape(phrase) + "\\b") }

data class SavedChatModel(
    val choice: ModelChoice,
    val effort: String?,
    val manualEffortLocked: Boolean = false,
)

fun isImageGenerationRequest(text: String): Boolean {
    val normalized = text.trim().replace(WHITESPACE_RE, " ").lowercase()
    if (normalized.isEmpty()) return false
    return IMAGE_GENERATION_PATTERNS.any { pattern -> pattern.containsMatchIn(normalized) }
}

fun findConfiguredImageModel(
    groups: List<ModelGroup>,
    provider: String,
    modelId: String,
): ModelChoice? {
    if (modelId.isBlank()) return null
    val trimmedProvider = provider.trim()
    return groups.asSequence()
        .flatMap { it.models.asSequence() }
        .firstOrNull { choice ->
            choice.model == modelId &&
                (trimmedProvider.isEmpty() || choice.provider.equals(trimmedProvider, ignoreCase = true))
        }
}

fun isConfiguredImageModelStale(
    groups: List<ModelGroup>,
    catalogLoaded: Boolean,
    provider: String,
    modelId: String,
): Boolean {
    if (!catalogLoaded) return false
    if (provider.isBlank() || modelId.isBlank()) return false
    return findConfiguredImageModel(groups, provider, modelId) == null
}
