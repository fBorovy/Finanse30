package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.sortedByPolishName
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.SourceBalances
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** How long each point of a chart covers. Weeks run from Monday to Sunday. */
enum class ChartStep { DAY, WEEK, MONTH }

/**
 * [range] cut into steps: one per day, week or month that overlaps it, in order. The first and last
 * are cut to [range], so a week or month that has only begun ends on [range]'s last day.
 */
fun stepsOf(range: DateRange, step: ChartStep): List<DateRange> {
    val steps = mutableListOf<DateRange>()
    var start = range.from
    while (!start.isAfter(range.to)) {
        val end = minOf(endOfStep(start, step), range.to)
        steps += DateRange(start, end)
        start = end.plusDays(1)
    }
    return steps
}

private fun endOfStep(date: LocalDate, step: ChartStep): LocalDate = when (step) {
    ChartStep.DAY -> date
    ChartStep.WEEK -> date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    ChartStep.MONTH -> date.with(TemporalAdjusters.lastDayOfMonth())
}

/** What came in and went out in one step, in one currency. */
data class StepTotals(val range: DateRange, val incomeMinor: Long, val expenseMinor: Long)

/**
 * Incomes and expenses in [currencyCode] per step, counted as in the list's totals: less what
 * [refunds] say was paid back. Throws [ArithmeticException] if a sum overflows.
 */
fun incomeAndExpenses(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    steps: List<DateRange>,
): List<StepTotals> {
    val inCurrency = transactions.filter { it.currencyCode == currencyCode }
    return steps.map { range ->
        val inStep = inCurrency.filter { it.date in range }
        fun sumOf(type: TransactionType) =
            inStep.filter { it.type == type }.fold(0L) { sum, it -> Math.addExact(sum, refunds.countedAmount(it)) }
        StepTotals(range, incomeMinor = sumOf(TransactionType.INCOME), expenseMinor = sumOf(TransactionType.EXPENSE))
    }
}

/** What was spent in one category; [categoryId] and [name] are null for the categories put together as "other". */
data class CategorySpending(val categoryId: Long?, val name: String?, val amountMinor: Long)

/**
 * Expenses in [currencyCode] within [range] per category, largest first, counted less what was
 * paid back. Categories past the first [maxCategories] are added up into one last entry with a
 * null id. Categories that count nothing are left out. Throws [ArithmeticException] if a sum overflows.
 */
fun spendingByCategory(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
    maxCategories: Int = 8,
): List<CategorySpending> {
    require(maxCategories > 0)
    val byCategory = transactions
        .filter { it.type == TransactionType.EXPENSE && it.currencyCode == currencyCode && it.date in range }
        .groupBy { it.categoryId }
        .map { (id, items) ->
            CategorySpending(id, items.first().categoryName, items.fold(0L) { sum, it -> Math.addExact(sum, refunds.countedAmount(it)) })
        }
        .filter { it.amountMinor > 0 }
        .sortedByPolishName { checkNotNull(it.name) }
        .sortedByDescending { it.amountMinor }
    // A single category past the limit is shown under its own name rather than as "other".
    if (byCategory.size <= maxCategories + 1) return byCategory
    val rest = byCategory.drop(maxCategories).fold(0L) { sum, it -> Math.addExact(sum, it.amountMinor) }
    return byCategory.take(maxCategories) + CategorySpending(null, null, rest)
}

/**
 * The balance at the end of each step. [amountsMinor] is empty when no source has a balance in
 * the currency. [sourcesWithoutBalance] counts the sources left out because they have movements in
 * the currency but no balance entry, so their balance isn't known.
 */
data class BalanceSeries(val amountsMinor: List<Long>, val sourcesWithoutBalance: Int)

/**
 * The balances of [sourceIds] added up in [currencyCode] at the end of each of [steps]. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun balanceSeries(
    balances: SourceBalances,
    sourceIds: Collection<Long>,
    currencyCode: String,
    steps: List<DateRange>,
): BalanceSeries {
    val known = sourceIds.filter { balances.hasEntry(it, currencyCode) }
    val unknown = sourceIds.count { it !in known && balances.hasMovements(it, currencyCode) }
    val amounts = if (known.isEmpty()) {
        emptyList()
    } else {
        steps.map { step ->
            known.fold(0L) { sum, id -> Math.addExact(sum, checkNotNull(balances.balance(id, currencyCode, step.to))) }
        }
    }
    return BalanceSeries(amounts, unknown)
}

/**
 * The value of investment accounts and the net money put into them, at the end of each step. The
 * gap between the two is the gain. Both are empty when no account has a value in the currency.
 * [accountsWithoutValue] counts the accounts left out because they have money in the currency but
 * no balance entry.
 */
data class InvestmentSeries(
    val valuesMinor: List<Long>,
    val contributionsMinor: List<Long>,
    val accountsWithoutValue: Int,
)

/**
 * The investment accounts among [sources] (only [sourceId] when it isn't null) in [currencyCode] at
 * the end of each of [steps]. Net money is transfers received minus transfers sent by each account,
 * added up over the accounts that have a value, so the gap matches the sum of their gains. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun investmentSeries(
    sources: List<Source>,
    transfers: List<Transfer>,
    balances: SourceBalances,
    currencyCode: String,
    steps: List<DateRange>,
    sourceId: Long? = null,
): InvestmentSeries {
    val accounts = sources.filter { it.isInvestment && (sourceId == null || it.id == sourceId) }.map { it.id }
    val known = accounts.filter { balances.hasEntry(it, currencyCode) }.toSet()
    val unknown = accounts.count { it !in known && balances.hasMovements(it, currencyCode) }
    if (known.isEmpty()) return InvestmentSeries(emptyList(), emptyList(), unknown)

    // Each transfer once, as what it adds to the accounts with a value: received minus sent.
    val changes = transfers.mapNotNull { transfer ->
        var change = 0L
        if (transfer.toSourceId in known && transfer.receivedCurrencyCode == currencyCode) {
            change = Math.addExact(change, transfer.receivedAmountMinor)
        }
        if (transfer.fromSourceId in known && transfer.sentCurrencyCode == currencyCode) {
            change = Math.subtractExact(change, transfer.sentAmountMinor)
        }
        if (change == 0L) null else transfer.date to change
    }
    val balanceSeries = balanceSeries(balances, known, currencyCode, steps)
    val contributions = steps.map { step ->
        changes.filter { !it.first.isAfter(step.to) }.fold(0L) { sum, it -> Math.addExact(sum, it.second) }
    }
    return InvestmentSeries(balanceSeries.amountsMinor, contributions, unknown)
}
