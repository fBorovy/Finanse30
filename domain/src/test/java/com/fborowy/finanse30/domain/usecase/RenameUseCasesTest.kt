package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.SourceEntries
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RenameUseCasesTest {

    private class FakeSources(vararg names: Pair<Long, String>) : SourceRepository {
        val names = mutableMapOf(*names)
        override fun observeSources(): Flow<List<Source>> = flow {
            emit(names.map { (id, name) -> Source(id, name, isInvestment = false) })
        }
        override suspend fun addSource(name: String): Boolean = false
        override suspend fun renameSource(id: Long, name: String) {
            names[id] = name
        }
        override suspend fun setInvestment(id: Long, isInvestment: Boolean) = Unit
        override suspend fun countSourceUses(id: Long): Int = 0
        override suspend fun deleteSource(id: Long, replacementId: Long?) = Unit
        override suspend fun getSourceEntries(id: Long) = SourceEntries(0, 0, 0)
        override suspend fun deleteSourceWithEntries(id: Long, expenseCategoryId: Long?, incomeCategoryId: Long?) = Unit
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
    }

    private class FakeGroups(vararg names: Pair<Long, String>) : GroupRepository {
        val names = mutableMapOf(*names)
        override fun observeGroups(): Flow<List<TransactionGroup>> = flow {
            emit(names.map { (id, name) -> TransactionGroup(id, name) })
        }
        override suspend fun addGroup(name: String): Boolean = false
        override suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?) = Unit
        override suspend fun renameGroup(id: Long, name: String) {
            names[id] = name
        }
        override suspend fun countGroupUses(id: Long): Int = 0
        override suspend fun deleteGroup(id: Long, replacementId: Long?) = Unit
    }

    @Test
    fun `renaming a source trims the name`() = runBlocking {
        val repository = FakeSources(1L to "Gotówka")
        assertEquals(RenameResult.Renamed, RenameSourceUseCase(repository)(1, "  Portfel "))
        assertEquals("Portfel", repository.names[1])
    }

    @Test
    fun `a blank name is rejected and nothing is renamed`() = runBlocking {
        val repository = FakeSources(1L to "Gotówka")
        assertEquals(RenameResult.BlankName, RenameSourceUseCase(repository)(1, "   "))
        assertEquals("Gotówka", repository.names[1])
    }

    @Test
    fun `a name taken by another source offers that source, ignoring case and Polish letters`() = runBlocking {
        val repository = FakeSources(1L to "Gotówka", 2L to "Łódź konto")
        assertEquals(
            RenameResult.NameTaken(existingId = 2, existingName = "Łódź konto"),
            RenameSourceUseCase(repository)(1, "łÓDŹ KONTO"),
        )
        assertEquals("Gotówka", repository.names[1])
    }

    @Test
    fun `a source can change only the letter case of its own name`() = runBlocking {
        val repository = FakeSources(1L to "ing")
        assertEquals(RenameResult.Renamed, RenameSourceUseCase(repository)(1, "ING"))
        assertEquals("ING", repository.names[1])
    }

    @Test
    fun `a category name only clashes with categories of the same type`() = runBlocking {
        val repository = FakeCategories(
            Category(1, "Jedzenie", TransactionType.EXPENSE),
            Category(2, "Zakupy spożywcze", TransactionType.EXPENSE),
            Category(3, "Premia", TransactionType.INCOME),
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
        val repository = FakeGroups(1L to "Wakacje", 2L to "Remont")
        val rename = RenameGroupUseCase(repository)

        assertEquals(RenameResult.NameTaken(existingId = 2, existingName = "Remont"), rename(1, "remont"))
        assertEquals(RenameResult.Renamed, rename(1, "Wakacje 2026"))
        assertEquals("Wakacje 2026", repository.names[1])
    }
}
