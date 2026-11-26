package com.fborowy.finanse30.domain.money

import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import java.time.LocalDate

/** Money that came into (positive) or left (negative) a source on a day. */
data class Movement(
    val sourceId: Long,
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
)

/** Incomes, expenses and both sides of transfers as movements of their sources. */
fun movementsOf(transactions: List<Transaction>, transfers: List<Transfer>): List<Movement> =
    transactions.map {
        val signed = if (it.type == TransactionType.INCOME) it.amountMinor else Math.negateExact(it.amountMinor)
        Movement(it.sourceId, it.date, signed, it.currencyCode)
    } + transfers.flatMap {
        listOf(
            Movement(it.fromSourceId, it.date, Math.negateExact(it.sentAmountMinor), it.sentCurrencyCode),
            Movement(it.toSourceId, it.date, it.receivedAmountMinor, it.receivedCurrencyCode),
        )
    }

/**
 * The balance entries [keptSourceId] should have after [removedSourceId]'s movements move to it,
 * so that its balance is the two sources' balances added together.
 *
 * In each currency where both sources have entries, there is one entry on every day either of
 * them had one, worth the sum of both balances that day. Where only one of them has entries,
 * its entries are kept as they are, because the other's balance isn't known. [entries] and
 * [movements] may include other sources, which are ignored.
 */
fun combinedBalanceEntries(
    keptSourceId: Long,
    removedSourceId: Long,
    entries: List<BalanceEntry>,
    movements: List<Movement>,
): List<BalanceEntryInput> {
    val ids = setOf(keptSourceId, removedSourceId)
    val relevant = entries.filter { it.sourceId in ids }
    val balances = SourceBalances(relevant, movements.filter { it.sourceId in ids })
    return relevant.groupBy { it.currencyCode }.flatMap { (currencyCode, inCurrency) ->
        val bothHaveEntries = inCurrency.map { it.sourceId }.toSet() == ids
        inCurrency.map { it.date }.distinct().sorted().map { date ->
            val amount = if (bothHaveEntries) {
                Math.addExact(
                    checkNotNull(balances.balance(keptSourceId, currencyCode, date)),
                    checkNotNull(balances.balance(removedSourceId, currencyCode, date)),
                )
            } else {
                inCurrency.single { it.date == date }.amountMinor
            }
            BalanceEntryInput(keptSourceId, date, amount, currencyCode)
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
 * Balances of every source, calculated from the user's balance entries and movements. An entry is
 * the balance at the end of its day, so movements on that day are already in it. The balance on
 * another day counts forward from the latest entry before it, or back from the earliest entry if
 * there is none, so movements added for the past don't change a balance after an entry.
 *
 * Throws [ArithmeticException] rather than returning a wrong balance if a sum overflows.
 */
class SourceBalances(entries: List<BalanceEntry>, movements: List<Movement>) {

    private val entriesByAccount: Map<Pair<Long, String>, List<BalanceEntry>> =
        entries.groupBy { it.sourceId to it.currencyCode }.mapValues { (_, list) -> list.sortedBy { it.date } }

    private val movementsByAccount: Map<Pair<Long, String>, List<Movement>> =
        movements.groupBy { it.sourceId to it.currencyCode }

    /** The balance at the end of [date], or null if the source has no entry in this currency. */
    fun balance(sourceId: Long, currencyCode: String, date: LocalDate): Long? {
        val key = sourceId to currencyCode
        val entries = entriesByAccount[key] ?: return null
        val movements = movementsByAccount[key].orEmpty()
        val before = entries.lastOrNull { !it.date.isAfter(date) }
        return if (before != null) {
            Math.addExact(before.amountMinor, sumBetween(movements, after = before.date, upTo = date))
        } else {
            val first = entries.first()
            Math.subtractExact(first.amountMinor, sumBetween(movements, after = date, upTo = first.date))
        }
    }

    /** The balance in each currency the source has an entry in, default currency first. */
    fun balances(sourceId: Long, date: LocalDate): List<CurrencyAmount> =
        sumByCurrency(
            entriesByAccount.keys
                .filter { it.first == sourceId }
                .map { (_, code) -> CurrencyAmount(code, checkNotNull(balance(sourceId, code, date))) },
        )

    /** Whether the source has an entry in [currencyCode], so its balance in it is known. */
    fun hasEntry(sourceId: Long, currencyCode: String): Boolean = (sourceId to currencyCode) in entriesByAccount

    /** Whether any money moved into or out of the source in [currencyCode]. */
    fun hasMovements(sourceId: Long, currencyCode: String): Boolean = (sourceId to currencyCode) in movementsByAccount

    /**
     * [transfers] to or from [sourceId] that only the other source's statement recorded, dated after
     * [sourceId]'s newest entry in the currency of its side. They change its balance today, but its
     * own statement hasn't confirmed them, so its balance may be missing what else happened then.
     */
    fun unconfirmedTransfers(sourceId: Long, transfers: List<Transfer>): List<Transfer> =
        transfers.filter { transfer ->
            val currencyCode = when {
                transfer.fromSourceId == transfer.toSourceId -> null
                transfer.toSourceId == sourceId && transfer.toImportKey == null && transfer.fromImportKey != null ->
                    transfer.receivedCurrencyCode
                transfer.fromSourceId == sourceId && transfer.fromImportKey == null && transfer.toImportKey != null ->
                    transfer.sentCurrencyCode
                else -> null
            }
            val latest = currencyCode?.let { entriesByAccount[sourceId to it]?.last()?.date }
            latest != null && transfer.date.isAfter(latest)
        }

    /** The date of the source's newest entry in any currency, or null if it has none. */
    fun latestEntryDate(sourceId: Long): LocalDate? =
        entriesByAccount.filterKeys { it.first == sourceId }.values.mapNotNull { it.lastOrNull()?.date }.maxOrNull()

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

    /**
     * Entries of 0 that start counting [sourceId]'s balance from its movements, for an account that
     * held nothing before them. There is one for each currency the source has movements in but no
     * entry, dated the day before its first movement in it. A source with no movements and no
     * entries gets one in the default currency dated [today].
     */
    fun openingAtZero(sourceId: Long, today: LocalDate): List<BalanceEntryInput> {
        val hasEntries = entriesByAccount.keys.any { it.first == sourceId }
        val firstDays = movementsByAccount
            .filterKeys { it.first == sourceId && it !in entriesByAccount }
            .map { (key, movements) -> key.second to movements.minOf { it.date } }
        return if (firstDays.isEmpty() && !hasEntries) {
            listOf(BalanceEntryInput(sourceId, today, 0, DEFAULT_CURRENCY_CODE))
        } else {
            firstDays.sortedBy { it.first }.map { (code, first) -> BalanceEntryInput(sourceId, first.minusDays(1), 0, code) }
        }
    }

    private fun sumBetween(movements: List<Movement>, after: LocalDate, upTo: LocalDate): Long =
        movements.filter { it.date.isAfter(after) && !it.date.isAfter(upTo) }.sumOf()

    private fun List<Movement>.sumOf(): Long = fold(0L) { sum, it -> Math.addExact(sum, it.amountMinor) }
}
