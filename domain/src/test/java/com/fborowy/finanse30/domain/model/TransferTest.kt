package com.fborowy.finanse30.domain.model

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferTest {

    private val transfer = Transfer(
        id = 1,
        title = null,
        date = LocalDate.of(2026, 11, 28),
        fromAccountId = 1,
        fromAccountName = "Revolut",
        sentAmountMinor = 10000,
        sentCurrencyCode = "PLN",
        toAccountId = 2,
        toAccountName = "ING",
        receivedAmountMinor = 10000,
        receivedCurrencyCode = "PLN",
    )

    @Test
    fun `a transfer between two accounts isn't an exchange`() {
        assertFalse(transfer.isExchange)
    }

    @Test
    fun `a transfer to the same account is an exchange`() {
        val exchange = transfer.copy(toAccountId = 1, toAccountName = "Revolut", receivedAmountMinor = 2340, receivedCurrencyCode = "EUR")

        assertTrue(exchange.isExchange)
    }
}
