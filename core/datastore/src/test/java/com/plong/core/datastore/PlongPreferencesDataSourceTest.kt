package com.plong.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PlongPreferencesDataSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultValues_matchPrdSchema() = runTest {
        val dataSource = createDataSource(this)
        val prefs = dataSource.preferencesFlow.first()

        assertFalse(prefs.isShizukuEnabled)
        assertEquals(50, prefs.largeFileThresholdMb)
        assertTrue(prefs.whitelistUris.isEmpty())
        assertTrue(prefs.whitelistPackages.isEmpty())
        assertNull(prefs.waSafTreeUri)
        assertNull(prefs.tgSafTreeUri)
        assertFalse(prefs.hasSeenOemTips)
        assertFalse(prefs.hasCompletedOnboarding)
        assertEquals(PlongPreferences.THEME_SYSTEM, prefs.themeMode)
        assertEquals(7, prefs.trashRetentionDays)
        assertEquals(0L, prefs.updatedAt)
    }

    @Test
    fun mutations_persistAndUpdateTimestamp() = runTest {
        val dataSource = createDataSource(this)

        dataSource.setShizukuEnabled(true)
        dataSource.setLargeFileThresholdMb(250)
        dataSource.addWhitelistUri("content://tree/primary%3ADCIM")
        dataSource.addWhitelistPackage("com.whatsapp")
        dataSource.setWaSafTreeUri("content://tree/wa")
        dataSource.setTgSafTreeUri("content://tree/tg")
        dataSource.setHasSeenOemTips(true)
        dataSource.setHasCompletedOnboarding(true)
        dataSource.setThemeMode("dark")
        dataSource.setTrashRetentionDays(14)

        val prefs = dataSource.preferencesFlow.first()
        assertTrue(prefs.isShizukuEnabled)
        assertEquals(250, prefs.largeFileThresholdMb)
        assertEquals(setOf("content://tree/primary%3ADCIM"), prefs.whitelistUris)
        assertEquals(setOf("com.whatsapp"), prefs.whitelistPackages)
        assertEquals("content://tree/wa", prefs.waSafTreeUri)
        assertEquals("content://tree/tg", prefs.tgSafTreeUri)
        assertTrue(prefs.hasSeenOemTips)
        assertTrue(prefs.hasCompletedOnboarding)
        assertEquals(PlongPreferences.THEME_DARK, prefs.themeMode)
        assertEquals(14, prefs.trashRetentionDays)
        assertTrue(prefs.updatedAt > 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun setLargeFileThresholdMb_rejectsInvalidOption() = runTest {
        val dataSource = createDataSource(this)
        dataSource.setLargeFileThresholdMb(75)
    }

    @Test(expected = IllegalArgumentException::class)
    fun setThemeMode_rejectsInvalidOption() = runTest {
        val dataSource = createDataSource(this)
        dataSource.setThemeMode("SEPIA")
    }

    @Test(expected = IllegalArgumentException::class)
    fun setTrashRetentionDays_rejectsInvalidOption() = runTest {
        val dataSource = createDataSource(this)
        dataSource.setTrashRetentionDays(3)
    }

    private fun createDataSource(scope: TestScope): PlongPreferencesDataSource {
        val testDataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            produceFile = { tempFolder.newFile("plong_prefs_test.preferences_pb") },
        )
        return PlongPreferencesDataSource(testDataStore)
    }
}
