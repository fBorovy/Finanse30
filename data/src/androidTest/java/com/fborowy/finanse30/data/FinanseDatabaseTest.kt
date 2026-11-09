package com.fborowy.finanse30.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.repository.CategoryRepositoryImpl
import com.fborowy.finanse30.data.repository.CurrencyRepositoryImpl
import com.fborowy.finanse30.data.repository.SourceRepositoryImpl
import com.fborowy.finanse30.data.repository.TransactionRepositoryImpl
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinanseDatabaseTest {

    private lateinit var database: FinanseDatabase
    private lateinit var sources: SourceRepositoryImpl
    private lateinit var categories: CategoryRepositoryImpl
    private lateinit var currencies: CurrencyRepositoryImpl
    private lateinit var transactions: TransactionRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FinanseDatabase::class.java)
            .addCallback(SeedCallback(context))
            .build()
        sources = SourceRepositoryImpl(database.sourceDao())
        categories = CategoryRepositoryImpl(database.categoryDao())
        currencies = CurrencyRepositoryImpl(database.currencyDao())
        transactions = TransactionRepositoryImpl(database.transactionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun newDatabaseHasStartingSourceCategoriesAndCurrency() = runBlocking {
        assertEquals(listOf("PLN"), currencies.observeCurrencyCodes().first())
        assertEquals(listOf("Gotówka"), sources.observeSources().first().map { it.name })
        assertEquals(
            listOf("Rozrywka", "Zakupy spożywcze"),
            categories.observeCategories(TransactionType.EXPENSE).first().map { it.name },
        )
        assertEquals(
            listOf("Wynagrodzenie"),
            categories.observeCategories(TransactionType.INCOME).first().map { it.name },
        )
    }

    @Test
    fun duplicateNamesAreRejectedIgnoringCase() = runBlocking {
        assertTrue(sources.addSource("mBank"))
        assertFalse(sources.addSource("MBANK"))
        assertFalse(categories.addCategory("rozrywka", TransactionType.EXPENSE))
    }

    @Test
    fun sameCategoryNameIsAllowedForTheOtherType() = runBlocking {
        assertTrue(categories.addCategory("Rozrywka", TransactionType.INCOME))
    }

    @Test
    fun currenciesAreReturnedWithPlnFirstAndCannotBeAddedTwice() = runBlocking {
        assertTrue(currencies.addCurrency("USD"))
        assertTrue(currencies.addCurrency("EUR"))
        assertTrue(currencies.addCurrency("ZAR"))
        assertFalse(currencies.addCurrency("EUR"))
        assertFalse(currencies.addCurrency("PLN"))

        assertEquals(listOf("PLN", "EUR", "USD", "ZAR"), currencies.observeCurrencyCodes().first())
    }

    @Test
    fun aTransactionKeepsItsCurrency() = runBlocking {
        val source = sources.observeSources().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        currencies.addCurrency("EUR")

        transactions.addTransaction(
            TransactionInput("Kino", 1999, "EUR", LocalDate.of(2026, 11, 5), source.id, expense.id),
        )

        assertEquals("EUR", transactions.observeTransactions().first().single().currencyCode)
    }

    @Test
    fun aTransactionCannotUseACurrencyThatIsNotOnTheList() = runBlocking {
        val source = sources.observeSources().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()

        val result = runCatching {
            transactions.addTransaction(
                TransactionInput("Kino", 1999, "EUR", LocalDate.of(2026, 11, 5), source.id, expense.id),
            )
        }

        assertTrue(result.exceptionOrNull() is SQLiteConstraintException)
        assertTrue(transactions.observeTransactions().first().isEmpty())
    }

    @Test
    fun transactionsAreReturnedNewestFirstWithNamesAndType() = runBlocking {
        val source = sources.observeSources().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().single()
        val older = LocalDate.of(2026, 11, 1)
        val newer = LocalDate.of(2026, 11, 5)

        transactions.addTransaction(TransactionInput("Kino", 1999, "PLN", newer,source.id, expense.id))
        transactions.addTransaction(TransactionInput("Pensja", 500000, "PLN", older,source.id, income.id))

        val result = transactions.observeTransactions().first()
        assertEquals(listOf("Kino", "Pensja"), result.map { it.title })
        assertEquals(listOf(newer, older), result.map { it.date })
        assertEquals(listOf(TransactionType.EXPENSE, TransactionType.INCOME), result.map { it.type })
        assertEquals(listOf(1999L, 500000L), result.map { it.amountMinor })
        assertEquals(expense.name, result[0].categoryName)
        assertEquals("Gotówka", result[0].sourceName)
    }

    @Test
    fun updatingATransactionChangesOnlyThatTransaction() = runBlocking {
        val source = sources.observeSources().first().single()
        val income = categories.observeCategories(TransactionType.INCOME).first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 5)
        transactions.addTransaction(TransactionInput("A", 100, "PLN", date,source.id, expense.id))
        transactions.addTransaction(TransactionInput("B", 200, "PLN", date,source.id, expense.id))
        val edited = transactions.observeTransactions().first().first { it.amountMinor == 100L }
        val newDate = LocalDate.of(2026, 10, 1)

        transactions.updateTransaction(
            edited.id,
            TransactionInput("C", 150, "PLN", newDate,source.id, income.id),
        )

        val updated = transactions.getTransaction(edited.id)!!
        assertEquals("C", updated.title)
        assertEquals(150L, updated.amountMinor)
        assertEquals(newDate, updated.date)
        assertEquals(income.id, updated.categoryId)
        assertEquals(TransactionType.INCOME, updated.type)
        assertEquals(
            listOf(200L, 150L),
            transactions.observeTransactions().first().map { it.amountMinor },
        )
    }

    @Test
    fun deletingATransactionRemovesOnlyThatTransaction() = runBlocking {
        val source = sources.observeSources().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val date = LocalDate.of(2026, 11, 5)
        transactions.addTransaction(TransactionInput("A", 100, "PLN", date,source.id, expense.id))
        transactions.addTransaction(TransactionInput("B", 200, "PLN", date,source.id, expense.id))
        val deleted = transactions.observeTransactions().first().first { it.amountMinor == 100L }

        transactions.deleteTransaction(deleted.id)

        assertNull(transactions.getTransaction(deleted.id))
        assertEquals(
            listOf(200L),
            transactions.observeTransactions().first().map { it.amountMinor },
        )
    }
}
