package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.money.parseAmount
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject

enum class SaveTransactionResult {
    SAVED,
    MISSING_TITLE,
    INVALID_AMOUNT,
    MISSING_CURRENCY,
    MISSING_SOURCE,
    MISSING_CATEGORY,
}

class SaveTransactionUseCase @Inject constructor(
    private val repository: TransactionRepository,
) {
    /**
     * Updates the transaction with [id], or creates a new one if [id] is null.
     * [groupId] is null for a transaction that isn't in a group.
     */
    suspend operator fun invoke(
        id: Long?,
        title: String,
        amountText: String,
        currencyCode: String?,
        source: Source?,
        category: Category?,
        date: LocalDate,
        groupId: Long?,
    ): SaveTransactionResult {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return SaveTransactionResult.MISSING_TITLE
        val amountMinor = parseAmount(amountText) ?: return SaveTransactionResult.INVALID_AMOUNT
        if (currencyCode == null) return SaveTransactionResult.MISSING_CURRENCY
        if (source == null) return SaveTransactionResult.MISSING_SOURCE
        if (category == null) return SaveTransactionResult.MISSING_CATEGORY

        val input = TransactionInput(
            title = trimmedTitle,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            date = date,
            sourceId = source.id,
            categoryId = category.id,
            groupId = groupId,
        )
        if (id == null) {
            repository.addTransaction(input)
        } else {
            repository.updateTransaction(id, input)
        }
        return SaveTransactionResult.SAVED
    }
}
