package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.sortedByPolishName
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.AccountBalances
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** How long each point of a chart covers. Weeks run from Monday to Sunday. */
enum class ChartStep { DAY, WEEK, MONTH }

/** How far back the charts reach, or [CUSTOM] for days the user picks. */
enum class ChartPeriod { SIX_MONTHS, TWELVE_MONTHS, ALL, CUSTOM }

/**
 * The period and step last chosen on the Charts tab, which it opens with. A custom range is picked for
 * one look, so [period] is never [ChartPeriod.CUSTOM]. [largestCount] and [groupsCount] are how many
 * of the biggest expenses and of the groups are listed, each one of [CHART_LIST_COUNTS].
 */
data class ChartView(
    val period: ChartPeriod,
    val step: ChartStep,
    val largestCount: Int = DEFAULT_CHART_LIST_COUNT,
    val groupsCount: Int = DEFAULT_CHART_LIST_COUNT,
)

/** How many rows the lists on the Charts tab can show. */
val CHART_LIST_COUNTS = listOf(5, 10, 20, 50)

/** How many rows a list on the Charts tab shows until the user picks another count. */
const val DEFAULT_CHART_LIST_COUNT = 10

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

/**
 * What [amount], dated [date], counts in a chart in [currencyCode]: itself when in that currency, or
 * converted at [rates] when they're given. Null when it isn't counted: in another currency without
 * [rates], or without a rate yet.
 */
internal fun countedIn(amount: CurrencyAmount, date: LocalDate, currencyCode: String, rates: Rates?): Long? =
    if (amount.currencyCode == currencyCode) amount.amountMinor else rates?.convert(amount, date, currencyCode)

/** What came in and went out in one step, in one currency. */
data class StepTotals(val range: DateRange, val incomeMinor: Long, val expenseMinor: Long)

/**
 * Incomes and expenses in [currencyCode] per step, counted as in the list's totals: less what
 * [refunds] say was paid back. With [rates], those in other currencies count too, each converted at
 * its own date's rate; without, they're left out. Throws [ArithmeticException] if a sum overflows.
 */
fun incomeAndExpenses(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    steps: List<DateRange>,
    rates: Rates? = null,
): List<StepTotals> = steps.map { range ->
    val inStep = transactions.filter { it.date in range }
    fun sumOf(type: TransactionType) = inStep.filter { it.type == type }.fold(0L) { sum, it ->
        val counted = countedIn(CurrencyAmount(it.currencyCode, refunds.countedAmount(it)), it.date, currencyCode, rates)
        if (counted == null) sum else Math.addExact(sum, counted)
    }
    StepTotals(range, incomeMinor = sumOf(TransactionType.INCOME), expenseMinor = sumOf(TransactionType.EXPENSE))
}

/** What was spent, or came in, in one category. */
data class CategoryTotal(val categoryId: Long, val name: String, val amountMinor: Long)

/**
 * Expenses or incomes ([type]) in [currencyCode] within [range] per category, largest first and by
 * name when equal, counted as in the list's totals: an expense less what was paid back, an income
 * less what it paid back. With [rates], those in other currencies count too, as in
 * [incomeAndExpenses]. Every category is listed, except those that count nothing. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun totalsByCategory(
    transactions: List<Transaction>,
    type: TransactionType,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
    rates: Rates? = null,
): List<CategoryTotal> =
    transactions
        .filter { it.type == type && it.date in range }
        .mapNotNull { transaction ->
            val amount = CurrencyAmount(transaction.currencyCode, refunds.countedAmount(transaction))
            countedIn(amount, transaction.date, currencyCode, rates)?.let { transaction to it }
        }
        .groupBy { (transaction, _) -> transaction.categoryId }
        .map { (id, items) ->
            CategoryTotal(id, items.first().first.categoryName, items.fold(0L) { sum, (_, amount) -> Math.addExact(sum, amount) })
        }
        .filter { it.amountMinor > 0 }
        .sortedByPolishName { it.name }
        .sortedByDescending { it.amountMinor }

/** The balance at the end of each step. [amountsMinor] is empty when no account has a balance in the currency. */
data class BalanceSeries(val amountsMinor: List<Long>)

