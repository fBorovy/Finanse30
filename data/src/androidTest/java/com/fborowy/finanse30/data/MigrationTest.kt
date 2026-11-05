package com.fborowy.finanse30.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.MIGRATION_1_2
import org.junit.Assert.assertEquals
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

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
