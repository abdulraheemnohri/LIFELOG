package app.lifelog.ocr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DesktopOcrProcessorTest {
    @Test
    fun acceptsOnlyLoopbackOllamaEndpoints() {
        val endpoint = DesktopOcrProcessor.validateLoopbackEndpoint("http://127.0.0.1:11434")
        assertEquals("127.0.0.1", endpoint.host)
        assertEquals(11434, endpoint.port)
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validateLoopbackEndpoint("http://192.168.1.20:11434")
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validateLoopbackEndpoint("https://127.0.0.1:11434")
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validateLoopbackEndpoint("http://user:pass@127.0.0.1:11434")
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validateLoopbackEndpoint("http://127.0.0.1:11434/proxy")
        }
    }

    @Test
    fun extractsEscapedOcrTextFromOllamaJson() {
        val json = """{"model":"local","response":"Line one\nQuote: \"hello\" \u0627","done":true}"""
        assertEquals("Line one\nQuote: \"hello\" ا", DesktopOcrProcessor.extractJsonString(json, "response"))
    }

    @Test
    fun rejectsMissingOrNonStringResponse() {
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.extractJsonString("""{"done":true}""", "response")
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.extractJsonString("""{"response":null}""", "response")
        }
    }
    @Test
    fun supportsPdfAndCommonImageDocumentExtensions() {
        listOf("png", "jpg", "jpeg", "webp", "pdf", "PDF").forEach {
            kotlin.test.assertTrue(DesktopOcrProcessor.isSupportedDocumentExtension(it))
        }
        listOf("docx", "svg", "exe", "").forEach {
            kotlin.test.assertFalse(DesktopOcrProcessor.isSupportedDocumentExtension(it))
        }
    }

    @Test
    fun boundsPdfPageCountAndPageDimensions() {
        DesktopOcrProcessor.validatePdfPageCount(1)
        DesktopOcrProcessor.validatePdfPageCount(20)
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validatePdfPageCount(0)
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validatePdfPageCount(21)
        }
        DesktopOcrProcessor.validatePdfPageDimensions(612f, 792f)
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validatePdfPageDimensions(2_001f, 792f)
        }
        assertFailsWith<IllegalArgumentException> {
            DesktopOcrProcessor.validatePdfPageDimensions(Float.NaN, 792f)
        }
    }

}
