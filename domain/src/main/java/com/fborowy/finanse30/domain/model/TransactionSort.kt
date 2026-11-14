package com.fborowy.finanse30.domain.model

import java.time.LocalDate

enum class TransactionSort { NEWEST, OLDEST, HIGHEST, LOWEST }

/** What a row of the list is ordered by. [id] breaks ties so the order is the same every time. */
data class SortKey(val date: LocalDate, val amountMinor: Long, val id: Long)

private val newestFirst = compareByDescending<SortKey> { it.date }.thenByDescending { it.id }

/**
 * The order of rows for [this] sort. Amounts are compared as plain numbers, whatever their
 * currency and type. Ties are ordered newest first.
 */
fun TransactionSort.keyComparator(): Comparator<SortKey> = when (this) {
    TransactionSort.NEWEST -> newestFirst
    TransactionSort.OLDEST -> compareBy<SortKey> { it.date }.thenBy { it.id }
    TransactionSort.HIGHEST -> compareByDescending<SortKey> { it.amountMinor }.then(newestFirst)
    TransactionSort.LOWEST -> compareBy<SortKey> { it.amountMinor }.then(newestFirst)
}

fun Transaction.sortKey() = SortKey(date, amountMinor, id)

fun List<Transaction>.sortedBy(sort: TransactionSort): List<Transaction> =
    sortedWith(compareBy(sort.keyComparator()) { it.sortKey() })
