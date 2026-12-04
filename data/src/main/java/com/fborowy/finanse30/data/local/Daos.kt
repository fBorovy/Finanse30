package com.fborowy.finanse30.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.fborowy.finanse30.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow

@Dao
internal interface AccountDao {
    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM sources")
    fun observeAll(): Flow<List<AccountEntity>>

    /** Returns -1 if the name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(account: AccountEntity): Long

    @Query("UPDATE sources SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE sources SET isInvestment = :isInvestment WHERE id = :id")
    suspend fun setInvestment(id: Long, isInvestment: Boolean)

    @Query(
        """
        SELECT (SELECT COUNT(*) FROM transactions WHERE sourceId = :id)
             + (SELECT COUNT(*) FROM transfers WHERE fromSourceId = :id OR toSourceId = :id)
        """,
    )
    suspend fun countUses(id: Long): Int

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
internal interface CategoryDao {
    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM categories WHERE type = :type")
    fun observeByType(type: TransactionType): Flow<List<CategoryEntity>>

    /** Returns -1 if the name already exists for this type. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CategoryEntity): Long

    @Query("UPDATE categories SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :id")
    suspend fun countUses(id: Long): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
internal interface CurrencyDao {
    /** The default currency first, then by code. */
    @Query("SELECT * FROM currencies ORDER BY code != 'PLN', code")
    fun observeAll(): Flow<List<CurrencyEntity>>

    /** Returns -1 if the currency is already on the list. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(currency: CurrencyEntity): Long

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM transactions WHERE currencyCode = :code)
            OR EXISTS(SELECT 1 FROM transfers WHERE sentCurrencyCode = :code OR receivedCurrencyCode = :code)
            OR EXISTS(SELECT 1 FROM balance_entries WHERE currencyCode = :code)
        """,
    )
    suspend fun isUsed(code: String): Boolean

    @Query("DELETE FROM currencies WHERE code = :code")
    suspend fun delete(code: String)

    /** Each currency with an entry, with the day of its first: a transaction, either side of a transfer or a balance. */
    @Query(
        """
        SELECT currencyCode, MIN(epochDay) AS firstEpochDay FROM (
            SELECT currencyCode, epochDay FROM transactions
            UNION ALL SELECT sentCurrencyCode, epochDay FROM transfers
            UNION ALL SELECT receivedCurrencyCode, epochDay FROM transfers
            UNION ALL SELECT currencyCode, epochDay FROM balance_entries
        ) GROUP BY currencyCode
        """,
    )
    fun observeFirstUses(): Flow<List<CurrencyFirstUse>>

    @Query("SELECT preferredCurrencyCode FROM settings WHERE id = $SETTINGS_ID")
    fun observePreferredCurrencyCode(): Flow<String>

    /** [code] must be on the list. */
    @Query("UPDATE settings SET preferredCurrencyCode = :code WHERE id = $SETTINGS_ID")
    suspend fun setPreferredCurrencyCode(code: String)
}

@Dao
internal interface SettingsDao {

    @Query("SELECT transactionSort FROM settings WHERE id = $SETTINGS_ID")
    fun observeTransactionSort(): Flow<String>

    @Query("UPDATE settings SET transactionSort = :sort WHERE id = $SETTINGS_ID")
    suspend fun setTransactionSort(sort: String)

    @Query("SELECT appLockEnabled FROM settings WHERE id = $SETTINGS_ID")
    fun observeAppLockEnabled(): Flow<Boolean>

    @Query("UPDATE settings SET appLockEnabled = :enabled WHERE id = $SETTINGS_ID")
    suspend fun setAppLockEnabled(enabled: Boolean)

    @Query("SELECT chartPeriod, chartStep, largestCount, groupsCount FROM settings WHERE id = $SETTINGS_ID")
    fun observeChartView(): Flow<ChartViewRow>

    @Query("UPDATE settings SET chartPeriod = :period WHERE id = $SETTINGS_ID")
    suspend fun setChartPeriod(period: String)

    @Query("UPDATE settings SET chartStep = :step WHERE id = $SETTINGS_ID")
    suspend fun setChartStep(step: String)

