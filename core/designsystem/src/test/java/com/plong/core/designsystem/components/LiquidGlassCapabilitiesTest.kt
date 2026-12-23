package com.plong.core.designsystem.components

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassCapabilitiesTest {

    @Test
    fun supportsRenderEffect_returnsFalseBelowApi31() {
        assertFalse(
            LiquidGlassCapabilities.supportsRenderEffect(
                sdkInt = Build.VERSION_CODES.O,
                isLowRamDevice = false,
            ),
        )
        assertFalse(
            LiquidGlassCapabilities.supportsRenderEffect(
                sdkInt = Build.VERSION_CODES.R,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun supportsRenderEffect_returnsFalseOnLowRamDevicesEvenOnApi31Plus() {
        assertFalse(
            LiquidGlassCapabilities.supportsRenderEffect(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = true,
            ),
        )
    }

    @Test
    fun supportsRenderEffect_returnsTrueOnApi31PlusStandardDevices() {
        assertTrue(
            LiquidGlassCapabilities.supportsRenderEffect(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = false,
            ),
        )
        assertTrue(
            LiquidGlassCapabilities.supportsRenderEffect(
                sdkInt = 35,
                isLowRamDevice = false,
            ),
        )
    }
}
