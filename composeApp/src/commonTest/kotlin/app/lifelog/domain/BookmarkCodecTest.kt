package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BookmarkCodecTest {
    private fun record() = FeatureRecord(
        id = "bookmark-1",
        feature = LifelogFeature.BOOKMARKS,
        title = "Compose documentation",
        createdAt = Instant.parse("2026-12-05T00:00:00Z")
    )

    @Test fun acceptsOnlyAbsoluteHttpUrls() {
        assertTrue(BookmarkCodec.isValidUrl("https://developer.android.com/jetpack/compose"))
        assertTrue(BookmarkCodec.isValidUrl("http://localhost:8080/docs"))
        assertFalse(BookmarkCodec.isValidUrl("javascript:alert(1)"))
        assertFalse(BookmarkCodec.isValidUrl("file:///etc/passwd"))
        assertFalse(BookmarkCodec.isValidUrl("https://user:pass@example.com"))
        assertFalse(BookmarkCodec.isValidUrl("example.com"))
        assertFalse(BookmarkCodec.isValidUrl("https://example.com:bad/path"))
        assertFalse(BookmarkCodec.isValidUrl("https://example.com:70000/path"))
        assertFalse(BookmarkCodec.isValidUrl("https://bad..example.com"))
        assertFalse(BookmarkCodec.isValidUrl("https://example.com\\\\evil"))
        assertTrue(BookmarkCodec.isValidUrl("https://example.com:8443/docs"))
    }

    @Test fun roundTripsUrlFolderFavoriteAndNotes() {
        val saved = BookmarkCodec.write(
            record(),
            BookmarkMetadata("https://developer.android.com", "Development", true),
            "Official Android documentation"
        )
        val metadata = assertNotNull(BookmarkCodec.read(saved))
        assertEquals("https://developer.android.com", metadata.url)
        assertEquals("Development", metadata.folder)
        assertTrue(metadata.favorite)
        assertEquals("Official Android documentation", BookmarkCodec.notes(saved))
        val fullMetadata = BookmarkCodec.read(saved)
        assertEquals("", fullMetadata?.pageTitle)
        val enriched = BookmarkCodec.write(
            saved,
            BookmarkMetadata(
                url = "https://developer.android.com",
                folder = "Development",
                favorite = true,
                pageTitle = "Android Developers",
                description = "Build better Android apps.",
                imageUrl = "https://developer.android.com/images/brand/Android_Robot.png",
                siteName = "Android Developers"
            ),
            "Keep this for the Compose project"
        )
        val enrichedMetadata = assertNotNull(BookmarkCodec.read(enriched))
        assertEquals("Android Developers", enrichedMetadata.pageTitle)
        assertEquals("Build better Android apps.", enrichedMetadata.description)
        assertEquals("https://developer.android.com/images/brand/Android_Robot.png", enrichedMetadata.imageUrl)
        assertEquals("Android Developers", enrichedMetadata.siteName)
        val highlight = "Compose state is observable and lifecycle-aware."
        val withHighlight = BookmarkCodec.write(enriched, BookmarkMetadata(url = "https://developer.android.com", highlights = highlight), "Notes")
        assertEquals(highlight, BookmarkCodec.read(withHighlight)?.highlights)
        assertEquals("Keep this for the Compose project", BookmarkCodec.notes(enriched))
        val archived = BookmarkCodec.write(
            enriched,
            BookmarkMetadata(
                url = "https://developer.android.com",
                pageTitle = "Android Developers",
                archivedHtml = "<html><body><h1>Offline page</h1></body></html>"
            ),
            "Saved reading notes"
        )
        assertEquals("<html><body><h1>Offline page</h1></body></html>", BookmarkCodec.archiveHtml(archived))
        assertEquals("Saved reading notes", BookmarkCodec.notes(archived))
        val archiveWithoutNotes = BookmarkCodec.write(
            record(),
            BookmarkMetadata(url = "https://example.com", archivedHtml = "<p>Only archive</p>")
        )
        assertEquals("", BookmarkCodec.notes(archiveWithoutNotes))
    }

    @Test fun rejectsInvalidUrlsAndWrongFeature() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            BookmarkCodec.write(record(), BookmarkMetadata("javascript:alert(1)"))
        }
        assertNull(BookmarkCodec.read(record().copy(feature = LifelogFeature.NOTES)))
    }

    @Test fun keepsOtherTagsWhenUpdatingBookmarkMetadata() {
        val saved = BookmarkCodec.write(record().copy(tags = listOf("custom")), BookmarkMetadata("https://example.com"))
        assertTrue("custom" in saved.tags)
    }
}
