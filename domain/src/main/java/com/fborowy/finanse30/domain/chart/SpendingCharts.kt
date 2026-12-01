package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.sortedByPolishName
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.Refunds
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What was left of the step's income once its expenses were paid: negative when more went out. */
val StepTotals.savedMinor: Long get() = Math.subtractExact(incomeMinor, expenseMinor)

/**
 * The share of the income in [totals] that wasn't spent, in whole percent rounded half up, such as
 * 18 for 18%. Negative when more was spent than came in. Null without any income, as there's no
 * share of nothing. Throws [ArithmeticException] if a sum overflows.
 */
fun savingsRate(totals: List<StepTotals>): Int? {
    val income = totals.fold(0L) { sum, it -> Math.addExact(sum, it.incomeMinor) }
    if (income <= 0) return null
    val saved = totals.fold(0L) { sum, it -> Math.addExact(sum, it.savedMinor) }
    return BigDecimal.valueOf(saved).multiply(BigDecimal(100))
        .divide(BigDecimal.valueOf(income), 0, RoundingMode.HALF_UP)
        .intValueExact()
}

/**
 * This month's spending added up day by day, next to what an average earlier month had spent by
 * the same day. [thisMonthMinor] has one value per day up to today. [usualMinor] has one per day
 * of this month, averaged over [monthsCompared] earlier months, and is empty when there are none.
 */
data class SpendingPace(val thisMonthMinor: List<Long>, val usualMinor: List<Long>, val monthsCompared: Int)

/**
 * The [SpendingPace] of the month of [today]: its expenses in [currencyCode], counted as in
 * [incomeAndExpenses], added up day by day to [today], and the same for each month from
 * [comparedFrom] to the one before, averaged. An earlier month shorter than this one keeps its
 * last total on the days it doesn't have. Averages are rounded half up. Without [comparedFrom], or
 * when it isn't before this month, nothing is compared. Throws [ArithmeticException] if a sum
 * overflows.
 */
fun spendingPace(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    today: LocalDate,
    comparedFrom: YearMonth?,
    rates: Rates? = null,
): SpendingPace {
    val expenses = transactions.filter { it.type == TransactionType.EXPENSE }
    /** The month's expenses added up to each of its days. */
    fun runningTotals(month: YearMonth): List<Long> {
        val daily = LongArray(month.lengthOfMonth())
        expenses.filter { YearMonth.from(it.date) == month }.forEach {
            val counted = countedIn(CurrencyAmount(it.currencyCode, refunds.countedAmount(it)), it.date, currencyCode, rates)
            if (counted != null) daily[it.date.dayOfMonth - 1] = Math.addExact(daily[it.date.dayOfMonth - 1], counted)
        }
        return daily.toList().runningReduce { sum, it -> Math.addExact(sum, it) }
    }

    val thisMonth = YearMonth.from(today)
    val compared = generateSequence(comparedFrom) { it.plusMonths(1) }.takeWhile { it < thisMonth }.toList()
    val earlier = compared.map(::runningTotals)
    val usual = if (earlier.isEmpty()) {
        emptyList()
    } else {
        (0 until thisMonth.lengthOfMonth()).map { day ->
            val sum = earlier.fold(0L) { total, month -> Math.addExact(total, month[minOf(day, month.lastIndex)]) }
            Math.floorDiv(Math.addExact(sum, earlier.size / 2L), earlier.size.toLong())
        }
    }
    return SpendingPace(runningTotals(thisMonth).take(today.dayOfMonth), usual, compared.size)
}

/**
 * The stretch of time of the same length just before [range]: as many whole months earlier when
 * [range] starts on the 1st, so "the last 6 months to the 1st" compares with the 6 months before,
 * to the same day; otherwise as many days earlier.
 */
fun previousRange(range: DateRange): DateRange =
    if (range.from.dayOfMonth == 1) {
        val months = ChronoUnit.MONTHS.between(YearMonth.from(range.from), YearMonth.from(range.to)) + 1
        DateRange(range.from.minusMonths(months), range.to.minusMonths(months))
    } else {
        val days = ChronoUnit.DAYS.between(range.from, range.to) + 1
        DateRange(range.from.minusDays(days), range.from.minusDays(1))
    }