    @Query("UPDATE settings SET largestCount = :count WHERE id = $SETTINGS_ID")
    suspend fun setLargestCount(count: Int)

    @Query("UPDATE settings SET groupsCount = :count WHERE id = $SETTINGS_ID")
    suspend fun setGroupsCount(count: Int)
}

/** The names of the period and step kept for the Charts tab, and how many rows its lists show. */
internal data class ChartViewRow(val chartPeriod: String, val chartStep: String, val largestCount: Int, val groupsCount: Int)

internal data class CurrencyFirstUse(val currencyCode: String, val firstEpochDay: Long)

@Dao
internal interface AccountNumberDao {
    @Query("SELECT * FROM account_numbers ORDER BY number")
    fun observeAll(): Flow<List<AccountNumberEntity>>

    /** Returns -1 if an account already has the number. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(number: AccountNumberEntity): Long

    @Query("DELETE FROM account_numbers WHERE number = :number")
    suspend fun delete(number: String)

    @Query("UPDATE account_numbers SET sourceId = :toId WHERE sourceId = :fromId")
    suspend fun moveAccount(fromId: Long, toId: Long)
}

@Dao
internal interface OwnerNameDao {
    @Query("SELECT * FROM owner_names")
    fun observeAll(): Flow<List<OwnerNameEntity>>

    /** Returns -1 if the name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(name: OwnerNameEntity): Long

    @Query("UPDATE owner_names SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM owner_names WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
internal interface GroupDao {
    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM transaction_groups")
    fun observeAll(): Flow<List<TransactionGroupEntity>>

    /** Returns -1 if the name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(group: TransactionGroupEntity): Long

    @Query("UPDATE transaction_groups SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("SELECT (SELECT COUNT(*) FROM transactions WHERE groupId = :id) + (SELECT COUNT(*) FROM transfers WHERE groupId = :id)")
    suspend fun countUses(id: Long): Int

    /** Its transactions leave the group, through the foreign key. */
    @Query("DELETE FROM transaction_groups WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Deletes those of the groups with [ids] that no transaction or transfer is in. */
    @Query(
        """
        DELETE FROM transaction_groups
        WHERE id IN (:ids) AND id NOT IN (SELECT groupId FROM transactions WHERE groupId IS NOT NULL)
            AND id NOT IN (SELECT groupId FROM transfers WHERE groupId IS NOT NULL)
        """,
    )
    suspend fun deleteEmpty(ids: Collection<Long>)
}

@Dao
internal interface TransactionDao {
    @Query(
        """
        SELECT t.id, t.title, t.amountMinor, t.currencyCode, t.epochDay, c.type,
               t.sourceId, s.name AS sourceName, t.categoryId, c.name AS categoryName,
               t.groupId, g.name AS groupName, t.importKey
        FROM transactions t
        INNER JOIN sources s ON s.id = t.sourceId
        INNER JOIN categories c ON c.id = t.categoryId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.epochDay BETWEEN :fromEpochDay AND :toEpochDay
        ORDER BY t.epochDay DESC, t.id DESC
        """,
    )
    fun observeBetween(fromEpochDay: Long, toEpochDay: Long): Flow<List<TransactionRow>>

    @Query(
        """
        SELECT t.id, t.title, t.amountMinor, t.currencyCode, t.epochDay, c.type,
               t.sourceId, s.name AS sourceName, t.categoryId, c.name AS categoryName,
               t.groupId, g.name AS groupName, t.importKey
        FROM transactions t
        INNER JOIN sources s ON s.id = t.sourceId
        INNER JOIN categories c ON c.id = t.categoryId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        ORDER BY t.epochDay DESC, t.id DESC
        """,
    )
    fun observeAll(): Flow<List<TransactionRow>>

    @Query(
        """
        SELECT t.id, t.title, t.amountMinor, t.currencyCode, t.epochDay, c.type,
               t.sourceId, s.name AS sourceName, t.categoryId, c.name AS categoryName,
               t.groupId, g.name AS groupName, t.importKey
        FROM transactions t
        INNER JOIN sources s ON s.id = t.sourceId
        INNER JOIN categories c ON c.id = t.categoryId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.id = :id
        """,
    )
    suspend fun getById(id: Long): TransactionRow?

