package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.math.RoundingMode
import java.time.LocalDate

/**
 * How much of each expense was paid back, and how much of each income went to paying back, from
 * [links]. A payback in another currency than its expense lowers the expense by its amount converted
 * at [rates], and doesn't lower it until the rate is there. Throws [ArithmeticException] if a sum
 * overflows.
 */
class Refunds(links: List<RefundLink>, rates: Rates = Rates(emptyList())) {
    private val paidBack: Map<Long, Long> = links.sumBy({ it.expenseId }) { it.paidBackMinor(rates) ?: 0 }
    private val usedForRefunds: Map<Long, Long> = links.sumBy({ it.incomeId }) { it.amountMinor }

    /** How much of the expense with [expenseId] was paid back, in the expense's currency. */
    fun paidBackOf(expenseId: Long): Long = paidBack[expenseId] ?: 0

    /** How much of the income with [incomeId] pays back expenses, in the income's currency. */
    fun usedOf(incomeId: Long): Long = usedForRefunds[incomeId] ?: 0

    /**
     * What [transaction] counts in totals: an expense less what was paid back, and an income less
     * what it paid back. Each counts on its own date, so a payback in a later month lowers the
     * expense's month. Never below zero.
     */
    fun countedAmount(transaction: Transaction): Long {
        val linked = when (transaction.type) {
            TransactionType.EXPENSE -> paidBackOf(transaction.id)
            TransactionType.INCOME -> usedOf(transaction.id)
        }
        return (transaction.amountMinor - linked).coerceAtLeast(0)
    }

    companion object {
        val NONE = Refunds(emptyList())
    }
}

/** What this link pays back of its expense, in the expense's currency; null without a rate. */
private fun RefundLink.paidBackMinor(rates: Rates): Long? {
    val conversion = conversion ?: return amountMinor
    return rates.convert(
        CurrencyAmount(conversion.incomeCurrencyCode, amountMinor),
        conversion.incomeDate,
        conversion.expenseCurrencyCode,
    )
}

/**
 * About how much of an income dated [incomeDate] in [incomeCurrencyCode] pays back [leftMinor] of an
 * expense in [expenseCurrencyCode], to suggest when the expense is chosen. Rounded down, so paying
 * it back never comes to more than is left. Null without a rate.
 */
fun suggestedRefund(
    leftMinor: Long,
    expenseCurrencyCode: String,
    incomeCurrencyCode: String,
    incomeDate: LocalDate,
    rates: Rates,
): Long? = rates.convert(CurrencyAmount(expenseCurrencyCode, leftMinor), incomeDate, incomeCurrencyCode, RoundingMode.DOWN)

/** Why the amount typed for paying back one expense can't be saved. */
enum class RefundProblem {
    /** Not a positive amount. */
    INVALID_AMOUNT,

    /** The expense is in another currency than the income, and there's no rate yet to convert it. */
    NO_RATE,

    /** More than is left to pay back of the expense, after what other incomes paid back. */
    MORE_THAN_LEFT,
}

/** What's wrong with an income's paybacks: per expense, and whether together they exceed the income. */
data class RefundProblems(val byExpenseId: Map<Long, RefundProblem>, val moreThanIncome: Boolean) {
    val isEmpty: Boolean get() = byExpenseId.isEmpty() && !moreThanIncome

    companion object {
        val NONE = RefundProblems(emptyMap(), moreThanIncome = false)
    }
}

/** One expense an income pays back, with the amount typed for it; null when it can't be read. */
data class RefundDraft(val expense: Transaction, val amountMinor: Long?)

/**
 * Checks paying back [drafts] out of an income of [incomeAmountMinor] in [incomeCurrencyCode], dated
 * [incomeDate]. The amounts are in the income's currency, and an expense in another currency is
 * paid back what they come to at [rates]. [otherLinks] are the links of every other income, which
 * leave less of each expense to pay back. An unknown income amount or currency isn't checked, as
 * the form reports it on its own.
 */
