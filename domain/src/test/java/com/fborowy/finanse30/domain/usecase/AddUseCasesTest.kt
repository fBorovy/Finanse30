package com.fborowy.finanse30.domain.usecase

import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddUseCasesTest {

    private class FakeAccounts : AccountRepository {
        val names = mutableListOf<String>()
        override fun observeAccounts(): Flow<List<Account>> = flow {
            emit(names.map { Account(id = 0, name = it, isInvestment = false) })
        }
        override suspend fun addAccount(name: String): Boolean =
            if (name in names) false else names.add(name)
        override suspend fun renameAccount(id: Long, name: String) = Unit
        override suspend fun setInvestment(id: Long, isInvestment: Boolean) = Unit
        override suspend fun countAccountUses(id: Long): Int = 0
        override suspend fun deleteAccount(id: Long, replacementId: Long?) = Unit
        override suspend fun getAccountEntries(id: Long) = AccountEntries(0, 0, 0)
        override suspend fun deleteAccountWithEntries(id: Long, expenseCategoryId: Long?, incomeCategoryId: Long?) = Unit
    }

    private class FakeCategories : CategoryRepository {
        val added = mutableListOf<Pair<String, TransactionType>>()
        override fun observeCategories(type: TransactionType): Flow<List<Category>> = flow {
            emit(added.filter { it.second == type }.map { Category(id = 0, name = it.first, type = type) })
        }
        override suspend fun addCategory(name: String, type: TransactionType): Boolean =
            if (name to type in added) false else added.add(name to type)
        override suspend fun renameCategory(id: Long, name: String) = Unit
        override suspend fun countCategoryUses(id: Long): Int = 0
        override suspend fun deleteCategory(id: Long, replacementId: Long?) = Unit
        override suspend fun deleteCategoryWithTransactions(id: Long) = Unit
    }

    private class FakeGroups : GroupRepository {
        val names = mutableListOf<String>()
        override fun observeGroups(): Flow<List<TransactionGroup>> = flow {
            emit(names.map { TransactionGroup(id = 0, name = it) })
        }
        override suspend fun addGroup(name: String): Boolean =
            if (name in names) false else names.add(name)
        override suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?, transferIds: Collection<Long>) = Unit
        override suspend fun renameGroup(id: Long, name: String) = Unit
        override suspend fun countGroupUses(id: Long): Int = 0
        override suspend fun deleteGroup(id: Long, replacementId: Long?) = Unit
    }

    private class FakeTransactions : TransactionRepository {
        val added = mutableListOf<TransactionInput>()
        val updated = mutableListOf<Pair<Long, TransactionInput>>()
        override fun observeTransactions(range: DateRange): Flow<List<Transaction>> = emptyFlow()
        override fun observeAllTransactions(): Flow<List<Transaction>> = emptyFlow()
        override suspend fun getTransaction(id: Long): Transaction? = null
        override suspend fun addTransaction(input: TransactionInput): Long {
            added.add(input)
            return added.size.toLong()
        }
        override suspend fun updateTransaction(id: Long, input: TransactionInput) {
            updated.add(id to input)
        }
        override suspend fun deleteTransaction(id: Long) = Unit
    }

    private class NoRefunds : RefundRepository {
        override fun observeLinks(range: DateRange): Flow<List<RefundLink>> = emptyFlow()
        override suspend fun getAllLinks(): List<RefundLink> = emptyList()
        override suspend fun getLinksOfIncome(incomeId: Long): List<RefundLink> = emptyList()
        override suspend fun setLinksOfIncome(incomeId: Long, links: List<RefundLink>) = Unit
        override suspend fun getLinksOfExpense(expenseId: Long): List<RefundLink> = emptyList()
        override suspend fun setLinksOfExpense(expenseId: Long, links: List<RefundLink>) = Unit
    }

    private object NoRates : ExchangeRateRepository {
        override fun observeRates(): Flow<List<ExchangeRate>> = flowOf(emptyList())
        override suspend fun getFetchedRanges(): Map<String, DateRange> = emptyMap()
        override suspend fun fetchRates(request: RateRequest): Boolean = false
    }

    private val account = Account(id = 1, name = "Gotówka", isInvestment = false)
    private val category = Category(id = 2, name = "Rozrywka", type = TransactionType.EXPENSE)
    private val date = LocalDate.of(2026, 11, 5)

    @Test
    fun `adding an account trims the name`() = runBlocking {
        val repository = FakeAccounts()
        assertEquals(AddNameResult.ADDED, AddAccountUseCase(repository)("  mBank "))
        assertEquals(listOf("mBank"), repository.names)
    }

    @Test
    fun `adding an account rejects blank and duplicate names`() = runBlocking {
        val repository = FakeAccounts()
        val useCase = AddAccountUseCase(repository)
        assertEquals(AddNameResult.BLANK_NAME, useCase("   "))
        assertEquals(AddNameResult.ADDED, useCase("mBank"))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("mBank"))
    }

    @Test
    fun `an account name differing only in Polish letter case is rejected`() = runBlocking {
        val repository = FakeAccounts().apply { names.add("Gotówka") }
        assertEquals(AddNameResult.ALREADY_EXISTS, AddAccountUseCase(repository)("GOTÓWKA"))
        assertEquals(listOf("Gotówka"), repository.names)
    }

    @Test
    fun `a category name differing only in Polish letter case is rejected for the same type`() = runBlocking {
        val useCase = AddCategoryUseCase(FakeCategories())
        assertEquals(AddNameResult.ADDED, useCase("Żywność", TransactionType.EXPENSE))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("ŻYWNOŚĆ", TransactionType.EXPENSE))
        assertEquals(AddNameResult.ADDED, useCase("ŻYWNOŚĆ", TransactionType.INCOME))
    }

    @Test
    fun `the same category name can exist for both types`() = runBlocking {
        val useCase = AddCategoryUseCase(FakeCategories())
        assertEquals(AddNameResult.ADDED, useCase("Other", TransactionType.EXPENSE))
        assertEquals(AddNameResult.ADDED, useCase("Other", TransactionType.INCOME))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("Other", TransactionType.INCOME))
    }

    @Test
    fun `adding a group trims the name and rejects blank and Polish-case duplicates`() = runBlocking {
        val repository = FakeGroups()
        val useCase = AddGroupUseCase(repository)
        assertEquals(AddNameResult.BLANK_NAME, useCase("  "))
        assertEquals(AddNameResult.ADDED, useCase("  Wyjazd do Łodzi "))
        assertEquals(AddNameResult.ALREADY_EXISTS, useCase("WYJAZD DO ŁODZI"))
        assertEquals(listOf("Wyjazd do Łodzi"), repository.names)
    }

    @Test
    fun `saving without an id adds a transaction with a trimmed title`() = runBlocking {
        val repository = FakeTransactions()
        val result = SaveTransactionUseCase(repository, NoRefunds(), NoRates)(
            null, "  Cinema ", "19,99", "EUR", account, category, date, null,
        )
        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(
            listOf(TransactionInput("Cinema", 1999, "EUR", date, account.id, category.id, null)),
            repository.added,
        )
        assertTrue(repository.updated.isEmpty())
    }

    @Test
    fun `saving with an id updates that transaction and keeps its group`() = runBlocking {
        val repository = FakeTransactions()
        val result = SaveTransactionUseCase(repository, NoRefunds(), NoRates)(
            7, "Rent", "1 234,50", "PLN", account, category, date, 3,
        )
        assertEquals(emptySet<TransactionProblem>(), result)
        assertEquals(
            listOf(7L to TransactionInput("Rent", 123450, "PLN", date, account.id, category.id, 3)),
            repository.updated,
        )
        assertTrue(repository.added.isEmpty())
    }

    @Test
    fun `an incomplete transaction is reported and not stored`() = runBlocking {
        val repository = FakeTransactions()
        val useCase = SaveTransactionUseCase(repository, NoRefunds(), NoRates)
        assertEquals(
            setOf(TransactionProblem.MISSING_TITLE),
            useCase(null, "   ", "10", "PLN", account, category, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.INVALID_AMOUNT),
            useCase(null, "Cinema", "abc", "PLN", account, category, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.MISSING_CURRENCY),
            useCase(null, "Cinema", "10", null, account, category, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.MISSING_ACCOUNT),
            useCase(null, "Cinema", "10", "PLN", null, category, date, null),
        )
        assertEquals(
            setOf(TransactionProblem.MISSING_CATEGORY),
            useCase(7, "Cinema", "10", "PLN", account, null, date, null),
        )
        assertTrue(repository.added.isEmpty())
        assertTrue(repository.updated.isEmpty())
    }

    @Test
    fun `every problem of a transaction is reported at once`() = runBlocking {
        val repository = FakeTransactions()
        val useCase = SaveTransactionUseCase(repository, NoRefunds(), NoRates)
        assertEquals(
            setOf(
                TransactionProblem.MISSING_TITLE,
                TransactionProblem.INVALID_AMOUNT,
                TransactionProblem.MISSING_CURRENCY,
                TransactionProblem.MISSING_ACCOUNT,
                TransactionProblem.MISSING_CATEGORY,
            ),
            useCase(null, "", "", null, null, null, date, null),
        )
        assertTrue(repository.added.isEmpty())
    }
}
