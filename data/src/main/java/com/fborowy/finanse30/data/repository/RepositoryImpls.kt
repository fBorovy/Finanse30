package com.fborowy.finanse30.data.repository

import com.fborowy.finanse30.data.local.CategoryDao
import com.fborowy.finanse30.data.local.CategoryEntity
import com.fborowy.finanse30.data.local.CurrencyDao
import com.fborowy.finanse30.data.local.CurrencyEntity
import com.fborowy.finanse30.data.local.GroupDao
import com.fborowy.finanse30.data.local.SourceDao
import com.fborowy.finanse30.data.local.SourceEntity
import com.fborowy.finanse30.data.local.TransactionDao
import com.fborowy.finanse30.data.local.TransactionEntity
import com.fborowy.finanse30.data.local.TransactionGroupEntity
import com.fborowy.finanse30.data.local.TransactionRow
import com.fborowy.finanse30.data.local.TransferDao
import com.fborowy.finanse30.data.local.TransferEntity
import com.fborowy.finanse30.data.local.TransferRow
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.Source
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.SourceRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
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

internal class CurrencyRepositoryImpl @Inject constructor(
    private val dao: CurrencyDao,
) : CurrencyRepository {

    override fun observeCurrencyCodes(): Flow<List<String>> =
        dao.observeAll().map { rows -> rows.map { it.code } }

    override suspend fun addCurrency(code: String): Boolean =
        dao.insert(CurrencyEntity(code)) != INSERT_IGNORED
}

internal class GroupRepositoryImpl @Inject constructor(
    private val groupDao: GroupDao,
    private val transactionDao: TransactionDao,
) : GroupRepository {

    override fun observeGroups(): Flow<List<TransactionGroup>> =
        groupDao.observeAll().map { rows -> rows.map { TransactionGroup(it.id, it.name) } }

    override suspend fun addGroup(name: String): Boolean =
        groupDao.insert(TransactionGroupEntity(name = name)) != INSERT_IGNORED

    override suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?) {
        transactionDao.setGroup(transactionIds, groupId)
    }
}

internal class TransactionRepositoryImpl @Inject constructor(
    private val dao: TransactionDao,
) : TransactionRepository {

    override fun observeTransactions(range: DateRange): Flow<List<Transaction>> =
        dao.observeBetween(range.from.toEpochDay(), range.to.toEpochDay())
            .map { rows -> rows.map(TransactionRow::toDomain) }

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
    currencyCode = currencyCode,
    epochDay = date.toEpochDay(),
    sourceId = sourceId,
    categoryId = categoryId,
    groupId = groupId,
)

private fun TransactionRow.toDomain() = Transaction(
    id = id,
    title = title,
    type = type,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    date = LocalDate.ofEpochDay(epochDay),
    sourceId = sourceId,
    sourceName = sourceName,
    categoryId = categoryId,
    categoryName = categoryName,
    groupId = groupId,
    groupName = groupName,
)

internal class TransferRepositoryImpl @Inject constructor(
    private val dao: TransferDao,
) : TransferRepository {

    override fun observeTransfers(range: DateRange): Flow<List<Transfer>> =
        dao.observeBetween(range.from.toEpochDay(), range.to.toEpochDay())
            .map { rows -> rows.map(TransferRow::toDomain) }

    override suspend fun getTransfer(id: Long): Transfer? = dao.getById(id)?.toDomain()

    override suspend fun addTransfer(input: TransferInput) {
        dao.insert(input.toEntity())
    }

    override suspend fun updateTransfer(id: Long, input: TransferInput) {
        dao.update(input.toEntity(id))
    }

    override suspend fun deleteTransfer(id: Long) {
        dao.deleteById(id)
    }
}

private fun TransferInput.toEntity(id: Long = 0) = TransferEntity(
    id = id,
    title = title,
    epochDay = date.toEpochDay(),
    fromSourceId = fromSourceId,
    sentAmountMinor = sentAmountMinor,
    sentCurrencyCode = sentCurrencyCode,
    toSourceId = toSourceId,
    receivedAmountMinor = receivedAmountMinor,
    receivedCurrencyCode = receivedCurrencyCode,
)

private fun TransferRow.toDomain() = Transfer(
    id = id,
    title = title,
    date = LocalDate.ofEpochDay(epochDay),
    fromSourceId = fromSourceId,
    fromSourceName = fromSourceName,
    sentAmountMinor = sentAmountMinor,
    sentCurrencyCode = sentCurrencyCode,
    toSourceId = toSourceId,
    toSourceName = toSourceName,
    receivedAmountMinor = receivedAmountMinor,
    receivedCurrencyCode = receivedCurrencyCode,
)
