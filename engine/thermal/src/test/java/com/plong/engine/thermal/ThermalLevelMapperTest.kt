package com.plong.engine.thermal

import org.junit.Assert.assertEquals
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
}
