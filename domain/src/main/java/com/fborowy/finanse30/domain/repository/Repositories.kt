package com.fborowy.finanse30.domain.repository

import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow

interface SourceRepository {
    fun observeSources(): Flow<List<Source>>

    /** Returns false if a source with this name already exists. */
    suspend fun addSource(name: String): Boolean
}

interface CategoryRepository {
    fun observeCategories(type: TransactionType): Flow<List<Category>>

    /** Returns false if a category with this name already exists for [type]. */
    suspend fun addCategory(name: String, type: TransactionType): Boolean
}

interface CurrencyRepository {
    /** The user's currencies as ISO 4217 codes, with the default currency first. */
    fun observeCurrencyCodes(): Flow<List<String>>

    /** Returns false if this currency is already on the list. */
    suspend fun addCurrency(code: String): Boolean
}

interface TransactionRepository {
    /** The transactions dated within [range], newest first. */
    fun observeTransactions(range: DateRange): Flow<List<Transaction>>

    /** Returns null if the transaction no longer exists. */
    suspend fun getTransaction(id: Long): Transaction?

    suspend fun addTransaction(input: TransactionInput)

    suspend fun updateTransaction(id: Long, input: TransactionInput)

    suspend fun deleteTransaction(id: Long)
}
