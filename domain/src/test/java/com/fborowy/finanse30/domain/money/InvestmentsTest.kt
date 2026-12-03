package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.Transfer
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class InvestmentsTest {

    private val bank = Account(1, "ING", isInvestment = false)
    private val cash = Account(2, "Gotówka", isInvestment = false)
    private val xtbPln = Account(3, "XTB PLN", isInvestment = true)
    private val xtbEur = Account(4, "XTB EUR", isInvestment = true)
    private val accounts = listOf(bank, cash, xtbPln, xtbEur)

    @Test
    fun `only investment accounts are listed, in the order given, even without transfers`() {
        val summary = summarize(emptyList())

        assertEquals(
            listOf(
                InvestmentAccount(xtbPln, emptyList(), emptyList(), emptyList()),
                InvestmentAccount(xtbEur, emptyList(), emptyList(), emptyList()),
            ),
            summary.accounts,
        )
        assertEquals(emptyList<CurrencyAmount>(), summary.totalNet)
    }

    @Test
    fun `transfers in are paid in and transfers out are withdrawn`() {
        val summary = summarize(
            listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(cash, 50000, "PLN", xtbPln),
                transfer(xtbPln, 30000, "PLN", bank),
            ),
        )

        val account = summary.accounts.single { it.account == xtbPln }
        assertEquals(listOf(CurrencyAmount("PLN", 150000)), account.paidIn)
        assertEquals(listOf(CurrencyAmount("PLN", 30000)), account.withdrawn)
        assertEquals(listOf(CurrencyAmount("PLN", 120000)), account.net)
        assertEquals(listOf(CurrencyAmount("PLN", 120000)), summary.totalNet)
    }

    @Test
    fun `money that changes currency counts in the currency the account received`() {
        val summary = summarize(
            listOf(transfer(bank, 43000, "PLN", xtbEur, received = 10000, receivedCurrency = "EUR")),
        )

        val account = summary.accounts.single { it.account == xtbEur }
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), account.paidIn)
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), summary.totalNet)
    }

    @Test
    fun `a withdrawal counts in the currency the account sent`() {
        val summary = summarize(
            listOf(transfer(xtbEur, 5000, "EUR", bank, received = 21000, receivedCurrency = "PLN")),
        )

        assertEquals(listOf(CurrencyAmount("EUR", 5000)), summary.accounts.single { it.account == xtbEur }.withdrawn)
        assertEquals(listOf(CurrencyAmount("EUR", -5000)), summary.totalNet)
    }

    @Test
    fun `a transfer between investment accounts counts for each account but not in the total`() {
        val summary = summarize(
            listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(xtbPln, 43000, "PLN", xtbEur, received = 10000, receivedCurrency = "EUR"),
            ),
        )

        val pln = summary.accounts.single { it.account == xtbPln }
        val eur = summary.accounts.single { it.account == xtbEur }
        assertEquals(listOf(CurrencyAmount("PLN", 57000)), pln.net)
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), eur.net)
        assertEquals(listOf(CurrencyAmount("PLN", 100000)), summary.totalNet)
    }

    @Test
    fun `transfers between ordinary accounts are ignored`() {
        val summary = summarize(listOf(transfer(bank, 20000, "PLN", cash)))

        summary.accounts.forEach { assertEquals(emptyList<CurrencyAmount>(), it.paidIn) }
        assertEquals(emptyList<CurrencyAmount>(), summary.totalNet)
    }

    @Test
    fun `a fully withdrawn account keeps a zero net and currencies are ordered PLN first`() {
        val summary = summarize(
            listOf(
                transfer(bank, 2000, "USD", xtbPln),
                transfer(bank, 1000, "EUR", xtbPln),
                transfer(bank, 5000, "PLN", xtbPln),
                transfer(xtbPln, 5000, "PLN", bank),
            ),
        )

        assertEquals(
            listOf(CurrencyAmount("PLN", 0), CurrencyAmount("EUR", 1000), CurrencyAmount("USD", 2000)),
            summary.accounts.single { it.account == xtbPln }.net,
        )
    }

    @Test
    fun `an overflowing sum throws rather than wrapping`() {
        val transfers = listOf(
            transfer(bank, Long.MAX_VALUE, "PLN", xtbPln),
            transfer(bank, 1, "PLN", xtbPln),
        )

        assertThrows(ArithmeticException::class.java) { summarize(transfers) }
    }

    @Test
    fun `an account without a balance entry has no value or gain and is counted as missing`() {
        val summary = summarize(listOf(transfer(bank, 100000, "PLN", xtbPln)))

        val account = summary.accounts.single { it.account == xtbPln }
        assertEquals(emptyList<CurrencyAmount>(), account.value)
        assertEquals(null, account.valueDate)
        assertEquals(emptyList<CurrencyGain>(), account.gain)
        assertEquals(2, summary.accountsWithoutValue)
        assertEquals(emptyList<CurrencyAmount>(), summary.totalValue)
    }

    @Test
    fun `the gain is the value minus the net money put in, also as a percentage`() {
        val summary = summarize(
            listOf(transfer(bank, 100000, "PLN", xtbPln), transfer(xtbPln, 20000, "PLN", bank)),
            entries = listOf(entry(xtbPln, LocalDate.of(2026, 11, 25), 92000, "PLN")),
        )

        val account = summary.accounts.single { it.account == xtbPln }
        assertEquals(listOf(CurrencyAmount("PLN", 92000)), account.value)
        assertEquals(LocalDate.of(2026, 11, 25), account.valueDate)
        // PLN 920 against PLN 800 put in: PLN 120, which is 15% of it.
        assertEquals(listOf(CurrencyGain("PLN", 12000, 1500)), account.gain)
    }

    @Test
    fun `money put in after the value was entered adds to the value but not to the gain`() {
        val summary = summarize(
            listOf(transfer(bank, 50000, "PLN", xtbPln, date = LocalDate.of(2026, 11, 28))),
            entries = listOf(entry(xtbPln, LocalDate.of(2026, 11, 25), 0, "PLN")),
        )

        val account = summary.accounts.single { it.account == xtbPln }
        assertEquals(listOf(CurrencyAmount("PLN", 50000)), account.value)
        assertEquals(listOf(CurrencyGain("PLN", 0, 0)), account.gain)
    }

    @Test
    fun `a loss is negative`() {
        val summary = summarize(
            listOf(transfer(bank, 100000, "PLN", xtbPln)),
            entries = listOf(entry(xtbPln, LocalDate.of(2026, 11, 25), 90000, "PLN")),
        )

        assertEquals(listOf(CurrencyGain("PLN", -10000, -1000)), summary.accounts.single { it.account == xtbPln }.gain)
    }

    @Test
    fun `there is no percentage without net money put in`() {
        val summary = summarize(
            listOf(transfer(bank, 10000, "PLN", xtbPln), transfer(xtbPln, 30000, "PLN", bank)),
            entries = listOf(
                entry(xtbPln, LocalDate.of(2026, 11, 25), 5000, "PLN"),
                entry(xtbEur, LocalDate.of(2026, 11, 25), 0, "EUR"),
            ),
        )

        // PLN 50 left after taking out PLN 200 more than was put in: still a gain of PLN 250.
        assertEquals(listOf(CurrencyGain("PLN", 25000, null)), summary.accounts.single { it.account == xtbPln }.gain)
        assertEquals(listOf(CurrencyGain("EUR", 0, null)), summary.accounts.single { it.account == xtbEur }.gain)
    }

    @Test
    fun `the total gain adds up each account, so a move between them is not a gain or a loss`() {
        val summary = summarize(
            listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(xtbPln, 43000, "PLN", xtbEur, received = 10000, receivedCurrency = "EUR"),
            ),
            entries = listOf(
                entry(xtbPln, LocalDate.of(2026, 11, 25), 60000, "PLN"),
                entry(xtbEur, LocalDate.of(2026, 11, 25), 11000, "EUR"),
            ),
        )

        assertEquals(listOf(CurrencyAmount("PLN", 60000), CurrencyAmount("EUR", 11000)), summary.totalValue)
        // In PLN: 600 against 570 left in the account; EUR: 110 € against 100 € moved there.
        assertEquals(
            listOf(CurrencyGain("PLN", 3000, 526), CurrencyGain("EUR", 1000, 1000)),
            summary.totalGain,
        )
        assertEquals(0, summary.accountsWithoutValue)
    }

    @Test
    fun `percentages are rounded half up to hundredths of a percent`() {
        val summary = summarize(
            listOf(transfer(bank, 30000, "PLN", xtbPln)),
            entries = listOf(entry(xtbPln, LocalDate.of(2026, 11, 25), 30001, "PLN")),
        )

        // PLN 0.01 on PLN 300 is 0.0033%, which rounds to 0.
        assertEquals(listOf(CurrencyGain("PLN", 1, 0)), summary.accounts.single { it.account == xtbPln }.gain)
    }

    // The euro was PLN 4.00 before the transfers of 21 November and PLN 4.50 in the newest table.
    private val rates = Rates(
        listOf(
            ExchangeRate("EUR", LocalDate.of(2026, 11, 20), BigDecimal("4.00")),
            ExchangeRate("EUR", LocalDate.of(2026, 11, 28), BigDecimal("4.50")),
        ),
    )

    private fun convert(transfers: List<Transfer>, entries: List<BalanceEntry>): ConvertedInvestmentSummary =
        convertInvestments(accounts, transfers, AccountBalances(entries, movementsOf(emptyList(), transfers)), TODAY, rates, "PLN")

    @Test
    fun `converted, money in counts at its day's rate and the value at the newest, so the rate's rise is gain`() {
        val summary = convert(
            transfers = listOf(
                transfer(bank, 400000, "PLN", xtbEur, received = 100000, receivedCurrency = "EUR"),
                transfer(bank, 100000, "PLN", xtbPln),
            ),
            entries = listOf(
                entry(xtbEur, LocalDate.of(2026, 11, 29), 100000, "EUR"),
                entry(xtbPln, LocalDate.of(2026, 11, 29), 110000, "PLN"),
            ),
        )

        // 1,000 EUR went in as PLN 4,000 and is worth PLN 4,500 now.
        assertEquals(
            ConvertedInvestment(
                paidIn = CurrencyAmount("PLN", 400000),
                withdrawn = CurrencyAmount("PLN", 0),
                net = CurrencyAmount("PLN", 400000),
                value = CurrencyAmount("PLN", 450000),
                gain = CurrencyGain("PLN", 50000, basisPoints = 1250),
            ),
            summary.accounts[xtbEur.id],
        )
        assertEquals(CurrencyGain("PLN", 10000, basisPoints = 1000), summary.accounts[xtbPln.id]?.gain)
        assertEquals(
            ConvertedInvestmentTotals(
                net = CurrencyAmount("PLN", 500000),
                value = CurrencyAmount("PLN", 560000),
                gain = CurrencyGain("PLN", 60000, basisPoints = 1200),
            ),
            summary.totals,
        )
    }

    @Test
    fun `an account missing a rate is left out, and so are the totals`() {
        val summary = convert(
            transfers = listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(bank, 50000, "GBP", xtbEur),
            ),
            entries = emptyList(),
        )

        assertEquals(setOf(xtbPln.id), summary.accounts.keys)
        assertEquals(null, summary.accounts[xtbPln.id]?.value)
        assertEquals(null, summary.totals)
    }

    private fun summarize(
        transfers: List<Transfer>,
        entries: List<BalanceEntry> = emptyList(),
    ): InvestmentSummary =
        summarizeInvestments(accounts, transfers, AccountBalances(entries, movementsOf(emptyList(), transfers)), TODAY)

    private fun entry(account: Account, date: LocalDate, amount: Long, currency: String) =
        BalanceEntry(id = 0, accountId = account.id, date = date, amountMinor = amount, currencyCode = currency)

    private fun transfer(
        from: Account,
        sent: Long,
        sentCurrency: String,
        to: Account,
        received: Long = sent,
        receivedCurrency: String = sentCurrency,
        date: LocalDate = LocalDate.of(2026, 11, 21),
    ) = Transfer(
        id = 0,
        title = null,
        date = date,
        fromAccountId = from.id,
        fromAccountName = from.name,
        sentAmountMinor = sent,
        sentCurrencyCode = sentCurrency,
        toAccountId = to.id,
        toAccountName = to.name,
        receivedAmountMinor = received,
        receivedCurrencyCode = receivedCurrency,
    )

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2026, 11, 30)
    }
}