/**
 * The balances of [accountIds] added up in [currencyCode] at the end of each of [steps]. An account
 * with entries or movements in the currency has a balance in it. With [rates], its balances in other
 * currencies count too, converted at the rate that held at each step's end. Throws
 * [ArithmeticException] if a sum overflows.
 */
fun balanceSeries(
    balances: AccountBalances,
    accountIds: Collection<Long>,
    currencyCode: String,
    steps: List<DateRange>,
    rates: Rates? = null,
): BalanceSeries {
    // Each account with the currencies it has a balance in that the chart counts.
    val counted = accountIds.associateWith { id ->
        val codes = if (rates == null) listOf(currencyCode) else balances.balances(id, LocalDate.MAX).map { it.currencyCode }
        codes.filter { balances.hasEntry(id, it) || balances.hasMovements(id, it) }
    }.filterValues { it.isNotEmpty() }
    if (counted.isEmpty()) return BalanceSeries(emptyList())
    return BalanceSeries(
        steps.map { step ->
            counted.entries.fold(0L) { sum, (id, codes) ->
                codes.fold(sum) { total, code ->
                    // A step's end counts at the table before the next day, the one that held then.
                    val balance = CurrencyAmount(code, balances.balance(id, code, step.to))
                    val amount = countedIn(balance, step.to.plusDays(1), currencyCode, rates)
                    if (amount == null) total else Math.addExact(total, amount)
                }
            }
        },
    )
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
 * added up over the accounts that have a value, so the gap matches the sum of their gains.
 *
 * With [rates], every currency counts: an account with a balance entry in any currency has a value,
 * its values are converted at each step's rate and each transfer at its own date's, so the gap
 * includes what the rates did. Throws [ArithmeticException] if a sum overflows.
 */
fun investmentSeries(
    accounts: List<Account>,
    transfers: List<Transfer>,
    balances: AccountBalances,
    currencyCode: String,
    steps: List<DateRange>,
    accountId: Long? = null,
    rates: Rates? = null,
): InvestmentSeries {
    val accounts = accounts.filter { it.isInvestment && (accountId == null || it.id == accountId) }.map { it.id }
    fun hasValue(id: Long) = if (rates == null) balances.hasEntry(id, currencyCode) else balances.latestEntryDate(id) != null
    fun hasMoney(id: Long) = if (rates == null) {
        balances.hasMovements(id, currencyCode)
    } else {
        balances.balances(id, LocalDate.MAX).any { balances.hasMovements(id, it.currencyCode) }
    }
    val known = accounts.filter(::hasValue).toSet()
    val unknown = accounts.count { it !in known && hasMoney(it) }
    if (known.isEmpty()) return InvestmentSeries(emptyList(), emptyList(), unknown)

    // Each transfer once, as what it adds to the accounts with a value: received minus sent.
    val changes = transfers.mapNotNull { transfer ->
        var change = 0L
        if (transfer.toAccountId in known) {
            val received = CurrencyAmount(transfer.receivedCurrencyCode, transfer.receivedAmountMinor)
            countedIn(received, transfer.date, currencyCode, rates)?.let { change = Math.addExact(change, it) }
        }
        if (transfer.fromAccountId in known) {
            val sent = CurrencyAmount(transfer.sentCurrencyCode, transfer.sentAmountMinor)
            countedIn(sent, transfer.date, currencyCode, rates)?.let { change = Math.subtractExact(change, it) }
        }
        if (change == 0L) null else transfer.date to change
    }
    val balanceSeries = balanceSeries(balances, known, currencyCode, steps, rates)
    val contributions = steps.map { step ->
        changes.filter { !it.first.isAfter(step.to) }.fold(0L) { sum, it -> Math.addExact(sum, it.second) }
    }
    return InvestmentSeries(balanceSeries.amountsMinor, contributions, unknown)
}
