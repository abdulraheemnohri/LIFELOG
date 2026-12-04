package app.lifelog.domain

/**
 * Deterministic helpers for task tracking and personal finance.
 * Monetary values are parsed into minor units to avoid floating-point rounding.
 */
enum class MoneyDirection { INCOME, EXPENSE, BUDGET }

data class MoneyTransaction(
    val amountMinor: Long,
    val currency: String,
    val direction: MoneyDirection,
    val category: String
)

data class MoneySummary(
    val incomeMinor: Long,
    val expenseMinor: Long,
    val balanceMinor: Long,
    val currency: String,
    val transactionCount: Int,
    val month: String? = null,
    val monthlyBudgetMinor: Long = 0L,
    val monthExpensesMinor: Long = 0L,
    val budgetRemainingMinor: Long = 0L
)

data class TaskProgressSummary(
    val total: Int,
    val completed: Int,
    val active: Int,
    val overdue: Int,
    val completionPercent: Int
)

/** Parses a positive decimal amount such as 1250, 1250.50 or 0.99. */
fun parseMoneyMinorUnits(value: String): Long {
    val normalized = value.trim().replace(",", "")
    require(normalized.matches(Regex("^\\d{1,12}(?:\\.\\d{1,2})?$"))) {
        "Enter a positive amount with up to two decimal places."
    }
    val parts = normalized.split('.')
    val whole = parts[0].toLongOrNull() ?: throw IllegalArgumentException("Amount is too large.")
    val fraction = parts.getOrNull(1)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
    require(whole <= (Long.MAX_VALUE - fraction) / 100L) { "Amount is too large." }
    return (whole * 100L + fraction).also {
        require(it > 0L) { "Amount must be greater than zero." }
    }
}

fun formatMoneyMinorUnits(amountMinor: Long): String {
    val absolute = kotlin.math.abs(amountMinor)
    val prefix = if (amountMinor < 0) "-" else ""
    return "$prefix${absolute / 100}.${(absolute % 100).toString().padStart(2, '0')}"
}

fun encodeMoneyMetadata(
    amount: String,
    currency: String,
    direction: MoneyDirection,
    category: String
): List<String> {
    val minor = parseMoneyMinorUnits(amount)
    val code = currency.trim().uppercase()
    require(code.matches(Regex("^[A-Z]{3}$"))) { "Currency must be a three-letter code, such as PKR or USD." }
    val safeCategory = category.trim().replace('|', ' ').take(40)
    require(safeCategory.isNotBlank()) { "Choose a transaction category." }
    return listOf(
        "money-amount-minor:$minor",
        "money-currency:$code",
        "money-direction:${direction.name}",
        "money-category:$safeCategory"
    )
}

fun decodeMoneyTransaction(record: FeatureRecord): MoneyTransaction? {
    if (record.feature != LifelogFeature.FINANCES) return null
    val amount = record.tags.firstOrNull { it.startsWith("money-amount-minor:") }
        ?.removePrefix("money-amount-minor:")?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    val currency = record.tags.firstOrNull { it.startsWith("money-currency:") }
        ?.removePrefix("money-currency:")?.takeIf { it.matches(Regex("^[A-Z]{3}$")) } ?: return null
    val direction = record.tags.firstOrNull { it.startsWith("money-direction:") }
        ?.removePrefix("money-direction:")?.let { runCatching { MoneyDirection.valueOf(it) }.getOrNull() } ?: return null
    val category = record.tags.firstOrNull { it.startsWith("money-category:") }
        ?.removePrefix("money-category:")?.takeIf { it.isNotBlank() } ?: "Other"
    return MoneyTransaction(amount, currency, direction, category)
}

/** Summarizes only the requested currency; unlike-currency amounts are never added together. */
fun summarizeMoney(records: List<FeatureRecord>, currency: String, month: String? = null): MoneySummary {
    val code = currency.trim().uppercase()
    require(code.matches(Regex("^[A-Z]{3}$"))) { "Currency must be a three-letter code." }
    val transactions = records.mapNotNull(::decodeMoneyTransaction).filter { it.currency == code }
    val income = transactions.filter { it.direction == MoneyDirection.INCOME }.sumOf { it.amountMinor }
    val expense = transactions.filter { it.direction == MoneyDirection.EXPENSE }.sumOf { it.amountMinor }
    val monthKey = month?.takeIf { it.matches(Regex("^\\d{4}-\\d{2}$")) && it.substring(5, 7).toInt() in 1..12 }
    val monthBudget = if (monthKey == null) 0L else records
        .filter { it.feature == LifelogFeature.FINANCES && it.targetDate?.take(7) == monthKey }
        .mapNotNull(::decodeMoneyTransaction)
        .filter { it.currency == code && it.direction == MoneyDirection.BUDGET }
        .sumOf { it.amountMinor }
    val monthExpense = if (monthKey == null) 0L else records.filter { it.feature == LifelogFeature.FINANCES }
        .filter { decodeMoneyTransaction(it)?.let { tx -> tx.currency == code && tx.direction == MoneyDirection.EXPENSE } == true }
        .filter { (it.targetDate?.take(7) ?: it.createdAt.toString().take(7)) == monthKey }
        .sumOf { decodeMoneyTransaction(it)?.amountMinor ?: 0L }
    val count = transactions.count { it.direction != MoneyDirection.BUDGET }
    return MoneySummary(income, expense, income - expense, code, count, monthKey, monthBudget, monthExpense, monthBudget - monthExpense)
}

fun taskProgressSummary(records: List<FeatureRecord>, today: String): TaskProgressSummary {
    val tasks = records.filter { it.feature == LifelogFeature.TASKS }
    val completed = tasks.count { it.status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE") }
    val overdue = tasks.count {
        it.status.uppercase() !in setOf("DONE", "COMPLETED", "COMPLETE") &&
            it.targetDate?.let { date -> date < today } == true
    }
    return TaskProgressSummary(
        total = tasks.size,
        completed = completed,
        active = tasks.size - completed,
        overdue = overdue,
        completionPercent = if (tasks.isEmpty()) 0 else completed * 100 / tasks.size
    )
}

/** Task completion is explicitly represented by the status field, never inferred from a note. */
fun taskProgressPercent(record: FeatureRecord): Int {
    if (record.feature != LifelogFeature.TASKS) return 0
    if (record.status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE")) return 100
    return record.tags.firstOrNull { it.startsWith("task-progress:") }
        ?.removePrefix("task-progress:")?.toIntOrNull()?.coerceIn(0, 99) ?: 0
}

fun withTaskProgress(record: FeatureRecord, percent: Int): FeatureRecord {
    require(record.feature == LifelogFeature.TASKS) { "Progress belongs to task records." }
    require(percent in 0..100) { "Progress must be between 0 and 100." }
    val tags = record.tags.filterNot { it.startsWith("task-progress:") }.toMutableList()
    if (percent > 0 && percent < 100) tags += "task-progress:$percent"
    return record.copy(
        status = if (percent == 100) "DONE" else if (record.status.uppercase() in setOf("DONE", "COMPLETED", "COMPLETE")) "OPEN" else record.status,
        tags = tags
    )
}