    @Insert
    suspend fun insert(transaction: TransactionEntity): Long

    @Insert
    suspend fun insertAll(transactions: List<TransactionEntity>): List<Long>

    @Update(entity = TransactionEntity::class)
    suspend fun update(transaction: TransactionUpdate)

    @Query("DELETE FROM transactions WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("UPDATE transactions SET groupId = :groupId WHERE id IN (:ids)")
    suspend fun setGroup(ids: Collection<Long>, groupId: Long?)

    @Query("SELECT DISTINCT groupId FROM transactions WHERE id IN (:ids) AND groupId IS NOT NULL")
    suspend fun findGroupIds(ids: Collection<Long>): List<Long>

    @Query("SELECT importKey FROM transactions WHERE importKey IN (:keys)")
    suspend fun findImportKeys(keys: List<String>): List<String>

    @Query("UPDATE transactions SET importKey = :key WHERE id = :id")
    suspend fun setImportKey(id: Long, key: String)

    @Query(
        """
        SELECT t.id, t.title, t.amountMinor, t.currencyCode, t.epochDay, c.type,
               t.sourceId, s.name AS sourceName, t.categoryId, c.name AS categoryName,
               t.groupId, g.name AS groupName, t.importKey
        FROM transactions t
        INNER JOIN sources s ON s.id = t.sourceId
        INNER JOIN categories c ON c.id = t.categoryId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.sourceId IN (:accountIds)
        """,
    )
    suspend fun getByAccounts(accountIds: List<Long>): List<TransactionRow>

    @Query("UPDATE transactions SET sourceId = :toId WHERE sourceId = :fromId")
    suspend fun moveAccount(fromId: Long, toId: Long)

    @Query("SELECT COUNT(*) FROM transactions WHERE sourceId = :accountId")
    suspend fun countByAccount(accountId: Long): Int

    @Query("SELECT DISTINCT groupId FROM transactions WHERE sourceId = :accountId AND groupId IS NOT NULL")
    suspend fun findGroupIdsOfAccount(accountId: Long): List<Long>

    @Query("DELETE FROM transactions WHERE sourceId = :accountId")
    suspend fun deleteByAccount(accountId: Long)

    @Query("SELECT DISTINCT groupId FROM transactions WHERE categoryId = :categoryId AND groupId IS NOT NULL")
    suspend fun findGroupIdsOfCategory(categoryId: Long): List<Long>

    @Query("DELETE FROM transactions WHERE categoryId = :categoryId")
    suspend fun deleteByCategory(categoryId: Long)

    @Query("UPDATE transactions SET categoryId = :toId WHERE categoryId = :fromId")
    suspend fun moveCategory(fromId: Long, toId: Long)

    @Query("UPDATE transactions SET groupId = :toId WHERE groupId = :fromId")
    suspend fun moveGroup(fromId: Long, toId: Long?)
}

@Dao
internal interface TransferDao {
    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode,
               t.fromImportKey, t.toImportKey, t.groupId, g.name AS groupName
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.epochDay BETWEEN :fromEpochDay AND :toEpochDay
        ORDER BY t.epochDay DESC, t.id DESC
        """,
    )
    fun observeBetween(fromEpochDay: Long, toEpochDay: Long): Flow<List<TransferRow>>

    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode,
               t.fromImportKey, t.toImportKey, t.groupId, g.name AS groupName
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        ORDER BY t.epochDay DESC, t.id DESC
        """,
    )
    fun observeAll(): Flow<List<TransferRow>>

    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode,
               t.fromImportKey, t.toImportKey, t.groupId, g.name AS groupName
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.fromSourceId IN (:accountIds) OR t.toSourceId IN (:accountIds)
        """,
    )
    suspend fun getByAccounts(accountIds: List<Long>): List<TransferRow>

    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode,
               t.fromImportKey, t.toImportKey, t.groupId, g.name AS groupName
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
        LEFT JOIN transaction_groups g ON g.id = t.groupId
        WHERE t.id = :id
        """,
    )
    suspend fun getById(id: Long): TransferRow?

    @Insert
    suspend fun insert(transfer: TransferEntity)

    @Insert
    suspend fun insertAll(transfers: List<TransferEntity>)

