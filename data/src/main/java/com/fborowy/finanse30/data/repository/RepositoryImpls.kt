package com.fborowy.finanse30.data.repository

import androidx.room.withTransaction
import com.fborowy.finanse30.data.local.AccountNumberDao
import com.fborowy.finanse30.data.local.AccountNumberEntity
import com.fborowy.finanse30.data.local.BalanceEntryDao
import com.fborowy.finanse30.data.local.BalanceEntryEntity
import com.fborowy.finanse30.data.local.CategoryDao
import com.fborowy.finanse30.data.local.CategoryEntity
import com.fborowy.finanse30.data.local.CurrencyDao
import com.fborowy.finanse30.data.local.CurrencyEntity
import com.fborowy.finanse30.data.local.ExchangeRateDao
import com.fborowy.finanse30.data.local.ExchangeRateEntity
import com.fborowy.finanse30.data.local.RateCoverageEntity
import com.fborowy.finanse30.data.remote.NbpClient
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.GroupDao
import com.fborowy.finanse30.data.local.OwnerNameDao
import com.fborowy.finanse30.data.local.OwnerNameEntity
import com.fborowy.finanse30.data.local.HEADER_SEPARATOR
import com.fborowy.finanse30.data.local.ImportProfileDao
import com.fborowy.finanse30.data.local.ImportProfileEntity
import com.fborowy.finanse30.data.local.PayeeRuleDao
import com.fborowy.finanse30.data.local.PayeeRuleEntity
import com.fborowy.finanse30.data.local.RefundLinkDao
import com.fborowy.finanse30.data.local.RefundLinkEntity
import com.fborowy.finanse30.data.local.RefundLinkRow
import com.fborowy.finanse30.data.local.DEFAULT_CHART_PERIOD
import com.fborowy.finanse30.data.local.DEFAULT_CHART_STEP
import com.fborowy.finanse30.data.local.DEFAULT_TRANSACTION_SORT
import com.fborowy.finanse30.data.local.SettingsDao
import com.fborowy.finanse30.data.local.AccountDao
import com.fborowy.finanse30.data.local.AccountEntity
import com.fborowy.finanse30.data.local.TransactionDao
import com.fborowy.finanse30.data.local.TransactionEntity
import com.fborowy.finanse30.data.local.TransactionGroupEntity
import com.fborowy.finanse30.data.local.TransactionRow
import com.fborowy.finanse30.data.local.TransactionUpdate
import com.fborowy.finanse30.data.local.TransferDao
import com.fborowy.finanse30.data.local.TransferEntity
import com.fborowy.finanse30.data.local.TransferRow
import com.fborowy.finanse30.data.local.TransferUpdate
import com.fborowy.finanse30.domain.model.AccountNumber
import com.fborowy.finanse30.domain.model.BalanceEntry
import com.fborowy.finanse30.domain.model.BalanceEntryInput
import com.fborowy.finanse30.domain.model.Category
import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.EntryIds
import com.fborowy.finanse30.domain.model.ExchangeRate
import com.fborowy.finanse30.domain.money.RateRequest
import com.fborowy.finanse30.domain.model.ImportBatch
import com.fborowy.finanse30.domain.model.NewPayeeRule
import com.fborowy.finanse30.domain.model.OwnerName
import com.fborowy.finanse30.domain.model.PayeeRule
import com.fborowy.finanse30.domain.model.PayeeRuleTarget
import com.fborowy.finanse30.domain.model.normalizedRuleKeyword
import com.fborowy.finanse30.domain.model.normalizedRuleTitle
import com.fborowy.finanse30.domain.model.RefundConversion
import com.fborowy.finanse30.domain.model.RefundLink
import com.fborowy.finanse30.domain.chart.CHART_LIST_COUNTS
import com.fborowy.finanse30.domain.chart.DEFAULT_CHART_LIST_COUNT
import com.fborowy.finanse30.domain.chart.ChartPeriod
import com.fborowy.finanse30.domain.chart.ChartStep
import com.fborowy.finanse30.domain.chart.ChartView
import com.fborowy.finanse30.domain.model.Account
import com.fborowy.finanse30.domain.model.AccountEntries
import com.fborowy.finanse30.domain.model.Transaction
import com.fborowy.finanse30.domain.model.TransactionGroup
import com.fborowy.finanse30.domain.model.TransactionInput
import com.fborowy.finanse30.domain.model.TransactionSort
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.Transfer
import com.fborowy.finanse30.domain.model.TransferInput
import com.fborowy.finanse30.domain.model.sortedByPolishName
import com.fborowy.finanse30.domain.model.transfersKeptOnOtherAccounts
import com.fborowy.finanse30.domain.money.combinedBalanceEntries
import com.fborowy.finanse30.domain.money.movementsOf
import com.fborowy.finanse30.domain.repository.AccountNumberRepository
import com.fborowy.finanse30.domain.repository.BalanceRepository
import com.fborowy.finanse30.domain.repository.CategoryRepository
import com.fborowy.finanse30.domain.repository.CurrencyRepository
import com.fborowy.finanse30.domain.repository.ExchangeRateRepository
import com.fborowy.finanse30.domain.repository.EntryRepository
import com.fborowy.finanse30.domain.repository.GroupRepository
import com.fborowy.finanse30.domain.repository.ImportRepository
import com.fborowy.finanse30.domain.repository.OwnerNameRepository
import com.fborowy.finanse30.domain.repository.RefundRepository
import com.fborowy.finanse30.domain.repository.SettingsRepository
import com.fborowy.finanse30.domain.repository.AccountRepository
import com.fborowy.finanse30.domain.repository.TransactionRepository
import com.fborowy.finanse30.domain.repository.TransferRepository
import com.fborowy.finanse30.domain.statement.TableProfile
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val INSERT_IGNORED = -1L

