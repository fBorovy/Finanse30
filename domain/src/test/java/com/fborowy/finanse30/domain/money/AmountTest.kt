package com.fborowy.finanse30.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountTest {

    @Test
    fun `parses valid amounts into hundredths`() {
        assertEquals(1200L, parseAmount("12"))
        assertEquals(1250L, parseAmount("12,5"))
        assertEquals(1250L, parseAmount("12.50"))
        assertEquals(5L, parseAmount("0,05"))
        assertEquals(123450L, parseAmount(" 1 234,50 "))
        assertEquals(123450L, parseAmount("1 234,50"))
    }

    @Test
    fun `thousands may be grouped with whichever mark isnt the decimal one`() {
        assertEquals(123450L, parseAmount("1,234.50"))
        assertEquals(123450L, parseAmount("1.234,50"))
        assertEquals(123456789L, parseAmount("1,234,567.89"))
        assertEquals(-123450L, parseSignedAmount("-1,234.50"))
        listOf("1,23.50", "1,2345.50", "12,34,567.89", "1.234.567,8,9", ",123.50", "1,234.").forEach {
            assertNull("Expected '$it' to be rejected", parseAmount(it))
        }
    }

    @Test
    fun `a balance may be zero or negative`() {
        assertEquals(0L, parseSignedAmount("0"))
        assertEquals(0L, parseSignedAmount("0,00"))
        assertEquals(123450L, parseSignedAmount(" 1 234,50 "))
        assertEquals(-15000L, parseSignedAmount("-150"))
        assertEquals(-15050L, parseSignedAmount("−150,50"))
        assertEquals(-123450L, parseSignedAmount(" - 1 234,50"))
    }

    @Test
    fun `a balance must still be a number with at most two decimal places`() {
        listOf("", "-", "--5", "+5", "5-", "12,345", "abc", "- ").forEach {
            assertNull("Expected '$it' to be rejected", parseSignedAmount(it))
        }
    }

    @Test
    fun `avoids floating point errors`() {
        assertEquals(1999L, parseAmount("19,99"))
        assertEquals(29L, parseAmount("0,29"))
    }

    @Test
    fun `rejects invalid amounts`() {
        listOf("", " ", "abc", "0", "0,00", "-5", "12,345", "12,", ",50", "1,2,3", "1e5").forEach {
            assertNull("Expected '$it' to be rejected", parseAmount(it))
        }
    }

    @Test
    fun `rejects amounts too large to store`() {
        assertEquals(Long.MAX_VALUE, parseAmount("92233720368547758,07"))
        assertNull(parseAmount("92233720368547758,08"))
        assertNull(parseAmount("92233720368547759"))
        assertNull(parseAmount("99999999999999999999"))
    }

    @Test
    fun `formats hundredths in Polish style`() {
        assertEquals("0,00", formatAmount(0, AmountStyle.POLISH))
        assertEquals("0,05", formatAmount(5, AmountStyle.POLISH))
        assertEquals("12,50", formatAmount(1250, AmountStyle.POLISH))
        assertEquals("999,99", formatAmount(99999, AmountStyle.POLISH))
        assertEquals("1 000,00", formatAmount(100000, AmountStyle.POLISH))
        assertEquals("1 234 567,89", formatAmount(123456789, AmountStyle.POLISH))
    }

    @Test
    fun `formats hundredths in English style`() {
        val english = AmountStyle.ENGLISH
        assertEquals("0.00", formatAmount(0, english))
        assertEquals("12.50", formatAmount(1250, english))
        assertEquals("999.99", formatAmount(99999, english))
        assertEquals("1,000.00", formatAmount(100000, english))
        assertEquals("1,234,567.89", formatAmount(123456789, english))
    }

    @Test
    fun `a formatted amount reads back the same in either style`() {
        listOf(5L, 1250L, 100000L, 123456789L).forEach { amount ->
            AmountStyle.entries.forEach { style ->
                assertEquals("$amount in $style", amount, parseAmount(formatAmount(amount, style)))
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `refuses to format a negative amount`() {
        formatAmount(-1, AmountStyle.POLISH)
    }
}
