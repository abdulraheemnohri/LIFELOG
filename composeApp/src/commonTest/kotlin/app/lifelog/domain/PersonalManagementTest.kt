package app.lifelog.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlinx.datetime.Clock

class PersonalManagementTest {
    private fun record(
        id: String,
        feature: LifelogFeature,
        status: String = "OPEN",
        targetDate: String? = null,
        tags: List<String> = emptyList()
    ) = FeatureRecord(id, feature, id, createdAt = Clock.System.now(), targetDate = targetDate, status = status, tags = tags)

    @Test fun moneyAmountsUseExactMinorUnits() {
        assertEquals(125050L, parseMoneyMinorUnits("1,250.50"))
        assertEquals("0.09", formatMoneyMinorUnits(parseMoneyMinorUnits("0.09")))
        assertFailsWith<IllegalArgumentException> { parseMoneyMinorUnits("-5") }
        assertFailsWith<IllegalArgumentException> { parseMoneyMinorUnits("10.999") }
    }

    @Test fun incomeAndExpenseSummariesDoNotMixCurrencies() {
        val income = record("salary", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("100000", "PKR", MoneyDirection.INCOME, "Salary"))
        val expense = record("rent", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("25000.50", "PKR", MoneyDirection.EXPENSE, "Rent"))
        val dollars = record("usd", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("100", "USD", MoneyDirection.INCOME, "Other"))
        val summary = summarizeMoney(listOf(income, expense, dollars), "PKR")
        assertEquals(10_000_000L, summary.incomeMinor)
        assertEquals(2_500_050L, summary.expenseMinor)
        assertEquals(7_499_950L, summary.balanceMinor)
        assertEquals(2, summary.transactionCount)
        assertEquals(10_000L, summarizeMoney(listOf(dollars), "USD").incomeMinor)
    }

    @Test fun transactionMetadataRoundTrips() {
        val record = record("groceries", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("850.25", "PKR", MoneyDirection.EXPENSE, "Groceries"))
        val transaction = assertNotNull(decodeMoneyTransaction(record))
        assertEquals(85_025L, transaction.amountMinor)
        assertEquals(MoneyDirection.EXPENSE, transaction.direction)
        assertEquals("Groceries", transaction.category)
    }

    @Test fun monthlyBudgetComparesRecordedExpensesInTheSameMonth() {
        val budget = record("budget", LifelogFeature.FINANCES, targetDate = "2026-12-01", tags = encodeMoneyMetadata("50000", "PKR", MoneyDirection.BUDGET, "Overall"))
        val decemberExpense = record("dec-expense", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("12000", "PKR", MoneyDirection.EXPENSE, "Bills"))
        val novemberExpense = record("nov-expense", LifelogFeature.FINANCES, tags = encodeMoneyMetadata("9000", "PKR", MoneyDirection.EXPENSE, "Food")).copy(createdAt = kotlinx.datetime.Instant.parse("2026-11-15T12:00:00Z"))
        val summary = summarizeMoney(listOf(budget, decemberExpense, novemberExpense), "PKR", "2026-12")
        assertEquals(5_000_000L, summary.monthlyBudgetMinor)
        assertEquals(1_200_000L, summary.monthExpensesMinor)
        assertEquals(3_800_000L, summary.budgetRemainingMinor)
        assertEquals(2, summary.transactionCount)
    }

    @Test fun taskProgressAndOverdueSummaryAreDeterministic() {
        val done = record("done", LifelogFeature.TASKS, status = "DONE")
        val active = record("active", LifelogFeature.TASKS, targetDate = "2026-12-03", tags = listOf("task-progress:40"))
        val later = record("later", LifelogFeature.TASKS, targetDate = "2026-12-10")
        val summary = taskProgressSummary(listOf(done, active, later), "2026-12-04")
        assertEquals(3, summary.total)
        assertEquals(1, summary.completed)
        assertEquals(2, summary.active)
        assertEquals(1, summary.overdue)
        assertEquals(33, summary.completionPercent)
        assertEquals(40, taskProgressPercent(active))
        assertEquals(100, taskProgressPercent(done))
    }

    @Test fun taskProgressCompletionUpdatesStatusAndMetadata() {
        val task = record("draft", LifelogFeature.TASKS, tags = listOf("important", "task-progress:20"))
        val completed = withTaskProgress(task, 100)
        assertEquals("DONE", completed.status)
        assertEquals(100, taskProgressPercent(completed))
        assertEquals(listOf("important"), completed.tags)
    }
}
