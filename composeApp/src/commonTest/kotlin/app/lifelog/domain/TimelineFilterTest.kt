package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class TimelineFilterTest {
    private val items = listOf(
        TimelineItem("j1", "Morning notes", "Coffee and a walk", "2026-12-04T08:00:00Z", "Journal"),
        TimelineItem("m1", "Family memory", "Summer picnic", "2026-12-03T10:00:00Z", "Memories"),
        TimelineItem("t1", "Lahore trip", "Visited the old city", "2026-12-02T09:00:00Z", "Travel")
    )

    @Test
    fun filtersByJournalSource() {
        assertEquals(listOf("j1"), TimelineFilter.apply(items, source = "Journal").map { it.id })
    }

    @Test
    fun workspaceSourceIncludesNonJournalEvents() {
        assertEquals(
            listOf("m1", "t1"),
            TimelineFilter.apply(items, source = "Workspace").map { it.id }
        )
    }

    @Test
    fun searchesTitleBodySourceAndDateWithoutCaseSensitivity() {
        assertEquals(listOf("t1"), TimelineFilter.apply(items, query = "OLD CITY").map { it.id })
        assertEquals(listOf("m1"), TimelineFilter.apply(items, query = "memories").map { it.id })
        assertEquals(listOf("j1"), TimelineFilter.apply(items, query = "2026-12-04").map { it.id })
    }

    @Test
    fun combinesSourceAndSearchAndSortsNewestFirst() {
        val result = TimelineFilter.apply(items, query = "summer", source = "Workspace")
        assertEquals(listOf("m1"), result.map { it.id })
        assertEquals(listOf("j1", "m1", "t1"), TimelineFilter.apply(items).map { it.id })
    }
}