    @Update(entity = TransferEntity::class)
    suspend fun update(transfer: TransferUpdate)

    @Query("SELECT DISTINCT groupId FROM transfers WHERE id IN (:ids) AND groupId IS NOT NULL")
    suspend fun findGroupIds(ids: Collection<Long>): List<Long>

    @Query("SELECT DISTINCT groupId FROM transfers WHERE (fromSourceId = :accountId OR toSourceId = :accountId) AND groupId IS NOT NULL")
    suspend fun findGroupIdsOfAccount(accountId: Long): List<Long>

    @Query("UPDATE transfers SET groupId = :groupId WHERE id IN (:ids)")
    suspend fun setGroup(ids: Collection<Long>, groupId: Long?)

    @Query("UPDATE transfers SET groupId = :toId WHERE groupId = :fromId")
    suspend fun moveGroup(fromId: Long, toId: Long?)

    @Query("DELETE FROM transfers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        """
        SELECT fromImportKey FROM transfers WHERE fromImportKey IN (:keys)
        UNION SELECT toImportKey FROM transfers WHERE toImportKey IN (:keys)
        """,
    )
    suspend fun findImportKeys(keys: List<String>): List<String>

    /** A null key leaves the stored one as it is. */
    @Query(
        """
        UPDATE transfers
        SET fromImportKey = COALESCE(:fromKey, fromImportKey), toImportKey = COALESCE(:toKey, toImportKey)
        WHERE id = :id
        """,
    )
    suspend fun setImportKeys(id: Long, fromKey: String?, toKey: String?)

    /** A transfer between the two accounts ends up going from [toId] to itself. */
    @Query(
        """
        UPDATE transfers
        SET fromSourceId = CASE WHEN fromSourceId = :fromId THEN :toId ELSE fromSourceId END,
            toSourceId = CASE WHEN toSourceId = :fromId THEN :toId ELSE toSourceId END
        WHERE fromSourceId = :fromId OR toSourceId = :fromId
        """,
    )
    suspend fun moveAccount(fromId: Long, toId: Long)

    @Query("DELETE FROM transfers WHERE fromSourceId = :accountId OR toSourceId = :accountId")
    suspend fun deleteByAccount(accountId: Long)

    /** Transfers either way between the two accounts that arrive as they were sent, in amount and currency. */
    @Query(
        """
        DELETE FROM transfers
        WHERE ((fromSourceId = :firstId AND toSourceId = :secondId) OR (fromSourceId = :secondId AND toSourceId = :firstId))
            AND sentAmountMinor = receivedAmountMinor AND sentCurrencyCode = receivedCurrencyCode
        """,
    )
    suspend fun deleteUnchangedBetween(firstId: Long, secondId: Long)
}

@Dao
internal interface PayeeRuleDao {
    @Query("SELECT * FROM payee_rules ORDER BY keyword")
    suspend fun getAll(): List<PayeeRuleEntity>

    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM payee_rules")
    fun observeAll(): Flow<List<PayeeRuleEntity>>

    @Query("DELETE FROM payee_rules WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("SELECT * FROM payee_rules WHERE keyword = :keyword")
    suspend fun findByKeyword(keyword: String): PayeeRuleEntity?

    /** Returns -1 if the keyword already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(rule: PayeeRuleEntity): Long

    @Update
    suspend fun update(rule: PayeeRuleEntity)

    /** A rule whose keyword already exists, ignoring case, is replaced. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PayeeRuleEntity)

    @Query("UPDATE payee_rules SET transferSourceId = :toId WHERE transferSourceId = :fromId")
    suspend fun moveAccount(fromId: Long, toId: Long)

    @Query("UPDATE payee_rules SET categoryId = :toId WHERE categoryId = :fromId")
    suspend fun moveCategory(fromId: Long, toId: Long)
}

@Dao
internal interface ImportProfileDao {
    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM import_profiles")
    suspend fun getAll(): List<ImportProfileEntity>

    /** In no particular order; the repository sorts by Polish rules, which SQLite lacks. */
    @Query("SELECT * FROM import_profiles")
    fun observeAll(): Flow<List<ImportProfileEntity>>

    @Query("UPDATE import_profiles SET bankName = :bankName WHERE id = :id")
    suspend fun rename(id: String, bankName: String)

    @Query("DELETE FROM import_profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM import_profiles WHERE header = :header")
    suspend fun findByHeader(header: String): ImportProfileEntity?

    /** A profile with the same id or header is replaced. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ImportProfileEntity)
}

@Dao
internal interface BalanceEntryDao {
    @Query("SELECT * FROM balance_entries ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<BalanceEntryEntity>>

    @Query("SELECT * FROM balance_entries WHERE id = :id")
    suspend fun getById(id: Long): BalanceEntryEntity?

    /** Clears the day for an entry, so that saving it can't break the one-per-day rule. */
    @Query(
        """
        DELETE FROM balance_entries
        WHERE sourceId = :accountId AND currencyCode = :currencyCode AND epochDay = :epochDay AND id != :exceptId
        """,
    )
    suspend fun deleteOthersOnDay(accountId: Long, currencyCode: String, epochDay: Long, exceptId: Long)

    @Insert
    suspend fun insert(entry: BalanceEntryEntity)

    @Update
    suspend fun update(entry: BalanceEntryEntity)

    @Query("DELETE FROM balance_entries WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("DELETE FROM balance_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM balance_entries WHERE sourceId IN (:accountIds)")
    suspend fun getByAccounts(accountIds: List<Long>): List<BalanceEntryEntity>

    @Query("DELETE FROM balance_entries WHERE sourceId IN (:accountIds)")
    suspend fun deleteByAccounts(accountIds: List<Long>)

    @Insert
    suspend fun insertAll(entries: List<BalanceEntryEntity>)
}

/** A refund link with the currencies of its income and expense, and the income's day, which convert it. */
internal data class RefundLinkRow(
    val incomeId: Long,
    val expenseId: Long,
    val amountMinor: Long,
    val incomeCurrencyCode: String,
    val incomeEpochDay: Long,
    val expenseCurrencyCode: String,
)

private const val REFUND_LINK_ROWS = """
    SELECT l.incomeId, l.expenseId, l.amountMinor,
        i.currencyCode AS incomeCurrencyCode, i.epochDay AS incomeEpochDay, e.currencyCode AS expenseCurrencyCode
    FROM refund_links l
    JOIN transactions i ON i.id = l.incomeId
    JOIN transactions e ON e.id = l.expenseId
"""

@Dao
internal interface RefundLinkDao {
    @Query(
        REFUND_LINK_ROWS + """
        WHERE i.epochDay BETWEEN :fromEpochDay AND :toEpochDay
            OR e.epochDay BETWEEN :fromEpochDay AND :toEpochDay
        """,
    )
    fun observeTouchingDays(fromEpochDay: Long, toEpochDay: Long): Flow<List<RefundLinkRow>>

    @Query(REFUND_LINK_ROWS)
    suspend fun getAll(): List<RefundLinkRow>

    @Query("$REFUND_LINK_ROWS WHERE l.incomeId = :incomeId")
    suspend fun getByIncome(incomeId: Long): List<RefundLinkRow>

    @Query("$REFUND_LINK_ROWS WHERE l.expenseId = :expenseId")
    suspend fun getByExpense(expenseId: Long): List<RefundLinkRow>

    @Query("DELETE FROM refund_links WHERE incomeId = :incomeId")
    suspend fun deleteByIncome(incomeId: Long)

    @Query("DELETE FROM refund_links WHERE expenseId = :expenseId")
    suspend fun deleteByExpense(expenseId: Long)

    @Insert
    suspend fun insertAll(links: List<RefundLinkEntity>)
}

@Dao
internal interface ExchangeRateDao {
    @Query("SELECT * FROM exchange_rates")
    fun observeAll(): Flow<List<ExchangeRateEntity>>

    /** A rate fetched again replaces the one kept for its currency and day. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rates: List<ExchangeRateEntity>)

    @Query("SELECT * FROM rate_coverage")
    suspend fun getCoverage(): List<RateCoverageEntity>

    @Query("SELECT * FROM rate_coverage WHERE currencyCode = :currencyCode")
    suspend fun getCoverage(currencyCode: String): RateCoverageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setCoverage(coverage: RateCoverageEntity)
}
