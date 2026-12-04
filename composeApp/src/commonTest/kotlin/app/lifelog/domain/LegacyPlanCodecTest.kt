package app.lifelog.domain

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith

class LegacyPlanCodecTest {
    private fun record() = FeatureRecord(
        id = "legacy-1",
        feature = LifelogFeature.LEGACY,
        title = "My legacy instructions",
        body = "Personal note before the plan",
        createdAt = Instant.parse("2026-12-04T06:00:00Z")
    )

    @Test
    fun roundTripsRecipientConsentAndPreservesNarrative() {
        val plan = LegacyPlan(
            recipientName = "Ayesha Khan",
            recipientContact = "ayesha@example.com",
            relationship = "Sister",
            instructions = "Contact my family\nThen review the archive",
            recipientConsentRecorded = true
        )
        val updated = LegacyPlanCodec.update(record(), plan)
        assertEquals(plan, LegacyPlanCodec.read(updated))
        assertEquals("Personal note before the plan", updated.body.substringBefore("[[LIFELOG_LEGACY_PLAN_V1]]").trim())
    }

    @Test
    fun requiresContactForNamedRecipientAndEnforcesBounds() {
        assertFailsWith<IllegalArgumentException> {
            LegacyPlanCodec.update(record(), LegacyPlan(recipientName = "Ayesha"))
        }
        assertFailsWith<IllegalArgumentException> {
            LegacyPlanCodec.update(record(), LegacyPlan(instructions = "x".repeat(2001)))
        }
    }

    @Test
    fun bodyEncoderRoundTripsReservedCharactersAndRejectsControlCharacters() {
        val body = LegacyPlanCodec.encodeBody(
            "Existing narrative",
            LegacyPlan(recipientName = "A+B", recipientContact = "a@example.com", instructions = "Line 1\n100% ready")
        )
        val parsed = LegacyPlanCodec.read(record().copy(body = body))
        assertEquals("A+B", parsed?.recipientName)
        assertEquals("Line 1\n100% ready", parsed?.instructions)
        assertFailsWith<IllegalArgumentException> {
            LegacyPlanCodec.encodeBody("Note", LegacyPlan(instructions = "bad\u0001value"))
        }
    }

    @Test
    fun rejectsMalformedLegacyArchiveInsteadOfSilentlyDroppingFields() {
        val marker = "[[LIFELOG_LEGACY_PLAN_V1]]"
        val malformedArchives = listOf(
            "$marker\\nname=Recipient",
            "$marker\\nname=One\\nname=Two\\ncontact=a@example.com\\nrelationship=Friend\\ninstructions=\\nconsent=false",
            "$marker\\nname=\\ncontact=\\nrelationship=\\ninstructions=%QZ\\nconsent=false",
            "$marker\\nname=\\ncontact=\\nrelationship=\\ninstructions=\\nconsent=maybe",
            "$marker\\nname=\\ncontact=\\nrelationship=\\ninstructions=\\nconsent=false\\nextra=value"
        )
        malformedArchives.forEach { body ->
            assertFailsWith<IllegalArgumentException> {
                LegacyPlanCodec.read(record().copy(body = body))
            }
        }
    }

    @Test
    fun rejectsOtherFeaturesAndNeverAllowsAutomaticRelease() {
        assertFailsWith<IllegalArgumentException> {
            LegacyPlanCodec.update(record().copy(feature = LifelogFeature.MEMORIES), LegacyPlan())
        }
        assertFalse(LegacyPlanCodec.canAutomaticallyRelease(record()))
    }
}
