package com.fborowy.finanse30.domain.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionSortTest {

    private val nov1 = LocalDate.of(2026, 11, 1)
    private val nov5 = LocalDate.of(2026, 11, 5)

    private val transactions = listOf(
        transaction(id = 1, date = nov1, amountMinor = 500),
        transaction(id = 2, date = nov5, amountMinor = 100),
        transaction(id = 3, date = nov5, amountMinor = 500, currencyCode = "EUR"),
        transaction(id = 4, date = nov1, amountMinor = 900, type = TransactionType.INCOME),
    )

    @Test
    fun `newest puts later dates first and the later added first on the same day`() {
        assertEquals(listOf(3L, 2L, 4L, 1L), transactions.sortedBy(TransactionSort.NEWEST).ids())
    }

    @Test
    fun `oldest is the exact reverse of newest`() {
        assertEquals(listOf(1L, 4L, 2L, 3L), transactions.sortedBy(TransactionSort.OLDEST).ids())
    }

    @Test
    fun `highest compares plain amounts whatever the currency and type, ties newest first`() {
        assertEquals(listOf(4L, 3L, 1L, 2L), transactions.sortedBy(TransactionSort.HIGHEST).ids())
    }

    @Test
    fun `lowest puts the smallest amount first, ties newest first`() {
        assertEquals(listOf(2L, 3L, 1L, 4L), transactions.sortedBy(TransactionSort.LOWEST).ids())
    }

    private fun List<Transaction>.ids() = map { it.id }

    private fun transaction(
        id: Long,
        date: LocalDate,
        amountMinor: Long,
        currencyCode: String = "PLN",
        type: TransactionType = TransactionType.EXPENSE,
    ) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        date = date,
        accountId = 1,
        accountName = "Gotówka",
        categoryId = 1,
        categoryName = "Rozrywka",
        groupId = null,
        groupName = null,
    )
}
