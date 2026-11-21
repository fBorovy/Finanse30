package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.CurrencyAmount
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionListItemsTest {

    private val trip = TransactionGroup(7, "Wyjazd")

    private val shopping = transaction(id = 1, day = 1, amountMinor = 1000)
    private val rent = transaction(id = 4, day = 4, amountMinor = 2000)
    private val hotel = transaction(id = 2, day = 3, amountMinor = 300, group = trip)
    private val dinner = transaction(id = 3, day = 5, amountMinor = 400, group = trip)
    private val refund = transaction(
        id = 5, day = 2, amountMinor = 500, group = trip, type = TransactionType.INCOME, currencyCode = "EUR",
    )

    private val transactions = listOf(shopping, rent, hotel, dinner, refund)

    @Test
    fun `no transactions give no rows`() {
        assertEquals(
            emptyList<TransactionListItem>(),
            buildListItems(emptyList(), emptyList(), TransactionSort.NEWEST),
        )
    }

    @Test
    fun `a group becomes one row with its transactions, totals and dates`() {
        val group = rows(TransactionSort.NEWEST)
            .filterIsInstance<TransactionListItem.Group>()
            .single()

        assertEquals(trip, group.group)
        assertEquals(listOf(dinner, hotel, refund), group.transactions)
        assertEquals(listOf(CurrencyAmount("PLN", 700)), group.totals.expenses)
        assertEquals(listOf(CurrencyAmount("EUR", 500)), group.totals.incomes)
        assertEquals(LocalDate.of(2026, 11, 2), group.from)
        assertEquals(LocalDate.of(2026, 11, 5), group.to)
    }

    @Test
    fun `newest first places a group at its newest transaction`() {
        assertEquals(
            listOf("group 7", "4", "1"),
            rows(TransactionSort.NEWEST).labels(),
        )
    }

    @Test
    fun `oldest first places a group at its oldest transaction and orders its transactions oldest first`() {
        val items = rows(TransactionSort.OLDEST)

        assertEquals(listOf("1", "group 7", "4"), items.labels())
        assertEquals(
            listOf(refund, hotel, dinner),
            (items[1] as TransactionListItem.Group).transactions,
        )
    }

    @Test
    fun `by amount a group is compared by the sum of its amounts whatever their currency and type`() {
        assertEquals(listOf("4", "group 7", "1"), rows(TransactionSort.HIGHEST).labels())
        assertEquals(listOf("1", "group 7", "4"), rows(TransactionSort.LOWEST).labels())
    }

    @Test
    fun `transfers get their own rows, ordered by date or by the amount sent`() {
        val deposit = transfer(id = 1, day = 3, sentAmountMinor = 1500)

        assertEquals(
            listOf("group 7", "4", "transfer 1", "1"),
            rows(TransactionSort.NEWEST, listOf(deposit)).labels(),
        )
        assertEquals(
            listOf("4", "transfer 1", "group 7", "1"),
            rows(TransactionSort.HIGHEST, listOf(deposit)).labels(),
        )
    }

    @Test
    fun `balance corrections get their own rows with their source, ordered by date or by the size of the difference`() {
        val correction = BalanceCorrection(
            BalanceEntry(id = 9, sourceId = 3, date = LocalDate.of(2026, 11, 2), amountMinor = 10000, currencyCode = "PLN"),
            isFirst = false,
            differenceMinor = -2500,
        )

        fun items(sort: TransactionSort) =
            buildListItems(transactions, emptyList(), sort, listOf(correction), mapOf(3L to "ING"))

        assertEquals(listOf("group 7", "4", "correction 9", "1"), items(TransactionSort.NEWEST).labels())
        assertEquals(listOf("correction 9", "4", "group 7", "1"), items(TransactionSort.HIGHEST).labels())
        assertEquals(
            TransactionListItem.Correction(correction, "ING"),
            items(TransactionSort.NEWEST).filterIsInstance<TransactionListItem.Correction>().single(),
        )
    }

    @Test
    fun `each group gets its own row`() {
        val holiday = TransactionGroup(8, "Wakacje")
        val ticket = transaction(id = 6, day = 6, amountMinor = 100, group = holiday)

        val groups = buildListItems(transactions + ticket, emptyList(), TransactionSort.NEWEST)
            .filterIsInstance<TransactionListItem.Group>()

        assertEquals(listOf(holiday, trip), groups.map { it.group })
        assertEquals(listOf(ticket), groups[0].transactions)
    }

    private fun rows(sort: TransactionSort, transfers: List<Transfer> = emptyList()) =
        buildListItems(transactions, transfers, sort)

    private fun List<TransactionListItem>.labels() = map {
        when (it) {
            is TransactionListItem.Single -> it.transaction.id.toString()
            is TransactionListItem.Group -> "group ${it.group.id}"
            is TransactionListItem.Transfer -> "transfer ${it.transfer.id}"
            is TransactionListItem.Correction -> "correction ${it.correction.entry.id}"
        }
    }

    private fun transfer(id: Long, day: Int, sentAmountMinor: Long) = Transfer(
        id = id,
        title = null,
        date = LocalDate.of(2026, 11, day),
        fromSourceId = 1,
        fromSourceName = "mBank",
        sentAmountMinor = sentAmountMinor,
        sentCurrencyCode = "PLN",
        toSourceId = 2,
        toSourceName = "XTB",
        receivedAmountMinor = sentAmountMinor,
        receivedCurrencyCode = "PLN",
    )

    private fun transaction(
        id: Long,
        day: Int,
        amountMinor: Long,
        group: TransactionGroup? = null,
        type: TransactionType = TransactionType.EXPENSE,
        currencyCode: String = "PLN",
    ) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        date = LocalDate.of(2026, 11, day),
        sourceId = 1,
        sourceName = "Gotówka",
        categoryId = 1,
        categoryName = "Rozrywka",
        groupId = group?.id,
        groupName = group?.name,
    )
}
