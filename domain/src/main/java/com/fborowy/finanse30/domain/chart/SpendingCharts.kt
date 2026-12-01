package com.fborowy.finanse30.domain.chart

import java.math.BigDecimal
import java.math.RoundingMode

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
