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
               t.groupId, g.name AS groupName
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
               t.groupId, g.name AS groupName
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

    @Update
    suspend fun update(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE transactions SET groupId = :groupId WHERE id IN (:ids)")
    suspend fun setGroup(ids: Collection<Long>, groupId: Long?)
}

@Dao
internal interface TransferDao {
    @Query(
        """
        SELECT t.id, t.title, t.epochDay,
               t.fromSourceId, f.name AS fromSourceName, t.sentAmountMinor, t.sentCurrencyCode,
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode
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
               t.toSourceId, d.name AS toSourceName, t.receivedAmountMinor, t.receivedCurrencyCode
        FROM transfers t
        INNER JOIN sources f ON f.id = t.fromSourceId
        INNER JOIN sources d ON d.id = t.toSourceId
        WHERE t.id = :id
        """,
    )
    suspend fun getById(id: Long): TransferRow?

    @Insert
    suspend fun insert(transfer: TransferEntity)

    @Update
    suspend fun update(transfer: TransferEntity)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteById(id: Long)
}
