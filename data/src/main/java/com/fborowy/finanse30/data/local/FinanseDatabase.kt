package com.fborowy.finanse30.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fborowy.finanse30.data.R
import com.fborowy.finanse30.domain.model.DEFAULT_CURRENCY_CODE
import com.fborowy.finanse30.domain.model.TransactionType
import com.fborowy.finanse30.domain.model.normalizeAccountNumber
import com.fborowy.finanse30.domain.statement.cleanedImportTitle

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        CurrencyEntity::class,
        TransactionEntity::class,
        TransactionGroupEntity::class,
        TransferEntity::class,
        PayeeRuleEntity::class,
        ImportProfileEntity::class,
        BalanceEntryEntity::class,
        RefundLinkEntity::class,
        OwnerNameEntity::class,
        AccountNumberEntity::class,
        SettingsEntity::class,
        ExchangeRateEntity::class,
        RateCoverageEntity::class,
    ],
    version = FinanseDatabase.VERSION,
    exportSchema = true,
)
internal abstract class FinanseDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun transactionDao(): TransactionDao
    abstract fun groupDao(): GroupDao
    abstract fun transferDao(): TransferDao
    abstract fun payeeRuleDao(): PayeeRuleDao
    abstract fun importProfileDao(): ImportProfileDao
    abstract fun balanceEntryDao(): BalanceEntryDao
    abstract fun refundLinkDao(): RefundLinkDao
    abstract fun ownerNameDao(): OwnerNameDao
    abstract fun accountNumberDao(): AccountNumberDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        /** Raised with each change to the structure, along with a migration. */
        const val VERSION = 20

        /** The database file's name in the app's databases folder. */
        const val NAME = "finanse.db"
    }
}

/** Adds the required title. Existing transactions take their category's name as their title. */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            """
            UPDATE transactions
            SET title = (SELECT name FROM categories WHERE categories.id = transactions.categoryId)
            """.trimIndent(),
        )
    }
}

/**
 * Adds currencies. Existing transactions are in PLN.
 *
 * The table is rebuilt because SQLite can't add a NOT NULL column with a foreign key in place.
 */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `currencies` (`code` TEXT NOT NULL, PRIMARY KEY(`code`))")
        db.execSQL("INSERT INTO currencies (code) VALUES ('$DEFAULT_CURRENCY_CODE')")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transactions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `amountMinor` INTEGER NOT NULL,
                `currencyCode` TEXT NOT NULL,
                `epochDay` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `categoryId` INTEGER NOT NULL,
                FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO transactions_new (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId)
            SELECT id, title, amountMinor, '$DEFAULT_CURRENCY_CODE', epochDay, sourceId, categoryId
            FROM transactions
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE transactions")
        db.execSQL("ALTER TABLE transactions_new RENAME TO transactions")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_sourceId` ON `transactions` (`sourceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_epochDay` ON `transactions` (`epochDay`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_currencyCode` ON `transactions` (`currencyCode`)")
    }
}

/**
 * Adds groups. Existing transactions aren't in any group.
 *
 * A nullable column with a foreign key can be added in place, so the table isn't rebuilt.
 */
internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `transaction_groups` " +
                "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_groups_name` ON `transaction_groups` (`name`)",
        )
        db.execSQL(
            "ALTER TABLE transactions ADD COLUMN `groupId` INTEGER " +
                "REFERENCES `transaction_groups`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_groupId` ON `transactions` (`groupId`)")
    }
}

/** Adds transfers between accounts. No existing data changes. */
internal val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transfers` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT,
                `epochDay` INTEGER NOT NULL,
                `fromSourceId` INTEGER NOT NULL,
                `sentAmountMinor` INTEGER NOT NULL,
                `sentCurrencyCode` TEXT NOT NULL,
                `toSourceId` INTEGER NOT NULL,
                `receivedAmountMinor` INTEGER NOT NULL,
                `receivedCurrencyCode` TEXT NOT NULL,
                FOREIGN KEY(`fromSourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`toSourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`sentCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`receivedCurrencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent(),
        )
        listOf("epochDay", "fromSourceId", "toSourceId", "sentCurrencyCode", "receivedCurrencyCode").forEach {
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_$it` ON `transfers` (`$it`)")
        }
    }
}

/**
 * Adds import keys, so that importing a bank statement again skips what it already added, and
 * payee rules. Existing entries have no key, and their data doesn't change.
 */
