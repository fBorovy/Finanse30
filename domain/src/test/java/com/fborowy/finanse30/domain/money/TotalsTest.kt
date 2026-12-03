package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TotalsTest {

    @Test
    fun `no transactions give empty totals`() {
        assertEquals(TransactionTotals(emptyList(), emptyList()), summarize(emptyList()))
    }

    @Test
    fun `expenses and incomes are summed separately`() {
        val totals = summarize(
            listOf(
                transaction(TransactionType.EXPENSE, 1250),
                transaction(TransactionType.EXPENSE, 750),
                transaction(TransactionType.INCOME, 500000),
            ),
        )

        assertEquals(listOf(CurrencyAmount("PLN", 2000)), totals.expenses)
        assertEquals(listOf(CurrencyAmount("PLN", 500000)), totals.incomes)
    }

    @Test
    fun `each currency has its own total with PLN first and then by code`() {
        val totals = summarize(
            listOf(
                transaction(TransactionType.EXPENSE, 100, "USD"),
                transaction(TransactionType.EXPENSE, 200, "EUR"),
                transaction(TransactionType.EXPENSE, 300, "PLN"),
                transaction(TransactionType.EXPENSE, 400, "EUR"),
            ),
        )

        assertEquals(
            listOf(CurrencyAmount("PLN", 300), CurrencyAmount("EUR", 600), CurrencyAmount("USD", 100)),
            totals.expenses,
        )
        assertEquals(emptyList<CurrencyAmount>(), totals.incomes)
    }

    @Test
    fun `an overflowing total fails instead of wrapping around`() {
        val transactions = listOf(
            transaction(TransactionType.EXPENSE, Long.MAX_VALUE),
            transaction(TransactionType.EXPENSE, 1),
        )

        assertThrows(ArithmeticException::class.java) { summarize(transactions) }
    }

    // A rate from the day before the transactions' date, so they use it.
    private val rates = Rates(listOf(ExchangeRate("EUR", LocalDate.of(2026, 11, 4), BigDecimal("4.25"))))

    @Test
    fun `converted totals add every currency in the chosen one`() {
        val totals = summarizeIn(
            listOf(
                transaction(TransactionType.EXPENSE, 1000),
                transaction(TransactionType.EXPENSE, 2000, "EUR"),
                transaction(TransactionType.INCOME, 500000),
            ),
            Refunds.NONE,
            rates,
            "PLN",
        )

        // 20 EUR at 4.25 is PLN 85, plus PLN 10.
        assertEquals(ConvertedTotal(CurrencyAmount("PLN", 9500), missingRateCount = 0), totals.expenses)
        assertEquals(ConvertedTotal(CurrencyAmount("PLN", 500000), missingRateCount = 0), totals.incomes)
    }

    @Test
    fun `an entry without a rate is left out and counted`() {
        val totals = summarizeIn(
            listOf(transaction(TransactionType.EXPENSE, 1000), transaction(TransactionType.EXPENSE, 500, "GBP")),
            Refunds.NONE,
            rates,
            "PLN",
        )

        assertEquals(ConvertedTotal(CurrencyAmount("PLN", 1000), missingRateCount = 1), totals.expenses)
        assertEquals(ConvertedTotal(CurrencyAmount("PLN", 0), missingRateCount = 0), totals.incomes)
    }

    @Test
    fun `converted totals count what was paid back, in the chosen currency`() {
        val expense = transaction(TransactionType.EXPENSE, 2000, "EUR").copy(id = 1)
        val income = transaction(TransactionType.INCOME, 3000, "EUR").copy(id = 2)
        // 15 EUR of the income pays back the expense.
        val refunds = Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 1500)))

        val totals = summarizeIn(listOf(expense, income), refunds, rates, "EUR")

        assertEquals(CurrencyAmount("EUR", 500), totals.expenses.amount)
        assertEquals(CurrencyAmount("EUR", 1500), totals.incomes.amount)
    }

    private fun transaction(type: TransactionType, amountMinor: Long, currencyCode: String = "PLN") =
        Transaction(
            id = 0,
            title = "T",
            type = type,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            date = LocalDate.of(2026, 11, 5),
            accountId = 1,
            accountName = "Gotówka",
            categoryId = 1,
            categoryName = "Rozrywka",
            groupId = null,
            groupName = null,
        )
}
