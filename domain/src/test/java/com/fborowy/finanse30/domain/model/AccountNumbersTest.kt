package com.fborowy.finanse30.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountNumbersTest {

    @Test
    fun `a Polish number is the same with or without PL, spaces and dashes`() {
        val number = "12345678901234567890123456"

        assertEquals(number, normalizeAccountNumber("12 3456 7890 1234 5678 9012 3456"))
        assertEquals(number, normalizeAccountNumber("PL12345678901234567890123456"))
        assertEquals(number, normalizeAccountNumber("pl 12-3456-7890-1234-5678-9012-3456"))
    }

    @Test
    fun `a foreign IBAN keeps its country code`() {
        assertEquals("LT123456789012345678", normalizeAccountNumber("LT12 3456 7890 1234 5678"))
    }

    @Test
    fun `other text isn't an account number`() {
        assertNull(normalizeAccountNumber("Jan Kowalski"))
        assertNull(normalizeAccountNumber("1234567890123456789012345"))
        assertNull(normalizeAccountNumber("PL1234"))
        assertNull(normalizeAccountNumber(""))
    }

    @Test
    fun `numbers are shown in the groups banks use`() {
        assertEquals("12 3456 7890 1234 5678 9012 3456", formatAccountNumber("12345678901234567890123456"))
        assertEquals("LT12 3456 7890 1234 5678", formatAccountNumber("LT123456789012345678"))
    }
}
