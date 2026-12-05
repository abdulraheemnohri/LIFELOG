package app.lifelog.domain

/**
 * Supported app-level text scale values. Android system font scaling remains independent.
 */
object AccessibilityTextScale {
    val supportedPercentages: List<Int> = listOf(85, 100, 115, 130)
    const val DEFAULT_PERCENT: Int = 100

    fun normalize(value: Int?): Int =
        value?.takeIf { it in supportedPercentages } ?: DEFAULT_PERCENT

    fun factor(value: Int?): Float = normalize(value) / 100f
}
