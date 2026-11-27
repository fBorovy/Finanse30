package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.sortedByPolishName
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.AccountBalances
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

/** What was spent, or came in, in one category. */
data class CategoryTotal(val categoryId: Long, val name: String, val amountMinor: Long)

/**
 * Expenses or incomes ([type]) in [currencyCode] within [range] per category, largest first and by
 * name when equal, counted as in the list's totals: an expense less what was paid back, an income
 * less what it paid back. Every category is listed, except those that count nothing. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun totalsByCategory(
    transactions: List<Transaction>,
    type: TransactionType,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
): List<CategoryTotal> =
    transactions
        .filter { it.type == type && it.currencyCode == currencyCode && it.date in range }
        .groupBy { it.categoryId }
        .map { (id, items) ->
            CategoryTotal(id, items.first().categoryName, items.fold(0L) { sum, it -> Math.addExact(sum, refunds.countedAmount(it)) })
        }
        .filter { it.amountMinor > 0 }
        .sortedByPolishName { it.name }
        .sortedByDescending { it.amountMinor }

/** The balance at the end of each step. [amountsMinor] is empty when no account has a balance in the currency. */
data class BalanceSeries(val amountsMinor: List<Long>)

/**
 * The balances of [accountIds] added up in [currencyCode] at the end of each of [steps]. An account
 * with entries or movements in the currency has a balance in it. Throws [ArithmeticException] if a
 * sum overflows.
 */
fun balanceSeries(
    balances: AccountBalances,
    accountIds: Collection<Long>,
    currencyCode: String,
    steps: List<DateRange>,
): BalanceSeries {
    val counted = accountIds.filter { balances.hasEntry(it, currencyCode) || balances.hasMovements(it, currencyCode) }
    val amounts = if (counted.isEmpty()) {
        emptyList()
    } else {
        steps.map { step ->
            counted.fold(0L) { sum, id -> Math.addExact(sum, balances.balance(id, currencyCode, step.to)) }
        }
    }
    return BalanceSeries(amounts)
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
 * The investment accounts among [accounts] (only [accountId] when it isn't null) in [currencyCode] at
 * the end of each of [steps]. Net money is transfers received minus transfers sent by each account,
 * added up over the accounts that have a value, so the gap matches the sum of their gains. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun investmentSeries(
    accounts: List<Account>,
    transfers: List<Transfer>,
    balances: AccountBalances,
    currencyCode: String,
    steps: List<DateRange>,
    accountId: Long? = null,
): InvestmentSeries {
    val accounts = accounts.filter { it.isInvestment && (accountId == null || it.id == accountId) }.map { it.id }
    val known = accounts.filter { balances.hasEntry(it, currencyCode) }.toSet()
    val unknown = accounts.count { it !in known && balances.hasMovements(it, currencyCode) }
    if (known.isEmpty()) return InvestmentSeries(emptyList(), emptyList(), unknown)

    // Each transfer once, as what it adds to the accounts with a value: received minus sent.
    val changes = transfers.mapNotNull { transfer ->
        var change = 0L
        if (transfer.toAccountId in known && transfer.receivedCurrencyCode == currencyCode) {
            change = Math.addExact(change, transfer.receivedAmountMinor)
        }
        if (transfer.fromAccountId in known && transfer.sentCurrencyCode == currencyCode) {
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
