package app.lifelog.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.plus
import kotlinx.datetime.daysUntil

data class MoodCalendarCell(
    val date: LocalDate?,
    val moodCounts: Map<Mood, Int> = emptyMap(),
    val entryCount: Int = 0
) {
    val primaryMood: Mood?
        get() = moodCounts.entries.filter { it.value > 0 }.maxByOrNull { it.value }?.key
}

data class MoodCalendarMonth(
    val year: Int,
    val month: Month,
    val cells: List<MoodCalendarCell>,
    val moodDays: Int,
    val entriesWithMood: Int
)

/** Month-grid and mood summaries computed entirely from the user's local diary data. */
object MoodCalendarModel {
    /** Density tier used by the mood calendar heatmap: 0 = empty, 1 = one, 2 = two, 3 = three or more. */
    fun intensityLevel(entryCount: Int): Int = when {
        entryCount <= 0 -> 0
        entryCount == 1 -> 1
        entryCount == 2 -> 2
        else -> 3
    }

    fun build(entries: List<DiaryEntry>, year: Int, month: Month): MoodCalendarMonth {
        val first = LocalDate(year, month, 1)
        val nextMonth = first.plus(DatePeriod(months = 1))
        val daysInMonth = first.daysUntil(nextMonth)
        val offset = first.dayOfWeek.ordinal
        val grouped = FeatureWorkspaceAnalytics.moodCalendar(entries)
            .filter { it.date.startsWith("${year}-${(month.ordinal + 1).toString().padStart(2, '0')}-") }
            .associateBy { it.date }
        val cells = buildList {
            repeat(offset) { add(MoodCalendarCell(null)) }
            for (day in 1..daysInMonth) {
                val date = LocalDate(year, month, day)
                val summary = grouped[date.toString()]
                add(
                    MoodCalendarCell(
                        date = date,
                        moodCounts = summary?.moodCounts.orEmpty(),
                        entryCount = summary?.entryCount ?: 0
                    )
                )
            }
            while (size % 7 != 0) add(MoodCalendarCell(null))
        }
        return MoodCalendarMonth(
            year = year,
            month = month,
            cells = cells,
            moodDays = grouped.size,
            entriesWithMood = grouped.values.sumOf { it.entryCount }
        )
    }

    fun shift(year: Int, month: Month, delta: Int): Pair<Int, Month> {
        val shifted = LocalDate(year, month, 1).plus(DatePeriod(months = delta))
        return shifted.year to shifted.month
    }
}
