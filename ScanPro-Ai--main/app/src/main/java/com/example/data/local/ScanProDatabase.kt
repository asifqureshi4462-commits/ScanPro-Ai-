package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ScannedDocument::class, ChatMessageEntity::class],
    version = 4,
    exportSchema = true
)
abstract class ScanProDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var INSTANCE: ScanProDatabase? = null

        private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean {
            db.query("PRAGMA table_info(`$table`)").use { c ->
                val nameIdx = c.getColumnIndex("name")
                while (c.moveToNext()) {
                    if (c.getString(nameIdx) == column) return true
                }
            }
            return false
        }

        /** v3 -> v4: Recycle Bin columns (isDeleted, deletedAt). Safe to run even if columns already exist. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!hasColumn(db, "scanned_documents", "isDeleted")) {
                    db.execSQL("ALTER TABLE scanned_documents ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                }
                if (!hasColumn(db, "scanned_documents", "deletedAt")) {
                    db.execSQL("ALTER TABLE scanned_documents ADD COLUMN deletedAt INTEGER")
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scanned_documents_isDeleted` ON `scanned_documents` (`isDeleted`)")
            }
        }

        fun getDatabase(context: Context): ScanProDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ScanProDatabase::class.java,
                    "scanpro_database"
                )
                    .addMigrations(MIGRATION_3_4)
                    // Sirf bohat purane (v1/v2, schema unknown) databases reset honge; v3+ ka data hamesha migrate hota hai.
                    .fallbackToDestructiveMigrationFrom(1, 2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
