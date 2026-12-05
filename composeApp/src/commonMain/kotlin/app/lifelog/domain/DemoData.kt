package app.lifelog.domain

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

/** Explicit, removable example content with stable IDs and a reserved cleanup marker. */
object DemoData {
    const val SAMPLE_TAG = "lifelog-demo-data"
    private const val DAY_MILLIS = 86_400_000L

    fun moodEntries(now: Instant = Clock.System.now()): List<DiaryEntry> {
        val examples = listOf(
            Triple("A quiet reset", "I made space to slow down and plan the week.", Mood.NEUTRAL),
            Triple("A productive day", "Small tasks moved forward one step at a time.", Mood.GOOD),
            Triple("A bright moment", "A meaningful conversation lifted my energy.", Mood.GREAT),
            Triple("A heavy afternoon", "Today felt demanding. Rest and patience helped.", Mood.LOW),
            Triple("Finding my footing", "I am taking things one manageable step at a time.", Mood.NEUTRAL)
        )
        val nowMillis = now.toEpochMilliseconds()
        return examples.mapIndexed { index, (title, body, mood) ->
            DiaryEntry(
                id = "lifelog-demo-mood-$index",
                title = title,
                body = body,
                createdAt = Instant.fromEpochMilliseconds(nowMillis - (examples.lastIndex - index) * DAY_MILLIS),
                mood = mood,
                tags = listOf(SAMPLE_TAG, "example", "mood")
            )
        }
    }

    fun isSampleEntry(entry: DiaryEntry): Boolean =
        SAMPLE_TAG in entry.tags || entry.id.startsWith("lifelog-demo-")
}