internal class AccountRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: AccountDao,
    private val transactionDao: TransactionDao,
    private val transferDao: TransferDao,
    private val payeeRuleDao: PayeeRuleDao,
    private val balanceEntryDao: BalanceEntryDao,
    private val groupDao: GroupDao,
    private val accountNumberDao: AccountNumberDao,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<Account>> =
        dao.observeAll().map { rows ->
            rows.map { Account(it.id, it.name, it.isInvestment) }.sortedByPolishName { it.name }
        }

    override suspend fun addAccount(name: String): Boolean =
        dao.insert(AccountEntity(name = name)) != INSERT_IGNORED

    override suspend fun renameAccount(id: Long, name: String) {
        dao.rename(id, name)
    }

    override suspend fun setInvestment(id: Long, isInvestment: Boolean) {
        dao.setInvestment(id, isInvestment)
    }

    override suspend fun countAccountUses(id: Long): Int = dao.countUses(id)

    override suspend fun deleteAccount(id: Long, replacementId: Long?) {
        database.withTransaction {
            if (replacementId != null) {
                combineBalanceHistories(keptId = replacementId, removedId = id)
                // Money moved between the two stays within one account now. Transfers that changed
                // its amount or currency stay, going to the same account, as they change its balance.
                transferDao.deleteUnchangedBetween(id, replacementId)
                transactionDao.moveAccount(id, replacementId)
                transferDao.moveAccount(id, replacementId)
                payeeRuleDao.moveAccount(id, replacementId)
                // Merged accounts are one account now, so it has both one's numbers.
                accountNumberDao.moveAccount(id, replacementId)
            }
            dao.deleteById(id)
        }
    }

    override suspend fun getAccountEntries(id: Long): AccountEntries {
        // Transfers from the account to itself go with it, so they need no category.
        val transfers = transferDao.getByAccounts(listOf(id)).filter { it.fromAccountId != it.toAccountId }
        return AccountEntries(
            transactionCount = transactionDao.countByAccount(id),
            transfersInCount = transfers.count { it.toAccountId == id },
            transfersOutCount = transfers.count { it.fromAccountId == id },
        )
    }

    override suspend fun deleteAccountWithEntries(id: Long, expenseCategoryId: Long?, incomeCategoryId: Long?) {
        database.withTransaction {
            val account = dao.getById(id) ?: return@withTransaction
            val kept = transfersKeptOnOtherAccounts(
                accountId = id,
                accountName = account.name,
                transfers = transferDao.getByAccounts(listOf(id)).map(TransferRow::toDomain),
                expenseCategoryId = expenseCategoryId,
                incomeCategoryId = incomeCategoryId,
            )
            val groupIds = transactionDao.findGroupIdsOfAccount(id) + transferDao.findGroupIdsOfAccount(id)
            transferDao.deleteByAccount(id)
            transactionDao.deleteByAccount(id)
            transactionDao.insertAll(kept.map { it.input.toEntity(it.importKey) })
            if (groupIds.isNotEmpty()) groupDao.deleteEmpty(groupIds)
            // Its balance entries and payee rules go with it, through their foreign keys.
            dao.deleteById(id)
        }
    }

    /**
     * Replaces both accounts' balance entries with entries for [keptId] that add up both balances,
     * because [removedId]'s money moves there with its entries. Must run before they move.
     */
    private suspend fun combineBalanceHistories(keptId: Long, removedId: Long) {
        val ids = listOf(keptId, removedId)
        val movements = movementsOf(
            transactionDao.getByAccounts(ids).map(TransactionRow::toDomain),
            transferDao.getByAccounts(ids).map(TransferRow::toDomain),
        )
        val combined = combinedBalanceEntries(
            keptAccountId = keptId,
            removedAccountId = removedId,
            entries = balanceEntryDao.getByAccounts(ids).map(BalanceEntryEntity::toDomain),
            movements = movements,
        )
        balanceEntryDao.deleteByAccounts(ids)
        balanceEntryDao.insertAll(
            combined.map {
                BalanceEntryEntity(
                    accountId = it.accountId,
                    epochDay = it.date.toEpochDay(),
                    amountMinor = it.amountMinor,
                    currencyCode = it.currencyCode,
                )
            },
        )
    }
}

