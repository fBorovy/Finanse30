package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

sealed interface RenameResult {
    data object Renamed : RenameResult
    data object BlankName : RenameResult

    /** Another item already has the name, so the user can merge into it instead. */
    data class NameTaken(val existingId: Long, val existingName: String) : RenameResult
}

class RenameAccountUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(id: Long, name: String): RenameResult =
        renameUnique(
            id = id,
            name = name,
            existing = { repository.observeAccounts().first().map { it.id to it.name } },
            rename = { repository.renameAccount(id, it) },
        )
}

class RenameCategoryUseCase @Inject constructor(
    private val repository: CategoryRepository,
) {
    suspend operator fun invoke(id: Long, name: String, type: TransactionType): RenameResult =
        renameUnique(
            id = id,
            name = name,
            existing = { repository.observeCategories(type).first().map { it.id to it.name } },
            rename = { repository.renameCategory(id, it) },
        )
}

class RenameGroupUseCase @Inject constructor(
    private val repository: GroupRepository,
) {
    suspend operator fun invoke(id: Long, name: String): RenameResult =
        renameUnique(
            id = id,
            name = name,
            existing = { repository.observeGroups().first().map { it.id to it.name } },
            rename = { repository.renameGroup(id, it) },
        )
}

class RenameOwnerNameUseCase @Inject constructor(
    private val repository: OwnerNameRepository,
) {
    suspend operator fun invoke(id: Long, name: String): RenameResult =
        renameUnique(
            id = id,
            name = name,
            existing = { repository.observeOwnerNames().first().map { it.id to it.name } },
            rename = { repository.renameOwnerName(id, it) },
        )
}

// Compared here rather than by the database, for the same reason as when adding: Polish letters.
// An item may take its own name in other letter case.
private suspend fun renameUnique(
    id: Long,
    name: String,
    existing: suspend () -> List<Pair<Long, String>>,
    rename: suspend (String) -> Unit,
): RenameResult {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return RenameResult.BlankName
    val clash = existing().firstOrNull { (otherId, otherName) ->
        otherId != id && otherName.equals(trimmed, ignoreCase = true)
    }
    if (clash != null) return RenameResult.NameTaken(clash.first, clash.second)
    rename(trimmed)
    return RenameResult.Renamed
}
