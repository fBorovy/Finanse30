package com.fborowy.finanse30.data.repository

import com.fborowy.finanse30.data.local.CategoryDao
import com.fborowy.finanse30.data.local.CategoryEntity
import com.fborowy.finanse30.data.local.SourceDao
import com.fborowy.finanse30.data.local.SourceEntity
import com.fborowy.finanse30.data.local.TransactionDao
import com.fborowy.finanse30.data.local.TransactionEntity
import com.fborowy.finanse30.data.local.TransactionRow
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val INSERT_IGNORED = -1L

internal class SourceRepositoryImpl @Inject constructor(
    private val dao: SourceDao,
) : SourceRepository {

    override fun observeSources(): Flow<List<Source>> =
        dao.observeAll().map { rows -> rows.map { Source(it.id, it.name) } }

    override suspend fun addSource(name: String): Boolean =
        dao.insert(SourceEntity(name = name)) != INSERT_IGNORED
}

internal class CategoryRepositoryImpl @Inject constructor(
    private val dao: CategoryDao,
) : CategoryRepository {

    override fun observeCategories(type: TransactionType): Flow<List<Category>> =
        dao.observeByType(type).map { rows -> rows.map { Category(it.id, it.name, it.type) } }

    override suspend fun addCategory(name: String, type: TransactionType): Boolean =
        dao.insert(CategoryEntity(name = name, type = type)) != INSERT_IGNORED
}

internal class TransactionRepositoryImpl @Inject constructor(
    private val dao: TransactionDao,
) : TransactionRepository {

    override fun observeTransactions(): Flow<List<Transaction>> =
        dao.observeAll().map { rows -> rows.map(TransactionRow::toDomain) }

    override suspend fun getTransaction(id: Long): Transaction? =
        dao.getById(id)?.toDomain()

    override suspend fun addTransaction(input: TransactionInput) {
        dao.insert(input.toEntity())
    }

    override suspend fun updateTransaction(id: Long, input: TransactionInput) {
        dao.update(input.toEntity(id))
    }

    override suspend fun deleteTransaction(id: Long) {
        dao.deleteById(id)
    }
}

private fun TransactionInput.toEntity(id: Long = 0) = TransactionEntity(
    id = id,
    title = title,
    amountMinor = amountMinor,
    epochDay = date.toEpochDay(),
    sourceId = sourceId,
    categoryId = categoryId,
)

private fun TransactionRow.toDomain() = Transaction(
    id = id,
    title = title,
    type = type,
    amountMinor = amountMinor,
    date = LocalDate.ofEpochDay(epochDay),
    sourceId = sourceId,
    sourceName = sourceName,
    categoryId = categoryId,
    categoryName = categoryName,
)
