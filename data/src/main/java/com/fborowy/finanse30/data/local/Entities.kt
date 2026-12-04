package com.fborowy.finanse30.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fborowy.finanse30.domain.chart.DEFAULT_CHART_LIST_COUNT
import com.fborowy.finanse30.domain.model.TransactionType

@Entity(tableName = "sources", indices = [Index(value = ["name"], unique = true)])
internal data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    /** True for broker accounts, whose transfers in and out count as contributions. */
    @ColumnInfo(defaultValue = "0") val isInvestment: Boolean = false,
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

/** A bank account number of an account. A number belongs to one account and goes with it. */
@Entity(
    tableName = "account_numbers",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sourceId"])],
)
internal data class AccountNumberEntity(
    @PrimaryKey val number: String,
    @ColumnInfo(name = "sourceId") val accountId: Long,
)

@Entity(tableName = "owner_names", indices = [Index(value = ["name"], unique = true)])
internal data class OwnerNameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(tableName = "currencies")
internal data class CurrencyEntity(
    @PrimaryKey val code: String,
)

/**
 * The app's settings, in one row with [id] 1. The preferred currency, which amounts are converted
 * into, must be on the user's list. [transactionSort] is the name of the order last chosen on
 * the Transactions tab. [appLockEnabled] says whether opening the app asks for the phone's lock.
 * [chartPeriod] and [chartStep] are the names of the period and step last chosen on the Charts tab.
 * [largestCount] and [groupsCount] are how many rows its lists of the biggest expenses and of the
 * groups show.
 */
@Entity(
    tableName = "settings",
    foreignKeys = [
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["preferredCurrencyCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("preferredCurrencyCode")],
)
internal data class SettingsEntity(
    @PrimaryKey val id: Long = SETTINGS_ID,
    val preferredCurrencyCode: String,
    @ColumnInfo(defaultValue = "'OLDEST'") val transactionSort: String = DEFAULT_TRANSACTION_SORT,
    @ColumnInfo(defaultValue = "0") val appLockEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "'TWELVE_MONTHS'") val chartPeriod: String = DEFAULT_CHART_PERIOD,
    @ColumnInfo(defaultValue = "'MONTH'") val chartStep: String = DEFAULT_CHART_STEP,
    @ColumnInfo(defaultValue = "10") val largestCount: Int = DEFAULT_CHART_LIST_COUNT,
    @ColumnInfo(defaultValue = "10") val groupsCount: Int = DEFAULT_CHART_LIST_COUNT,
)

internal const val SETTINGS_ID = 1L

/** The order the Transactions tab starts in until the user picks another. */
internal const val DEFAULT_TRANSACTION_SORT = "OLDEST"

/** The period and step the Charts tab starts with until the user picks others. */
internal const val DEFAULT_CHART_PERIOD = "TWELVE_MONTHS"
internal const val DEFAULT_CHART_STEP = "MONTH"

/**
 * How many złoty one unit of [currencyCode] was worth in NBP's table of [epochDay]. The rate is kept
 * as NBP writes it, so it stays exact. A currency may have rates without being on the user's list.
 */
@Entity(tableName = "exchange_rates", primaryKeys = ["currencyCode", "epochDay"])
internal data class ExchangeRateEntity(
    val currencyCode: String,
    val epochDay: Long,
    val plnPerUnit: String,
)

/**
 * The days, in one piece, whose NBP rates of [currencyCode] were fetched, including days NBP
 * published no table, so they aren't asked for again.
 */
@Entity(tableName = "rate_coverage")
internal data class RateCoverageEntity(
    @PrimaryKey val currencyCode: String,
    val fromEpochDay: Long,
    val toEpochDay: Long,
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
            entity = AccountEntity::class,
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
        Index(value = ["importKey"], unique = true),
    ],
)
internal data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val epochDay: Long,
    @ColumnInfo(name = "sourceId") val accountId: Long,
    val categoryId: Long,
    val groupId: Long?,
    // Set on transactions that came from a bank statement, to recognise them on the next import.
    val importKey: String? = null,
)

/** A transaction joined with its account, category and group. */
internal data class TransactionRow(
    val id: Long,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val epochDay: Long,
    val type: TransactionType,
    @ColumnInfo(name = "sourceId") val accountId: Long,
    @ColumnInfo(name = "sourceName") val accountName: String,
    val categoryId: Long,
    val categoryName: String,
    val groupId: Long?,
    val groupName: String?,
    val importKey: String?,
)

/**
 * Part of an income that pays back an expense, such as a friend's share of a subscription.
 * The amount is in the income's currency. Deleting either transaction deletes the link.
 */