internal class CategoryRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: CategoryDao,
    private val transactionDao: TransactionDao,
    private val payeeRuleDao: PayeeRuleDao,
    private val groupDao: GroupDao,
) : CategoryRepository {

    override fun observeCategories(type: TransactionType): Flow<List<Category>> =
        dao.observeByType(type).map { rows ->
            rows.map { Category(it.id, it.name, it.type) }.sortedByPolishName { it.name }
        }

    override suspend fun addCategory(name: String, type: TransactionType): Boolean =
        dao.insert(CategoryEntity(name = name, type = type)) != INSERT_IGNORED

    override suspend fun renameCategory(id: Long, name: String) {
        dao.rename(id, name)
    }

    override suspend fun countCategoryUses(id: Long): Int = dao.countUses(id)

    override suspend fun deleteCategory(id: Long, replacementId: Long?) {
        database.withTransaction {
            if (replacementId != null) {
                transactionDao.moveCategory(id, replacementId)
                payeeRuleDao.moveCategory(id, replacementId)
            }
            dao.deleteById(id)
        }
    }

    override suspend fun deleteCategoryWithTransactions(id: Long) {
        database.withTransaction {
            val groupIds = transactionDao.findGroupIdsOfCategory(id)
            // Their refund links go with them, through their foreign keys.
            transactionDao.deleteByCategory(id)
            if (groupIds.isNotEmpty()) groupDao.deleteEmpty(groupIds)
            // Its payee rules go with it, through their foreign key.
            dao.deleteById(id)
        }
    }
}

internal class CurrencyRepositoryImpl @Inject constructor(
    private val dao: CurrencyDao,
) : CurrencyRepository {

    override fun observeCurrencyCodes(): Flow<List<String>> =
        dao.observeAll().map { rows -> rows.map { it.code } }

    override suspend fun addCurrency(code: String): Boolean =
        dao.insert(CurrencyEntity(code)) != INSERT_IGNORED

    override suspend fun isCurrencyUsed(code: String): Boolean = dao.isUsed(code)

    override suspend fun removeCurrency(code: String) {
        dao.delete(code)
    }

    override fun observeFirstUseDates(): Flow<Map<String, LocalDate>> =
        dao.observeFirstUses().map { rows -> rows.associate { it.currencyCode to LocalDate.ofEpochDay(it.firstEpochDay) } }

    override fun observePreferredCurrencyCode(): Flow<String> = dao.observePreferredCurrencyCode()

    override suspend fun setPreferredCurrencyCode(code: String) {
        dao.setPreferredCurrencyCode(code)
    }
}

