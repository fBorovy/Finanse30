package com.fborowy.finanse30.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.repository.AccountRepositoryImpl
import com.fborowy.finanse30.data.repository.BackupRepositoryImpl
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Backups are copies of the database file, so these tests use a database kept in a file. */
@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var workDir: File
    private lateinit var database: FinanseDatabase
    private lateinit var backups: BackupRepositoryImpl
    private lateinit var accounts: AccountRepositoryImpl

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE)
        workDir = File(context.cacheDir, "backup-test").apply { deleteRecursively(); mkdirs() }
        database = Room.databaseBuilder(context, FinanseDatabase::class.java, DATABASE)
            .addCallback(SeedCallback(context))
            .build()
        backups = BackupRepositoryImpl(database, workDir)
        accounts = AccountRepositoryImpl(
            database,
            database.accountDao(),
            database.transactionDao(),
            database.transferDao(),
            database.payeeRuleDao(),
            database.balanceEntryDao(),
            database.groupDao(),
            database.accountNumberDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE)
        workDir.deleteRecursively()
    }

    @Test
    fun aSavedBackupHoldsWhatWasJustAddedAndTheDatabaseVersion() = runBlocking {
        accounts.addAccount("Konto testowe")

        val saved = File(workDir, "saved.db")
        val bytes = ByteArrayOutputStream().also { backups.save(it) }.toByteArray()
        saved.writeBytes(bytes)

        SQLiteDatabase.openDatabase(saved.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
            assertEquals(FinanseDatabase.VERSION, copy.version)
            copy.rawQuery("SELECT name FROM sources", null).use { cursor ->
                val names = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                assertTrue(names.toString(), "Konto testowe" in names)
            }
        }
        assertEquals(listOf("saved.db"), workDir.list()?.toList())
    }

    private companion object {
        const val DATABASE = "backup-test.db"
    }
}
