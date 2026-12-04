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
        val fields = linkedMapOf<String, String>()
        block.lineSequence().forEach { line ->
            val split = line.indexOf('=')
            require(split > 0) { "Legacy plan archive contains a malformed field." }
            val key = line.substring(0, split)
            require(key in setOf("name", "contact", "relationship", "instructions", "consent")) {
                "Legacy plan archive contains an unsupported field."
            }
            require(!fields.containsKey(key)) { "Legacy plan archive contains a duplicate field." }
            fields[key] = decode(line.substring(split + 1))
        }
        val required = setOf("name", "contact", "relationship", "instructions", "consent")
        require(fields.keys == required) { "Legacy plan archive is incomplete." }
        val consent = fields.getValue("consent")
        require(consent == "true" || consent == "false") { "Legacy plan consent value is invalid." }
        val plan = LegacyPlan(
            recipientName = fields.getValue("name"),
            recipientContact = fields.getValue("contact"),
            relationship = fields.getValue("relationship"),
            instructions = fields.getValue("instructions"),
            recipientConsentRecorded = consent == "true"
        )
        validate(plan)
        return plan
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
            .none { value -> value.any { it.isISOControl() && it != '\n' && it != '\t' } }) {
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
            if (value[index] == '%') {
                require(index + 2 < value.length) { "Legacy plan archive contains an incomplete escape." }
                val code = value.substring(index + 1, index + 3)
                val decoded = when (code) {
                    "25" -> "%"
                    "0A" -> "\n"
                    "0D" -> "\r"
                    else -> throw IllegalArgumentException("Legacy plan archive contains an invalid escape.")
                }
                append(decoded)
                index += 3
            } else {
                append(value[index++])
            }
        }
    }

    private fun validate(plan: LegacyPlan) {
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
    }
}