internal val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN `importKey` TEXT")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_importKey` ON `transactions` (`importKey`)")
        db.execSQL("ALTER TABLE transfers ADD COLUMN `fromImportKey` TEXT")
        db.execSQL("ALTER TABLE transfers ADD COLUMN `toImportKey` TEXT")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transfers_fromImportKey` ON `transfers` (`fromImportKey`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transfers_toImportKey` ON `transfers` (`toImportKey`)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `payee_rules` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `keyword` TEXT NOT NULL COLLATE NOCASE,
                `categoryId` INTEGER,
                `transferSourceId` INTEGER,
                FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`transferSourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payee_rules_keyword` ON `payee_rules` (`keyword`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payee_rules_categoryId` ON `payee_rules` (`categoryId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_payee_rules_transferSourceId` ON `payee_rules` (`transferSourceId`)")
    }
}

/** Adds bank profiles made by matching columns. No existing data changes. */
internal val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `import_profiles` (
                `id` TEXT NOT NULL,
                `bankName` TEXT NOT NULL,
                `header` TEXT NOT NULL,
                `dateColumn` TEXT NOT NULL,
                `amountColumn` TEXT,
                `amountInColumn` TEXT,
                `amountOutColumn` TEXT,
                `currencyColumn` TEXT,
                `fixedCurrency` TEXT,
                `payeeColumn` TEXT,
                `descriptionColumn` TEXT,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_import_profiles_header` ON `import_profiles` (`header`)")
    }
}

/** Adds the investment account flag to accounts. Existing accounts stay ordinary accounts. */
internal val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `sources` ADD COLUMN `isInvestment` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Adds balance entries for accounts. No existing data changes. */
internal val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `balance_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `epochDay` INTEGER NOT NULL,
                `amountMinor` INTEGER NOT NULL,
                `currencyCode` TEXT NOT NULL,
                FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`currencyCode`) REFERENCES `currencies`(`code`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_balance_entries_sourceId_currencyCode_epochDay` " +
                "ON `balance_entries` (`sourceId`, `currencyCode`, `epochDay`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_balance_entries_currencyCode` ON `balance_entries` (`currencyCode`)",
        )
    }
}

/** Adds the starting account, categories and currency, the preferred one, when the database is first created. */
internal class SeedCallback(private val context: Context) : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO currencies (code) VALUES (?)", arrayOf(DEFAULT_CURRENCY_CODE))
        db.execSQL(
            "INSERT INTO settings (id, preferredCurrencyCode) VALUES (?, ?)",
            arrayOf<Any>(SETTINGS_ID, DEFAULT_CURRENCY_CODE),
        )
        db.execSQL(
            "INSERT INTO sources (name) VALUES (?)",
            arrayOf(context.getString(R.string.seed_account_cash)),
        )
        listOf(
            R.string.seed_category_grocery to TransactionType.EXPENSE,
            R.string.seed_category_entertainment to TransactionType.EXPENSE,
            R.string.seed_category_salary to TransactionType.INCOME,
        ).forEach { (name, type) ->
            db.execSQL(
                "INSERT INTO categories (name, type) VALUES (?, ?)",
                arrayOf(context.getString(name), type.name),
            )
        }
    }
}

/** Payee rules can also remember a title. Existing rules get none, so they keep the bank's text. */
internal val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE payee_rules ADD COLUMN title TEXT")
    }
}

/** Adds links from incomes to the expenses they pay back. No existing data changes. */
internal val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `refund_links` (
                `incomeId` INTEGER NOT NULL,
                `expenseId` INTEGER NOT NULL,
                `amountMinor` INTEGER NOT NULL,
                PRIMARY KEY(`incomeId`, `expenseId`),
                FOREIGN KEY(`incomeId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`expenseId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_refund_links_expenseId` ON `refund_links` (`expenseId`)")
    }
}

/**
 * Changes no structure. BNP rows imported before payees were read without account numbers and card
 * details keep titles such as "12345678901234567890123456 Jan Kowalski", so those titles are cleaned
 * as a new import would name them. Titles the user typed or a rule gave don't look like that.
 */
internal val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.query("SELECT id, title FROM transactions WHERE importKey LIKE 'bnp:%'").use { cursor ->
            while (cursor.moveToNext()) {
                val cleaned = cleanedImportTitle(cursor.getString(1)) ?: continue
                db.execSQL("UPDATE transactions SET title = ? WHERE id = ?", arrayOf<Any>(cleaned, cursor.getLong(0)))
            }
        }
    }
}

/** Adds the names the user's accounts are held in. None are known yet. */
internal val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `owner_names` " +
                "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_owner_names_name` ON `owner_names` (`name`)")
    }
}

