package com.fborowy.finanse30.domain.statement

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DecimalsTest {

    @Test
    fun `amounts are read whichever separators the bank uses`() {
        assertEquals(-2406L, parseSignedMinor("-24,06"))
        assertEquals(2406L, parseSignedMinor("24.06"))
        assertEquals(123456L, parseSignedMinor("1 234,56"))
        assertEquals(123456L, parseSignedMinor("1.234,56"))
        assertEquals(123456L, parseSignedMinor("1,234.56"))
        assertEquals(123400L, parseSignedMinor("1,234"))
        assertEquals(2450L, parseSignedMinor("24,5"))
        assertEquals(2400L, parseSignedMinor("24,"))
        assertEquals(300L, parseSignedMinor("+3"))
        assertEquals(-2836L, parseSignedMinor("-28.36"))
    }

    @Test
    fun `text that isn't an amount with at most two decimals is rejected`() {
        assertNull(parseSignedMinor(""))
        assertNull(parseSignedMinor("abc"))
        assertNull(parseSignedMinor("1.2345"))
    }

    @Test
    fun `dates are read as Excel day numbers or in the usual formats`() {
        val expected = LocalDate.of(2026, 11, 13)
        assertEquals(expected, parseBankDate("46339"))
        assertEquals(expected, parseBankDate("46339.0"))
        assertEquals(expected, parseBankDate("2026-11-13"))
        assertEquals(expected, parseBankDate("2026-11-13 15:08:13"))
        assertEquals(expected, parseBankDate("13.11.2026"))
        assertEquals(expected, parseBankDate("13/11/2026"))
        assertNull(parseBankDate("20261113"))
        assertNull(parseBankDate("jutro"))
    }
}
