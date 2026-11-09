package com.fborowy.finanse30.domain.model

import java.util.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrenciesTest {

    @Test
    fun `the available currencies include the default and have no duplicates`() {
        assertTrue(DEFAULT_CURRENCY_CODE in AVAILABLE_CURRENCY_CODES)
        assertEquals(AVAILABLE_CURRENCY_CODES.distinct(), AVAILABLE_CURRENCY_CODES)
    }

    @Test
    fun `every available currency is a known ISO code`() {
        AVAILABLE_CURRENCY_CODES.forEach {
            assertEquals(it, Currency.getInstance(it).currencyCode)
        }
    }
}
