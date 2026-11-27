package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

enum class AddNameResult { ADDED, BLANK_NAME, ALREADY_EXISTS }

class AddAccountUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(name: String): AddNameResult =
        addUniqueName(
            name = name,
            existingNames = { repository.observeAccounts().first().map { it.name } },
            add = { repository.addAccount(it) },
        )
}

class AddCategoryUseCase @Inject constructor(
    private val repository: CategoryRepository,
) {
    suspend operator fun invoke(name: String, type: TransactionType): AddNameResult =
        addUniqueName(
            name = name,
            existingNames = { repository.observeCategories(type).first().map { it.name } },
            add = { repository.addCategory(it, type) },
        )
}

class AddGroupUseCase @Inject constructor(
    private val repository: GroupRepository,
) {
    suspend operator fun invoke(name: String): AddNameResult =
        addUniqueName(
            name = name,
            existingNames = { repository.observeGroups().first().map { it.name } },
            add = { repository.addGroup(it) },
        )
}

class AddOwnerNameUseCase @Inject constructor(
    private val repository: OwnerNameRepository,
) {
    suspend operator fun invoke(name: String): AddNameResult =
        addUniqueName(
            name = name,
            existingNames = { repository.observeOwnerNames().first().map { it.name } },
            add = { repository.addOwnerName(it) },
        )
}

// The database's NOCASE collation only folds ASCII, so Polish letters are compared here.
private suspend fun addUniqueName(
    name: String,
    existingNames: suspend () -> List<String>,
    add: suspend (String) -> Boolean,
): AddNameResult {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> AddNameResult.BLANK_NAME
        existingNames().any { it.equals(trimmed, ignoreCase = true) } -> AddNameResult.ALREADY_EXISTS
        add(trimmed) -> AddNameResult.ADDED
        else -> AddNameResult.ALREADY_EXISTS
    }
}
