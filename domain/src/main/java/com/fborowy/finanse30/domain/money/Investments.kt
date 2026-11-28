package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.Account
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
    val account: Account,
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
    /** In the order of the accounts given. */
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
 * Sums the transfers into and out of each investment account in [accounts], and compares them with
 * the account's value on [today] from [balances]. Ordinary accounts are left out. Throws
 * [ArithmeticException] rather than returning a wrong total if a sum overflows.
 */
fun summarizeInvestments(
    accounts: List<Account>,
    transfers: List<Transfer>,
    balances: AccountBalances,
    today: LocalDate,
): InvestmentSummary {
    val investments = accounts.filter { it.isInvestment }
    val investmentIds = investments.map { it.id }.toSet()

    val accounts = investments.map { account ->
        val paidIn = sumByCurrency(transfers.filter { it.toAccountId == account.id }.map { it.received() })
        val withdrawn = sumByCurrency(transfers.filter { it.fromAccountId == account.id }.map { it.sent() })
        val net = sumByCurrency(paidIn + withdrawn.map { it.negated() })
        val value = balances.enteredBalances(account.id, today)
        InvestmentAccount(
            account = account,
            paidIn = paidIn,
            withdrawn = withdrawn,
            net = net,
            value = value,
            valueDate = balances.latestEntryDate(account.id),
            gain = value.map { gainOf(it, net.amountIn(it.currencyCode)) },
        )
    }

    val fromOutside = transfers.filterNot { it.fromAccountId in investmentIds && it.toAccountId in investmentIds }
    val totalNet = sumByCurrency(
        fromOutside.filter { it.toAccountId in investmentIds }.map { it.received() } +
            fromOutside.filter { it.fromAccountId in investmentIds }.map { it.sent().negated() },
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

/**
 * An investment account's numbers converted into one currency: [value] at the newest rates, and
 * each transfer in [paidIn], [withdrawn] and so [net] at its own date's rate, so [gain] includes what
 * rates changed since the money went in. [value] and [gain] are null without a balance entry.
 */
data class ConvertedInvestment(
    val paidIn: CurrencyAmount,
    val withdrawn: CurrencyAmount,
    val net: CurrencyAmount,
    val value: CurrencyAmount? = null,
    val gain: CurrencyGain? = null,
)

/**
 * [InvestmentSummary] converted into one currency. [accounts] has each investment account whose
 * rates are all known, by id; [totals] is null unless every account's are.
 */
data class ConvertedInvestmentSummary(
    val accounts: Map<Long, ConvertedInvestment>,
    val totals: ConvertedInvestmentTotals?,
)

/** As in [InvestmentSummary]: [net] leaves out transfers between investment accounts. */
data class ConvertedInvestmentTotals(
    val net: CurrencyAmount,
    val value: CurrencyAmount? = null,
    val gain: CurrencyGain? = null,
)

/**
 * [summarizeInvestments] in [currencyCode]: values at the newest of [rates], transfers at their own
 * dates' rates. Throws [ArithmeticException] rather than returning a wrong total if a sum overflows.
 */
fun convertInvestments(
    accounts: List<Account>,
    transfers: List<Transfer>,
    balances: AccountBalances,
    today: LocalDate,
    rates: Rates,
    currencyCode: String,
): ConvertedInvestmentSummary {
    val investments = accounts.filter { it.isInvestment }
    val investmentIds = investments.map { it.id }.toSet()

    // Each transfer's side in [currencyCode] at its date; null when a rate is missing.
    fun sumOf(sides: List<Pair<CurrencyAmount, LocalDate>>): Long? {
        var sum = 0L
        for ((amount, date) in sides) {
            sum = Math.addExact(sum, rates.convert(amount, date, currencyCode) ?: return null)
        }
        return sum
    }

    val converted = investments.mapNotNull { account ->
        val paidIn = sumOf(transfers.filter { it.toAccountId == account.id }.map { it.received() to it.date })
            ?: return@mapNotNull null
        val withdrawn = sumOf(transfers.filter { it.fromAccountId == account.id }.map { it.sent() to it.date })
            ?: return@mapNotNull null
        val net = Math.subtractExact(paidIn, withdrawn)
        val entered = balances.enteredBalances(account.id, today)
        val value = if (entered.isEmpty()) {
            null
        } else {
            entered.fold(0L) { sum, amount ->
                Math.addExact(sum, rates.convertAtLatest(amount, currencyCode) ?: return@mapNotNull null)
            }
        }
        account.id to ConvertedInvestment(
            paidIn = CurrencyAmount(currencyCode, paidIn),
            withdrawn = CurrencyAmount(currencyCode, withdrawn),
            net = CurrencyAmount(currencyCode, net),
            value = value?.let { CurrencyAmount(currencyCode, it) },
            gain = value?.let { gainOf(CurrencyAmount(currencyCode, it), net) },
        )
    }.toMap()

    if (converted.size < investments.size) return ConvertedInvestmentSummary(converted, totals = null)

    val fromOutside = transfers.filterNot { it.fromAccountId in investmentIds && it.toAccountId in investmentIds }
    val paidIn = sumOf(fromOutside.filter { it.toAccountId in investmentIds }.map { it.received() to it.date })
    val withdrawn = sumOf(fromOutside.filter { it.fromAccountId in investmentIds }.map { it.sent() to it.date })
    if (paidIn == null || withdrawn == null) return ConvertedInvestmentSummary(converted, totals = null)

    // As in summarizeInvestments, the gain is measured against the net money of the accounts with a value.
    val withValue = converted.values.filter { it.value != null }
    val totalValue = withValue.takeIf { it.isNotEmpty() }
        ?.fold(0L) { sum, account -> Math.addExact(sum, account.value!!.amountMinor) }
    val netWithValue = withValue.fold(0L) { sum, account -> Math.addExact(sum, account.net.amountMinor) }
    return ConvertedInvestmentSummary(
        accounts = converted,
        totals = ConvertedInvestmentTotals(
            net = CurrencyAmount(currencyCode, Math.subtractExact(paidIn, withdrawn)),
            value = totalValue?.let { CurrencyAmount(currencyCode, it) },
            gain = totalValue?.let { gainOf(CurrencyAmount(currencyCode, it), netWithValue) },
        ),
    )
}
