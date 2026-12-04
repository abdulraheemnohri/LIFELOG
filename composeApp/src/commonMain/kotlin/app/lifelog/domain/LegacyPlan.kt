package app.lifelog.domain

/**
 * Digital Legacy is a preparation record, not an automatic dead-man switch.
 * Release is always manual and requires a separately verified legal/consent process.
 */
data class LegacyPlan(
    val recipientName: String = "",
    val recipientContact: String = "",
    val relationship: String = "",
    val instructions: String = "",
    val recipientConsentRecorded: Boolean = false
)

object LegacyPlanCodec {
    private const val MARKER = "[[LIFELOG_LEGACY_PLAN_V1]]"

    fun read(record: FeatureRecord): LegacyPlan? {
        if (record.feature != LifelogFeature.LEGACY) return null
        val block = record.body.substringAfter(MARKER, "")
        if (block.isEmpty()) return LegacyPlan()
        val fields = block.lineSequence().mapNotNull { line ->
            val split = line.indexOf('=')
            if (split <= 0) null else line.substring(0, split) to decode(line.substring(split + 1))
        }.toMap()
        return LegacyPlan(
            recipientName = fields["name"].orEmpty(),
            recipientContact = fields["contact"].orEmpty(),
            relationship = fields["relationship"].orEmpty(),
            instructions = fields["instructions"].orEmpty(),
            recipientConsentRecorded = fields["consent"] == "true"
        )
    }

    fun update(record: FeatureRecord, plan: LegacyPlan): FeatureRecord {
        require(record.feature == LifelogFeature.LEGACY) { "Legacy plans belong to Digital Legacy records." }
        val normalized = plan.copy(
            recipientName = plan.recipientName.trim(),
            recipientContact = plan.recipientContact.trim(),
            relationship = plan.relationship.trim(),
            instructions = plan.instructions.trim()
        )
        require(normalized.recipientName.length <= 100) { "Recipient name must be 100 characters or fewer." }
        require(normalized.recipientContact.length <= 254) { "Recipient contact must be 254 characters or fewer." }
        require(normalized.relationship.length <= 80) { "Relationship must be 80 characters or fewer." }
        require(normalized.instructions.length <= 2000) { "Instructions must be 2,000 characters or fewer." }
        require(listOf(normalized.recipientName, normalized.recipientContact, normalized.relationship, normalized.instructions)
            .none { value -> value.any { it.isISOControl() && it != '\n' && it != '\t' } }) {
            "Legacy plan fields contain unsupported control characters."
        }
        require(normalized.recipientName.isEmpty() || normalized.recipientContact.isNotEmpty()) {
            "Add a recipient contact when naming a recipient."
        }
        return record.copy(body = encodeBody(record.body, normalized))
    }

    fun encodeBody(narrativeText: String, plan: LegacyPlan): String {
        val normalized = plan.copy(
            recipientName = plan.recipientName.trim(),
            recipientContact = plan.recipientContact.trim(),
            relationship = plan.relationship.trim(),
            instructions = plan.instructions.trim()
        )
        require(normalized.recipientName.length <= 100) { "Recipient name must be 100 characters or fewer." }
        require(normalized.recipientContact.length <= 254) { "Recipient contact must be 254 characters or fewer." }
        require(normalized.relationship.length <= 80) { "Relationship must be 80 characters or fewer." }
        require(normalized.instructions.length <= 2000) { "Instructions must be 2,000 characters or fewer." }
        require(listOf(normalized.recipientName, normalized.recipientContact, normalized.relationship, normalized.instructions)
            .none { value -> value.any { it.isISOControl() && it != '\\n' && it != '\\t' } }) {
            "Legacy plan fields contain unsupported control characters."
        }
        require(normalized.recipientName.isEmpty() || normalized.recipientContact.isNotEmpty()) {
            "Add a recipient contact when naming a recipient."
        }
        val narrative = narrativeText.substringBefore(MARKER).trimEnd()
        val block = listOf(
            "name=${encode(normalized.recipientName)}",
            "contact=${encode(normalized.recipientContact)}",
            "relationship=${encode(normalized.relationship)}",
            "instructions=${encode(normalized.instructions)}",
            "consent=${normalized.recipientConsentRecorded}"
        ).joinToString("\n")
        return listOf(narrative, MARKER, block).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** This codec never authorizes release; it only records a user's consent checklist state. */
    fun canAutomaticallyRelease(@Suppress("UNUSED_PARAMETER") record: FeatureRecord): Boolean = false

    private fun encode(value: String): String = value
        .replace("%", "%25").replace("\n", "%0A").replace("\r", "%0D")

    private fun decode(value: String): String = buildString {
        var index = 0
        while (index < value.length) {
            if (value[index] == '%' && index + 2 < value.length) {
                val code = value.substring(index + 1, index + 3)
                val decoded = when (code) { "25" -> "%"; "0A" -> "\n"; "0D" -> "\r"; else -> null }
                if (decoded != null) { append(decoded); index += 3; continue }
            }
            append(value[index++])
        }
    }
}