internal class SettingsRepositoryImpl @Inject constructor(
    private val dao: SettingsDao,
) : SettingsRepository {

    // A name this version doesn't know falls back to the starting order instead of failing.
    override fun observeTransactionSort(): Flow<TransactionSort> =
        dao.observeTransactionSort().map { name ->
            TransactionSort.entries.firstOrNull { it.name == name } ?: TransactionSort.valueOf(DEFAULT_TRANSACTION_SORT)
        }

    override suspend fun setTransactionSort(sort: TransactionSort) {
        dao.setTransactionSort(sort.name)
    }

    override fun observeAppLockEnabled(): Flow<Boolean> = dao.observeAppLockEnabled()

    override suspend fun setAppLockEnabled(enabled: Boolean) {
        dao.setAppLockEnabled(enabled)
    }

    // A name this version doesn't know, a custom range, or a count not offered falls back to the starting view.
    override fun observeChartView(): Flow<ChartView> =
        dao.observeChartView().map { row ->
            ChartView(
                period = ChartPeriod.entries.firstOrNull { it.name == row.chartPeriod && it != ChartPeriod.CUSTOM }
                    ?: ChartPeriod.valueOf(DEFAULT_CHART_PERIOD),
                step = ChartStep.entries.firstOrNull { it.name == row.chartStep } ?: ChartStep.valueOf(DEFAULT_CHART_STEP),
                largestCount = row.largestCount.takeIf { it in CHART_LIST_COUNTS } ?: DEFAULT_CHART_LIST_COUNT,
                groupsCount = row.groupsCount.takeIf { it in CHART_LIST_COUNTS } ?: DEFAULT_CHART_LIST_COUNT,
            )
        }

    override suspend fun setChartPeriod(period: ChartPeriod) {
        require(period != ChartPeriod.CUSTOM) { "A custom range isn't kept" }
        dao.setChartPeriod(period.name)
    }

    override suspend fun setLargestCount(count: Int) {
        require(count in CHART_LIST_COUNTS) { "Not a list count: $count" }
        dao.setLargestCount(count)
    }

    override suspend fun setGroupsCount(count: Int) {
        require(count in CHART_LIST_COUNTS) { "Not a list count: $count" }
        dao.setGroupsCount(count)
    }

    override suspend fun setChartStep(step: ChartStep) {
        dao.setChartStep(step.name)
    }
}

internal class AccountNumberRepositoryImpl @Inject constructor(
    private val dao: AccountNumberDao,
) : AccountNumberRepository {

    override fun observeAccountNumbers(): Flow<List<AccountNumber>> =
        dao.observeAll().map { rows -> rows.map { AccountNumber(it.number, it.accountId) } }

    override suspend fun addAccountNumber(accountId: Long, number: String): Boolean =
        dao.insert(AccountNumberEntity(number, accountId)) != INSERT_IGNORED

    override suspend fun deleteAccountNumber(number: String) {
        dao.delete(number)
    }
}

internal class OwnerNameRepositoryImpl @Inject constructor(
    private val dao: OwnerNameDao,
) : OwnerNameRepository {

    override fun observeOwnerNames(): Flow<List<OwnerName>> =
        dao.observeAll().map { rows -> rows.map { OwnerName(it.id, it.name) }.sortedByPolishName { it.name } }

    override suspend fun addOwnerName(name: String): Boolean =
        dao.insert(OwnerNameEntity(name = name)) != INSERT_IGNORED

    override suspend fun renameOwnerName(id: Long, name: String) {
        dao.rename(id, name)
    }

    override suspend fun deleteOwnerName(id: Long) {
        dao.deleteById(id)
    }
}

internal class GroupRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val groupDao: GroupDao,
    private val transactionDao: TransactionDao,
    private val transferDao: TransferDao,
) : GroupRepository {

    override fun observeGroups(): Flow<List<TransactionGroup>> =
        groupDao.observeAll().map { rows ->
            rows.map { TransactionGroup(it.id, it.name) }.sortedByPolishName { it.name }
        }

    override suspend fun addGroup(name: String): Boolean =
        groupDao.insert(TransactionGroupEntity(name = name)) != INSERT_IGNORED

    override suspend fun assignToGroup(transactionIds: Collection<Long>, groupId: Long?, transferIds: Collection<Long>) {
        database.leavingGroups(
            groupDao,
            { transactionDao.findGroupIds(transactionIds) + transferDao.findGroupIds(transferIds) },
        ) {
            transactionDao.setGroup(transactionIds, groupId)
            transferDao.setGroup(transferIds, groupId)
        }
    }

    override suspend fun renameGroup(id: Long, name: String) {
        groupDao.rename(id, name)
    }

    override suspend fun countGroupUses(id: Long): Int = groupDao.countUses(id)

    override suspend fun deleteGroup(id: Long, replacementId: Long?) {
        database.withTransaction {
            transactionDao.moveGroup(id, replacementId)
            transferDao.moveGroup(id, replacementId)
            groupDao.deleteById(id)
        }
    }
}

