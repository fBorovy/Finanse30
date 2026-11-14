package com.fborowy.finanse30.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fborowy.finanse30.domain.model.TransactionType

@Entity(tableName = "sources", indices = [Index(value = ["name"], unique = true)])
internal data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(tableName = "categories", indices = [Index(value = ["name", "type"], unique = true)])
internal data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val type: TransactionType,
)

@Entity(tableName = "transaction_groups", indices = [Index(value = ["name"], unique = true)])
internal data class TransactionGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(tableName = "currencies")
internal data class CurrencyEntity(
    @PrimaryKey val code: String,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["currencyCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        // Deleting a group keeps its transactions.
        ForeignKey(
            entity = TransactionGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("sourceId"),
        Index("categoryId"),
        Index("epochDay"),
        Index("currencyCode"),
        Index("groupId"),
    ],
)
internal data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val epochDay: Long,
    val sourceId: Long,
    val categoryId: Long,
    val groupId: Long?,
)

/** A transaction joined with its source, category and group. */
internal data class TransactionRow(
    val id: Long,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val epochDay: Long,
    val type: TransactionType,
    val sourceId: Long,
    val sourceName: String,
    val categoryId: Long,
    val categoryName: String,
    val groupId: Long?,
    val groupName: String?,
)

/** Money moved between two of the user's sources. Both sources and currencies must exist. */
@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromSourceId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["toSourceId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["sentCurrencyCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["receivedCurrencyCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index("epochDay"),
        Index("fromSourceId"),
        Index("toSourceId"),
        Index("sentCurrencyCode"),
        Index("receivedCurrencyCode"),
    ],
)
internal data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String?,
    val epochDay: Long,
    val fromSourceId: Long,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    val toSourceId: Long,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
)

/** A transfer joined with the names of its two sources. */
internal data class TransferRow(
    val id: Long,
    val title: String?,
    val epochDay: Long,
    val fromSourceId: Long,
    val fromSourceName: String,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    val toSourceId: Long,
    val toSourceName: String,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
)
