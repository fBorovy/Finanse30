package com.fborowy.finanse30.domain.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountDeletionTest {

    private val bank = 1L
    private val revolut = 2L
    private val broker = 3L
    private val date = LocalDate.of(2026, 11, 20)

    private fun transfer(
        id: Long,
        from: Long,
        to: Long,
        title: String?,
        sent: Long,
        received: Long = sent,
        groupId: Long? = null,
    ) = Transfer(
        id = id,
        title = title,
        date = date,
        fromAccountId = from,
        fromAccountName = "",
        sentAmountMinor = sent,
        sentCurrencyCode = "PLN",
        toAccountId = to,
        toAccountName = "",
        receivedAmountMinor = received,
        receivedCurrencyCode = if (received == sent) "PLN" else "EUR",
        fromImportKey = "from-$id",
        toImportKey = "to-$id",
        groupId = groupId,
    )

    @Test
    fun `money sent to the deleted account stays as an expense and money from it as an income, in its group`() {
        val kept = transfersKeptOnOtherAccounts(
            accountId = revolut,
            accountName = "Revolut",
            transfers = listOf(
                transfer(1, from = bank, to = revolut, title = "Top-up", sent = 50000, groupId = 7),
                transfer(2, from = revolut, to = broker, title = null, sent = 10000, received = 2300),
                transfer(3, from = bank, to = broker, title = "Not this one", sent = 100),
            ),
            expenseCategoryId = 10,
            incomeCategoryId = 20,
        )

        assertEquals(
            listOf(
                KeptTransfer(TransactionInput("Top-up", 50000, "PLN", date, bank, 10, groupId = 7), "from-1"),
                // The receiving side's amount and currency, and the deleted account's name as the title.
                KeptTransfer(TransactionInput("Revolut", 2300, "EUR", date, broker, 20, null), "to-2"),
            ),
            kept,
        )
    }

    @Test
    fun `a transfer from the account to itself goes with it and needs no category`() {
        // A merge turns transfers between the two accounts into transfers from the kept one to itself.
        val kept = transfersKeptOnOtherAccounts(
            accountId = bank,
            accountName = "BNP",
            transfers = listOf(transfer(1, from = bank, to = bank, title = "From Revolut", sent = 50000)),
            expenseCategoryId = null,
            incomeCategoryId = null,
        )

        assertEquals(emptyList<KeptTransfer>(), kept)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a category is needed for each direction there are transfers in`() {
        transfersKeptOnOtherAccounts(
            accountId = revolut,
            accountName = "Revolut",
            transfers = listOf(transfer(1, from = bank, to = revolut, title = null, sent = 100)),
            expenseCategoryId = null,
            incomeCategoryId = 20,
        )
    }

    @Test
    fun `the counts say which categories are needed`() {
        val entries = AccountEntries(transactionCount = 5, transfersInCount = 2, transfersOutCount = 0)

        assertEquals(true, entries.needsExpenseCategory)
        assertEquals(false, entries.needsIncomeCategory)
        assertEquals(2, entries.transferCount)
    }
}
