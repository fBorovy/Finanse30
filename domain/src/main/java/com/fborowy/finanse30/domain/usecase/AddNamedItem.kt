package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import javax.inject.Inject

enum class AddNameResult { ADDED, BLANK_NAME, ALREADY_EXISTS }

class AddSourceUseCase @Inject constructor(
    private val repository: SourceRepository,
) {
    suspend operator fun invoke(name: String): AddNameResult =
        addTrimmedName(name) { repository.addSource(it) }
}

class AddCategoryUseCase @Inject constructor(
    private val repository: CategoryRepository,
) {
    suspend operator fun invoke(name: String, type: TransactionType): AddNameResult =
        addTrimmedName(name) { repository.addCategory(it, type) }
}

private suspend fun addTrimmedName(name: String, add: suspend (String) -> Boolean): AddNameResult {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> AddNameResult.BLANK_NAME
        add(trimmed) -> AddNameResult.ADDED
        else -> AddNameResult.ALREADY_EXISTS
    }
}
