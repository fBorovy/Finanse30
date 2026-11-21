package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transfer
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class InvestmentsTest {

    private val bank = Source(1, "ING", isInvestment = false)
    private val cash = Source(2, "Gotówka", isInvestment = false)
    private val xtbPln = Source(3, "XTB PLN", isInvestment = true)
    private val xtbEur = Source(4, "XTB EUR", isInvestment = true)
    private val sources = listOf(bank, cash, xtbPln, xtbEur)

    @Test
    fun `only investment accounts are listed, in the order given, even without transfers`() {
        val summary = summarizeInvestments(sources, emptyList())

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
        val summary = summarizeInvestments(
            sources,
            listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(cash, 50000, "PLN", xtbPln),
                transfer(xtbPln, 30000, "PLN", bank),
            ),
        )

        val account = summary.accounts.single { it.source == xtbPln }
        assertEquals(listOf(CurrencyAmount("PLN", 150000)), account.paidIn)
        assertEquals(listOf(CurrencyAmount("PLN", 30000)), account.withdrawn)
        assertEquals(listOf(CurrencyAmount("PLN", 120000)), account.net)
        assertEquals(listOf(CurrencyAmount("PLN", 120000)), summary.totalNet)
    }

    @Test
    fun `money that changes currency counts in the currency the account received`() {
        val summary = summarizeInvestments(
            sources,
            listOf(transfer(bank, 43000, "PLN", xtbEur, received = 10000, receivedCurrency = "EUR")),
        )

        val account = summary.accounts.single { it.source == xtbEur }
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), account.paidIn)
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), summary.totalNet)
    }

    @Test
    fun `a withdrawal counts in the currency the account sent`() {
        val summary = summarizeInvestments(
            sources,
            listOf(transfer(xtbEur, 5000, "EUR", bank, received = 21000, receivedCurrency = "PLN")),
        )

        assertEquals(listOf(CurrencyAmount("EUR", 5000)), summary.accounts.single { it.source == xtbEur }.withdrawn)
        assertEquals(listOf(CurrencyAmount("EUR", -5000)), summary.totalNet)
    }

    @Test
    fun `a transfer between investment accounts counts for each account but not in the total`() {
        val summary = summarizeInvestments(
            sources,
            listOf(
                transfer(bank, 100000, "PLN", xtbPln),
                transfer(xtbPln, 43000, "PLN", xtbEur, received = 10000, receivedCurrency = "EUR"),
            ),
        )

        val pln = summary.accounts.single { it.source == xtbPln }
        val eur = summary.accounts.single { it.source == xtbEur }
        assertEquals(listOf(CurrencyAmount("PLN", 57000)), pln.net)
        assertEquals(listOf(CurrencyAmount("EUR", 10000)), eur.net)
        assertEquals(listOf(CurrencyAmount("PLN", 100000)), summary.totalNet)
    }

    @Test
    fun `transfers between ordinary sources are ignored`() {
        val summary = summarizeInvestments(sources, listOf(transfer(bank, 20000, "PLN", cash)))

        summary.accounts.forEach { assertEquals(emptyList<CurrencyAmount>(), it.paidIn) }
        assertEquals(emptyList<CurrencyAmount>(), summary.totalNet)
    }

    @Test
    fun `a fully withdrawn account keeps a zero net and currencies are ordered PLN first`() {
        val summary = summarizeInvestments(
            sources,
            listOf(
                transfer(bank, 2000, "USD", xtbPln),
                transfer(bank, 1000, "EUR", xtbPln),
                transfer(bank, 5000, "PLN", xtbPln),
                transfer(xtbPln, 5000, "PLN", bank),
            ),
        )

        assertEquals(
            listOf(CurrencyAmount("PLN", 0), CurrencyAmount("EUR", 1000), CurrencyAmount("USD", 2000)),
            summary.accounts.single { it.source == xtbPln }.net,
        )
    }

    @Test
    fun `an overflowing sum throws rather than wrapping`() {
        val transfers = listOf(
            transfer(bank, Long.MAX_VALUE, "PLN", xtbPln),
            transfer(bank, 1, "PLN", xtbPln),
        )

        assertThrows(ArithmeticException::class.java) { summarizeInvestments(sources, transfers) }
    }

    private fun transfer(
        from: Source,
        sent: Long,
        sentCurrency: String,
        to: Source,
        received: Long = sent,
        receivedCurrency: String = sentCurrency,
    ) = Transfer(
        id = 0,
        title = null,
        date = LocalDate.of(2026, 11, 21),
        fromSourceId = from.id,
        fromSourceName = from.name,
        sentAmountMinor = sent,
        sentCurrencyCode = sentCurrency,
        toSourceId = to.id,
        toSourceName = to.name,
        receivedAmountMinor = received,
        receivedCurrencyCode = receivedCurrency,
    )
}