fun checkRefunds(
    incomeAmountMinor: Long?,
    incomeCurrencyCode: String?,
    incomeDate: LocalDate,
    drafts: List<RefundDraft>,
    otherLinks: List<RefundLink>,
    rates: Rates,
): RefundProblems {
    val others = Refunds(otherLinks, rates)
    val byExpenseId = drafts.mapNotNull { (expense, amount) ->
        val problem = when {
            amount == null || amount <= 0 -> RefundProblem.INVALID_AMOUNT
            incomeCurrencyCode == null -> null
            else -> {
                val paidBack = rates.convert(CurrencyAmount(incomeCurrencyCode, amount), incomeDate, expense.currencyCode)
                when {
                    paidBack == null -> RefundProblem.NO_RATE
                    paidBack > expense.amountMinor - others.paidBackOf(expense.id) -> RefundProblem.MORE_THAN_LEFT
                    else -> null
                }
            }
        }
        problem?.let { expense.id to it }
    }.toMap()
    // Unreadable amounts are reported on their own rows, so they don't count towards the sum.
    val total = drafts.mapNotNull { it.amountMinor?.takeIf { amount -> amount > 0 } }
        .fold(0L) { sum, amount -> Math.addExact(sum, amount) }
    return RefundProblems(byExpenseId, moreThanIncome = incomeAmountMinor != null && total > incomeAmountMinor)
}

private fun List<RefundLink>.sumBy(key: (RefundLink) -> Long, amount: (RefundLink) -> Long): Map<Long, Long> =
    groupBy(key).mapValues { (_, items) -> items.fold(0L) { sum, item -> Math.addExact(sum, amount(item)) } }

/** Why the amount typed for one income covering an expense can't be saved. */
enum class CoverProblem {
    /** Not a positive amount. */
    INVALID_AMOUNT,

    /** The income is in another currency than the expense, and there's no rate yet to convert it. */
    NO_RATE,

    /** More than is left of the income, after what it covers of other expenses. */
    MORE_THAN_LEFT,
}

/** What's wrong with the incomes covering an expense: per income, and whether together they exceed it. */
data class CoverProblems(val byIncomeId: Map<Long, CoverProblem>, val moreThanExpense: Boolean) {
    val isEmpty: Boolean get() = byIncomeId.isEmpty() && !moreThanExpense

    companion object {
        val NONE = CoverProblems(emptyMap(), moreThanExpense = false)
    }
}

/** One income covering an expense, with the amount typed for it in the income's currency; null when it can't be read. */
data class CoverDraft(val income: Transaction, val amountMinor: Long?)

/**
 * Checks covering an expense of [expenseAmountMinor] in [expenseCurrencyCode] with [drafts], the
 * same links as an income's paybacks seen from the expense: each amount is in its income's
 * currency, and an income in another currency covers what it comes to at [rates] on its date.
 * [otherLinks] are the links of every other expense, which leave less of each income to cover with.
 * An unknown expense amount or currency isn't checked, as the form reports it on its own.
 */
fun checkCovers(
    expenseAmountMinor: Long?,
    expenseCurrencyCode: String?,
    drafts: List<CoverDraft>,
    otherLinks: List<RefundLink>,
    rates: Rates,
): CoverProblems {
    val others = Refunds(otherLinks, rates)
    var covered = 0L
    var isComplete = true
    val byIncomeId = drafts.mapNotNull { (income, amount) ->
        val problem = when {
            amount == null || amount <= 0 -> CoverProblem.INVALID_AMOUNT
            amount > income.amountMinor - others.usedOf(income.id) -> CoverProblem.MORE_THAN_LEFT
            expenseCurrencyCode == null -> null
            else -> {
                val inExpenseCurrency = rates.convert(CurrencyAmount(income.currencyCode, amount), income.date, expenseCurrencyCode)
                if (inExpenseCurrency == null) {
                    CoverProblem.NO_RATE
                } else {
                    covered = Math.addExact(covered, inExpenseCurrency)
                    null
                }
            }
        }
        if (problem != null) isComplete = false
        problem?.let { income.id to it }
    }.toMap()
    // Only amounts that could be converted count, so a wrong one isn't also reported as too much.
    val moreThanExpense = expenseAmountMinor != null && expenseCurrencyCode != null && isComplete && covered > expenseAmountMinor
    return CoverProblems(byIncomeId, moreThanExpense)
}
