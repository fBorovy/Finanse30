package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.NewTransaction
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.money.parsePlnAmount
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject

enum class AddTransactionResult { ADDED, INVALID_AMOUNT, MISSING_SOURCE, MISSING_CATEGORY }

class AddTransactionUseCase @Inject constructor(
    private val repository: TransactionRepository,
) {
    suspend operator fun invoke(
        amountText: String,
        source: Source?,
        category: Category?,
        date: LocalDate,
    ): AddTransactionResult {
        val amountMinor = parsePlnAmount(amountText) ?: return AddTransactionResult.INVALID_AMOUNT
        if (source == null) return AddTransactionResult.MISSING_SOURCE
        if (category == null) return AddTransactionResult.MISSING_CATEGORY

        repository.addTransaction(
            NewTransaction(
                amountMinor = amountMinor,
                date = date,
                sourceId = source.id,
                categoryId = category.id,
            ),
        )
        return AddTransactionResult.ADDED
    }
}
