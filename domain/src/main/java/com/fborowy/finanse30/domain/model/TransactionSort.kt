package com.fborowy.finanse30.domain.model

enum class TransactionSort { NEWEST, OLDEST, HIGHEST, LOWEST }

private val newestFirst = compareByDescending<Transaction> { it.date }.thenByDescending { it.id }

/**
 * Sorts by [sort]. Amounts are compared as plain numbers, whatever their currency and type.
 * Ties are ordered newest first, so the order is the same every time.
 */
fun List<Transaction>.sortedBy(sort: TransactionSort): List<Transaction> = sortedWith(
    when (sort) {
        TransactionSort.NEWEST -> newestFirst
        TransactionSort.OLDEST -> compareBy<Transaction> { it.date }.thenBy { it.id }
        TransactionSort.HIGHEST -> compareByDescending<Transaction> { it.amountMinor }.then(newestFirst)
        TransactionSort.LOWEST -> compareBy<Transaction> { it.amountMinor }.then(newestFirst)
    },
)
