package com.plong.engine.thermal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalLevelMapperTest {

    @Test
    fun fromTemperature_matchesPrdThresholds() {
        assertEquals(ThermalLevel.NORMAL, ThermalLevelMapper.fromTemperature(32.5f))
        assertEquals(ThermalLevel.NORMAL, ThermalLevelMapper.fromTemperature(37.9f))
        assertEquals(ThermalLevel.WARM, ThermalLevelMapper.fromTemperature(38.0f))
        assertEquals(ThermalLevel.WARM, ThermalLevelMapper.fromTemperature(41.9f))
        assertEquals(ThermalLevel.HOT, ThermalLevelMapper.fromTemperature(42.0f))
        assertEquals(ThermalLevel.HOT, ThermalLevelMapper.fromTemperature(45.2f))
    }

    @Test
    fun unavailableSensor_neverProducesFake30COrNormalTier() {
        val (temp, status) = ThermalLevelMapper.parseExtraTemperature(
            hasExtra = false,
            rawTenths = Int.MIN_VALUE,
        )
        assertNull(temp)
        assertEquals(ThermalSensorStatus.UNAVAILABLE, status)
        assertEquals(ThermalLevel.UNAVAILABLE, ThermalLevelMapper.fromTemperature(temp))
    }

    @Test
    fun invalidSensorReadings_areRejectedAndClassifiedUnavailable() {
        val invalidTenths = listOf(0, -1, -2730, 1001, 9999)
        for (raw in invalidTenths) {
            val (temp, status) = ThermalLevelMapper.parseExtraTemperature(
                hasExtra = true,
                rawTenths = raw,
            )
            assertNull("Expected null for rawTenths=$raw", temp)
            assertEquals(ThermalSensorStatus.INVALID_READING, status)
            assertEquals(ThermalLevel.UNAVAILABLE, ThermalLevelMapper.fromTemperature(temp))
        }

        assertFalse(ThermalLevelMapper.isValidTemperature(null))
        assertFalse(ThermalLevelMapper.isValidTemperature(Float.NaN))
        assertFalse(ThermalLevelMapper.isValidTemperature(Float.POSITIVE_INFINITY))
        assertFalse(ThermalLevelMapper.isValidTemperature(0f))
        assertFalse(ThermalLevelMapper.isValidTemperature(-5f))
        assertFalse(ThermalLevelMapper.isValidTemperature(120f))
    }

    @Test
    fun validSensorReading_parsesAccurately() {
        val (temp, status) = ThermalLevelMapper.parseExtraTemperature(
            hasExtra = true,
            rawTenths = 395,
        )
        assertEquals(39.5f, temp)
        assertEquals(ThermalSensorStatus.AVAILABLE, status)
        assertEquals(ThermalLevel.WARM, ThermalLevelMapper.fromTemperature(temp))
        assertTrue(ThermalLevelMapper.isValidTemperature(temp))
    }
}
