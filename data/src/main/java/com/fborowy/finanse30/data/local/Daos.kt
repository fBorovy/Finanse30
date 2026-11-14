package com.fborowy.finanse30.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.fborowy.finanse30.domain.model.TransactionType
import kotlinx.coroutines.flow.Flow

@Dao
internal interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY name")
    fun observeAll(): Flow<List<SourceEntity>>

    /** Returns -1 if the name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(source: SourceEntity): Long
}

@Dao
internal interface CategoryDao {
    @Query("SELECT * FROM categories WHERE type = :type ORDER BY name")
    fun observeByType(type: TransactionType): Flow<List<CategoryEntity>>

    /** Returns -1 if the name already exists for this type. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: CategoryEntity): Long
}

@Dao
internal interface CurrencyDao {
    /** The default currency first, then by code. */
    @Query("SELECT * FROM currencies ORDER BY code != 'PLN', code")
    fun observeAll(): Flow<List<CurrencyEntity>>

    /** Returns -1 if the currency is already on the list. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(currency: CurrencyEntity): Long
}

@Dao
internal interface GroupDao {
    @Query("SELECT * FROM transaction_groups ORDER BY name")
    fun observeAll(): Flow<List<TransactionGroupEntity>>

    /** Returns -1 if the name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(group: TransactionGroupEntity): Long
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
        WHERE t.id = :id
        """,
    )
    suspend fun getById(id: Long): TransactionRow?

    @Insert
    suspend fun insert(transaction: TransactionEntity)

    @Insert
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Update(entity = TransactionEntity::class)
    suspend fun update(transaction: TransactionUpdate)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE transactions SET groupId = :groupId WHERE id IN (:ids)")
    suspend fun setGroup(ids: Collection<Long>, groupId: Long?)

    @Query("SELECT importKey FROM transactions WHERE importKey IN (:keys)")
    suspend fun findImportKeys(keys: List<String>): List<String>

    @Query("UPDATE transactions SET importKey = :key WHERE id = :id")
    suspend fun setImportKey(id: Long, key: String)
}

@Dao
internal interface TransferDao {
    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode,
               t.fromImportKey, t.toImportKey
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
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
               t.fromImportKey, t.toImportKey
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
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
}

@Dao
internal interface PayeeRuleDao {
    @Query("SELECT * FROM payee_rules ORDER BY keyword")
    suspend fun getAll(): List<PayeeRuleEntity>

    /** A rule whose keyword already exists, ignoring case, is replaced. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PayeeRuleEntity)
}

@Dao
internal interface ImportProfileDao {
    @Query("SELECT * FROM import_profiles ORDER BY bankName")
    suspend fun getAll(): List<ImportProfileEntity>

    @Query("SELECT * FROM import_profiles WHERE header = :header")
    suspend fun findByHeader(header: String): ImportProfileEntity?

    /** A profile with the same id or header is replaced. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ImportProfileEntity)
}
