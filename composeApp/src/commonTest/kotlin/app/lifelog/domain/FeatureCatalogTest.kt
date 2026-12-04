package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeatureCatalogTest {
    @Test fun allCoreFeaturesAreListed() {
        assertEquals(13, LifelogFeature.entries.size)
        assertTrue(LifelogFeature.entries.any { it == LifelogFeature.INSIGHTS })
    }
    @Test fun insightsAreExplicitlyNonAi() {
        assertEquals("Life insights", LifelogFeature.INSIGHTS.label)
        assertTrue(LifelogFeature.INSIGHTS.subtitle.contains("statistics"))
    }
}
