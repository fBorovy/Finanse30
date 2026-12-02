package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.SortKey
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.keyComparator
import com.fborowy.finanse30.domain.model.sortKey
import com.fborowy.finanse30.domain.model.sortedBy
import com.fborowy.finanse30.domain.money.BalanceCorrection
import com.fborowy.finanse30.domain.money.Refunds
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.summarize
import java.time.LocalDate
import kotlin.math.absoluteValue
import com.fborowy.finanse30.domain.model.Transfer as TransferModel

/** A row of the transaction list. */
sealed interface TransactionListItem {

    data class Single(val transaction: Transaction) : TransactionListItem

    /**
     * A group's transactions within the period shown, in the list's sort order. Never empty, so a
     * group spanning two months appears in each with only that month's part.
     */
    data class Group(
        val group: TransactionGroup,
        val transactions: List<Transaction>,
        val totals: TransactionTotals,
    ) : TransactionListItem {
        val from: LocalDate get() = transactions.minOf { it.date }
        val to: LocalDate get() = transactions.maxOf { it.date }
    }

    data class Transfer(val transfer: TransferModel) : TransactionListItem

    /**
     * A balance entry of [accountName], shown as what it added to the calculated balance. It is
     * neither an expense nor an income, so it stays out of the totals.
     */
    data class Correction(val correction: BalanceCorrection, val accountName: String) : TransactionListItem
}

/**
 * Makes one row for each group, each transaction outside a group, each transfer and each balance
 * correction that changes the balance, ordered by [sort]. A correction with no difference only
 * confirms the balance, so it has no row. [accountNames] names the accounts of [corrections].
 *
 * When sorting by date, a group sits where its first transaction in that order would. When
 * sorting by amount, it's compared by the sum of its amounts, whatever their currency and type,
 * a transfer by the amount sent, and a correction by the size of its difference.
 *
 * Only entries of [kinds] get rows, or all of them when it's empty. A group keeps only its
 * transactions of those kinds, totals only them, and has no row when none are left.
 *
 * With a [accountId], only that account's entries get rows: its transactions and corrections, and
 * transfers sent from or received into it. Groups are narrowed to it the same way as to [kinds].
 *
 * With [categoryIds], only transactions in those categories get rows, and groups are narrowed to
 * them the same way. Transfers and corrections have no category, so they get no rows then.
 *
 * With a [currencyCode], only entries in that currency get rows: transactions and corrections in it,
 * and transfers sent or received in it. Groups are narrowed to it the same way as to [kinds].
 *
 * Group totals count what [refunds] leave of each transaction.
 */
fun buildListItems(
    transactions: List<Transaction>,
    transfers: List<TransferModel>,
    sort: TransactionSort,
    corrections: List<BalanceCorrection> = emptyList(),
    accountNames: Map<Long, String> = emptyMap(),
    kinds: Set<EntryKind> = emptySet(),
    accountId: Long? = null,
    refunds: Refunds = Refunds.NONE,
    categoryIds: Set<Long> = emptySet(),
    currencyCode: String? = null,
): List<TransactionListItem> {
    val shown = kinds.matching(transactions.fromAccount(accountId).inCategories(categoryIds).inCurrency(currencyCode))
    val (grouped, ungrouped) = shown.partition { it.groupId != null }
    val anyCategory = categoryIds.isEmpty()
    val groups = grouped
        .groupBy { it.groupId!! }
        .map { (groupId, members) ->
            val sorted = members.sortedBy(sort)
            TransactionListItem.Group(
                group = TransactionGroup(groupId, sorted.first().groupName.orEmpty()),
                transactions = sorted,
                totals = summarize(sorted, refunds),
            )
        }
    val transferRows = if (anyCategory) {
        transfers
            .filter { kinds.shows(if (it.isExchange) EntryKind.EXCHANGE else EntryKind.TRANSFER) }
            .filter { accountId == null || it.fromAccountId == accountId || it.toAccountId == accountId }
            .filter { currencyCode == null || it.sentCurrencyCode == currencyCode || it.receivedCurrencyCode == currencyCode }
            .map(TransactionListItem::Transfer)
    } else {
        emptyList()
    }
    val correctionRows = if (anyCategory && kinds.shows(EntryKind.CORRECTION)) {
        corrections
            .filter { (accountId == null || it.entry.accountId == accountId) && it.differenceMinor != 0L }
            .filter { currencyCode == null || it.entry.currencyCode == currencyCode }
            .map { TransactionListItem.Correction(it, accountNames[it.entry.accountId].orEmpty()) }
    } else {
        emptyList()
    }
    return (
        ungrouped.map(TransactionListItem::Single) + groups + transferRows + correctionRows
        ).sortedWith(compareBy(sort.keyComparator()) { it.sortKey(sort) })
}

private fun TransactionListItem.sortKey(sort: TransactionSort): SortKey = when (this) {
    is TransactionListItem.Single -> transaction.sortKey()
    is TransactionListItem.Transfer -> SortKey(transfer.date, transfer.sentAmountMinor, transfer.id)
    is TransactionListItem.Correction ->
        SortKey(correction.entry.date, correction.differenceMinor.absoluteValue, correction.entry.id)
    is TransactionListItem.Group -> when (sort) {
        TransactionSort.NEWEST, TransactionSort.OLDEST -> transactions.first().sortKey()
        TransactionSort.HIGHEST, TransactionSort.LOWEST ->
            transactions.sortedBy(TransactionSort.NEWEST).first().sortKey().copy(
                amountMinor = transactions.fold(0L) { sum, item -> Math.addExact(sum, item.amountMinor) },
            )
    }
}
