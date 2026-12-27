package com.plong.core.database.migration

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class PlongDatabaseMigrationsTest {

    @Test
    fun migration1To2_createsOnlyQuarantineItemsAndIndicesWithoutTouchingExistingTables() {
        val executedSql = mutableListOf<String>()
        val fakeDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
                return@newProxyInstance Unit
            }
            null
        } as SupportSQLiteDatabase

        assertEquals(1, PlongDatabaseMigrations.MIGRATION_1_2.startVersion)
        assertEquals(2, PlongDatabaseMigrations.MIGRATION_1_2.endVersion)

        PlongDatabaseMigrations.MIGRATION_1_2.migrate(fakeDb)

        assertEquals(3, executedSql.size)
        val createTable = executedSql[0]
        assertTrue(createTable.contains("CREATE TABLE IF NOT EXISTS `quarantine_items`"))
        assertTrue(createTable.contains("`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL"))
        assertTrue(createTable.contains("`quarantinedFileName` TEXT NOT NULL"))
        assertTrue(createTable.contains("`originalDisplayName` TEXT NOT NULL"))
        assertTrue(createTable.contains("`originalPathOrUri` TEXT NOT NULL"))
        assertTrue(createTable.contains("`originalParentUri` TEXT"))
        assertTrue(createTable.contains("`sourceType` TEXT NOT NULL"))
        assertTrue(createTable.contains("`sizeBytes` INTEGER NOT NULL"))
        assertTrue(createTable.contains("`mimeType` TEXT"))
        assertTrue(createTable.contains("`quarantinedAt` INTEGER NOT NULL"))
        assertTrue(createTable.contains("`expiresAt` INTEGER NOT NULL"))

        assertTrue(executedSql[1].contains("index_quarantine_items_expiresAt"))
        assertTrue(executedSql[2].contains("index_quarantine_items_quarantinedAt"))

        executedSql.forEach { sql ->
            assertFalse("Existing table cleanup_history must never be altered/dropped", sql.contains("cleanup_history", ignoreCase = true))
            assertFalse("Existing table thermal_samples must never be altered/dropped", sql.contains("thermal_samples", ignoreCase = true))
            assertFalse("Destructive DROP statements are forbidden", sql.contains("DROP ", ignoreCase = true))
        }
    }
}
