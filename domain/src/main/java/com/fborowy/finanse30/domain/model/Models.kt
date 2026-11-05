package com.fborowy.finanse30.domain.model

import java.time.LocalDate

enum class TransactionType { EXPENSE, INCOME }

data class Source(val id: Long, val name: String)

data class Category(val id: Long, val name: String, val type: TransactionType)

/** An expense or income as shown to the user. [amountMinor] is in grosz. */
data class Transaction(
    val id: Long,
    val type: TransactionType,
    val amountMinor: Long,
    val date: LocalDate,
    val sourceName: String,
    val categoryName: String,
)

/** The type is not stored here because it is defined by the category. */
data class NewTransaction(
    val amountMinor: Long,
    val date: LocalDate,
    val sourceId: Long,
    val categoryId: Long,
)
