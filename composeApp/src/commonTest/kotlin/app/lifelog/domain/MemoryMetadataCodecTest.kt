package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemoryMetadataCodecTest {
    private fun memory(tags: List<String> = emptyList()) = FeatureRecord(
        id = "memory-1",
        feature = LifelogFeature.MEMORIES,
        title = "Summer gathering",
        body = "A day with family",
        createdAt = Instant.parse("2026-12-04T06:00:00Z"),
        tags = tags
    )

    @Test
    fun storesReadsReplacesAndClearsStructuredFieldsWithoutLosingCustomTags() {
        val original = memory(listOf("family", "important"))
        val updated = MemoryMetadataCodec.update(
            original,
            MemoryMetadata(
                person = "  Ayesha  ",
                place = " Lahore ",
                rememberedOn = "2024-08-12",
                collection = "Family"
            )
        )
        assertEquals(
            MemoryMetadata("Ayesha", "Lahore", "2024-08-12", "Family"),
            MemoryMetadataCodec.read(updated)
        )
        assertTrue(updated.tags.containsAll(listOf("family", "important")))
        val changed = MemoryMetadataCodec.update(updated, MemoryMetadata(place = "Karachi"))
        assertEquals(MemoryMetadata(place = "Karachi"), MemoryMetadataCodec.read(changed))
        assertTrue(changed.tags.containsAll(listOf("family", "important")))
        assertEquals(1, changed.tags.count { it.startsWith("memory-place:") })
        val cleared = MemoryMetadataCodec.update(changed, MemoryMetadata())
        assertNull(MemoryMetadataCodec.read(cleared)?.place)
        assertTrue(cleared.tags.none { it.startsWith("memory-") })
    }

    @Test
    fun rejectsMetadataOnOtherWorkspaceTypesAndInvalidDates() {
        val goal = memory().copy(feature = LifelogFeature.GOALS)
        assertFailsWith<IllegalArgumentException> {
            MemoryMetadataCodec.update(goal, MemoryMetadata(person = "Ayesha"))
        }
        assertFailsWith<IllegalArgumentException> {
            MemoryMetadataCodec.update(memory(), MemoryMetadata(rememberedOn = "2026-02-30"))
        }
    }

    @Test
    fun enforcesFieldLengthsAndCombinedTagLimit() {
        assertFailsWith<IllegalArgumentException> {
            MemoryMetadataCodec.update(memory(), MemoryMetadata(person = "x".repeat(101)))
        }
        val crowded = memory((1..27).map { "tag-$it" })
        assertFailsWith<IllegalArgumentException> {
            MemoryMetadataCodec.update(crowded, MemoryMetadata(person = "A", place = "B", collection = "C", rememberedOn = "2026-12-04"))
        }
    }

    @Test
    fun derivesCaseInsensitiveCollectionsAndFiltersUnfiledMemories() {
        val family = MemoryMetadataCodec.update(memory(), MemoryMetadata(collection = "Family"))
        val familyDuplicate = MemoryMetadataCodec.update(memory().copy(id = "memory-2"), MemoryMetadata(collection = "family"))
        val childhood = MemoryMetadataCodec.update(memory().copy(id = "memory-3"), MemoryMetadata(collection = "Childhood"))
        val unfiled = memory().copy(id = "memory-4")
        val records = listOf(family, familyDuplicate, childhood, unfiled)

        assertEquals(listOf("Childhood", "Family"), MemoryMetadataCodec.collectionNames(records))
        assertTrue(MemoryMetadataCodec.belongsToCollection(family, "family"))
        assertTrue(MemoryMetadataCodec.belongsToCollection(unfiled, "UNFILED"))
        assertTrue(MemoryMetadataCodec.belongsToCollection(family, "ALL"))
        assertEquals(1, records.count { MemoryMetadataCodec.belongsToCollection(it, "UNFILED") })
        assertEquals(2, records.count { MemoryMetadataCodec.belongsToCollection(it, "FAMILY") })
        assertTrue(!MemoryMetadataCodec.belongsToCollection(unfiled.copy(feature = LifelogFeature.DREAMS), "ALL"))
    }

    @Test
    fun ignoresMalformedStoredDateAndReturnsNullForNonMemoryRecords() {
        val malformed = memory(listOf("memory-date:not-a-date"))
        assertEquals(MemoryMetadata(), MemoryMetadataCodec.read(malformed))
        assertNull(MemoryMetadataCodec.read(memory().copy(feature = LifelogFeature.DREAMS)))
    }
}
