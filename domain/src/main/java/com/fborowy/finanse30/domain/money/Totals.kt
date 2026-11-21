package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType

data class CurrencyAmount(val currencyCode: String, val amountMinor: Long)

/**
 * Sums per currency, because amounts aren't converted. Each list has the default currency first,
 * then the others by code, and contains only currencies that were used.
 */
data class TransactionTotals(
    val expenses: List<CurrencyAmount>,
    val incomes: List<CurrencyAmount>,
)

/** Throws [ArithmeticException] rather than returning a wrong total if a sum overflows. */
fun summarize(transactions: List<Transaction>): TransactionTotals = TransactionTotals(
    expenses = sumByCurrency(transactions.filter { it.type == TransactionType.EXPENSE }.map { it.amount() }),
    incomes = sumByCurrency(transactions.filter { it.type == TransactionType.INCOME }.map { it.amount() }),
)

private fun Transaction.amount() = CurrencyAmount(currencyCode, amountMinor)

/**
 * One sum per currency that appears in [amounts], even if it sums to zero, with the default
 * currency first and then the others by code. Throws [ArithmeticException] if a sum overflows.
 */
internal fun sumByCurrency(amounts: List<CurrencyAmount>): List<CurrencyAmount> =
    amounts
        .groupBy { it.currencyCode }
        .map { (code, items) ->
            CurrencyAmount(code, items.fold(0L) { sum, item -> Math.addExact(sum, item.amountMinor) })
        }
        .sortedWith(compareBy({ it.currencyCode != DEFAULT_CURRENCY_CODE }, { it.currencyCode }))
