package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoDataTest {
    @Test
    fun sampleDataIsStableLabelledAndSpansFiveDays() {
        val samples = DemoData.moodEntries(Instant.parse("2026-12-05T12:00:00Z"))
        assertEquals(5, samples.size)
        assertEquals(5, samples.map { it.id }.distinct().size)
        assertTrue(samples.all(DemoData::isSampleEntry))
        assertEquals(4, samples.mapNotNull { it.mood }.distinct().size)
        assertEquals(4L * 86_400_000L, samples.last().createdAt.toEpochMilliseconds() - samples.first().createdAt.toEpochMilliseconds())
    }

    @Test
    fun sampleCleanupDoesNotMatchOrdinaryEntries() {
        val ordinary = DiaryEntry("real-1", "Personal", "Keep this", Instant.parse("2026-12-05T12:00:00Z"), Mood.GOOD, listOf("family"))
        assertFalse(DemoData.isSampleEntry(ordinary))
        assertTrue(DemoData.isSampleEntry(ordinary.copy(tags = listOf(DemoData.SAMPLE_TAG))))
    }

    @Test
    fun loadingSampleDataUsesStableIds() {
        assertEquals(DemoData.moodEntries().map { it.id }, DemoData.moodEntries().map { it.id })
    }
}
