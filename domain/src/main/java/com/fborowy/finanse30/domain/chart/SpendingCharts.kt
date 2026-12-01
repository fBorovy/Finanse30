package com.fborowy.finanse30.domain.chart

import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Rates
import com.fborowy.finanse30.domain.money.Refunds
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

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