/**
 * Runs [change] on some entries, then deletes the groups they were in, as [findGroupIds] gives them
 * before the change, that have no transactions or transfers left.
 */
private suspend fun FinanseDatabase.leavingGroups(
    groupDao: GroupDao,
    findGroupIds: suspend () -> Collection<Long>,
    change: suspend () -> Unit,
) = withTransaction {
    val groupIds = findGroupIds().distinct()
    change()
    if (groupIds.isNotEmpty()) groupDao.deleteEmpty(groupIds)
}

internal class TransactionRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: TransactionDao,
    private val groupDao: GroupDao,
) : TransactionRepository {

    override fun observeTransactions(range: DateRange): Flow<List<Transaction>> =
        dao.observeBetween(range.from.toEpochDay(), range.to.toEpochDay())
            .map { rows -> rows.map(TransactionRow::toDomain) }

    override fun observeAllTransactions(): Flow<List<Transaction>> =
        dao.observeAll().map { rows -> rows.map(TransactionRow::toDomain) }

    override suspend fun getTransaction(id: Long): Transaction? =
        dao.getById(id)?.toDomain()

    override suspend fun addTransaction(input: TransactionInput): Long =
        dao.insert(input.toEntity())

    override suspend fun updateTransaction(id: Long, input: TransactionInput) {
        database.leavingGroups(groupDao, { dao.findGroupIds(listOf(id)) }) { dao.update(input.toUpdate(id)) }
    }

    override suspend fun deleteTransaction(id: Long) {
        database.leavingGroups(groupDao, { dao.findGroupIds(listOf(id)) }) { dao.deleteByIds(listOf(id)) }
    }
}

internal class EntryRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val transactionDao: TransactionDao,
    private val transferDao: TransferDao,
    private val balanceEntryDao: BalanceEntryDao,
    private val groupDao: GroupDao,
) : EntryRepository {

    override suspend fun deleteEntries(ids: EntryIds) {
        database.leavingGroups(
            groupDao,
            { transactionDao.findGroupIds(ids.transactionIds) + transferDao.findGroupIds(ids.transferIds) },
        ) {
            if (ids.transactionIds.isNotEmpty()) transactionDao.deleteByIds(ids.transactionIds)
            if (ids.transferIds.isNotEmpty()) transferDao.deleteByIds(ids.transferIds)
            if (ids.balanceEntryIds.isNotEmpty()) balanceEntryDao.deleteByIds(ids.balanceEntryIds)
        }
    }
}

private fun TransactionInput.toEntity(importKey: String? = null) = TransactionEntity(
    title = title,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    epochDay = date.toEpochDay(),
    accountId = accountId,
    categoryId = categoryId,
    groupId = groupId,
    importKey = importKey,
)

private fun TransactionInput.toUpdate(id: Long) = TransactionUpdate(
    id = id,
    title = title,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    epochDay = date.toEpochDay(),
    accountId = accountId,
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
    accountId = accountId,
    accountName = accountName,
    categoryId = categoryId,
    categoryName = categoryName,
    groupId = groupId,
    groupName = groupName,
    importKey = importKey,
)

internal class TransferRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: TransferDao,
    private val groupDao: GroupDao,
) : TransferRepository {

    override fun observeTransfers(range: DateRange): Flow<List<Transfer>> =
        dao.observeBetween(range.from.toEpochDay(), range.to.toEpochDay())
            .map { rows -> rows.map(TransferRow::toDomain) }

    override fun observeAllTransfers(): Flow<List<Transfer>> =
        dao.observeAll().map { rows -> rows.map(TransferRow::toDomain) }

    override suspend fun getTransfer(id: Long): Transfer? = dao.getById(id)?.toDomain()

    override suspend fun addTransfer(input: TransferInput) {
        dao.insert(input.toEntity())
    }

    override suspend fun updateTransfer(id: Long, input: TransferInput) {
        database.leavingGroups(groupDao, { dao.findGroupIds(listOf(id)) }) { dao.update(input.toUpdate(id)) }
    }

    override suspend fun deleteTransfer(id: Long) {
        database.leavingGroups(groupDao, { dao.findGroupIds(listOf(id)) }) { dao.deleteById(id) }
    }
}

