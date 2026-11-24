package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType

/**
 * How much of each expense was paid back, and how much of each income went to paying back, from
 * [links]. Throws [ArithmeticException] if a sum overflows.
 */
class Refunds(links: List<RefundLink>) {
    private val paidBack: Map<Long, Long> = links.sumBy { it.expenseId }
    private val usedForRefunds: Map<Long, Long> = links.sumBy { it.incomeId }

    /** How much of the expense with [expenseId] was paid back. */
    fun paidBackOf(expenseId: Long): Long = paidBack[expenseId] ?: 0

    /** How much of the income with [incomeId] pays back expenses. */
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

/** Why the amount typed for paying back one expense can't be saved. */
enum class RefundProblem {
    /** Not a positive amount. */
    INVALID_AMOUNT,

    /** The expense is in another currency than the income, and amounts aren't converted. */
    OTHER_CURRENCY,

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
 * Checks paying back [drafts] out of an income of [incomeAmountMinor] in [incomeCurrencyCode].
 * [otherLinks] are the links of every other income, which leave less of each expense to pay back.
 * An unknown income amount isn't compared with the drafts, as the form reports it on its own.
 */
fun checkRefunds(
    incomeAmountMinor: Long?,
    incomeCurrencyCode: String?,
    drafts: List<RefundDraft>,
    otherLinks: List<RefundLink>,
): RefundProblems {
    val others = Refunds(otherLinks)
    val byExpenseId = drafts.mapNotNull { (expense, amount) ->
        val problem = when {
            amount == null || amount <= 0 -> RefundProblem.INVALID_AMOUNT
            expense.currencyCode != incomeCurrencyCode -> RefundProblem.OTHER_CURRENCY
            amount > expense.amountMinor - others.paidBackOf(expense.id) -> RefundProblem.MORE_THAN_LEFT
            else -> null
        }
        problem?.let { expense.id to it }
    }.toMap()
    // Unreadable amounts are reported on their own rows, so they don't count towards the sum.
    val total = drafts.mapNotNull { it.amountMinor?.takeIf { amount -> amount > 0 } }
        .fold(0L) { sum, amount -> Math.addExact(sum, amount) }
    return RefundProblems(byExpenseId, moreThanIncome = incomeAmountMinor != null && total > incomeAmountMinor)
}

private fun List<RefundLink>.sumBy(key: (RefundLink) -> Long): Map<Long, Long> =
    groupBy(key).mapValues { (_, items) -> items.fold(0L) { sum, item -> Math.addExact(sum, item.amountMinor) } }
