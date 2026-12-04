package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.CurrencyAmount
import com.fborowy.finanse30.domain.money.Refunds
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionListItemsTest {

    private val trip = TransactionGroup(7, "Trip")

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
    fun `a transfer in a group is shown in the group's row, in order, and not counted in its totals`() {
        val topUp = transfer(id = 1, day = 4, sentAmountMinor = 1500).copy(groupId = trip.id, groupName = trip.name)

        val items = rows(TransactionSort.NEWEST, listOf(topUp))
        val group = items.filterIsInstance<TransactionListItem.Group>().single()

        assertEquals(listOf("group 7", "4", "1"), items.labels())
        assertEquals(
            listOf(
                TransactionListItem.Single(dinner),
                TransactionListItem.Transfer(topUp),
                TransactionListItem.Single(hotel),
                TransactionListItem.Single(refund),
            ),
            group.entries,
        )
        assertEquals(listOf(topUp), group.transfers)
        assertEquals(listOf(CurrencyAmount("PLN", 700)), group.totals.expenses)
    }

    @Test
    fun `a group with only transfers shown gets a row spanning their dates`() {
        val topUp = transfer(id = 1, day = 6, sentAmountMinor = 1500).copy(groupId = trip.id, groupName = trip.name)

        val group = buildListItems(transactions, listOf(topUp), TransactionSort.NEWEST, kinds = setOf(EntryKind.TRANSFER))
            .single() as TransactionListItem.Group

        assertEquals(trip, group.group)
        assertEquals(listOf(TransactionListItem.Transfer(topUp)), group.entries)
        assertEquals(LocalDate.of(2026, 11, 6), group.from)
        assertEquals(LocalDate.of(2026, 11, 6), group.to)
    }

    @Test
    fun `balance corrections get their own rows with their account, ordered by date or by the size of the difference`() {
        val correction = BalanceCorrection(
            BalanceEntry(id = 9, accountId = 3, date = LocalDate.of(2026, 11, 2), amountMinor = 10000, currencyCode = "PLN"),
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
    fun `a correction with no difference only confirms the balance and gets no row`() {
        val confirmed = BalanceCorrection(
            BalanceEntry(id = 10, accountId = 3, date = LocalDate.of(2026, 11, 2), amountMinor = 10000, currencyCode = "PLN"),
            isFirst = false,
            differenceMinor = 0,
        )

        val items = buildListItems(emptyList(), emptyList(), TransactionSort.NEWEST, listOf(confirmed), kinds = setOf(EntryKind.CORRECTION))

        assertEquals(emptyList<TransactionListItem>(), items)
    }

    private val deposit = transfer(id = 1, day = 3, sentAmountMinor = 1500)
    private val correction = BalanceCorrection(
        BalanceEntry(id = 9, accountId = 3, date = LocalDate.of(2026, 11, 2), amountMinor = 10000, currencyCode = "PLN"),
        isFirst = false,
        differenceMinor = -2500,
    )

    private fun filtered(vararg kinds: EntryKind) = buildListItems(
        transactions, listOf(deposit), TransactionSort.NEWEST, listOf(correction), kinds = kinds.toSet(),
    )

    @Test
    fun `no kinds picked shows every row`() {
        assertEquals(listOf("group 7", "4", "transfer 1", "correction 9", "1"), filtered().labels())
    }

    @Test
    fun `picking kinds shows only rows of those kinds`() {
        assertEquals(listOf("transfer 1", "correction 9"), filtered(EntryKind.TRANSFER, EntryKind.CORRECTION).labels())
        assertEquals(listOf("correction 9"), filtered(EntryKind.CORRECTION).labels())
    }

    @Test
    fun `transfers between accounts and exchanges inside one account are picked separately`() {
        val exchange = transfer(id = 2, day = 4, sentAmountMinor = 800).copy(toAccountId = 1, receivedCurrencyCode = "EUR")
        fun picked(kind: EntryKind) =
            buildListItems(emptyList(), listOf(deposit, exchange), TransactionSort.NEWEST, kinds = setOf(kind)).labels()

        assertEquals(listOf("transfer 1"), picked(EntryKind.TRANSFER))
        assertEquals(listOf("transfer 2"), picked(EntryKind.EXCHANGE))
    }

    @Test
    fun `a group keeps and totals only its transactions of the picked kinds`() {
        val group = filtered(EntryKind.INCOME).single() as TransactionListItem.Group

        assertEquals(listOf(refund), group.transactions)
        assertEquals(emptyList<CurrencyAmount>(), group.totals.expenses)
        assertEquals(listOf(CurrencyAmount("EUR", 500)), group.totals.incomes)
    }

    @Test
    fun `a group with no transactions of the picked kinds has no row`() {
        val holiday = TransactionGroup(8, "Holiday")
        val ticket = transaction(id = 6, day = 6, amountMinor = 100, group = holiday)

        val items = buildListItems(transactions + ticket, emptyList(), TransactionSort.NEWEST, kinds = setOf(EntryKind.INCOME))

        assertEquals(listOf("group 7"), items.labels())
    }

    @Test
    fun `matching keeps the transactions of the picked kinds, or all when none are picked`() {
        assertEquals(listOf(refund), setOf(EntryKind.INCOME, EntryKind.TRANSFER).matching(transactions))
        assertEquals(emptyList<Transaction>(), setOf(EntryKind.TRANSFER).matching(transactions))
        assertEquals(transactions, emptySet<EntryKind>().matching(transactions))
    }

    // Account 1 has every transaction above, account 2 these two and the transfer's money, account 3 the correction.
    private val bankShopping = transaction(id = 10, day = 6, amountMinor = 700, accountId = 2)
    private val bankHotel = transaction(id = 11, day = 7, amountMinor = 900, group = trip, accountId = 2)

    private fun ofAccount(accountId: Long?, vararg kinds: EntryKind) = buildListItems(
        transactions + bankShopping + bankHotel,
        listOf(deposit),
        TransactionSort.NEWEST,
        listOf(correction),
        kinds = kinds.toSet(),
        accountId = accountId,
    )

    @Test
    fun `no account picked shows every account's rows`() {
        assertEquals(
            listOf("group 7", "10", "4", "transfer 1", "correction 9", "1"),
            ofAccount(null).labels(),
        )
    }

    @Test
    fun `picking an account shows its transactions and corrections and the transfers it sent or received`() {
        assertEquals(listOf("group 7", "10", "transfer 1"), ofAccount(2).labels())
        assertEquals(listOf("group 7", "4", "transfer 1", "1"), ofAccount(1).labels())
        assertEquals(listOf("correction 9"), ofAccount(3).labels())
    }

    @Test
    fun `a group keeps and totals only its transactions from the picked account`() {
        val group = ofAccount(2).first() as TransactionListItem.Group

        assertEquals(listOf(bankHotel), group.transactions)
        assertEquals(listOf(CurrencyAmount("PLN", 900)), group.totals.expenses)
        assertEquals(emptyList<CurrencyAmount>(), group.totals.incomes)
    }

    @Test
    fun `an account and kinds narrow the list together`() {
        assertEquals(listOf("group 7", "10"), ofAccount(2, EntryKind.EXPENSE).labels())
        assertEquals(emptyList<String>(), ofAccount(3, EntryKind.TRANSFER).labels())
    }

    // Everything above is in PLN except the refund. These are in EUR, and the exchange sends PLN and receives EUR.
    private val euroLunch = transaction(id = 14, day = 10, amountMinor = 2500, currencyCode = "EUR")
    private val exchange = transfer(id = 2, day = 11, sentAmountMinor = 4300).copy(receivedAmountMinor = 1000, receivedCurrencyCode = "EUR")
    private val euroCorrection = BalanceCorrection(
        BalanceEntry(id = 8, accountId = 3, date = LocalDate.of(2026, 11, 12), amountMinor = 5000, currencyCode = "EUR"),
        isFirst = false,
        differenceMinor = 700,
    )

    private fun inCurrency(currencyCode: String?, kinds: Set<EntryKind> = emptySet()) = buildListItems(
        transactions + euroLunch,
        listOf(deposit, exchange),
        TransactionSort.NEWEST,
        listOf(correction, euroCorrection),
        kinds = kinds,
        currencyCode = currencyCode,
    )

    @Test
    fun `no currency picked shows every row`() {
        assertEquals(
            listOf("correction 8", "transfer 2", "14", "group 7", "4", "transfer 1", "correction 9", "1"),
            inCurrency(null).labels(),
        )
    }

    @Test
    fun `picking a currency shows its transactions and corrections and the transfers sent or received in it`() {
        assertEquals(listOf("correction 8", "transfer 2", "14", "group 7"), inCurrency("EUR").labels())
        assertEquals(listOf("transfer 2", "group 7", "4", "transfer 1", "correction 9", "1"), inCurrency("PLN").labels())
    }

    @Test
    fun `a group keeps and totals only its transactions in the picked currency`() {
        val group = inCurrency("EUR").last() as TransactionListItem.Group

        assertEquals(listOf(refund), group.transactions)
        assertEquals(emptyList<CurrencyAmount>(), group.totals.expenses)
        assertEquals(listOf(CurrencyAmount("EUR", 500)), group.totals.incomes)
    }

    @Test
    fun `a currency and kinds narrow the list together`() {
        assertEquals(listOf("transfer 2"), inCurrency("EUR", setOf(EntryKind.TRANSFER)).labels())
    }

    @Test
    fun `inCurrency keeps the transactions in the picked currency, or all when none is picked`() {
        assertEquals(listOf(refund, euroLunch), (transactions + euroLunch).inCurrency("EUR"))
        assertEquals(transactions + euroLunch, (transactions + euroLunch).inCurrency(null))
    }

    // Category 1 has every transaction above; these two are in category 2.
    private val cinema = transaction(id = 12, day = 8, amountMinor = 3000, categoryId = 2)
    private val museum = transaction(id = 13, day = 9, amountMinor = 1500, group = trip, categoryId = 2)

    private fun inCategories(vararg categoryIds: Long, kinds: Set<EntryKind> = emptySet()) = buildListItems(
        transactions + cinema + museum,
        listOf(deposit),
        TransactionSort.NEWEST,
        listOf(correction),
        kinds = kinds,
        categoryIds = categoryIds.toSet(),
    )

    @Test
    fun `no category picked shows every row`() {
        assertEquals(listOf("group 7", "12", "4", "transfer 1", "correction 9", "1"), inCategories().labels())
    }

    @Test
    fun `picking categories shows only their transactions, without transfers and corrections`() {
        assertEquals(listOf("group 7", "12"), inCategories(2).labels())
        assertEquals(listOf("group 7", "12", "4", "1"), inCategories(1, 2).labels())
    }

    @Test
    fun `a group keeps and totals only its transactions in the picked categories`() {
        val group = inCategories(2).first() as TransactionListItem.Group

        assertEquals(listOf(museum), group.transactions)
        assertEquals(listOf(CurrencyAmount("PLN", 1500)), group.totals.expenses)
    }

    @Test
    fun `categories and kinds narrow the list together`() {
        assertEquals(emptyList<String>(), inCategories(2, kinds = setOf(EntryKind.INCOME)).labels())
        assertEquals(emptyList<String>(), inCategories(2, kinds = setOf(EntryKind.TRANSFER)).labels())
    }

    @Test
    fun `inCategories keeps the transactions of the picked categories, or all when none are picked`() {
        val all = transactions + cinema + museum

        assertEquals(listOf(cinema, museum), all.inCategories(setOf(2)))
        assertEquals(emptyList<Transaction>(), all.inCategories(setOf(3)))
        assertEquals(all, all.inCategories(emptySet()))
    }

    @Test
    fun `fromAccount keeps the transactions of the picked account, or all when none is picked`() {
        val all = transactions + bankShopping + bankHotel

        assertEquals(listOf(bankShopping, bankHotel), all.fromAccount(2))
        assertEquals(emptyList<Transaction>(), all.fromAccount(3))
        assertEquals(all, all.fromAccount(null))
    }

    @Test
    fun `a group totals what is left of its transactions after paybacks`() {
        // The EUR refund paid back nothing in PLN; 100 of the PLN dinner was paid back by an income outside the group.
        val refunds = Refunds(listOf(RefundLink(incomeId = 99, expenseId = dinner.id, amountMinor = 100)))

        val group = buildListItems(transactions, emptyList(), TransactionSort.NEWEST, refunds = refunds)
            .filterIsInstance<TransactionListItem.Group>()
            .single()

        assertEquals(listOf(CurrencyAmount("PLN", 600)), group.totals.expenses)
        assertEquals(listOf(CurrencyAmount("EUR", 500)), group.totals.incomes)
    }

    @Test
    fun `each group gets its own row`() {
        val holiday = TransactionGroup(8, "Holiday")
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
        fromAccountId = 1,
        fromAccountName = "mBank",
        sentAmountMinor = sentAmountMinor,
        sentCurrencyCode = "PLN",
        toAccountId = 2,
        toAccountName = "XTB",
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
        accountId: Long = 1,
        categoryId: Long = 1,
    ) = Transaction(
        id = id,
        title = "T$id",
        type = type,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        date = LocalDate.of(2026, 11, day),
        accountId = accountId,
        accountName = "Gotówka",
        categoryId = categoryId,
        categoryName = "Rozrywka",
        groupId = group?.id,
        groupName = group?.name,
    )
}
