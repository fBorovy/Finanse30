package com.fborowy.finanse30.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.MIGRATION_1_2
import com.fborowy.finanse30.data.local.MIGRATION_2_3
import com.fborowy.finanse30.data.local.MIGRATION_3_4
import com.fborowy.finanse30.data.local.MIGRATION_4_5
import com.fborowy.finanse30.data.local.MIGRATION_5_6
import com.fborowy.finanse30.data.local.MIGRATION_6_7
import com.fborowy.finanse30.data.local.MIGRATION_7_8
import com.fborowy.finanse30.data.local.MIGRATION_8_9
import com.fborowy.finanse30.data.local.MIGRATION_9_10
import com.fborowy.finanse30.data.local.MIGRATION_10_11
import com.fborowy.finanse30.data.local.MIGRATION_11_12
import com.fborowy.finanse30.data.local.MIGRATION_12_13
import com.fborowy.finanse30.data.local.MIGRATION_13_14
import com.fborowy.finanse30.data.local.MIGRATION_14_15
import com.fborowy.finanse30.data.local.MIGRATION_15_16
import com.fborowy.finanse30.data.local.MIGRATION_16_17
import com.fborowy.finanse30.data.local.MIGRATION_17_18
import com.fborowy.finanse30.data.local.MIGRATION_18_19
import com.fborowy.finanse30.data.local.MIGRATION_19_20
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FinanseDatabase::class.java,
    )

    @Test
    fun migrating1To2KeepsTransactionsAndUsesCategoryNameAsTitle() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL("INSERT INTO sources (id, name) VALUES (1, 'Gotówka')")
            db.execSQL("INSERT INTO categories (id, name, type) VALUES (1, 'Rozrywka', 'EXPENSE')")
            db.execSQL("INSERT INTO categories (id, name, type) VALUES (2, 'Wynagrodzenie', 'INCOME')")
            db.execSQL(
                """
                INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 1999, 20000, 1, 1), (11, 500000, 20001, 1, 2)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 2 entities.
        helper.runMigrationsAndValidate(DB_NAME, 2, true, MIGRATION_1_2).use { db ->
            db.query(
                "SELECT id, title, amountMinor, epochDay, sourceId, categoryId " +
                    "FROM transactions ORDER BY id",
            ).use { cursor ->
                assertEquals(2, cursor.count)

                cursor.moveToNext()
                assertEquals(10L, cursor.getLong(0))
                assertEquals("Rozrywka", cursor.getString(1))
                assertEquals(1999L, cursor.getLong(2))
                assertEquals(20000L, cursor.getLong(3))
                assertEquals(1L, cursor.getLong(4))
                assertEquals(1L, cursor.getLong(5))

                cursor.moveToNext()
                assertEquals(11L, cursor.getLong(0))
                assertEquals("Wynagrodzenie", cursor.getString(1))
                assertEquals(500000L, cursor.getLong(2))
            }
        }
    }

    @Test
    fun migrating2To3KeepsTransactionsAndSetsThemToPln() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            insertStartingRows(db)
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 'Cinema', 1999, 20000, 1, 1), (11, 'Pay', 500000, 20001, 1, 2)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 3 entities.
        helper.runMigrationsAndValidate(DB_NAME, 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT code FROM currencies").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("PLN", cursor.getString(0))
            }
            db.query(
                "SELECT id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId " +
                    "FROM transactions ORDER BY id",
            ).use { cursor ->
                assertEquals(2, cursor.count)

                cursor.moveToNext()
                assertEquals(10L, cursor.getLong(0))
                assertEquals("Cinema", cursor.getString(1))
                assertEquals(1999L, cursor.getLong(2))
                assertEquals("PLN", cursor.getString(3))
                assertEquals(20000L, cursor.getLong(4))
                assertEquals(1L, cursor.getLong(5))
                assertEquals(1L, cursor.getLong(6))

                cursor.moveToNext()
                assertEquals(11L, cursor.getLong(0))
                assertEquals("Pay", cursor.getString(1))
                assertEquals(500000L, cursor.getLong(2))
                assertEquals("PLN", cursor.getString(3))
                assertEquals(20001L, cursor.getLong(4))
                assertEquals(1L, cursor.getLong(5))
                assertEquals(2L, cursor.getLong(6))
            }
        }
    }

    @Test
    fun migrating1To3KeepsTransactions() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertStartingRows(db)
            db.execSQL(
                """
                INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 1999, 20000, 1, 1)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 3, true, MIGRATION_1_2, MIGRATION_2_3).use { db ->
            db.query("SELECT title, amountMinor, currencyCode FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Rozrywka", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertEquals("PLN", cursor.getString(2))
            }
        }
    }

    @Test
    fun migrating3To4KeepsTransactionsOutsideAnyGroup() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId)
                VALUES (10, 'Cinema', 1999, 'EUR', 20000, 1, 1), (11, 'Pay', 500000, 'PLN', 20001, 1, 2)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 4 entities.
        helper.runMigrationsAndValidate(DB_NAME, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT COUNT(*) FROM transaction_groups").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
            db.query(
                "SELECT id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, groupId " +
                    "FROM transactions ORDER BY id",
            ).use { cursor ->
                assertEquals(2, cursor.count)

                cursor.moveToNext()
                assertEquals(10L, cursor.getLong(0))
                assertEquals("Cinema", cursor.getString(1))
                assertEquals(1999L, cursor.getLong(2))
                assertEquals("EUR", cursor.getString(3))
                assertEquals(20000L, cursor.getLong(4))
                assertEquals(1L, cursor.getLong(5))
                assertEquals(1L, cursor.getLong(6))
                assertTrue(cursor.isNull(7))

                cursor.moveToNext()
                assertEquals(11L, cursor.getLong(0))
                assertEquals("Pay", cursor.getString(1))
                assertEquals(500000L, cursor.getLong(2))
                assertEquals("PLN", cursor.getString(3))
                assertEquals(20001L, cursor.getLong(4))
                assertEquals(2L, cursor.getLong(6))
                assertTrue(cursor.isNull(7))
            }
        }
    }

    @Test
    fun migrating1To4KeepsTransactions() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertStartingRows(db)
            db.execSQL(
                """
                INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 1999, 20000, 1, 1)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(
            DB_NAME, 4, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
        ).use { db ->
            db.query("SELECT title, amountMinor, currencyCode, groupId FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Rozrywka", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertEquals("PLN", cursor.getString(2))
                assertTrue(cursor.isNull(3))
            }
        }
    }

    @Test
    fun migrating4To5KeepsTransactionsAndGroupsAndAddsNoTransfers() {
        helper.createDatabase(DB_NAME, 4).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL("INSERT INTO transaction_groups (id, name) VALUES (3, 'Trip')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, groupId)
                VALUES (10, 'Hotel', 80000, 'PLN', 20000, 1, 1, 3), (11, 'Pay', 500000, 'PLN', 20001, 1, 2, NULL)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 5 entities.
        helper.runMigrationsAndValidate(DB_NAME, 5, true, MIGRATION_4_5).use { db ->
            db.query("SELECT COUNT(*) FROM transfers").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
            db.query("SELECT id, title, amountMinor, groupId FROM transactions ORDER BY id").use { cursor ->
                assertEquals(2, cursor.count)
                cursor.moveToNext()
                assertEquals(10L, cursor.getLong(0))
                assertEquals("Hotel", cursor.getString(1))
                assertEquals(80000L, cursor.getLong(2))
                assertEquals(3L, cursor.getLong(3))
                cursor.moveToNext()
                assertEquals(11L, cursor.getLong(0))
                assertTrue(cursor.isNull(3))
            }
            db.query("SELECT name FROM transaction_groups").use { cursor ->
                cursor.moveToNext()
                assertEquals("Trip", cursor.getString(0))
            }
        }
    }

    @Test
    fun migrating5To6KeepsEntriesWithoutImportKeysAndAddsNoRules() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO sources (id, name) VALUES (2, 'XTB')")
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, groupId)
                VALUES (10, 'Cinema', 1999, 'PLN', 20000, 1, 1, NULL)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO transfers (id, title, epochDay, fromSourceId, sentAmountMinor, sentCurrencyCode,
                    toSourceId, receivedAmountMinor, receivedCurrencyCode)
                VALUES (20, NULL, 20001, 1, 50000, 'PLN', 2, 50000, 'PLN')
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 6 entities.
        helper.runMigrationsAndValidate(DB_NAME, 6, true, MIGRATION_5_6).use { db ->
            db.query("SELECT title, amountMinor, importKey FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Cinema", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertTrue(cursor.isNull(2))
            }
            db.query("SELECT sentAmountMinor, fromImportKey, toImportKey FROM transfers").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals(50000L, cursor.getLong(0))
                assertTrue(cursor.isNull(1))
                assertTrue(cursor.isNull(2))
            }
            db.query("SELECT COUNT(*) FROM payee_rules").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }
    @Test
    fun migrating6To7KeepsDataAndAddsNoProfiles() {
        helper.createDatabase(DB_NAME, 6).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, groupId, importKey)
                VALUES (10, 'Cinema', 1999, 'PLN', 20000, 1, 1, NULL, 'ing:1')
                """.trimIndent(),
            )
            db.execSQL("INSERT INTO payee_rules (keyword, categoryId, transferSourceId) VALUES ('CINEMA', 1, NULL)")
        }

        // Also checks that the migrated structure matches the version 7 entities.
        helper.runMigrationsAndValidate(DB_NAME, 7, true, MIGRATION_6_7).use { db ->
            db.query("SELECT title, importKey FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Cinema", cursor.getString(0))
                assertEquals("ing:1", cursor.getString(1))
            }
            db.query("SELECT keyword FROM payee_rules").use { cursor ->
                cursor.moveToNext()
                assertEquals("CINEMA", cursor.getString(0))
            }
            db.query("SELECT COUNT(*) FROM import_profiles").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun migrating7To8KeepsAccountsAsOrdinaryAccounts() {
        helper.createDatabase(DB_NAME, 7).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO sources (id, name) VALUES (2, 'XTB')")
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transfers (id, title, epochDay, fromSourceId, sentAmountMinor, sentCurrencyCode,
                    toSourceId, receivedAmountMinor, receivedCurrencyCode, fromImportKey, toImportKey)
                VALUES (5, NULL, 20000, 1, 50000, 'PLN', 2, 50000, 'PLN', 'ing:7', NULL)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 8 entities.
        helper.runMigrationsAndValidate(DB_NAME, 8, true, MIGRATION_7_8).use { db ->
            db.query("SELECT name, isInvestment FROM sources ORDER BY id").use { cursor ->
                assertEquals(2, cursor.count)
                cursor.moveToNext()
                assertEquals("Gotówka", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                cursor.moveToNext()
                assertEquals("XTB", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
            }
            db.query("SELECT sentAmountMinor, fromImportKey FROM transfers").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals(50000L, cursor.getLong(0))
                assertEquals("ing:7", cursor.getString(1))
            }
        }
    }

    @Test
    fun migrating8To9KeepsDataAndAddsNoBalanceEntries() {
        helper.createDatabase(DB_NAME, 8).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO sources (id, name, isInvestment) VALUES (2, 'XTB', 1)")
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, groupId, importKey)
                VALUES (10, 'Cinema', 1999, 'PLN', 20000, 1, 1, NULL, NULL)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 9 entities.
        helper.runMigrationsAndValidate(DB_NAME, 9, true, MIGRATION_8_9).use { db ->
            db.query("SELECT name, isInvestment FROM sources WHERE id = 2").use { cursor ->
                cursor.moveToNext()
                assertEquals("XTB", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
            }
            db.query("SELECT title, amountMinor FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Cinema", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
            }
            db.query("SELECT COUNT(*) FROM balance_entries").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun migrating9To10KeepsRulesWithoutATitle() {
        helper.createDatabase(DB_NAME, 9).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO payee_rules (keyword, categoryId, transferSourceId) VALUES ('BIEDRONKA', 1, NULL)")
        }

        // Also checks that the migrated structure matches the version 10 entities.
        helper.runMigrationsAndValidate(DB_NAME, 10, true, MIGRATION_9_10).use { db ->
            db.query("SELECT keyword, categoryId, title FROM payee_rules").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("BIEDRONKA", cursor.getString(0))
                assertEquals(1L, cursor.getLong(1))
                assertTrue(cursor.isNull(2))
            }
        }
    }

    @Test
    fun migrating10To11KeepsTransactionsAndAddsEmptyRefundLinks() {
        helper.createDatabase(DB_NAME, 10).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId)
                VALUES (10, 'Present for Mum', 20000, 'PLN', 20000, 1, 1), (11, 'From Mum', 25000, 'PLN', 20030, 1, 2)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 11 entities.
        helper.runMigrationsAndValidate(DB_NAME, 11, true, MIGRATION_10_11).use { db ->
            db.query("SELECT COUNT(*) FROM transactions").use { cursor ->
                cursor.moveToNext()
                assertEquals(2, cursor.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM refund_links").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
            // The new table takes a link from the income to the expense it pays back.
            db.execSQL("INSERT INTO refund_links (incomeId, expenseId, amountMinor) VALUES (11, 10, 20000)")
            db.query("SELECT incomeId, expenseId, amountMinor FROM refund_links").use { cursor ->
                cursor.moveToNext()
                assertEquals(11L, cursor.getLong(0))
                assertEquals(10L, cursor.getLong(1))
                assertEquals(20000L, cursor.getLong(2))
            }
        }
    }

    @Test
    fun migrating11To12CleansTitlesOfImportedBnpRowsOnly() {
        val card = "424242------1234 ANNA KOWALSKA RADOM ZABKA Z1234 K.1 POL 6,99 PLN 2026-11-12"
        val titles = mapOf(
            10L to card to "bnp:46338:-6.99:PLN:$card:$card",
            11L to "12345678901234567890123456 Ewa Wiśniewska" to "bnp:46337:-930.00:PLN:x:Pokój",
            12L to "Pokój listopad" to "bnp:46336:-930.00:PLN:y:Pokój",
            // Typed by hand, and imported from another bank: neither is changed.
            13L to "12345678901234567890123456 Jan" to null,
            14L to card to "revolut:2026-11-12:-6.99:PLN:z:",
        )
        helper.createDatabase(DB_NAME, 11).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            titles.forEach { (idAndTitle, key) ->
                db.execSQL(
                    "INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, importKey) " +
                        "VALUES (?, ?, 100, 'PLN', 20000, 1, 1, ?)",
                    arrayOf(idAndTitle.first, idAndTitle.second, key),
                )
            }
        }

        // Also checks that the structure is unchanged and matches the version 12 entities.
        helper.runMigrationsAndValidate(DB_NAME, 12, true, MIGRATION_11_12).use { db ->
            db.query("SELECT title FROM transactions ORDER BY id").use { cursor ->
                val migrated = generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList()
                assertEquals(
                    listOf("ZABKA Z1234 K.1", "Ewa Wiśniewska", "Pokój listopad", "12345678901234567890123456 Jan", card),
                    migrated,
                )
            }
        }
    }

    @Test
    fun migrating12To13AddsNoOwnerNamesAndKeepsThemApartByName() {
        helper.createDatabase(DB_NAME, 12).use { db -> insertStartingRows(db) }

        // Also checks that the migrated structure matches the version 13 entities.
        helper.runMigrationsAndValidate(DB_NAME, 13, true, MIGRATION_12_13).use { db ->
            db.query("SELECT COUNT(*) FROM owner_names").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
            db.execSQL("INSERT INTO owner_names (name) VALUES ('Piotr Zawada')")
            db.execSQL("INSERT OR IGNORE INTO owner_names (name) VALUES ('PIOTR ZAWADA')")
            db.query("SELECT name FROM owner_names").use { cursor ->
                assertEquals(1, cursor.count)
            }
        }
    }

    @Test
    fun migrating13To14GivesAccountsTheAccountNumbersOfTheirMt940Imports() {
        helper.createDatabase(DB_NAME, 13).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO sources (id, name) VALUES (2, 'ING'), (3, 'BNP')")
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId, importKey)
                VALUES (10, 'Żabka', 699, 'PLN', 20000, 2, 1, 'mt940:PL11105000000000000000000001:ref1:-6.99'),
                       (11, 'Lidl', 1200, 'PLN', 20001, 2, 1, 'mt940:PL11105000000000000000000001:ref2:-12.00'),
                       (12, 'Biedronka', 500, 'PLN', 20002, 3, 1, 'bnp:46338:-5.00:PLN:x:y'),
                       (13, 'Coffee', 900, 'PLN', 20003, 1, 1, NULL)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO transfers (id, title, epochDay, fromSourceId, sentAmountMinor, sentCurrencyCode,
                    toSourceId, receivedAmountMinor, receivedCurrencyCode, fromImportKey, toImportKey)
                VALUES (20, NULL, 20004, 1, 100, 'PLN', 3, 100, 'PLN', NULL, 'mt940:PL22203000000000000000000002:ref3:1.00')
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 14 entities.
        helper.runMigrationsAndValidate(DB_NAME, 14, true, MIGRATION_13_14).use { db ->
            db.query("SELECT number, sourceId FROM account_numbers ORDER BY number").use { cursor ->
                val numbers = generateSequence { if (cursor.moveToNext()) cursor.getString(0) to cursor.getLong(1) else null }.toList()
                assertEquals(
                    listOf("11105000000000000000000001" to 2L, "22203000000000000000000002" to 3L),
                    numbers,
                )
            }
        }
    }

    @Test
    fun migrating14To15MakesZlotyThePreferredCurrencyAndAddsNoRates() {
        helper.createDatabase(DB_NAME, 14).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL(
                """
                INSERT INTO transactions (id, title, amountMinor, currencyCode, epochDay, sourceId, categoryId)
                VALUES (10, 'Coffee', 450, 'EUR', 20000, 1, 1)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 15 entities.
        helper.runMigrationsAndValidate(DB_NAME, 15, true, MIGRATION_14_15).use { db ->
            db.query("SELECT id, preferredCurrencyCode FROM settings").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals(1L, cursor.getLong(0))
                assertEquals("PLN", cursor.getString(1))
            }
            db.query("SELECT (SELECT COUNT(*) FROM exchange_rates) + (SELECT COUNT(*) FROM rate_coverage)").use { cursor ->
                cursor.moveToNext()
                assertEquals(0, cursor.getInt(0))
            }
            db.query("SELECT title, amountMinor, currencyCode FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Coffee", cursor.getString(0))
                assertEquals(450L, cursor.getLong(1))
                assertEquals("EUR", cursor.getString(2))
            }
        }
    }

    @Test
    fun migrating15To16StartsTransactionsOldestFirstAndKeepsThePreferredCurrency() {
        helper.createDatabase(DB_NAME, 15).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL("INSERT INTO settings (id, preferredCurrencyCode) VALUES (1, 'EUR')")
        }

        // Also checks that the migrated structure matches the version 16 entities.
        helper.runMigrationsAndValidate(DB_NAME, 16, true, MIGRATION_15_16).use { db ->
            db.query("SELECT preferredCurrencyCode, transactionSort FROM settings").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("EUR", cursor.getString(0))
                assertEquals("OLDEST", cursor.getString(1))
            }
        }
    }

    @Test
    fun migrating16To17LeavesTheAppLockOffAndKeepsTheOtherSettings() {
        helper.createDatabase(DB_NAME, 16).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL("INSERT INTO settings (id, preferredCurrencyCode, transactionSort) VALUES (1, 'EUR', 'HIGHEST')")
        }

        // Also checks that the migrated structure matches the version 17 entities.
        helper.runMigrationsAndValidate(DB_NAME, 17, true, MIGRATION_16_17).use { db ->
            db.query("SELECT preferredCurrencyCode, transactionSort, appLockEnabled FROM settings").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("EUR", cursor.getString(0))
                assertEquals("HIGHEST", cursor.getString(1))
                assertEquals(0, cursor.getInt(2))
            }
        }
    }

    @Test
    fun migrating17To18StartsTheChartsAtTwelveMonthsByMonthAndKeepsTheOtherSettings() {
        helper.createDatabase(DB_NAME, 17).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL(
                "INSERT INTO settings (id, preferredCurrencyCode, transactionSort, appLockEnabled) VALUES (1, 'EUR', 'HIGHEST', 1)",
            )
        }

        // Also checks that the migrated structure matches the version 18 entities.
        helper.runMigrationsAndValidate(DB_NAME, 18, true, MIGRATION_17_18).use { db ->
            db.query("SELECT preferredCurrencyCode, transactionSort, appLockEnabled, chartPeriod, chartStep FROM settings").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("EUR", cursor.getString(0))
                assertEquals("HIGHEST", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals("TWELVE_MONTHS", cursor.getString(3))
                assertEquals("MONTH", cursor.getString(4))
            }
        }
    }

    @Test
    fun migrating18To19ListsTenRowsAndKeepsTheOtherSettings() {
        helper.createDatabase(DB_NAME, 18).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN'), ('EUR')")
            db.execSQL(
                """
                INSERT INTO settings (id, preferredCurrencyCode, transactionSort, appLockEnabled, chartPeriod, chartStep)
                VALUES (1, 'EUR', 'HIGHEST', 1, 'ALL', 'WEEK')
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 19 entities.
        helper.runMigrationsAndValidate(DB_NAME, 19, true, MIGRATION_18_19).use { db ->
            db.query("SELECT preferredCurrencyCode, chartPeriod, chartStep, largestCount, groupsCount FROM settings").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("EUR", cursor.getString(0))
                assertEquals("ALL", cursor.getString(1))
                assertEquals("WEEK", cursor.getString(2))
                assertEquals(10, cursor.getInt(3))
                assertEquals(10, cursor.getInt(4))
            }
        }
    }

    @Test
    fun migrating19To20KeepsTransfersOutsideAnyGroupAndLetsThemJoinOne() {
        helper.createDatabase(DB_NAME, 19).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO sources (id, name) VALUES (2, 'XTB')")
            db.execSQL("INSERT INTO currencies (code) VALUES ('PLN')")
            db.execSQL("INSERT INTO transaction_groups (id, name) VALUES (5, 'Trip')")
            db.execSQL(
                """
                INSERT INTO transfers (id, title, epochDay, fromSourceId, sentAmountMinor, sentCurrencyCode,
                    toSourceId, receivedAmountMinor, receivedCurrencyCode, fromImportKey, toImportKey)
                VALUES (20, 'Deposit', 20004, 1, 100, 'PLN', 2, 100, 'PLN', NULL, NULL)
                """.trimIndent(),
            )
        }

        // Also checks that the migrated structure matches the version 20 entities.
        helper.runMigrationsAndValidate(DB_NAME, 20, true, MIGRATION_19_20).use { db ->
            db.query("SELECT title, groupId FROM transfers").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Deposit", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            db.execSQL("UPDATE transfers SET groupId = 5")
            // Deleting the group leaves the transfer outside any group.
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM transaction_groups WHERE id = 5")
            db.query("SELECT groupId FROM transfers").use { cursor ->
                cursor.moveToNext()
                assertTrue(cursor.isNull(0))
            }
        }
    }

    @Test
    fun migrating1To20KeepsTransactions() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertStartingRows(db)
            db.execSQL("INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId) VALUES (10, 1999, 20000, 1, 1)")
        }

        helper.runMigrationsAndValidate(
            DB_NAME, 20, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
            MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20,
        ).use { db ->
            db.query("SELECT title, amountMinor, currencyCode FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Rozrywka", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertEquals("PLN", cursor.getString(2))
            }
        }
    }

    @Test
    fun migrating1To6KeepsTransactions() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertStartingRows(db)
            db.execSQL(
                """
                INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 1999, 20000, 1, 1)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(
            DB_NAME, 6, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
        ).use { db ->
            db.query("SELECT title, amountMinor, currencyCode, importKey FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Rozrywka", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertEquals("PLN", cursor.getString(2))
                assertTrue(cursor.isNull(3))
            }
        }
    }

    @Test
    fun migrating1To5KeepsTransactions() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            insertStartingRows(db)
            db.execSQL(
                """
                INSERT INTO transactions (id, amountMinor, epochDay, sourceId, categoryId)
                VALUES (10, 1999, 20000, 1, 1)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(
            DB_NAME, 5, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
        ).use { db ->
            db.query("SELECT title, amountMinor, currencyCode, groupId FROM transactions").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToNext()
                assertEquals("Rozrywka", cursor.getString(0))
                assertEquals(1999L, cursor.getLong(1))
                assertEquals("PLN", cursor.getString(2))
                assertTrue(cursor.isNull(3))
            }
        }
    }

    private fun insertStartingRows(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO sources (id, name) VALUES (1, 'Gotówka')")
        db.execSQL("INSERT INTO categories (id, name, type) VALUES (1, 'Rozrywka', 'EXPENSE')")
        db.execSQL("INSERT INTO categories (id, name, type) VALUES (2, 'Wynagrodzenie', 'INCOME')")
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
