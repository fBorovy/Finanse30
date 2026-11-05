package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.NewTransaction
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddUseCasesTest {

    private class FakeSources : SourceRepository {
        val names = mutableListOf<String>()
        override fun observeSources(): Flow<List<Source>> = emptyFlow()
        override suspend fun addSource(name: String): Boolean =
            if (name in names) false else names.add(name)
    }

    private class FakeCategories : CategoryRepository {
        val added = mutableListOf<Pair<String, TransactionType>>()
        override fun observeCategories(type: TransactionType): Flow<List<Category>> = emptyFlow()
        override suspend fun addCategory(name: String, type: TransactionType): Boolean =
            if (name to type in added) false else added.add(name to type)
    }

    private class FakeTransactions : TransactionRepository {
        val added = mutableListOf<NewTransaction>()
        override fun observeTransactions(): Flow<List<Transaction>> = emptyFlow()
        override suspend fun addTransaction(transaction: NewTransaction) {
            added.add(transaction)
        }
    }

    private val source = Source(id = 1, name = "Gotówka")
    private val category = Category(id = 2, name = "Rozrywka", type = TransactionType.EXPENSE)
    private val date = LocalDate.of(2026, 11, 5)

    @Test
    fun `adding a source trims the name`() = runBlocking {
        val repository = FakeSources()
        assertEquals(AddNameResult.ADDED, AddSourceUseCase(repository)("  mBank "))
        assertEquals(listOf("mBank"), repository.names)
    }

    @Test
    fun `adding a source rejects blank and duplicate names`() = runBlocking {
        val repository = FakeSources()
        val useCase = AddSourceUseCase(repository)
        assertEquals(AddNameResult.BLANK_NAME, useCase("   "))
        assertEquals(AddNameResult.ADDED, useCase("mBank"))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("mBank"))
    }

    @Test
    fun `the same category name can exist for both types`() = runBlocking {
        val useCase = AddCategoryUseCase(FakeCategories())
        assertEquals(AddNameResult.ADDED, useCase("Inne", TransactionType.EXPENSE))
        assertEquals(AddNameResult.ADDED, useCase("Inne", TransactionType.INCOME))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("Inne", TransactionType.INCOME))
    }

    @Test
    fun `adding a transaction stores grosz and the selected ids`() = runBlocking {
        val repository = FakeTransactions()
        val result = AddTransactionUseCase(repository)("19,99", source, category, date)
        assertEquals(AddTransactionResult.ADDED, result)
        assertEquals(listOf(NewTransaction(1999, date, source.id, category.id)), repository.added)
    }

    @Test
    fun `an incomplete transaction is reported and not stored`() = runBlocking {
        val repository = FakeTransactions()
        val useCase = AddTransactionUseCase(repository)
        assertEquals(AddTransactionResult.INVALID_AMOUNT, useCase("abc", source, category, date))
        assertEquals(AddTransactionResult.MISSING_SOURCE, useCase("10", null, category, date))
        assertEquals(AddTransactionResult.MISSING_CATEGORY, useCase("10", source, null, date))
        assertTrue(repository.added.isEmpty())
    }
}
