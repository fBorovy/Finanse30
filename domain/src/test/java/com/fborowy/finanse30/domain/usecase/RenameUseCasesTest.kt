package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RenameUseCasesTest {

    private class FakeAccounts(vararg names: Pair<Long, String>) : AccountRepository {
        val names = mutableMapOf(*names)
        override fun observeAccounts(): Flow<List<Account>> = flow {
            emit(names.map { (id, name) -> Account(id, name, isInvestment = false) })
        }
        override suspend fun addAccount(name: String): Boolean = false
        override suspend fun renameAccount(id: Long, name: String) {
            names[id] = name
        }
        override suspend fun setInvestment(id: Long, isInvestment: Boolean) = Unit
        override suspend fun countAccountUses(id: Long): Int = 0
        override suspend fun deleteAccount(id: Long, replacementId: Long?) = Unit
        override suspend fun getAccountEntries(id: Long) = AccountEntries(0, 0, 0)
        override suspend fun deleteAccountWithEntries(id: Long, expenseCategoryId: Long?, incomeCategoryId: Long?) = Unit
    }

    private class FakeCategories(vararg categories: Category) : CategoryRepository {
        val categories = categories.toMutableList()
        override fun observeCategories(type: TransactionType): Flow<List<Category>> = flow {
            emit(categories.filter { it.type == type })
        }
        override suspend fun addCategory(name: String, type: TransactionType): Boolean = false
        override suspend fun renameCategory(id: Long, name: String) {
            categories.replaceAll { if (it.id == id) it.copy(name = name) else it }
        }
        override suspend fun countCategoryUses(id: Long): Int = 0
        override suspend fun deleteCategory(id: Long, replacementId: Long?) = Unit
        override suspend fun deleteCategoryWithTransactions(id: Long) = Unit
    }

    private class FakeGroups(vararg names: Pair<Long, String>) : GroupRepository {
        val names = mutableMapOf(*names)
        override fun observeGroups(): Flow<List<TransactionGroup>> = flow {
            emit(names.map { (id, name) -> TransactionGroup(id, name) })
        }
        override suspend fun addGroup(name: String): Boolean = false
        override suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?, transferIds: Collection<Long>) = Unit
        override suspend fun renameGroup(id: Long, name: String) {
            names[id] = name
        }
        override suspend fun countGroupUses(id: Long): Int = 0
        override suspend fun deleteGroup(id: Long, replacementId: Long?) = Unit
    }

    @Test
    fun `renaming an account trims the name`() = runBlocking {
        val repository = FakeAccounts(1L to "Gotówka")
        assertEquals(RenameResult.Renamed, RenameAccountUseCase(repository)(1, "  Wallet "))
        assertEquals("Wallet", repository.names[1])
    }

    @Test
    fun `a blank name is rejected and nothing is renamed`() = runBlocking {
        val repository = FakeAccounts(1L to "Gotówka")
        assertEquals(RenameResult.BlankName, RenameAccountUseCase(repository)(1, "   "))
        assertEquals("Gotówka", repository.names[1])
    }

    @Test
    fun `a name taken by another account offers that account, ignoring case and Polish letters`() = runBlocking {
        val repository = FakeAccounts(1L to "Gotówka", 2L to "Łódź konto")
        assertEquals(
            RenameResult.NameTaken(existingId = 2, existingName = "Łódź konto"),
            RenameAccountUseCase(repository)(1, "łÓDŹ KONTO"),
        )
        assertEquals("Gotówka", repository.names[1])
    }

    @Test
    fun `an account can change only the letter case of its own name`() = runBlocking {
        val repository = FakeAccounts(1L to "ing")
        assertEquals(RenameResult.Renamed, RenameAccountUseCase(repository)(1, "ING"))
        assertEquals("ING", repository.names[1])
    }

    @Test
    fun `a category name only clashes with categories of the same type`() = runBlocking {
        val repository = FakeCategories(
            Category(1, "Food", TransactionType.EXPENSE),
            Category(2, "Zakupy spożywcze", TransactionType.EXPENSE),
            Category(3, "Bonus", TransactionType.INCOME),
        )
        val rename = RenameCategoryUseCase(repository)

        assertEquals(
            RenameResult.NameTaken(existingId = 2, existingName = "Zakupy spożywcze"),
            rename(1, "Zakupy spożywcze", TransactionType.EXPENSE),
        )
        assertEquals(RenameResult.Renamed, rename(3, "Zakupy spożywcze", TransactionType.INCOME))
        assertEquals("Zakupy spożywcze", repository.categories.single { it.id == 3L }.name)
    }

    @Test
    fun `a group name taken by another group offers that group`() = runBlocking {
        val repository = FakeGroups(1L to "Holiday", 2L to "Renovation")
        val rename = RenameGroupUseCase(repository)

        assertEquals(RenameResult.NameTaken(existingId = 2, existingName = "Renovation"), rename(1, "renovation"))
        assertEquals(RenameResult.Renamed, rename(1, "Holiday 2026"))
        assertEquals("Holiday 2026", repository.names[1])
    }
}
