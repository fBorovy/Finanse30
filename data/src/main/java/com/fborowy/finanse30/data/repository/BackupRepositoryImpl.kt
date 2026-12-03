package com.fborowy.finanse30.data.repository

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.domain.model.RestoreResult
import com.fborowy.finanse30.domain.repository.BackupRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A backup is a copy of the database file itself, so it holds everything the app keeps, settings
 * and exchange rates included. [databaseFile] is the file [database] is kept in, and [workDir]
 * holds copies while they're written out or checked.
 */
internal class BackupRepositoryImpl(
    private val database: FinanseDatabase,
    private val databaseFile: File,
    private val workDir: File,
) : BackupRepository {

    @Inject
    constructor(database: FinanseDatabase, @ApplicationContext context: Context) :
        this(database, context.getDatabasePath(FinanseDatabase.NAME), context.cacheDir)

    override suspend fun save(output: OutputStream) {
        withContext(Dispatchers.IO) {
            val copy = File(workDir, SAVED_COPY)
            try {
                copyDatabaseTo(copy)
                copy.inputStream().use { it.copyTo(output) }
            } finally {
                copy.delete()
            }
        }
    }

    override suspend fun restore(input: InputStream): RestoreResult = withContext(Dispatchers.IO) {
        val backup = File(workDir, RESTORED_COPY)
        try {
            backup.outputStream().use { input.copyTo(it) }
            val result = check(backup)
            if (result == RestoreResult.RESTORED) replaceDatabaseWith(backup, keepingReplaced = true)
            result
        } finally {
            backup.delete()
        }
    }

    override suspend fun lastRestoreDate(): LocalDate? = withContext(Dispatchers.IO) {
        replacedData.takeIf { it.exists() }?.let { Instant.ofEpochMilli(it.lastModified()).atZone(ZoneId.systemDefault()).toLocalDate() }
    }

    override suspend fun undoRestore(): RestoreResult = withContext(Dispatchers.IO) {
        val result = if (replacedData.exists()) check(replacedData) else RestoreResult.NOT_A_BACKUP
        if (result == RestoreResult.RESTORED) {
            // The restored data isn't kept: the backup it came from still holds it.
            replaceDatabaseWith(replacedData, keepingReplaced = false)
            replacedData.delete()
        }
        result
    }

    /** VACUUM INTO writes one consistent file, including what is still in the write-ahead log. */
    private fun copyDatabaseTo(copy: File) {
        copy.delete()
        database.openHelper.writableDatabase.execSQL("VACUUM INTO ?", arrayOf(copy.path))
    }

    /** The data the last restore replaced. */
    private val replacedData: File get() = File(databaseFile.parentFile, databaseFile.nameWithoutExtension + BEFORE_RESTORE)

    private fun check(file: File): RestoreResult {
        val version = try {
            // With no error handler, Android deletes a file it finds damaged; this one only gets read.
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) {}.use { backup ->
                val isWhole = backup.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                val tables = backup.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                    buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
                backup.version.takeIf { isWhole && tables.containsAll(BACKUP_TABLES) }
            }
        } catch (e: SQLiteException) {
            null
        }
        return when {
            version == null || version < 1 -> RestoreResult.NOT_A_BACKUP
            version > FinanseDatabase.VERSION -> RestoreResult.FROM_NEWER_VERSION
            else -> RestoreResult.RESTORED
        }
    }

    /**
     * With [keepingReplaced], the data being replaced is kept beside it until the next restore, so the
     * restore can be undone. Room migrates data from an older version when the app opens it again.
     */
    private fun replaceDatabaseWith(backup: File, keepingReplaced: Boolean) {
        if (keepingReplaced) copyDatabaseTo(replacedData)
        database.close()
        for (suffix in listOf("-wal", "-shm", "-journal")) File(databaseFile.path + suffix).delete()
        backup.copyTo(databaseFile, overwrite = true)
    }

    private companion object {
        const val SAVED_COPY = "backup.db"
        const val RESTORED_COPY = "restore.db"
        const val BEFORE_RESTORE = "-before-restore.db"

        /** Tables every version of the database has, Room's own included. */
        val BACKUP_TABLES = setOf("room_master_table", "sources", "transactions")
    }
}
