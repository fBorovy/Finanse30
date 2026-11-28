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

/**
 * Counts each transaction as [refunds] say: expenses less what was paid back, and incomes less what
 * they paid back. Throws [ArithmeticException] rather than returning a wrong total if a sum overflows.
 */
fun summarize(transactions: List<Transaction>, refunds: Refunds = Refunds.NONE): TransactionTotals {
    fun sumOf(type: TransactionType) = sumByCurrency(
        transactions.filter { it.type == type }.map { CurrencyAmount(it.currencyCode, refunds.countedAmount(it)) },
    )
    return TransactionTotals(expenses = sumOf(TransactionType.EXPENSE), incomes = sumOf(TransactionType.INCOME))
}

/**
 * A sum converted into one currency. [missingRateCount] entries couldn't be converted for lack of a
 * rate, so they're left out of it.
 */
data class ConvertedTotal(val amount: CurrencyAmount, val missingRateCount: Int)

data class ConvertedTotals(val expenses: ConvertedTotal, val incomes: ConvertedTotal)

/**
 * Like [summarize], but each transaction's counted amount is converted into [currencyCode] at the
 * rates for its own date. Throws [ArithmeticException] rather than returning a wrong total if a sum
 * overflows.
 */
fun summarizeIn(
    transactions: List<Transaction>,
    refunds: Refunds,
    rates: Rates,
    currencyCode: String,
): ConvertedTotals {
    fun totalOf(type: TransactionType): ConvertedTotal {
        val converted = transactions.filter { it.type == type }.map {
            rates.convert(CurrencyAmount(it.currencyCode, refunds.countedAmount(it)), it.date, currencyCode)
        }
        val sum = converted.filterNotNull().fold(0L) { total, amount -> Math.addExact(total, amount) }
        return ConvertedTotal(CurrencyAmount(currencyCode, sum), missingRateCount = converted.count { it == null })
    }
    return ConvertedTotals(expenses = totalOf(TransactionType.EXPENSE), incomes = totalOf(TransactionType.INCOME))
}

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
