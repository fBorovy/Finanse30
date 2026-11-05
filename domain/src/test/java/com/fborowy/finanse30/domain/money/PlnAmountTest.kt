package com.fborowy.finanse30.domain.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlnAmountTest {

    @Test
    fun `parses valid amounts into grosz`() {
        assertEquals(1200L, parsePlnAmount("12"))
        assertEquals(1250L, parsePlnAmount("12,5"))
        assertEquals(1250L, parsePlnAmount("12.50"))
        assertEquals(5L, parsePlnAmount("0,05"))
        assertEquals(123450L, parsePlnAmount(" 1 234,50 "))
        assertEquals(123450L, parsePlnAmount("1 234,50"))
    }

    @Test
    fun `avoids floating point errors`() {
        assertEquals(1999L, parsePlnAmount("19,99"))
        assertEquals(29L, parsePlnAmount("0,29"))
    }

    @Test
    fun `rejects invalid amounts`() {
        listOf("", " ", "abc", "0", "0,00", "-5", "12,345", "12,", ",50", "1,2,3", "1e5").forEach {
            assertNull("Expected '$it' to be rejected", parsePlnAmount(it))
        }
    }

    @Test
    fun `rejects amounts too large to store`() {
        assertEquals(Long.MAX_VALUE, parsePlnAmount("92233720368547758,07"))
        assertNull(parsePlnAmount("92233720368547758,08"))
        assertNull(parsePlnAmount("92233720368547759"))
        assertNull(parsePlnAmount("99999999999999999999"))
    }

    @Test
    fun `formats grosz in Polish style`() {
        assertEquals("0,00", formatPlnAmount(0))
        assertEquals("0,05", formatPlnAmount(5))
        assertEquals("12,50", formatPlnAmount(1250))
        assertEquals("999,99", formatPlnAmount(99999))
        assertEquals("1 000,00", formatPlnAmount(100000))
        assertEquals("1 234 567,89", formatPlnAmount(123456789))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `refuses to format a negative amount`() {
        formatPlnAmount(-1)
    }
}
