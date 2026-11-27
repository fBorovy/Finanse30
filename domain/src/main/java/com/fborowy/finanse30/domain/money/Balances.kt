package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import java.time.LocalDate

/** Money that came into (positive) or left (negative) an account on a day. */
data class Movement(
    val accountId: Long,
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
)

/** Incomes, expenses and both sides of transfers as movements of their accounts. */
fun movementsOf(transactions: List<Transaction>, transfers: List<Transfer>): List<Movement> =
    transactions.map {
        val signed = if (it.type == TransactionType.INCOME) it.amountMinor else Math.negateExact(it.amountMinor)
        Movement(it.accountId, it.date, signed, it.currencyCode)
    } + transfers.flatMap {
        listOf(
            Movement(it.fromAccountId, it.date, Math.negateExact(it.sentAmountMinor), it.sentCurrencyCode),
            Movement(it.toAccountId, it.date, it.receivedAmountMinor, it.receivedCurrencyCode),
        )
    }

/**
 * The balance entries [keptAccountId] should have after [removedAccountId]'s movements move to it,
 * so that its balance is the two accounts' balances added together.
 *
 * In each currency either account has entries in, there is one entry on every day either of them
 * had one, worth the sum of both balances that day. An account without entries in the currency is
 * counted from 0. [entries] and [movements] may include other accounts, which are ignored.
 */
fun combinedBalanceEntries(
    keptAccountId: Long,
    removedAccountId: Long,
    entries: List<BalanceEntry>,
    movements: List<Movement>,
): List<BalanceEntryInput> {
    val ids = setOf(keptAccountId, removedAccountId)
    val relevant = entries.filter { it.accountId in ids }
    val balances = AccountBalances(relevant, movements.filter { it.accountId in ids })
    return relevant.groupBy { it.currencyCode }.flatMap { (currencyCode, inCurrency) ->
        inCurrency.map { it.date }.distinct().sorted().map { date ->
            val amount = Math.addExact(
                balances.balance(keptAccountId, currencyCode, date),
                balances.balance(removedAccountId, currencyCode, date),
            )
            BalanceEntryInput(keptAccountId, date, amount, currencyCode)
        }
    }
}

/**
 * A balance entry seen against the movements recorded before it. [differenceMinor] is what the
 * entry adds to the calculated balance: for an account's first entry in a currency
 * ([isFirst]) that is the money it held before its recorded movements, and for a later one it
 * corrects what the calculation missed.
 */
data class BalanceCorrection(
    val entry: BalanceEntry,
    val isFirst: Boolean,
    val differenceMinor: Long,
)

/**
 * Balances of every account, calculated from the user's balance entries and movements. An entry is
 * the balance at the end of its day, so movements on that day are already in it. The balance on
 * another day counts forward from the latest entry before it, or back from the earliest entry if
 * there is none, so movements added for the past don't change a balance after an entry. An account
 * without entries in a currency held nothing in it before its movements.
 *
 * Throws [ArithmeticException] rather than returning a wrong balance if a sum overflows.
 */
class AccountBalances(entries: List<BalanceEntry>, movements: List<Movement>) {

    private val entriesByAccount: Map<Pair<Long, String>, List<BalanceEntry>> =
        entries.groupBy { it.accountId to it.currencyCode }.mapValues { (_, list) -> list.sortedBy { it.date } }

    private val movementsByAccount: Map<Pair<Long, String>, List<Movement>> =
        movements.groupBy { it.accountId to it.currencyCode }

    /** The balance at the end of [date]. */
    fun balance(accountId: Long, currencyCode: String, date: LocalDate): Long {
        val key = accountId to currencyCode
        val movements = movementsByAccount[key].orEmpty()
        val entries = entriesByAccount[key] ?: return movements.filter { !it.date.isAfter(date) }.sumOf()
        val before = entries.lastOrNull { !it.date.isAfter(date) }
        return if (before != null) {
            Math.addExact(before.amountMinor, sumBetween(movements, after = before.date, upTo = date))
        } else {
            val first = entries.first()
            Math.subtractExact(first.amountMinor, sumBetween(movements, after = date, upTo = first.date))
        }
    }