/**
 * Adds the account numbers of accounts. MT940 import keys start with the statement's account
 * number, so an account with entries imported that way gets its number at once.
 */
internal val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `account_numbers` (`number` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, " +
                "PRIMARY KEY(`number`), FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_numbers_sourceId` ON `account_numbers` (`sourceId`)")
        db.query(
            """
            SELECT sourceId, importKey FROM transactions WHERE importKey LIKE 'mt940:%'
            UNION ALL SELECT fromSourceId, fromImportKey FROM transfers WHERE fromImportKey LIKE 'mt940:%'
            UNION ALL SELECT toSourceId, toImportKey FROM transfers WHERE toImportKey LIKE 'mt940:%'
            """.trimIndent(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val number = normalizeAccountNumber(cursor.getString(1).split(':')[1]) ?: continue
                // A number seen on two accounts stays with the first, as a new import would leave it.
                db.execSQL(
                    "INSERT OR IGNORE INTO account_numbers (number, sourceId) VALUES (?, ?)",
                    arrayOf<Any>(number, cursor.getLong(0)),
                )
            }
        }
    }
}

/**
 * Adds the settings row with złoty as the preferred currency, which every database has, and the
 * tables for NBP rates and the days they were fetched for. No rates are known yet.
 */
internal val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `settings` (`id` INTEGER NOT NULL, `preferredCurrencyCode` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`preferredCurrencyCode`) REFERENCES `currencies`(`code`) " +
                "ON UPDATE NO ACTION ON DELETE RESTRICT )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_settings_preferredCurrencyCode` ON `settings` (`preferredCurrencyCode`)")
        // Złoty can't be removed, so it is on the list already; this only keeps the settings row valid if it weren't.
        db.execSQL("INSERT OR IGNORE INTO currencies (code) VALUES (?)", arrayOf<Any>(DEFAULT_CURRENCY_CODE))
        db.execSQL(
            "INSERT INTO settings (id, preferredCurrencyCode) VALUES (?, ?)",
            arrayOf<Any>(SETTINGS_ID, DEFAULT_CURRENCY_CODE),
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `exchange_rates` (`currencyCode` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, " +
                "`plnPerUnit` TEXT NOT NULL, PRIMARY KEY(`currencyCode`, `epochDay`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `rate_coverage` (`currencyCode` TEXT NOT NULL, `fromEpochDay` INTEGER NOT NULL, " +
                "`toEpochDay` INTEGER NOT NULL, PRIMARY KEY(`currencyCode`))",
        )
    }
}

/** Remembers the order chosen on the Transactions tab, which starts with the oldest entry first. */
internal val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE settings ADD COLUMN `transactionSort` TEXT NOT NULL DEFAULT 'OLDEST'")
    }
}

/** Adds the app lock setting, which starts off. */
internal val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE settings ADD COLUMN `appLockEnabled` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Remembers the period and step chosen on the Charts tab, which start at 12 months by month. */
internal val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE settings ADD COLUMN `chartPeriod` TEXT NOT NULL DEFAULT 'TWELVE_MONTHS'")
        db.execSQL("ALTER TABLE settings ADD COLUMN `chartStep` TEXT NOT NULL DEFAULT 'MONTH'")
    }
}

/** Remembers how many rows the Charts tab's lists show, which start at 10. */
internal val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE settings ADD COLUMN `largestCount` INTEGER NOT NULL DEFAULT 10")
        db.execSQL("ALTER TABLE settings ADD COLUMN `groupsCount` INTEGER NOT NULL DEFAULT 10")
    }
}

/** Lets transfers, exchanges included, join a group. Existing transfers aren't in any group. */
internal val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE transfers ADD COLUMN `groupId` INTEGER " +
                "REFERENCES `transaction_groups`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_groupId` ON `transfers` (`groupId`)")
    }
}

/** Every migration, oldest first, so a database or a backup from any version opens. */
internal val ALL_MIGRATIONS = arrayOf(
    MIGRATION_1_2,
    MIGRATION_2_3,
    MIGRATION_3_4,
    MIGRATION_4_5,
    MIGRATION_5_6,
    MIGRATION_6_7,
    MIGRATION_7_8,
    MIGRATION_8_9,
    MIGRATION_9_10,
    MIGRATION_10_11,
    MIGRATION_11_12,
    MIGRATION_12_13,
    MIGRATION_13_14,
    MIGRATION_14_15,
    MIGRATION_15_16,
    MIGRATION_16_17,
    MIGRATION_17_18,
    MIGRATION_18_19,
    MIGRATION_19_20,
)
