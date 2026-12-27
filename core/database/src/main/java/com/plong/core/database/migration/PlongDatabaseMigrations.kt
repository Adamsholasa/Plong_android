package com.plong.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit Room migrations for `plong_db`.
 * `fallbackToDestructiveMigration()` is strictly forbidden so cleanup history and thermal samples
 * remain intact across every upgrade.
 */
object PlongDatabaseMigrations {

    const val SQL_CREATE_QUARANTINE_ITEMS =
        "CREATE TABLE IF NOT EXISTS `quarantine_items` (" +
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`quarantinedFileName` TEXT NOT NULL, " +
            "`originalDisplayName` TEXT NOT NULL, " +
            "`originalPathOrUri` TEXT NOT NULL, " +
            "`originalParentUri` TEXT, " +
            "`sourceType` TEXT NOT NULL, " +
            "`sizeBytes` INTEGER NOT NULL, " +
            "`mimeType` TEXT, " +
            "`quarantinedAt` INTEGER NOT NULL, " +
            "`expiresAt` INTEGER NOT NULL" +
            ")"

    const val SQL_INDEX_QUARANTINE_EXPIRES_AT =
        "CREATE INDEX IF NOT EXISTS `index_quarantine_items_expiresAt` ON `quarantine_items` (`expiresAt`)"

    const val SQL_INDEX_QUARANTINE_QUARANTINED_AT =
        "CREATE INDEX IF NOT EXISTS `index_quarantine_items_quarantinedAt` ON `quarantine_items` (`quarantinedAt`)"

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(SQL_CREATE_QUARANTINE_ITEMS)
            db.execSQL(SQL_INDEX_QUARANTINE_EXPIRES_AT)
            db.execSQL(SQL_INDEX_QUARANTINE_QUARANTINED_AT)
        }
    }
}
