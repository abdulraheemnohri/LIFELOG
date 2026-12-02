package app.lifelog.domain

import kotlinx.datetime.Instant

data class DiaryEntry(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Instant,
    val mood: Mood? = null,
    val tags: List<String> = emptyList(),
    val isFavorite: Boolean = false
)

enum class Mood { GREAT, GOOD, NEUTRAL, LOW, DIFFICULT }
