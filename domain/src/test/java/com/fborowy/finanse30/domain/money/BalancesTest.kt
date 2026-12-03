package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BalancesTest {

    @Test
    fun `incomes add, expenses subtract and a transfer moves money from one account to the other`() {
        val movements = movementsOf(
            listOf(transaction(TransactionType.EXPENSE, 1500), transaction(TransactionType.INCOME, 500000)),
            listOf(transfer(from = ING, sent = 43000, to = XTB, received = 10000, receivedCurrency = "EUR")),
        )

        assertEquals(
            listOf(
                Movement(ING, NOV_21, -1500, "PLN"),
                Movement(ING, NOV_21, 500000, "PLN"),
                Movement(ING, NOV_21, -43000, "PLN"),
                Movement(XTB, NOV_21, 10000, "EUR"),
            ),
            movements,
        )
    }

    @Test
    fun `an account without an entry counts its balance from zero`() {
        val balances = AccountBalances(
            emptyList(),
            listOf(
                Movement(ING, LocalDate.of(2026, 11, 3), 1000, "PLN"),
                Movement(ING, NOV_21, -300, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 25), -200, "PLN"),
                Movement(ING, NOV_21, 50, "EUR"),
            ),
        )

        assertEquals(0L, balances.balance(ING, "PLN", LocalDate.of(2026, 11, 2)))
        assertEquals(700L, balances.balance(ING, "PLN", NOV_21))
        assertEquals(listOf(CurrencyAmount("PLN", 700), CurrencyAmount("EUR", 50)), balances.balances(ING, NOV_21))
        assertEquals(emptyList<CurrencyAmount>(), balances.enteredBalances(ING, NOV_21))
        assertNull(balances.latestEntryDate(ING))
    }

    @Test
    fun `an account with no entries and no movements has zero in the default currency`() {
        val balances = AccountBalances(emptyList(), emptyList())

        assertEquals(listOf(CurrencyAmount("PLN", 0)), balances.balances(XTB, NOV_21))
        assertEquals(emptyList<CurrencyAmount>(), balances.enteredBalances(XTB, NOV_21))
    }

    @Test
    fun `entered balances leave out currencies without an entry`() {
        val balances = AccountBalances(
            listOf(entry(NOV_21, 5000)),
            listOf(Movement(ING, NOV_21, 100, "PLN"), Movement(ING, NOV_21, 200, "EUR")),
        )

        assertEquals(listOf(CurrencyAmount("PLN", 5000)), balances.enteredBalances(ING, NOV_21))
        assertEquals(listOf(CurrencyAmount("PLN", 5000), CurrencyAmount("EUR", 200)), balances.balances(ING, NOV_21))
    }

    @Test
    fun `an entry already includes its own day and later movements count from it`() {
        val balances = AccountBalances(
            listOf(entry(NOV_21, 500000)),
            listOf(
                Movement(ING, NOV_21, -10000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 23), -1500, "PLN"),
            ),
        )

        assertEquals(500000L, balances.balance(ING, "PLN", NOV_21))
        assertEquals(498500L, balances.balance(ING, "PLN", LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun `before the first entry the balance counts back from it`() {
        val balances = AccountBalances(
            listOf(entry(NOV_21, 500000)),
            listOf(
                Movement(ING, LocalDate.of(2026, 11, 5), -120000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 10), 80000, "PLN"),
                Movement(ING, LocalDate.of(2026, 10, 20), -99900, "PLN"),
            ),
        )

        // The PLN 400 net spent in November was still in the account at the end of October.
        assertEquals(540000L, balances.balance(ING, "PLN", LocalDate.of(2026, 10, 31)))
        // The 5 Nov expense is in that day's balance; only the PLN 800 received later is still to come.
        assertEquals(420000L, balances.balance(ING, "PLN", LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun `movements added for the past don't change the balance after an entry`() {
        val later = Movement(ING, LocalDate.of(2026, 11, 23), -1500, "PLN")
        val past = listOf(
            Movement(ING, LocalDate.of(2026, 10, 3), -120000, "PLN"),
            Movement(ING, LocalDate.of(2026, 10, 10), 80000, "PLN"),
        )
        val day = LocalDate.of(2026, 11, 30)

        val before = AccountBalances(listOf(entry(NOV_21, 500000)), listOf(later)).balance(ING, "PLN", day)
        val after = AccountBalances(listOf(entry(NOV_21, 500000)), listOf(later) + past).balance(ING, "PLN", day)

        assertEquals(498500L, before)
        assertEquals(before, after)
    }

    @Test
    fun `the latest entry before a day wins over earlier ones`() {
        val balances = AccountBalances(
            listOf(entry(LocalDate.of(2026, 11, 1), 400000), entry(LocalDate.of(2026, 11, 10), 520000)),
            listOf(
                Movement(ING, LocalDate.of(2026, 11, 5), -1000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 12), -2000, "PLN"),
            ),
        )

        assertEquals(399000L, balances.balance(ING, "PLN", LocalDate.of(2026, 11, 7)))
        assertEquals(518000L, balances.balance(ING, "PLN", LocalDate.of(2026, 11, 15)))
        assertEquals(LocalDate.of(2026, 11, 10), balances.latestEntryDate(ING))
    }

    @Test
    fun `each currency and account has its own balance, default currency first`() {
        val balances = AccountBalances(
            listOf(
                entry(NOV_21, 2000, "USD"),
                entry(NOV_21, 10000, "EUR"),
                entry(NOV_21, 50000, "PLN"),
                entry(NOV_21, 70000, "PLN", account = XTB),
            ),
            listOf(Movement(ING, LocalDate.of(2026, 11, 22), -500, "EUR")),
        )

        assertEquals(
            listOf(CurrencyAmount("PLN", 50000), CurrencyAmount("EUR", 9500), CurrencyAmount("USD", 2000)),
            balances.balances(ING, LocalDate.of(2026, 11, 30)),
        )
        assertEquals(listOf(CurrencyAmount("PLN", 70000)), balances.balances(XTB, LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun `a first entry adds what was there before the movements and a later one corrects the rest`() {
        val first = entry(LocalDate.of(2026, 11, 1), 400000)
        val second = entry(LocalDate.of(2026, 11, 10), 520000)
        val balances = AccountBalances(
            listOf(second, first),
            listOf(
                Movement(ING, LocalDate.of(2026, 10, 30), 100000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 1), -5000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 5), 100000, "PLN"),
                Movement(ING, LocalDate.of(2026, 11, 15), -1000, "PLN"),
            ),
        )

        assertEquals(
            listOf(
                // PLN 950 was recorded up to 1 Nov, so PLN 3,050 was there before.
                BalanceCorrection(first, isFirst = true, differenceMinor = 305000),
                // PLN 4,000 + PLN 1,000 received makes PLN 5,000, and the bank showed PLN 200 more.
                BalanceCorrection(second, isFirst = false, differenceMinor = 20000),
            ),
            balances.corrections(),
        )
    }

    @Test
    fun `merging adds the two balance histories together on every entry day`() {
        val cash = 10L
        val jar = 11L
        val entries = listOf(
            entry(LocalDate.of(2026, 11, 1), 30000, account = cash),
            entry(LocalDate.of(2026, 11, 10), 20000, account = jar),
            entry(LocalDate.of(2026, 11, 10), 99900, account = ING),
        )
        val movements = listOf(
            Movement(cash, LocalDate.of(2026, 11, 8), -2000, "PLN"),
            Movement(cash, LocalDate.of(2026, 11, 15), -3000, "PLN"),
            Movement(jar, LocalDate.of(2026, 11, 5), 5000, "PLN"),
            Movement(ING, LocalDate.of(2026, 11, 5), 7777, "PLN"),
        )

        val combined = combinedBalanceEntries(keptAccountId = cash, removedAccountId = jar, entries, movements)

        // 1 Nov: PLN 300 in cash and PLN 150 in the jar. 10 Nov: PLN 280 and PLN 200.
        assertEquals(
            listOf(
                BalanceEntryInput(cash, LocalDate.of(2026, 11, 1), 45000, "PLN"),
                BalanceEntryInput(cash, LocalDate.of(2026, 11, 10), 48000, "PLN"),
            ),
            combined,
        )

        // Once the jar's movements belong to cash, its balance is the sum of the two on any day.
        val merged = AccountBalances(
            combined.mapIndexed { i, it -> BalanceEntry(i.toLong(), it.accountId, it.date, it.amountMinor, it.currencyCode) },
            movements.filter { it.accountId != ING }.map { it.copy(accountId = cash) },
        )
        val before = AccountBalances(entries, movements)
        listOf(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 30)).forEach { day ->
            assertEquals(
                Math.addExact(before.balance(cash, "PLN", day), before.balance(jar, "PLN", day)),
                merged.balance(cash, "PLN", day),
            )
        }
    }

    @Test
    fun `when only one account has entries in a currency the other counts from zero`() {
        val kept = 10L
        val removed = 11L
        val entries = listOf(
            entry(LocalDate.of(2026, 11, 1), 30000, "PLN", account = kept),
            entry(LocalDate.of(2026, 11, 3), 5000, "EUR", account = removed),
            entry(LocalDate.of(2026, 11, 9), 6000, "EUR", account = removed),
        )
        val movements = listOf(
            Movement(kept, LocalDate.of(2026, 11, 2), 100, "EUR"),
            Movement(kept, LocalDate.of(2026, 11, 5), 50, "EUR"),
            Movement(removed, LocalDate.of(2026, 10, 30), -2000, "PLN"),
        )

        val combined = combinedBalanceEntries(kept, removed, entries, movements)

        assertEquals(
            listOf(
                BalanceEntryInput(kept, LocalDate.of(2026, 11, 1), 28000, "PLN"),
                BalanceEntryInput(kept, LocalDate.of(2026, 11, 3), 5100, "EUR"),
                BalanceEntryInput(kept, LocalDate.of(2026, 11, 9), 6150, "EUR"),
            ),
            combined,
        )
    }

    @Test
    fun `merging accounts without entries gives no entries`() {
        val movements = listOf(Movement(10, NOV_21, 100, "PLN"), Movement(11, NOV_21, 200, "PLN"))

        assertEquals(emptyList<BalanceEntryInput>(), combinedBalanceEntries(10, 11, emptyList(), movements))
    }

    @Test
    fun `an overflowing balance throws rather than wrapping`() {
        val balances = AccountBalances(
            listOf(entry(NOV_21, Long.MAX_VALUE)),
            listOf(Movement(ING, LocalDate.of(2026, 11, 22), 1, "PLN")),
        )

        assertThrows(ArithmeticException::class.java) { balances.balance(ING, "PLN", LocalDate.of(2026, 11, 30)) }
    }

    @Test
    fun `a transfer only the other account's statement recorded, after the newest entry, is unconfirmed`() {
        val imported = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 1, fromImportKey = "xtb-1")
        val balances = AccountBalances(listOf(entry(NOV_21.minusDays(1), 0)), emptyList())

        assertEquals(listOf(imported), balances.unconfirmedTransfers(ING, listOf(imported), hasAccountNumber = true))
        // The other side imported it, so for that side it's confirmed.
        assertEquals(emptyList<Transfer>(), balances.unconfirmedTransfers(XTB, listOf(imported), hasAccountNumber = true))
    }

    @Test
    fun `a transfer is confirmed by this account's statement, by hand entry on both sides, or by a later entry`() {
        val bothImported = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 1, fromImportKey = "xtb-1", toImportKey = "ing-1")
        val typed = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN").copy(id = 2)
        val beforeEntry = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 3, fromImportKey = "xtb-3", date = NOV_21.minusDays(2))
        val toItself = transfer(from = ING, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 4, fromImportKey = "ing-4")
        val balances = AccountBalances(listOf(entry(NOV_21.minusDays(1), 0)), emptyList())

        assertEquals(emptyList<Transfer>(), balances.unconfirmedTransfers(ING, listOf(bothImported, typed, beforeEntry, toItself), hasAccountNumber = true))
    }

    @Test
    fun `without an entry in the currency of its side a bank account's transfer is flagged, whatever its date`() {
        val imported = transfer(from = XTB, sent = 1000, to = ING, received = 25000, receivedCurrency = "EUR")
            .copy(id = 1, fromImportKey = "xtb-1", date = NOV_21.minusDays(30))
        val balances = AccountBalances(listOf(entry(NOV_21.minusDays(1), 0)), emptyList())

        assertEquals(listOf(imported), balances.unconfirmedTransfers(ING, listOf(imported), hasAccountNumber = true))
    }

    @Test
    fun `without an entry an account with no account number, such as cash, isn't flagged`() {
        val imported = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 1, fromImportKey = "xtb-1")
        val balances = AccountBalances(emptyList(), emptyList())

        assertEquals(emptyList<Transfer>(), balances.unconfirmedTransfers(ING, listOf(imported), hasAccountNumber = false))
    }

    @Test
    fun `with an entry the account number doesn't matter`() {
        val imported = transfer(from = XTB, sent = 1000, to = ING, received = 1000, receivedCurrency = "PLN")
            .copy(id = 1, fromImportKey = "xtb-1")
        val balances = AccountBalances(listOf(entry(NOV_21.minusDays(1), 0)), emptyList())

        assertEquals(listOf(imported), balances.unconfirmedTransfers(ING, listOf(imported), hasAccountNumber = false))
    }

    private fun entry(date: LocalDate, amount: Long, currency: String = "PLN", account: Long = ING) =
        BalanceEntry(id = 0, accountId = account, date = date, amountMinor = amount, currencyCode = currency)

    private fun transaction(type: TransactionType, amount: Long) = Transaction(
        id = 0,
        title = "Wpis",
        type = type,
        amountMinor = amount,
        currencyCode = "PLN",
        date = NOV_21,
        accountId = ING,
        accountName = "ING",
        categoryId = 1,
        categoryName = "Kategoria",
        groupId = null,
        groupName = null,
    )

    private fun transfer(from: Long, sent: Long, to: Long, received: Long, receivedCurrency: String) = Transfer(
        id = 0,
        title = null,
        date = NOV_21,
        fromAccountId = from,
        fromAccountName = "ING",
        sentAmountMinor = sent,
        sentCurrencyCode = "PLN",
        toAccountId = to,
        toAccountName = "XTB",
        receivedAmountMinor = received,
        receivedCurrencyCode = receivedCurrency,
    )

    private companion object {
        const val ING = 1L
        const val XTB = 2L
        val NOV_21: LocalDate = LocalDate.of(2026, 11, 21)
    }
}
