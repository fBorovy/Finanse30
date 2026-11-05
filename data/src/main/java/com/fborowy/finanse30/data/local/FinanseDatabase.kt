package com.fborowy.finanse30.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fborowy.finanse30.data.R
import com.fborowy.finanse30.domain.model.TransactionType

@Database(
    entities = [SourceEntity::class, CategoryEntity::class, TransactionEntity::class],
    version = 2,
    exportSchema = true,
)
internal abstract class FinanseDatabase : RoomDatabase() {
    abstract fun sourceDao(): SourceDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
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

/** Adds the starting source and categories when the database is first created. */
internal class SeedCallback(private val context: Context) : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO sources (name) VALUES (?)",
            arrayOf(context.getString(R.string.seed_source_cash)),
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
