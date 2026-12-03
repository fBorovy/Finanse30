package com.fborowy.finanse30.data.repository

import android.content.Context
import com.fborowy.finanse30.data.local.FinanseDatabase
import com.fborowy.finanse30.domain.repository.BackupRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A backup is a copy of the database file itself, so it holds everything the app keeps, settings
 * and exchange rates included. [workDir] holds the copy while it's written out.
 */
internal class BackupRepositoryImpl(
    private val database: FinanseDatabase,
    private val workDir: File,
) : BackupRepository {

    @Inject
    constructor(database: FinanseDatabase, @ApplicationContext context: Context) : this(database, context.cacheDir)

    override suspend fun save(output: OutputStream) {
        withContext(Dispatchers.IO) {
            val copy = File(workDir, SAVED_COPY)
            copy.delete()
            try {
                // VACUUM INTO writes one consistent file, including what is still in the write-ahead log.
                database.openHelper.writableDatabase.execSQL("VACUUM INTO ?", arrayOf(copy.path))
                copy.inputStream().use { it.copyTo(output) }
            } finally {
                copy.delete()
            }
        }
    }

    private companion object {
        const val SAVED_COPY = "backup.db"
    }
}
