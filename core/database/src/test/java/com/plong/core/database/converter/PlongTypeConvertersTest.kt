package com.plong.core.database.converter

import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.database.model.ForceStopHistoryStatusMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlongTypeConvertersTest {

    private val converters = PlongTypeConverters()

    @Test
    fun roundTripAllEnums_preservesValues() {
        CleanupCategory.entries.forEach { category ->
            assertEquals(category, converters.toCleanupCategory(converters.fromCleanupCategory(category)))
        }
        EngineType.entries.forEach { engine ->
            assertEquals(engine, converters.toEngineType(converters.fromEngineType(engine)))
        }
        CleanupStatus.entries.forEach { status ->
            assertEquals(status, converters.toCleanupStatus(converters.fromCleanupStatus(status)))
        }
    }

    @Test
    fun legacyCleanupStatusStrings_remainBackwardCompatibleWithoutSchemaBump() {
        assertEquals(CleanupStatus.SUCCESS, converters.toCleanupStatus("SUCCESS"))
        assertEquals(CleanupStatus.PARTIAL, converters.toCleanupStatus("PARTIAL"))
        assertEquals(CleanupStatus.CANCELLED, converters.toCleanupStatus("CANCELLED"))
        assertEquals(CleanupStatus.FAILED, converters.toCleanupStatus("FAILED"))
    }

    @Test
    fun newForceStopStatusStrings_deserializeAccurately() {
        assertEquals(CleanupStatus.ACTION_OPENED, converters.toCleanupStatus("ACTION_OPENED"))
        assertEquals(CleanupStatus.STOP_CONFIRMED, converters.toCleanupStatus("STOP_CONFIRMED"))
        assertEquals(CleanupStatus.STOP_FAILED, converters.toCleanupStatus("STOP_FAILED"))
        assertEquals(CleanupStatus.STOP_UNKNOWN, converters.toCleanupStatus("STOP_UNKNOWN"))
    }

    @Test
    fun unknownEnumStrings_fallbackSafely() {
        assertEquals(CleanupCategory.QUICK_CLEAN, converters.toCleanupCategory("UNKNOWN"))
        assertEquals(EngineType.STANDARD, converters.toEngineType("UNKNOWN"))
        assertEquals(CleanupStatus.FAILED, converters.toCleanupStatus("UNKNOWN"))
    }

    @Test
    fun forceStopHistoryStatusMapper_neverMarksStandardAppInfoOpenAsSuccess() {
        val standardAppInfo = ForceStopHistoryStatusMapper.resolveStatus(
            executedAutomatically = false,
            hasFallbackAppInfoIntent = true,
            blockedByProtection = false,
        )
        assertEquals(CleanupStatus.ACTION_OPENED, standardAppInfo)
        assertNotEquals(CleanupStatus.SUCCESS, standardAppInfo)

        assertEquals(
            CleanupStatus.STOP_CONFIRMED,
            ForceStopHistoryStatusMapper.resolveStatus(
                executedAutomatically = true,
                hasFallbackAppInfoIntent = false,
                blockedByProtection = false,
            ),
        )
        assertEquals(
            CleanupStatus.STOP_FAILED,
            ForceStopHistoryStatusMapper.resolveStatus(
                executedAutomatically = false,
                hasFallbackAppInfoIntent = false,
                blockedByProtection = true,
            ),
        )
        assertEquals(
            CleanupStatus.STOP_UNKNOWN,
            ForceStopHistoryStatusMapper.resolveStatus(
                executedAutomatically = false,
                hasFallbackAppInfoIntent = false,
                blockedByProtection = false,
            ),
        )
    }
}