private fun TransferInput.toEntity(fromImportKey: String? = null, toImportKey: String? = null) = TransferEntity(
    title = title,
    epochDay = date.toEpochDay(),
    fromAccountId = fromAccountId,
    sentAmountMinor = sentAmountMinor,
    sentCurrencyCode = sentCurrencyCode,
    toAccountId = toAccountId,
    receivedAmountMinor = receivedAmountMinor,
    receivedCurrencyCode = receivedCurrencyCode,
    fromImportKey = fromImportKey,
    toImportKey = toImportKey,
    groupId = groupId,
)

private fun TransferInput.toUpdate(id: Long) = TransferUpdate(
    id = id,
    title = title,
    epochDay = date.toEpochDay(),
    fromAccountId = fromAccountId,
    sentAmountMinor = sentAmountMinor,
    sentCurrencyCode = sentCurrencyCode,
    toAccountId = toAccountId,
    receivedAmountMinor = receivedAmountMinor,
    receivedCurrencyCode = receivedCurrencyCode,
    groupId = groupId,
)

private fun TransferRow.toDomain() = Transfer(
    id = id,
    title = title,
    date = LocalDate.ofEpochDay(epochDay),
    fromAccountId = fromAccountId,
    fromAccountName = fromAccountName,
    sentAmountMinor = sentAmountMinor,
    sentCurrencyCode = sentCurrencyCode,
    toAccountId = toAccountId,
    toAccountName = toAccountName,
    receivedAmountMinor = receivedAmountMinor,
    receivedCurrencyCode = receivedCurrencyCode,
    fromImportKey = fromImportKey,
    toImportKey = toImportKey,
    groupId = groupId,
    groupName = groupName,
)

/** SQLite limits the values in one query, so long key lists are looked up in chunks. */
private const val KEYS_PER_QUERY = 500

internal class BalanceRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: BalanceEntryDao,
) : BalanceRepository {

    override fun observeBalanceEntries(): Flow<List<BalanceEntry>> =
        dao.observeAll().map { rows -> rows.map(BalanceEntryEntity::toDomain) }

    override suspend fun getBalanceEntry(id: Long): BalanceEntry? = dao.getById(id)?.toDomain()

    override suspend fun saveBalanceEntry(id: Long?, input: BalanceEntryInput) {
        val entity = BalanceEntryEntity(
            id = id ?: 0,
            accountId = input.accountId,
            epochDay = input.date.toEpochDay(),
            amountMinor = input.amountMinor,
            currencyCode = input.currencyCode,
        )
        database.withTransaction {
            dao.deleteOthersOnDay(entity.accountId, entity.currencyCode, entity.epochDay, exceptId = entity.id)
            if (id == null) dao.insert(entity) else dao.update(entity)
        }
    }

    override suspend fun deleteBalanceEntry(id: Long) {
        dao.deleteById(id)
    }
}

private fun BalanceEntryEntity.toDomain() = BalanceEntry(
    id = id,
    accountId = accountId,
    date = LocalDate.ofEpochDay(epochDay),
    amountMinor = amountMinor,
    currencyCode = currencyCode,
)

private fun PayeeRuleEntity.toDomain(): PayeeRule {
    val target = categoryId?.let { PayeeRuleTarget.Category(it) }
        ?: PayeeRuleTarget.OwnAccount(checkNotNull(transferAccountId) { "Rule $id has no target" })
    return PayeeRule(id, keyword, target, title)
}

private fun NewPayeeRule.toEntity(id: Long = 0) = PayeeRuleEntity(
    id = id,
    keyword = normalizedRuleKeyword(keyword),
    categoryId = (target as? PayeeRuleTarget.Category)?.categoryId,
    transferAccountId = (target as? PayeeRuleTarget.OwnAccount)?.accountId,
    title = normalizedRuleTitle(title),
)