@Entity(
    tableName = "refund_links",
    primaryKeys = ["incomeId", "expenseId"],
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["incomeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("expenseId")],
)
internal data class RefundLinkEntity(
    val incomeId: Long,
    val expenseId: Long,
    val amountMinor: Long,
)

/**
 * An account's balance in one currency at the end of a day, as the user entered it. There is at
 * most one per account, currency and day. Deleting the account deletes its entries.
 */
@Entity(
    tableName = "balance_entries",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["currencyCode"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["sourceId", "currencyCode", "epochDay"], unique = true),
        Index("currencyCode"),
    ],
)
internal data class BalanceEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "sourceId") val accountId: Long,
    val epochDay: Long,
    /** Negative for a debt, such as a credit card. */
    val amountMinor: Long,
    val currencyCode: String,
)

/** Money moved between two of the user's accounts. Both accounts and currencies must exist. */
@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromSourceId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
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
        ForeignKey(
            entity = TransactionGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("epochDay"),
        Index("fromSourceId"),
        Index("toSourceId"),
        Index("sentCurrencyCode"),
        Index("receivedCurrencyCode"),
        Index(value = ["fromImportKey"], unique = true),
        Index(value = ["toImportKey"], unique = true),
        Index("groupId"),
    ],
)
internal data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String?,
    val epochDay: Long,
    @ColumnInfo(name = "fromSourceId") val fromAccountId: Long,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    @ColumnInfo(name = "toSourceId") val toAccountId: Long,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
    // Each account's statement lists a transfer under its own key.
    val fromImportKey: String? = null,
    val toImportKey: String? = null,
    // Like a transaction's: deleting the group leaves the transfer outside any group.
    val groupId: Long? = null,
)

/** A transfer joined with the names of its two accounts and of its group. */
internal data class TransferRow(
    val id: Long,
    val title: String?,
    val epochDay: Long,
    @ColumnInfo(name = "fromSourceId") val fromAccountId: Long,
    @ColumnInfo(name = "fromSourceName") val fromAccountName: String,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    @ColumnInfo(name = "toSourceId") val toAccountId: Long,
    @ColumnInfo(name = "toSourceName") val toAccountName: String,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
    val fromImportKey: String?,
    val toImportKey: String?,
    val groupId: Long?,
    val groupName: String?,
)

/**
 * Remembers what an import does with a payee: put it in a category, or make it a transfer to one
 * of the user's own accounts. Exactly one of [categoryId] and [transferAccountId] is set.
 */
@Entity(
    tableName = "payee_rules",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferSourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["keyword"], unique = true),
        Index("categoryId"),
        Index("transferSourceId"),
    ],
)
internal data class PayeeRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val keyword: String,
    val categoryId: Long?,
    @ColumnInfo(name = "transferSourceId") val transferAccountId: Long?,
    /** The title given to entries the rule fills in; null keeps the bank's text. */
    val title: String? = null,
)

/** A transaction's editable values, so editing it in the form leaves its import key alone. */
internal data class TransactionUpdate(
    val id: Long,
    val title: String,
    val amountMinor: Long,
    val currencyCode: String,
    val epochDay: Long,
    @ColumnInfo(name = "sourceId") val accountId: Long,
    val categoryId: Long,
    val groupId: Long?,
)

/** A transfer's editable values, so editing it in the form leaves its import keys alone. */
internal data class TransferUpdate(
    val id: Long,
    val title: String?,
    val epochDay: Long,
    @ColumnInfo(name = "fromSourceId") val fromAccountId: Long,
    val sentAmountMinor: Long,
    val sentCurrencyCode: String,
    @ColumnInfo(name = "toSourceId") val toAccountId: Long,
    val receivedAmountMinor: Long,
    val receivedCurrencyCode: String,
    val groupId: Long?,
)

/**
 * A bank profile the user made by matching columns. [header] is the file's header row, whose cells
 * are joined by [HEADER_SEPARATOR]; a file with this exact header is read with this profile.
 */
@Entity(tableName = "import_profiles", indices = [Index(value = ["header"], unique = true)])
internal data class ImportProfileEntity(
    @PrimaryKey val id: String,
    val bankName: String,
    val header: String,
    val dateColumn: String,
    val amountColumn: String?,
    val amountInColumn: String?,
    val amountOutColumn: String?,
    val currencyColumn: String?,
    val fixedCurrency: String?,
    val payeeColumn: String?,
    val descriptionColumn: String?,
)

/** The ASCII unit separator, which never appears in a header cell. */
internal const val HEADER_SEPARATOR = '\u001F'
