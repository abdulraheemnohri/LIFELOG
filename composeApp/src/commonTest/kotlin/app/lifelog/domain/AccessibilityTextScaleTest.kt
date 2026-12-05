package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class AccessibilityTextScaleTest {
    @Test
    fun supportedValuesArePreserved() {
        assertEquals(85, AccessibilityTextScale.normalize(85))
        assertEquals(100, AccessibilityTextScale.normalize(100))
        assertEquals(115, AccessibilityTextScale.normalize(115))
        assertEquals(130, AccessibilityTextScale.normalize(130))
    }

    @Test
    fun invalidOrMissingValuesUseDefault() {
        assertEquals(100, AccessibilityTextScale.normalize(null))
        assertEquals(100, AccessibilityTextScale.normalize(0))
        assertEquals(100, AccessibilityTextScale.normalize(90))
        assertEquals(100, AccessibilityTextScale.normalize(200))
    }

    @Test
    fun factorUsesNormalizedPercentage() {
        assertEquals(0.85f, AccessibilityTextScale.factor(85))
        assertEquals(1f, AccessibilityTextScale.factor(100))
        assertEquals(1.15f, AccessibilityTextScale.factor(115))
        assertEquals(1.3f, AccessibilityTextScale.factor(130))
        assertEquals(1f, AccessibilityTextScale.factor(null))
    }
}
