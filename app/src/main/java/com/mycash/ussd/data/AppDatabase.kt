package com.mycash.ussd.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CustomerEntity::class, TransactionEntity::class],
    version = 8,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun transactionDao(): TransactionDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(transactions)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
                    }
                }
                if ("channel" !in columns) {
                    db.execSQL("ALTER TABLE transactions ADD COLUMN channel TEXT NOT NULL DEFAULT 'MYCASH'")
                }
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // v1 and v2 share the same schema in practice; nothing to change.
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(transactions)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0) columns.add(cursor.getString(nameIndex))
                    }
                }
                if ("channel" !in columns) {
                    db.execSQL("ALTER TABLE transactions ADD COLUMN channel TEXT NOT NULL DEFAULT 'MYCASH'")
                }
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE customers_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        mycashNumber TEXT NOT NULL,
                        sahalNumber TEXT NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                // Normalize old +252 / 00252 / 0 prefixes while copying the numbers.
                fun norm(expr: String): String {
                    val digits = "replace(replace(replace(($expr), '+', ''), ' ', ''), '-', '')"
                    return """
                        CASE
                            WHEN $digits LIKE '00252%' AND length($digits) > 11 THEN substr($digits, 6)
                            WHEN $digits LIKE '252%' AND length($digits) > 9 THEN substr($digits, 4)
                            WHEN $digits LIKE '0%' AND length($digits) > 8 THEN substr($digits, 2)
                            ELSE $digits
                        END
                    """.trimIndent()
                }
                val rawMycash = "CASE WHEN amtelNumber IS NULL OR amtelNumber = '' THEN receivingNumber ELSE amtelNumber END"
                val rawSahal = "COALESCE(NULLIF(sahalNumber, ''), receivingNumber, '')"
                db.execSQL(
                    """
                    INSERT INTO customers_new (id, name, mycashNumber, sahalNumber, isEnabled, createdAt)
                    SELECT id, name,
                        ${norm(rawMycash)},
                        ${norm(rawSahal)},
                        isEnabled, createdAt
                    FROM customers
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE customers")
                db.execSQL("ALTER TABLE customers_new RENAME TO customers")
                db.execSQL("CREATE INDEX index_customers_mycashNumber ON customers (mycashNumber)")
                db.execSQL("CREATE INDEX index_customers_sahalNumber ON customers (sahalNumber)")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN payMode TEXT NOT NULL DEFAULT 'BOTH'")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS ignored_numbers")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN maxSendLimit REAL NOT NULL DEFAULT 0.0")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "mycash_ussd.db")
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8
                )
                // Never wipe user data on a normal upgrade. Only a downgrade may reset the DB.
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
