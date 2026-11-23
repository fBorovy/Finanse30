package com.fborowy.finanse30.domain.list

import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType

/** The kinds of entries the transaction list can be narrowed to. */
enum class EntryKind { EXPENSE, INCOME, TRANSFER, CORRECTION }

/** Whether a filter of these kinds shows [kind]. Picking no kind shows every kind. */
fun Set<EntryKind>.shows(kind: EntryKind): Boolean = isEmpty() || kind in this

/** The [transactions] a filter of these kinds shows, which are also the ones the totals count. */
fun Set<EntryKind>.matching(transactions: List<Transaction>): List<Transaction> =
    if (isEmpty()) transactions else transactions.filter { shows(it.type.entryKind) }

private val TransactionType.entryKind: EntryKind
    get() = when (this) {
        TransactionType.EXPENSE -> EntryKind.EXPENSE
        TransactionType.INCOME -> EntryKind.INCOME
    }
