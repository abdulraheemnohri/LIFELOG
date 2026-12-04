package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DreamMetadataTest {
    private fun dream(tags: List<String> = emptyList()) = FeatureRecord(
        id = "dream-1", feature = LifelogFeature.DREAMS, title = "A remembered dream",
        createdAt = Instant.parse("2026-12-04T06:00:00Z"), tags = tags
    )

    @Test fun storesReplacesAndClearsOptionalRatingsPreservingTags() {
        val original = dream(listOf("theme:flight", "custom:keep"))
        val rated = FeatureWorkspaceAnalytics.withDreamCaptureMetadata(original, 4, 2)
        assertEquals(4, FeatureWorkspaceAnalytics.dreamSleepQuality(rated))
        assertEquals(2, FeatureWorkspaceAnalytics.dreamLucidity(rated))
        assertTrue(rated.tags.contains("theme:flight"))
        assertTrue(rated.tags.contains("custom:keep"))
        val changed = FeatureWorkspaceAnalytics.withDreamCaptureMetadata(rated, 5, null)
        assertEquals(5, FeatureWorkspaceAnalytics.dreamSleepQuality(changed))
        assertEquals(null, FeatureWorkspaceAnalytics.dreamLucidity(changed))
        assertEquals(1, changed.tags.count { it.startsWith("dream-sleep-quality:") })
        val cleared = FeatureWorkspaceAnalytics.withDreamCaptureMetadata(changed, null, null)
        assertFalse(cleared.tags.any { it.startsWith("dream-sleep-quality:") || it.startsWith("dream-lucidity:") })
        assertTrue(cleared.tags.contains("custom:keep"))
    }

    @Test fun rejectsInvalidRatingsAndNonDreamRecords() {
        val record = dream()
        assertFailsWith<IllegalArgumentException> { FeatureWorkspaceAnalytics.withDreamCaptureMetadata(record, 0, null) }
        assertFailsWith<IllegalArgumentException> { FeatureWorkspaceAnalytics.withDreamCaptureMetadata(record, null, 6) }
        assertFailsWith<IllegalArgumentException> { FeatureWorkspaceAnalytics.withDreamCaptureMetadata(record.copy(feature = LifelogFeature.MEMORIES), 3, 3) }
    }

    @Test fun ignoresMalformedStoredRatings() {
        val record = dream(listOf("dream-sleep-quality:9", "dream-lucidity:unknown"))
        assertEquals(null, FeatureWorkspaceAnalytics.dreamSleepQuality(record))
        assertEquals(null, FeatureWorkspaceAnalytics.dreamLucidity(record))
    }
}
