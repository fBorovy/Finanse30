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

private fun List<RefundLink>.sumBy(key: (RefundLink) -> Long): Map<Long, Long> =
    groupBy(key).mapValues { (_, items) -> items.fold(0L) { sum, item -> Math.addExact(sum, item.amountMinor) } }
