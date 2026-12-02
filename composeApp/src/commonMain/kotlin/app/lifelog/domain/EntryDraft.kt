package app.lifelog.domain

data class EntryDraft(
    val title: String = "",
    val body: String = "",
    val mood: Mood? = null,
    val tagsInput: String = ""
) {
    val normalizedTitle: String get() = title.trim()
    val normalizedBody: String get() = body.trim()
    val tags: List<String> get() = tagsInput.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }

    fun validate(): DraftValidation = when {
        normalizedTitle.isBlank() && normalizedBody.isBlank() -> DraftValidation.Invalid("Write a title or a memory before saving.")
        normalizedTitle.length > 180 -> DraftValidation.Invalid("Title must be 180 characters or fewer.")
        normalizedBody.length > 100_000 -> DraftValidation.Invalid("Entry is too long.")
        tags.size > 30 -> DraftValidation.Invalid("Use up to 30 tags.")
        else -> DraftValidation.Valid
    }
}

sealed interface DraftValidation {
    data object Valid : DraftValidation
    data class Invalid(val message: String) : DraftValidation
}
