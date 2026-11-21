package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transfer

/**
 * What was put into and taken out of one investment account, per currency. Each list has the
 * default currency first, then the others by code, and is empty when there were no transfers.
 */
data class InvestmentAccount(
    val source: Source,
    /** Transfers the account received, in the currency it received them. */
    val paidIn: List<CurrencyAmount>,
    /** Transfers the account sent, in the currency it sent them. */
    val withdrawn: List<CurrencyAmount>,
    /** [paidIn] minus [withdrawn]. */
    val net: List<CurrencyAmount>,
)

data class InvestmentSummary(
    /** In the order of the sources given. */
    val accounts: List<InvestmentAccount>,
    /**
     * Net money put into all investment accounts together. Transfers between two investment
     * accounts are left out, because they move money that was already invested.
     */
    val totalNet: List<CurrencyAmount>,
)

/**
 * Sums the transfers into and out of each investment account in [sources]. Ordinary sources are
 * left out. Throws [ArithmeticException] rather than returning a wrong total if a sum overflows.
 */
fun summarizeInvestments(sources: List<Source>, transfers: List<Transfer>): InvestmentSummary {
    val investments = sources.filter { it.isInvestment }
    val investmentIds = investments.map { it.id }.toSet()

    val accounts = investments.map { source ->
        val paidIn = sumByCurrency(transfers.filter { it.toSourceId == source.id }.map { it.received() })
        val withdrawn = sumByCurrency(transfers.filter { it.fromSourceId == source.id }.map { it.sent() })
        InvestmentAccount(source, paidIn, withdrawn, net = sumByCurrency(paidIn + withdrawn.map { it.negated() }))
    }

    val fromOutside = transfers.filterNot { it.fromSourceId in investmentIds && it.toSourceId in investmentIds }
    val totalNet = sumByCurrency(
        fromOutside.filter { it.toSourceId in investmentIds }.map { it.received() } +
            fromOutside.filter { it.fromSourceId in investmentIds }.map { it.sent().negated() },
    )
    return InvestmentSummary(accounts, totalNet)
}

private fun Transfer.received() = CurrencyAmount(receivedCurrencyCode, receivedAmountMinor)

private fun Transfer.sent() = CurrencyAmount(sentCurrencyCode, sentAmountMinor)

private fun CurrencyAmount.negated() = copy(amountMinor = Math.negateExact(amountMinor))
