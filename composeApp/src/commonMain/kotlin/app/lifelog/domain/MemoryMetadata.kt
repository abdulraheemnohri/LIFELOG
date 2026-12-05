package app.lifelog.domain

import kotlinx.datetime.LocalDate

/**
 * Structured, user-authored metadata for a memory.
 *
 * Values are encoded as reserved tags so older database schemas and encrypted
 * FeatureRecord persistence remain compatible. The repository must continue to
 * encrypt the complete record before it reaches platform storage.
 */
data class MemoryMetadata(
    val person: String? = null,
    val place: String? = null,
    val rememberedOn: String? = null,
    val collection: String? = null
)

object MemoryMetadataCodec {
    /** Distinct, stable collection names for the Memories workspace. */
    fun collectionNames(records: List<FeatureRecord>): List<String> = records.asSequence()
        .filter { it.feature == LifelogFeature.MEMORIES }
        .mapNotNull { read(it)?.collection?.trim()?.takeIf(String::isNotEmpty) }
        .distinctBy { it.lowercase() }
        .sortedBy { it.lowercase() }
        .toList()

    /** Collection filtering is case-insensitive; UNFILED selects memories without a collection. */
    fun belongsToCollection(record: FeatureRecord, selected: String): Boolean {
        if (record.feature != LifelogFeature.MEMORIES) return false
        val collection = read(record)?.collection?.trim().orEmpty()
        return when (selected) {
            "ALL" -> true
            "UNFILED" -> collection.isEmpty()
            else -> collection.equals(selected, ignoreCase = true)
        }
    }

    private val prefixes = listOf(
        "memory-person:",
        "memory-place:",
        "memory-date:",
        "memory-collection:"
    )

    fun read(record: FeatureRecord): MemoryMetadata? {
        if (record.feature != LifelogFeature.MEMORIES) return null
        return MemoryMetadata(
            person = value(record, "memory-person:"),
            place = value(record, "memory-place:"),
            rememberedOn = value(record, "memory-date:")?.let(::validDateOrNull),
            collection = value(record, "memory-collection:")
        )
    }

    fun update(record: FeatureRecord, metadata: MemoryMetadata): FeatureRecord {
        require(record.feature == LifelogFeature.MEMORIES) {
            "Memory metadata can only be attached to Memories records."
        }
        val person = normalize(metadata.person, 100, "Person")
        val place = normalize(metadata.place, 120, "Place")
        val collection = normalize(metadata.collection, 60, "Collection")
        val date = metadata.rememberedOn?.trim()?.takeIf { it.isNotEmpty() }?.let {
            runCatching { LocalDate.parse(it).toString() }.getOrElse {
                throw IllegalArgumentException("Remembered date must be a valid YYYY-MM-DD date.")
            }
        }
        val tags = record.tags.filterNot { tag -> prefixes.any(tag::startsWith) }.toMutableList()
        listOfNotNull(
            person?.let { "memory-person:$it" },
            place?.let { "memory-place:$it" },
            date?.let { "memory-date:$it" },
            collection?.let { "memory-collection:$it" }
        ).forEach { tags += it }
        require(tags.size <= 30) { "Memory metadata and custom tags must fit within 30 tags." }
        return record.copy(tags = tags)
    }

    private fun value(record: FeatureRecord, prefix: String): String? =
        record.tags.firstOrNull { it.startsWith(prefix) }
            ?.removePrefix(prefix)
            ?.takeIf { it.isNotBlank() }

    private fun normalize(value: String?, maxLength: Int, label: String): String? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.also {
            require(it.length <= maxLength) { "$label must be $maxLength characters or fewer." }
            require(it.none { char -> char.isISOControl() }) { "$label cannot contain control characters." }
        }

    private fun validDateOrNull(value: String): String? =
        runCatching { LocalDate.parse(value).toString() }.getOrNull()
}
