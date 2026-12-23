package com.plong.core.database.converter

import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import org.junit.Assert.assertEquals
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
    fun unknownEnumStrings_fallbackSafely() {
        assertEquals(CleanupCategory.QUICK_CLEAN, converters.toCleanupCategory("UNKNOWN"))
        assertEquals(EngineType.STANDARD, converters.toEngineType("UNKNOWN"))
        assertEquals(CleanupStatus.FAILED, converters.toCleanupStatus("UNKNOWN"))
    }
}
