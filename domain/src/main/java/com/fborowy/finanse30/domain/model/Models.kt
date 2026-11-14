package com.fborowy.finanse30.domain.model

import java.time.LocalDate

enum class TransactionType { EXPENSE, INCOME }

data class Source(val id: Long, val name: String)

data class Category(val id: Long, val name: String, val type: TransactionType)

/** Transactions shown together as one row, such as everything from a trip. */
data class TransactionGroup(val id: Long, val name: String)

/**
 * An expense or income as shown to the user. [amountMinor] is in hundredths of [currencyCode].
 * [groupId] and [groupName] are null when the transaction isn't in a group.
 */
data class Transaction(
    val id: Long,
    val title: String,
    val type: TransactionType,
    val amountMinor: Long,
    val currencyCode: String,
    val date: LocalDate,
    val sourceId: Long,
    val sourceName: String,
    val categoryId: Long,
    val categoryName: String,
    val groupId: Long?,
    val groupName: String?,
)

/**
 * The values needed to create or update a transaction. The type is defined by the category.
 * [groupId] has no default, so that an update can't drop a transaction from its group by omission.
 */
data class TransactionInput(
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val date: LocalDate,
    val sourceId: Long,
    val categoryId: Long,
    val groupId: Long?,
)
