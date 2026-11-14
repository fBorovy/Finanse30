package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.comparator
import com.fborowy.finanse30.domain.model.sortedBy
import com.fborowy.finanse30.domain.money.TransactionTotals
import com.fborowy.finanse30.domain.money.summarize
import java.time.LocalDate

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
}

/**
 * Makes one row for each group and one for each transaction outside a group, ordered by [sort].
 *
 * When sorting by date, a group sits where its first transaction in that order would. When
 * sorting by amount, it's compared by the sum of its amounts, whatever their currency and type.
 */
fun List<Transaction>.toListItems(sort: TransactionSort): List<TransactionListItem> {
    val (grouped, ungrouped) = partition { it.groupId != null }
    val groups = grouped
        .groupBy { it.groupId!! }
        .map { (groupId, members) ->
            val sorted = members.sortedBy(sort)
            TransactionListItem.Group(
                group = TransactionGroup(groupId, sorted.first().groupName.orEmpty()),
                transactions = sorted,
                totals = summarize(sorted),
            )
        }
    return (ungrouped.map(TransactionListItem::Single) + groups)
        .sortedWith(compareBy(sort.comparator()) { it.sortKey(sort) })
}

/** The transaction that stands for this row when rows are ordered by [sort]. */
private fun TransactionListItem.sortKey(sort: TransactionSort): Transaction = when (this) {
    is TransactionListItem.Single -> transaction
    is TransactionListItem.Group -> when (sort) {
        TransactionSort.NEWEST, TransactionSort.OLDEST -> transactions.first()
        TransactionSort.HIGHEST, TransactionSort.LOWEST ->
            transactions.sortedBy(TransactionSort.NEWEST).first().copy(
                amountMinor = transactions.fold(0L) { sum, item -> Math.addExact(sum, item.amountMinor) },
            )
    }
}
