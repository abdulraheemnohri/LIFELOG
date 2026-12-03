package app.lifelog.ocr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidOcrProcessorTest {
    @Test
    fun exposesOnlyBundledTextRecognitionV2Scripts() {
        assertEquals(
            setOf("LATIN", "DEVANAGARI", "CHINESE", "JAPANESE", "KOREAN", "URDU"),
            AndroidOcrProcessor.supportedScripts
        )
        AndroidOcrProcessor.supportedScripts.forEach { script ->
            assertTrue(script.isNotBlank())
        }
        assertTrue("URDU" in AndroidOcrProcessor.supportedScripts)
        assertFalse("ARABIC" in AndroidOcrProcessor.supportedScripts)
    }
}
