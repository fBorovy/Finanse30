package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class RefundsTest {

    // Mum: a PLN 200 present in November, and PLN 250 from her in December.
    private val present = transaction(id = 1, TransactionType.EXPENSE, 20000, month = 11)
    private val fromMum = transaction(id = 2, TransactionType.INCOME, 25000, month = 12)
    private val mumPaysBack = Refunds(listOf(RefundLink(incomeId = 2, expenseId = 1, amountMinor = 20000)))

    @Test
    fun `an expense counts what wasn't paid back and an income what it didn't pay back`() {
        assertEquals(0L, mumPaysBack.countedAmount(present))
        assertEquals(5000L, mumPaysBack.countedAmount(fromMum))
    }

    @Test
    fun `each month counts its own side of a payback from another month`() {
        val november = summarize(listOf(present), mumPaysBack)
        val december = summarize(listOf(fromMum), mumPaysBack)

        assertEquals(listOf(CurrencyAmount("PLN", 0)), november.expenses)
        assertEquals(emptyList<CurrencyAmount>(), november.incomes)
        assertEquals(emptyList<CurrencyAmount>(), december.expenses)
        assertEquals(listOf(CurrencyAmount("PLN", 5000)), december.incomes)
    }

    @Test
    fun `two friends paying back shares of one subscription both lower it`() {
        val subscription = transaction(id = 1, TransactionType.EXPENSE, 6000)
        val friendA = transaction(id = 2, TransactionType.INCOME, 2000)
        val friendB = transaction(id = 3, TransactionType.INCOME, 2000)
        val refunds = Refunds(listOf(RefundLink(2, 1, 2000), RefundLink(3, 1, 2000)))

        val totals = summarize(listOf(subscription, friendA, friendB), refunds)

        assertEquals(listOf(CurrencyAmount("PLN", 2000)), totals.expenses)
        assertEquals(listOf(CurrencyAmount("PLN", 0)), totals.incomes)
        assertEquals(4000L, refunds.paidBackOf(1))
    }

    @Test
    fun `one transfer split between a subscription share and a loan lowers both`() {
        val subscription = transaction(id = 1, TransactionType.EXPENSE, 6000)
        val loan = transaction(id = 2, TransactionType.EXPENSE, 100000, month = 3)
        val friendA = transaction(id = 3, TransactionType.INCOME, 5000)
        val refunds = Refunds(listOf(RefundLink(3, 1, 2000), RefundLink(3, 2, 3000)))

        assertEquals(4000L, refunds.countedAmount(subscription))
        assertEquals(97000L, refunds.countedAmount(loan))
        assertEquals(0L, refunds.countedAmount(friendA))
        assertEquals(5000L, refunds.usedOf(3))
    }

    @Test
    fun `links never make an entry count below zero`() {
        val refunds = Refunds(listOf(RefundLink(2, 1, 30000)))

        assertEquals(0L, refunds.countedAmount(present))
        assertEquals(0L, refunds.countedAmount(fromMum))
    }

    // A 50 € concert, and PLN 100 from a friend on 2 December, when the last table had PLN 4 a euro.
    private val concert = transaction(id = 3, TransactionType.EXPENSE, 5000).copy(currencyCode = "EUR")
    private val fromFriend = transaction(id = 4, TransactionType.INCOME, 10000, month = 12)
    private val friendPaysBack = RefundLink(
        incomeId = 4,
        expenseId = 3,
        amountMinor = 10000,
        conversion = RefundConversion("PLN", LocalDate.of(2026, 12, 2), "EUR"),
    )
    private val rates = Rates(
        listOf(
            ExchangeRate("EUR", LocalDate.of(2026, 12, 1), BigDecimal("4.00")),
            ExchangeRate("EUR", LocalDate.of(2026, 12, 2), BigDecimal("5.00")),
        ),
    )

    @Test
    fun `a payback in another currency lowers the expense by its amount at the rate before the income's day`() {
        val refunds = Refunds(listOf(friendPaysBack), rates)

        assertEquals(2500L, refunds.paidBackOf(concert.id))
        assertEquals(2500L, refunds.countedAmount(concert))
        assertEquals(0L, refunds.countedAmount(fromFriend))
    }

    @Test
    fun `a payback in another currency lowers the expense only once its rate is there`() {
        val refunds = Refunds(listOf(friendPaysBack))

        assertEquals(5000L, refunds.countedAmount(concert))
        assertEquals(0L, refunds.countedAmount(fromFriend))
    }

    @Test
    fun `the suggested payback in another currency never comes to more than is left`() {
        val rates = Rates(listOf(ExchangeRate("EUR", LocalDate.of(2026, 12, 1), BigDecimal("4.3217"))))
        val date = LocalDate.of(2026, 12, 2)

        // 12.34 € is PLN 53.329778, rounded down to PLN 53.32, which comes back to 12.34 €.
        val suggested = suggestedRefund(1234, "EUR", "PLN", date, rates)

        assertEquals(5332L, suggested)
        assertEquals(1234L, rates.convert(CurrencyAmount("PLN", suggested!!), date, "EUR"))
        assertEquals(null, suggestedRefund(1234, "EUR", "USD", date, rates))
    }

    @Test
    fun `without links everything counts in full`() {
        assertEquals(20000L, Refunds.NONE.countedAmount(present))
        assertEquals(25000L, Refunds.NONE.countedAmount(fromMum))
    }

    private fun transaction(id: Long, type: TransactionType, amountMinor: Long, month: Int = 11) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "PLN",
        date = LocalDate.of(2026, month, 5),
        accountId = 1,
        accountName = "Gotówka",
        categoryId = 1,
        categoryName = "Rozrywka",
        groupId = null,
        groupName = null,
    )
}