    /**
     * The balance in each currency the account has an entry or movements in, default currency first.
     * An account with neither has 0 in the default currency.
     */
    fun balances(accountId: Long, date: LocalDate): List<CurrencyAmount> {
        val codes = (entriesByAccount.keys + movementsByAccount.keys).filter { it.first == accountId }.map { it.second }
        if (codes.isEmpty()) return listOf(CurrencyAmount(DEFAULT_CURRENCY_CODE, 0))
        return sumByCurrency(codes.distinct().map { CurrencyAmount(it, balance(accountId, it, date)) })
    }

    /** The balance in each currency the account has an entry in, default currency first. */
    fun enteredBalances(accountId: Long, date: LocalDate): List<CurrencyAmount> =
        sumByCurrency(
            entriesByAccount.keys
                .filter { it.first == accountId }
                .map { (_, code) -> CurrencyAmount(code, balance(accountId, code, date)) },
        )

    /** Whether the account has an entry in [currencyCode], so its balance in it is known. */
    fun hasEntry(accountId: Long, currencyCode: String): Boolean = (accountId to currencyCode) in entriesByAccount

    /** Whether any money moved into or out of the account in [currencyCode]. */
    fun hasMovements(accountId: Long, currencyCode: String): Boolean = (accountId to currencyCode) in movementsByAccount

    /**
     * [transfers] to or from [accountId] that only the other account's statement recorded, dated after
     * [accountId]'s newest entry in the currency of its side. They change its balance today, but its
     * own statement hasn't confirmed them, so its balance may be missing what else happened then.
     *
     * Without an entry in that currency every such transfer counts, but only for an account with a bank
     * account number ([hasAccountNumber]). Cash has no statement to confirm them with.
     */
    fun unconfirmedTransfers(accountId: Long, transfers: List<Transfer>, hasAccountNumber: Boolean): List<Transfer> =
        transfers.filter { transfer ->
            val currencyCode = when {
                transfer.fromAccountId == transfer.toAccountId -> null
                transfer.toAccountId == accountId && transfer.toImportKey == null && transfer.fromImportKey != null ->
                    transfer.receivedCurrencyCode
                transfer.fromAccountId == accountId && transfer.fromImportKey == null && transfer.toImportKey != null ->
                    transfer.sentCurrencyCode
                else -> null
            }
            val latest = currencyCode?.let { entriesByAccount[accountId to it]?.last()?.date }
            when {
                currencyCode == null -> false
                latest == null -> hasAccountNumber
                else -> transfer.date.isAfter(latest)
            }
        }

    /** The date of the account's newest entry in any currency, or null if it has none. */
    fun latestEntryDate(accountId: Long): LocalDate? =
        entriesByAccount.filterKeys { it.first == accountId }.values.mapNotNull { it.lastOrNull()?.date }.maxOrNull()

    /** Every entry with what it adds to the calculated balance. */
    fun corrections(): List<BalanceCorrection> =
        entriesByAccount.flatMap { (key, entries) ->
            val movements = movementsByAccount[key].orEmpty()
            entries.mapIndexed { index, entry ->
                val calculated = if (index == 0) {
                    movements.filter { !it.date.isAfter(entry.date) }.sumOf()
                } else {
                    val previous = entries[index - 1]
                    Math.addExact(previous.amountMinor, sumBetween(movements, after = previous.date, upTo = entry.date))
                }
                BalanceCorrection(entry, isFirst = index == 0, Math.subtractExact(entry.amountMinor, calculated))
            }
        }

    private fun sumBetween(movements: List<Movement>, after: LocalDate, upTo: LocalDate): Long =
        movements.filter { it.date.isAfter(after) && !it.date.isAfter(upTo) }.sumOf()

    private fun List<Movement>.sumOf(): Long = fold(0L) { sum, it -> Math.addExact(sum, it.amountMinor) }
}
