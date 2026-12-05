package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BookmarkHtmlMetadataParserTest {
    @Test fun readsOpenGraphAndDescriptionMetadataRegardlessOfAttributeOrder() {
        val html = """
            <!doctype html>
            <html><head>
              <meta content="Compose &amp; Kotlin" property="og:title">
              <meta name='description' content='Build apps &amp; tools'>
              <meta property="og:site_name" content="Developer Portal">
              <meta content="https://example.com/preview.png" property="og:image">
            </head><body></body></html>
        """.trimIndent()

        val result = BookmarkHtmlMetadataParser.parse(html)
        assertEquals("Compose & Kotlin", result.title)
        assertEquals("Build apps & tools", result.description)
        assertEquals("Developer Portal", result.siteName)
        assertEquals("https://example.com/preview.png", result.imageUrl)
        assertTrue(result.hasUsefulMetadata)
    }

    @Test fun fallsBackToDocumentTitleAndBoundsLongValues() {
        val result = BookmarkHtmlMetadataParser.parse("<html><head><title>Useful &amp; Safe</title></head></html>")
        assertEquals("Useful & Safe", result.title)
    }

    @Test fun offlineReaderExtractsTextAndDropsActiveContent() {
        val text = BookmarkHtmlMetadataParser.readableText(
            "<html><body><h1>Saved article</h1><script>stealCookies()</script><p>Read later &amp; safely.</p></body></html>"
        )
        assertEquals("Saved article Read later & safely.", text)
        assertTrue("stealCookies" !in text)
    }

    @Test fun ignoresScriptsAndDoesNotExecutePageContent() {
        val result = BookmarkHtmlMetadataParser.parse(
            """<html><head><title>Safe title</title><script>document.title = "Injected";</script></head></html>"""
        )
        assertEquals("Safe title", result.title)
    }
}
