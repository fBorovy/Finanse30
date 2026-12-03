package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.ExchangeRate
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RatesTest {

    // Friday's and Monday's tables, given out of order.
    private val friday = LocalDate.of(2026, 11, 20)
    private val monday = LocalDate.of(2026, 11, 23)
    private val rates = Rates(
        listOf(
            rate("EUR", monday, "4.3000"),
            rate("EUR", friday, "4.2500"),
            rate("USD", friday, "3.9000"),
        ),
    )

    @Test
    fun `an entry uses the last table published before its day`() {
        val euro = CurrencyAmount("EUR", 2340)

        // On Monday itself Monday's table isn't out yet, so Friday's counts, as it does over the weekend.
        assertEquals(9945L, rates.convert(euro, monday, "PLN"))
        assertEquals(9945L, rates.convert(euro, friday.plusDays(1), "PLN"))
        assertEquals(10062L, rates.convert(euro, monday.plusDays(1), "PLN"))
    }

    @Test
    fun `an entry dated before the first table has no rate`() {
        assertNull(rates.convert(CurrencyAmount("EUR", 2340), friday, "PLN"))
        assertNull(rates.convert(CurrencyAmount("GBP", 2340), monday, "PLN"))
    }

    @Test
    fun `an amount already in the target currency needs no rate`() {
        assertEquals(2340L, rates.convert(CurrencyAmount("GBP", 2340), friday, "GBP"))
        assertEquals(2340L, Rates(emptyList()).convertAtLatest(CurrencyAmount("PLN", 2340), "PLN"))
    }

    @Test
    fun `zloty converts into another currency by dividing by its rate`() {
        assertEquals(2353L, rates.convert(CurrencyAmount("PLN", 10000), monday, "EUR"))
    }

    @Test
    fun `two foreign currencies convert through zloty`() {
        // 100 EUR is PLN 425, which is 108.97 USD at 3.90.
        assertEquals(10897L, rates.convert(CurrencyAmount("EUR", 10000), monday, "USD"))
        // Without a rate for the target currency there's no result.
        assertNull(rates.convert(CurrencyAmount("EUR", 10000), monday, "GBP"))
    }

    @Test
    fun `results round half up to hundredths, away from zero for debts`() {
        // 0.02 EUR at 4.25 is 8.5 grosz.
        assertEquals(9L, rates.convert(CurrencyAmount("EUR", 2), monday, "PLN"))
        assertEquals(-9L, rates.convert(CurrencyAmount("EUR", -2), monday, "PLN"))
        assertEquals(4L, rates.convert(CurrencyAmount("EUR", 1), monday, "PLN"))
    }

    @Test
    fun `what an account holds now uses the newest table`() {
        assertEquals(10062L, rates.convertAtLatest(CurrencyAmount("EUR", 2340), "PLN"))
        assertNull(rates.convertAtLatest(CurrencyAmount("GBP", 2340), "PLN"))
    }

    @Test
    fun `a conversion gives an amount only when it changes its currency`() {
        val inZloty = Conversion(rates, "PLN")

        assertEquals(CurrencyAmount("PLN", 9945), inZloty.convert(CurrencyAmount("EUR", 2340), monday))
        // Already in złoty, or without a rate, it's shown as it is.
        assertNull(inZloty.convert(CurrencyAmount("PLN", 2340), monday))
        assertNull(inZloty.convert(CurrencyAmount("GBP", 2340), monday))
    }

    @Test
    fun `balances in several currencies add up at the newest rates`() {
        val inZloty = Conversion(rates, "PLN")

        // 23.40 EUR at Monday's 4.30 is PLN 100.62.
        assertEquals(
            CurrencyAmount("PLN", 15062),
            inZloty.totalAtLatest(listOf(CurrencyAmount("PLN", 5000), CurrencyAmount("EUR", 2340))),
        )
        // All in złoty already, or one without a rate, they're shown as they are.
        assertNull(inZloty.totalAtLatest(listOf(CurrencyAmount("PLN", 5000))))
        assertNull(inZloty.totalAtLatest(listOf(CurrencyAmount("PLN", 5000), CurrencyAmount("GBP", 100))))
    }

    private fun rate(code: String, date: LocalDate, plnPerUnit: String) = ExchangeRate(code, date, BigDecimal(plnPerUnit))
}