internal class ImportRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val transactionDao: TransactionDao,
    private val transferDao: TransferDao,
    private val payeeRuleDao: PayeeRuleDao,
    private val importProfileDao: ImportProfileDao,
    private val balanceEntryDao: BalanceEntryDao,
    private val refundLinkDao: RefundLinkDao,
) : ImportRepository {

    override suspend fun findImportedKeys(keys: Collection<String>): Set<String> =
        keys.distinct().chunked(KEYS_PER_QUERY).flatMapTo(mutableSetOf()) { chunk ->
            transactionDao.findImportKeys(chunk) + transferDao.findImportKeys(chunk)
        }

    override suspend fun getPayeeRules(): List<PayeeRule> = payeeRuleDao.getAll().map { it.toDomain() }

    override fun observePayeeRules(): Flow<List<PayeeRule>> =
        payeeRuleDao.observeAll().map { rows -> rows.map { it.toDomain() }.sortedByPolishName { it.keyword } }

    override suspend fun savePayeeRule(id: Long?, rule: NewPayeeRule): Boolean =
        database.withTransaction {
            val entity = rule.toEntity(id ?: 0)
            val sameKeyword = payeeRuleDao.findByKeyword(entity.keyword)
            when {
                sameKeyword != null && sameKeyword.id != id -> false
                id == null -> payeeRuleDao.insert(entity) != -1L
                else -> {
                    payeeRuleDao.update(entity)
                    true
                }
            }
        }

    override suspend fun deletePayeeRules(ids: Collection<Long>) {
        payeeRuleDao.deleteByIds(ids)
    }

    override suspend fun saveImport(batch: ImportBatch) {
        database.withTransaction {
            val ids = transactionDao.insertAll(batch.transactions.map { it.input.toEntity(importKey = it.importKey) })
            refundLinkDao.insertAll(
                batch.transactions.zip(ids).flatMap { (transaction, id) ->
                    transaction.linkedExpenses.map { RefundLinkEntity(incomeId = id, expenseId = it.transactionId, amountMinor = it.amountMinor) } +
                        transaction.linkedIncomes.map { RefundLinkEntity(incomeId = it.transactionId, expenseId = id, amountMinor = it.amountMinor) }
                },
            )
            transferDao.insertAll(batch.transfers.map { it.input.toEntity(it.fromImportKey, it.toImportKey) })
            batch.existingEntryKeys.transactionKeys.forEach { (id, key) -> transactionDao.setImportKey(id, key) }
            batch.existingEntryKeys.transferKeys.forEach { (id, keys) ->
                transferDao.setImportKeys(id, fromKey = keys.first, toKey = keys.second)
            }
            batch.rules.forEach { payeeRuleDao.upsert(it.toEntity()) }
            batch.balances.forEach {
                val epochDay = it.date.toEpochDay()
                // The bank's balance wins over one typed in for the same day.
                balanceEntryDao.deleteOthersOnDay(it.accountId, it.currencyCode, epochDay, exceptId = 0)
                balanceEntryDao.insert(
                    BalanceEntryEntity(
                        accountId = it.accountId,
                        epochDay = epochDay,
                        amountMinor = it.amountMinor,
                        currencyCode = it.currencyCode,
                    ),
                )
            }
        }
    }

    override suspend fun getSavedProfiles(): List<TableProfile> =
        importProfileDao.getAll().map { it.toDomain() }.sortedByPolishName { it.bankName }

    override fun observeSavedProfiles(): Flow<List<TableProfile>> =
        importProfileDao.observeAll().map { rows ->
            rows.map { it.toDomain() }.sortedByPolishName { it.bankName }
        }

    override suspend fun renameProfile(id: String, bankName: String) {
        importProfileDao.rename(id, bankName)
    }

    override suspend fun deleteProfile(id: String) {
        importProfileDao.deleteById(id)
    }

    override suspend fun saveProfile(profile: TableProfile): TableProfile {
        val header = checkNotNull(profile.header) { "A saved profile needs the header it was made from" }
            .joinToString(HEADER_SEPARATOR.toString())
        // Matching the same bank's columns again keeps the id that its imported rows' keys start with.
        val saved = profile.copy(id = importProfileDao.findByHeader(header)?.id ?: profile.id)
        importProfileDao.upsert(saved.toEntity(header))
        return saved
    }
}

