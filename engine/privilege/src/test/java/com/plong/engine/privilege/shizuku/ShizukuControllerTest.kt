package com.plong.engine.privilege.shizuku

import com.plong.engine.privilege.DelegatingPrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuControllerTest {

    @Test
    fun computeAvailability_coversAllLifecycleStates() {
        assertEquals(
            ShizukuAvailability.NOT_INSTALLED,
            ShizukuController.computeAvailability(
                installed = false,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.NOT_RUNNING,
            ShizukuController.computeAvailability(
                installed = true,
                binderAlive = false,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.PERMISSION_REQUIRED,
            ShizukuController.computeAvailability(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = false,
            ),
        )
        assertEquals(
            ShizukuAvailability.READY,
            ShizukuController.computeAvailability(
                installed = true,
                binderAlive = true,
                preV11 = false,
                permissionGranted = true,
            ),
        )
    }

    @Test
    fun resolveMode_fallsBackToStandardWheneverShizukuIsNotReadyOrDisabled() {
        assertEquals(
            PrivilegeMode.STANDARD,
            DelegatingPrivilegeEngine.resolveMode(false, ShizukuAvailability.READY),
        )
        assertEquals(
            PrivilegeMode.STANDARD,
            DelegatingPrivilegeEngine.resolveMode(true, ShizukuAvailability.NOT_INSTALLED),
        )
        assertEquals(
            PrivilegeMode.STANDARD,
            DelegatingPrivilegeEngine.resolveMode(true, ShizukuAvailability.NOT_RUNNING),
        )
        assertEquals(
            PrivilegeMode.STANDARD,
            DelegatingPrivilegeEngine.resolveMode(true, ShizukuAvailability.PERMISSION_REQUIRED),
        )
        assertEquals(
            PrivilegeMode.SHIZUKU,
            DelegatingPrivilegeEngine.resolveMode(true, ShizukuAvailability.READY),
        )
    }

    @Test
    fun packageNameValidator_blocksInvalidAndInjectionPayloads() {
        assertTrue(ShizukuCommandValidator.isValidPackageName("com.whatsapp"))
        assertTrue(ShizukuCommandValidator.isValidPackageName("org.telegram.messenger"))
        assertFalse(ShizukuCommandValidator.isValidPackageName("com.whatsapp; rm -rf /"))
        assertFalse(ShizukuCommandValidator.isValidPackageName("invalid_no_dot"))
        assertFalse(ShizukuCommandValidator.isValidPackageName(""))
        assertFalse(ShizukuCommandValidator.isValidPackageName(null))
    }

    @Test
    fun forceStopValidator_blocksCriticalSystemShizukuPlongLauncherAndIme() {
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.plong.app"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.plong.app.debug"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("moe.shizuku.privileged.api"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.android.systemui"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.android.settings"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.google.android.gms"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.android.vending"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.google.android.inputmethod.latin"))
        assertFalse(ShizukuCommandValidator.isSafeToForceStop("com.miui.home"))
        assertTrue(ShizukuCommandValidator.isSafeToForceStop("com.example.usergame"))
    }
}
