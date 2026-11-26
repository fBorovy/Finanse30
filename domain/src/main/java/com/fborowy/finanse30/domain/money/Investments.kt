package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transfer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * What an account gained in one currency: its value minus the net money put in. [basisPoints] is
 * the gain as hundredths of a percent of that net money, or null when nothing (or less than
 * nothing) was put in, because a percentage of that means nothing.
 */
data class CurrencyGain(val currencyCode: String, val amountMinor: Long, val basisPoints: Long?)

/**
 * What was put into and taken out of one investment account, and what it is worth, per currency.
 * Each list has the default currency first, then the others by code.
 */
data class InvestmentAccount(
    val source: Source,
    /** Transfers the account received, in the currency it received them. */
    val paidIn: List<CurrencyAmount>,
    /** Transfers the account sent, in the currency it sent them. */
    val withdrawn: List<CurrencyAmount>,
    /** [paidIn] minus [withdrawn]. */
    val net: List<CurrencyAmount>,
    /** The balance today in each currency the account has a balance entry in; empty without one. */
    val value: List<CurrencyAmount> = emptyList(),
    /** The date of the newest balance entry, or null without one. */
    val valueDate: LocalDate? = null,
    /** For each currency in [value]. */
    val gain: List<CurrencyGain> = emptyList(),
)

data class InvestmentSummary(
    /** In the order of the sources given. */
    val accounts: List<InvestmentAccount>,
    /**
     * Net money put into all investment accounts together. Transfers between two investment
     * accounts are left out, because they move money that was already invested.
     */
    val totalNet: List<CurrencyAmount>,
    /** The sum of the accounts' values. */
    val totalValue: List<CurrencyAmount> = emptyList(),
    /**
     * The sum of the accounts' gains, measured against the sum of their own net money. Adding up
     * per account keeps a move between two of them from looking like a gain in one currency and a
     * loss in the other.
     */
    val totalGain: List<CurrencyGain> = emptyList(),
    /** How many accounts have no balance entry, and so are missing from the value and gain. */
    val accountsWithoutValue: Int = 0,
)

/**
 * Sums the transfers into and out of each investment account in [sources], and compares them with
 * the account's value on [today] from [balances]. Ordinary sources are left out. Throws
 * [ArithmeticException] rather than returning a wrong total if a sum overflows.
 */
fun summarizeInvestments(
    sources: List<Source>,
    transfers: List<Transfer>,
    balances: SourceBalances,
    today: LocalDate,
): InvestmentSummary {
    val investments = sources.filter { it.isInvestment }
    val investmentIds = investments.map { it.id }.toSet()

    val accounts = investments.map { source ->
        val paidIn = sumByCurrency(transfers.filter { it.toSourceId == source.id }.map { it.received() })
        val withdrawn = sumByCurrency(transfers.filter { it.fromSourceId == source.id }.map { it.sent() })
        val net = sumByCurrency(paidIn + withdrawn.map { it.negated() })
        val value = balances.enteredBalances(source.id, today)
        InvestmentAccount(
            source = source,
            paidIn = paidIn,
            withdrawn = withdrawn,
            net = net,
            value = value,
            valueDate = balances.latestEntryDate(source.id),
            gain = value.map { gainOf(it, net.amountIn(it.currencyCode)) },
        )
    }

    val fromOutside = transfers.filterNot { it.fromSourceId in investmentIds && it.toSourceId in investmentIds }
    val totalNet = sumByCurrency(
        fromOutside.filter { it.toSourceId in investmentIds }.map { it.received() } +
            fromOutside.filter { it.fromSourceId in investmentIds }.map { it.sent().negated() },
    )

    val totalValue = sumByCurrency(accounts.flatMap { it.value })
    // The net money of the accounts with a value, in the currencies they have a value in.
    val netWithValue = sumByCurrency(
        accounts.flatMap { account -> account.value.map { CurrencyAmount(it.currencyCode, account.net.amountIn(it.currencyCode)) } },
    )
    val totalGain = totalValue.map { gainOf(it, netWithValue.amountIn(it.currencyCode)) }

    return InvestmentSummary(
        accounts = accounts,
        totalNet = totalNet,
        totalValue = totalValue,
        totalGain = totalGain,
        accountsWithoutValue = accounts.count { it.value.isEmpty() },
    )
}

private fun gainOf(value: CurrencyAmount, netMinor: Long): CurrencyGain {
    val gain = Math.subtractExact(value.amountMinor, netMinor)
    val basisPoints = if (netMinor > 0) {
        BigDecimal.valueOf(gain).multiply(BigDecimal.valueOf(10_000))
            .divide(BigDecimal.valueOf(netMinor), 0, RoundingMode.HALF_UP)
            .longValueExact()
    } else {
        null
    }
    return CurrencyGain(value.currencyCode, gain, basisPoints)
}

private fun List<CurrencyAmount>.amountIn(currencyCode: String): Long =
    firstOrNull { it.currencyCode == currencyCode }?.amountMinor ?: 0

private fun Transfer.received() = CurrencyAmount(receivedCurrencyCode, receivedAmountMinor)

private fun Transfer.sent() = CurrencyAmount(sentCurrencyCode, sentAmountMinor)

private fun CurrencyAmount.negated() = copy(amountMinor = Math.negateExact(amountMinor))
