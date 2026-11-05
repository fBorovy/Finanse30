package com.fborowy.finanse30.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.repository.CategoryRepositoryImpl
import com.fborowy.finanse30.data.repository.SourceRepositoryImpl
import com.fborowy.finanse30.data.repository.TransactionRepositoryImpl
import com.fborowy.finanse30.domain.model.NewTransaction
import com.fborowy.finanse30.domain.model.TransactionType
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinanseDatabaseTest {

    private lateinit var database: FinanseDatabase
    private lateinit var sources: SourceRepositoryImpl
    private lateinit var categories: CategoryRepositoryImpl
    private lateinit var transactions: TransactionRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FinanseDatabase::class.java)
            .addCallback(SeedCallback(context))
            .build()
        sources = SourceRepositoryImpl(database.sourceDao())
        categories = CategoryRepositoryImpl(database.categoryDao())
        transactions = TransactionRepositoryImpl(database.transactionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun newDatabaseHasStartingSourceAndCategories() = runBlocking {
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
    fun transactionsAreReturnedNewestFirstWithNamesAndType() = runBlocking {
        val source = sources.observeSources().first().single()
        val expense = categories.observeCategories(TransactionType.EXPENSE).first().first()
        val income = categories.observeCategories(TransactionType.INCOME).first().single()
        val older = LocalDate.of(2026, 11, 1)
        val newer = LocalDate.of(2026, 11, 5)

        transactions.addTransaction(NewTransaction(1999, newer, source.id, expense.id))
        transactions.addTransaction(NewTransaction(500000, older, source.id, income.id))

        val result = transactions.observeTransactions().first()
        assertEquals(listOf(newer, older), result.map { it.date })
        assertEquals(listOf(TransactionType.EXPENSE, TransactionType.INCOME), result.map { it.type })
        assertEquals(listOf(1999L, 500000L), result.map { it.amountMinor })
        assertEquals(expense.name, result[0].categoryName)
        assertEquals("Gotówka", result[0].sourceName)
    }
}
