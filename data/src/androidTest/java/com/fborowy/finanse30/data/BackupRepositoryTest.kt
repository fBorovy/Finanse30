package com.fborowy.finanse30.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fborowy.finanse30.data.local.ALL_MIGRATIONS
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.data.local.SeedCallback
import com.fborowy.finanse30.data.repository.AccountRepositoryImpl
import com.fborowy.finanse30.data.repository.BackupRepositoryImpl
import com.fborowy.finanse30.domain.model.RestoreResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Backups are copies of the database file, so these tests use a database kept in a file. */
@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FinanseDatabase::class.java)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseFile: File get() = context.getDatabasePath(DATABASE)
    private lateinit var workDir: File
    private lateinit var database: FinanseDatabase
    private lateinit var backups: BackupRepositoryImpl

    @Before
    fun setUp() {
        deleteDatabases()
        workDir = File(context.cacheDir, "backup-test").apply { deleteRecursively(); mkdirs() }
        open()
    }

    @After
    fun tearDown() {
        database.close()
        deleteDatabases()
        workDir.deleteRecursively()
    }

    @Test
    fun aSavedBackupHoldsWhatWasJustAddedAndTheDatabaseVersion() = runBlocking {
        accounts().addAccount("Konto testowe")

        val saved = File(workDir, "saved.db").apply { writeBytes(save()) }

        SQLiteDatabase.openDatabase(saved.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
            assertEquals(FinanseDatabase.VERSION, copy.version)
            assertTrue(accountNames(copy).toString(), "Konto testowe" in accountNames(copy))
        }
        assertEquals(listOf("saved.db"), workDir.list()?.toList())
    }

    @Test
    fun restoringABackupBringsBackItsDataAndKeepsTheReplacedDataBesideIt() = runBlocking {
        accounts().addAccount("Konto testowe")
        val backup = save()
        accounts().addAccount("Po kopii")

        assertEquals(RestoreResult.RESTORED, backups.restore(backup.inputStream()))

        open()
        val names = accounts().observeAccounts().first().map { it.name }
        assertTrue(names.toString(), "Konto testowe" in names)
        assertFalse(names.toString(), "Po kopii" in names)
        val replaced = File(databaseFile.parentFile, "backup-test-before-restore.db")
        SQLiteDatabase.openDatabase(replaced.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
            assertTrue("Po kopii" in accountNames(copy))
        }
        assertEquals(emptyList<String>(), workDir.list()?.toList())
    }

    @Test
    fun undoingARestoreBringsBackTheDataItReplacedOnce() = runBlocking {
        assertNull(backups.lastRestoreDate())
        val backup = save()
        accounts().addAccount("Przed przywróceniem")
        backups.restore(backup.inputStream())
        open()
        assertEquals(LocalDate.now(), backups.lastRestoreDate())

        assertEquals(RestoreResult.RESTORED, backups.undoRestore())

        open()
        assertTrue("Przed przywróceniem" in accounts().observeAccounts().first().map { it.name })
        assertNull(backups.lastRestoreDate())
        assertEquals(RestoreResult.NOT_A_BACKUP, backups.undoRestore())
        assertTrue("Przed przywróceniem" in accounts().observeAccounts().first().map { it.name })
    }

    @Test
    fun aFileThatIsNotABackupChangesNothing() = runBlocking {
        accounts().addAccount("Konto testowe")

        val result = backups.restore("Data;Kwota\n2026-12-01;-12,50\n".byteInputStream())

        assertEquals(RestoreResult.NOT_A_BACKUP, result)
        assertTrue("Konto testowe" in accounts().observeAccounts().first().map { it.name })
    }

    @Test
    fun aBackupFromANewerVersionChangesNothing() = runBlocking {
        val newer = File(workDir, "newer.db").apply { writeBytes(save()) }
        SQLiteDatabase.openDatabase(newer.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.version = FinanseDatabase.VERSION + 1
        }
        accounts().addAccount("Konto testowe")

        assertEquals(RestoreResult.FROM_NEWER_VERSION, backups.restore(newer.readBytes().inputStream()))
        assertTrue("Konto testowe" in accounts().observeAccounts().first().map { it.name })
    }

    @Test
    fun aBackupFromTheFirstVersionIsMigratedWhenTheAppOpensIt() = runBlocking {
        helper.createDatabase(OLD_DATABASE, 1).use { it.execSQL("INSERT INTO sources (id, name) VALUES (1, 'Stare konto')") }
        val oldBackup = context.getDatabasePath(OLD_DATABASE).readBytes()

        assertEquals(RestoreResult.RESTORED, backups.restore(oldBackup.inputStream()))

        open()
        assertEquals(listOf("Stare konto"), accounts().observeAccounts().first().map { it.name })
    }

    private suspend fun save(): ByteArray = ByteArrayOutputStream().also { backups.save(it) }.toByteArray()

    /** Opens the database as the app does after a restore, when it starts again. */
    private fun open() {
        database = Room.databaseBuilder(context, FinanseDatabase::class.java, DATABASE)
            .addCallback(SeedCallback(context))
            .addMigrations(*ALL_MIGRATIONS)
            .build()
        backups = BackupRepositoryImpl(database, databaseFile, workDir)
    }

    private fun accounts() = AccountRepositoryImpl(
        database,
        database.accountDao(),
        database.transactionDao(),
        database.transferDao(),
        database.payeeRuleDao(),
        database.balanceEntryDao(),
        database.groupDao(),
        database.accountNumberDao(),
    )

    private fun accountNames(database: SQLiteDatabase): List<String> =
        database.rawQuery("SELECT name FROM sources", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private fun deleteDatabases() {
        for (name in listOf(DATABASE, OLD_DATABASE, "backup-test-before-restore.db")) context.deleteDatabase(name)
    }

    private companion object {
        const val DATABASE = "backup-test.db"
        const val OLD_DATABASE = "backup-test-v1.db"
    }
}