/** What a category counted in a period and in the one before it. */
data class CategoryChange(val categoryId: Long, val name: String, val nowMinor: Long, val beforeMinor: Long) {
    val changeMinor: Long get() = Math.subtractExact(nowMinor, beforeMinor)
}

/**
 * Each category's expenses or incomes ([type]) within [range] next to those in [previousRange],
 * counted as in [totalsByCategory]. Categories that counted the same in both are left out. The
 * largest change comes first, either way, and by name when equal. Throws [ArithmeticException] if
 * a sum overflows.
 */
fun categoryChanges(
    transactions: List<Transaction>,
    type: TransactionType,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
    rates: Rates? = null,
): List<CategoryChange> {
    val now = totalsByCategory(transactions, type, refunds, currencyCode, range, rates).associateBy { it.categoryId }
    val before = totalsByCategory(transactions, type, refunds, currencyCode, previousRange(range), rates).associateBy { it.categoryId }
    return (now.keys + before.keys)
        .map { id ->
            val name = (now[id] ?: before.getValue(id)).name
            CategoryChange(id, name, now[id]?.amountMinor ?: 0, before[id]?.amountMinor ?: 0)
        }
        .filter { it.changeMinor != 0L }
        .sortedByPolishName { it.name }
        .sortedByDescending { abs(it.changeMinor) }
}

/** An expense with what it counts in the chart's currency. */
data class LargeExpense(val transaction: Transaction, val amountMinor: Long)

/**
 * The [count] expenses within [range] that count most in [currencyCode], counted as in
 * [incomeAndExpenses]: less what was paid back, and with [rates], converted at their own date's
 * rate. Those counting nothing are left out. Equal ones come newest first.
 */
fun largestExpenses(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
    rates: Rates? = null,
    count: Int = 10,
): List<LargeExpense> =
    transactions
        .filter { it.type == TransactionType.EXPENSE && it.date in range }
        .mapNotNull { transaction ->
            val amount = CurrencyAmount(transaction.currencyCode, refunds.countedAmount(transaction))
            countedIn(amount, transaction.date, currencyCode, rates)?.takeIf { it > 0 }?.let { LargeExpense(transaction, it) }
        }
        .sortedWith(compareByDescending<LargeExpense> { it.amountMinor }.thenByDescending { it.transaction.date }.thenByDescending { it.transaction.id })
        .take(count)

/** What a group of transactions came to: its expenses less its incomes, and how many it has. */
data class GroupTotal(val groupId: Long, val name: String, val spentMinor: Long, val transactionCount: Int)

/**
 * Each group with a transaction within [range], with what all of its transactions came to in
 * [currencyCode], counted as in [incomeAndExpenses]: expenses less incomes, so a trip's refunds
 * lower its cost. A group counts whole, even when it began before [range] or ends after it. Most
 * spent first, and by name when equal. Throws [ArithmeticException] if a sum overflows.
 */
fun groupTotals(
    transactions: List<Transaction>,
    refunds: Refunds,
    currencyCode: String,
    range: DateRange,
    rates: Rates? = null,
): List<GroupTotal> {
    val shown = transactions.filter { it.groupId != null && it.date in range }.mapNotNull { it.groupId }.toSet()
    return transactions
        .filter { it.groupId in shown }
        .groupBy { checkNotNull(it.groupId) }
        .map { (id, items) ->
            val spent = items.fold(0L) { sum, it ->
                val counted = countedIn(CurrencyAmount(it.currencyCode, refunds.countedAmount(it)), it.date, currencyCode, rates)
                when {
                    counted == null -> sum
                    it.type == TransactionType.EXPENSE -> Math.addExact(sum, counted)
                    else -> Math.subtractExact(sum, counted)
                }
            }
            GroupTotal(id, items.first().groupName.orEmpty(), spent, items.size)
        }
        .sortedByPolishName { it.name }
        .sortedByDescending { it.spentMinor }
}
