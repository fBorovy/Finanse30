package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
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