private fun ImportProfileEntity.toDomain() = TableProfile(
    id = id,
    bankName = bankName,
    date = dateColumn,
    amount = amountColumn,
    amountIn = amountInColumn,
    amountOut = amountOutColumn,
    currency = currencyColumn,
    fixedCurrency = fixedCurrency,
    payeeWhenOut = listOfNotNull(payeeColumn),
    description = listOfNotNull(descriptionColumn),
    header = header.split(HEADER_SEPARATOR),
)

/** Saved profiles come from column matching, which sets one payee and one description column. */
private fun TableProfile.toEntity(header: String) = ImportProfileEntity(
    id = id,
    bankName = bankName,
    header = header,
    dateColumn = date,
    amountColumn = amount,
    amountInColumn = amountIn,
    amountOutColumn = amountOut,
    currencyColumn = currency,
    fixedCurrency = fixedCurrency,
    payeeColumn = payeeWhenOut.firstOrNull(),
    descriptionColumn = description.firstOrNull(),
)

internal class RefundRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: RefundLinkDao,
) : RefundRepository {

    override fun observeLinks(range: DateRange): Flow<List<RefundLink>> =
        dao.observeTouchingDays(range.from.toEpochDay(), range.to.toEpochDay())
            .map { rows -> rows.map(RefundLinkRow::toDomain) }

    override suspend fun getAllLinks(): List<RefundLink> = dao.getAll().map(RefundLinkRow::toDomain)

    override suspend fun getLinksOfIncome(incomeId: Long): List<RefundLink> =
        dao.getByIncome(incomeId).map(RefundLinkRow::toDomain)

    override suspend fun setLinksOfIncome(incomeId: Long, links: List<RefundLink>) {
        require(links.all { it.incomeId == incomeId }) { "Links of another income: $links" }
        database.withTransaction {
            dao.deleteByIncome(incomeId)
            dao.insertAll(links.map { RefundLinkEntity(it.incomeId, it.expenseId, it.amountMinor) })
        }
    }

    override suspend fun getLinksOfExpense(expenseId: Long): List<RefundLink> =
        dao.getByExpense(expenseId).map(RefundLinkRow::toDomain)

    override suspend fun setLinksOfExpense(expenseId: Long, links: List<RefundLink>) {
        require(links.all { it.expenseId == expenseId }) { "Links of another expense: $links" }
        database.withTransaction {
            dao.deleteByExpense(expenseId)
            dao.insertAll(links.map { RefundLinkEntity(it.incomeId, it.expenseId, it.amountMinor) })
        }
    }
}

private fun RefundLinkRow.toDomain() = RefundLink(
    incomeId = incomeId,
    expenseId = expenseId,
    amountMinor = amountMinor,
    conversion = if (incomeCurrencyCode == expenseCurrencyCode) {
        null
    } else {
        RefundConversion(incomeCurrencyCode, LocalDate.ofEpochDay(incomeEpochDay), expenseCurrencyCode)
    },
)

internal class ExchangeRateRepositoryImpl @Inject constructor(
    private val database: FinanseDatabase,
    private val dao: ExchangeRateDao,
    private val nbp: NbpClient,
) : ExchangeRateRepository {

    override fun observeRates(): Flow<List<ExchangeRate>> =
        dao.observeAll().map { rows ->
            rows.map { ExchangeRate(it.currencyCode, LocalDate.ofEpochDay(it.epochDay), BigDecimal(it.plnPerUnit)) }
        }

    override suspend fun getFetchedRanges(): Map<String, DateRange> =
        dao.getCoverage().associate { it.currencyCode to DateRange(LocalDate.ofEpochDay(it.fromEpochDay), LocalDate.ofEpochDay(it.toEpochDay)) }

    override suspend fun fetchRates(request: RateRequest): Boolean {
        val code = request.currencyCode
        val rates = nbp.rates(code, request.range) ?: return false
        database.withTransaction {
            dao.insertAll(rates.map { ExchangeRateEntity(code, it.date.toEpochDay(), it.plnPerUnit.toPlainString()) })
            // The request adjoins the days fetched before, so together they stay one piece.
            val before = dao.getCoverage(code)
            val from = request.range.from.toEpochDay()
            val to = request.range.to.toEpochDay()
            dao.setCoverage(
                RateCoverageEntity(
                    currencyCode = code,
                    fromEpochDay = minOf(from, before?.fromEpochDay ?: from),
                    toEpochDay = maxOf(to, before?.toEpochDay ?: to),
                ),
            )
        }
        return true
    }
}
