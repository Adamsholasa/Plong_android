package com.plong.core.common.permission

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPermissionPolicyTest {

    @Test
    fun android8To12_evaluatesReadExternalStorageAccurately() {
        val required = MediaPermissionPolicy.requiredMediaPermissionsForApi(Build.VERSION_CODES.S)
        assertEquals(listOf(MediaPermissionPolicy.PERM_READ_EXTERNAL_STORAGE), required.toList())

        val full = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.Q,
            grantedPermissions = setOf(MediaPermissionPolicy.PERM_READ_EXTERNAL_STORAGE),
        )
        assertEquals(MediaAccessLevel.FULL, full.level)
        assertTrue(full.isFullAccess)

        val denied = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.Q,
            grantedPermissions = emptySet(),
        )
        assertEquals(MediaAccessLevel.DENIED, denied.level)
        assertTrue(denied.isDenied)
    }

    @Test
    fun android13_distinguishesFullPartialAndDenied() {
        val required = MediaPermissionPolicy.requiredMediaPermissionsForApi(Build.VERSION_CODES.TIRAMISU)
        assertEquals(3, required.size)
        assertFalse(MediaPermissionPolicy.PERM_READ_MEDIA_VISUAL_USER_SELECTED in required)

        val full = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            grantedPermissions = setOf(
                MediaPermissionPolicy.PERM_READ_MEDIA_IMAGES,
                MediaPermissionPolicy.PERM_READ_MEDIA_VIDEO,
                MediaPermissionPolicy.PERM_READ_MEDIA_AUDIO,
            ),
        )
        assertEquals(MediaAccessLevel.FULL, full.level)

        val partial = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            grantedPermissions = setOf(MediaPermissionPolicy.PERM_READ_MEDIA_IMAGES),
        )
        assertEquals(MediaAccessLevel.PARTIAL, partial.level)
        assertTrue(partial.isPartialAccess)
    }

    @Test
    fun android14And15_neverTreatsPartialVisualSelectionAsFullAccess() {
        val required14 = MediaPermissionPolicy.requiredMediaPermissionsForApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertTrue(MediaPermissionPolicy.PERM_READ_MEDIA_VISUAL_USER_SELECTED in required14)

        val partialOnly = MediaPermissionPolicy.evaluate(
            sdkInt = 35,
            grantedPermissions = setOf(MediaPermissionPolicy.PERM_READ_MEDIA_VISUAL_USER_SELECTED),
        )
        assertEquals(MediaAccessLevel.PARTIAL, partialOnly.level)
        assertFalse(partialOnly.isFullAccess)
        assertTrue(partialOnly.hasPartialVisualSelected)

        val denied = MediaPermissionPolicy.evaluate(
            sdkInt = 35,
            grantedPermissions = emptySet(),
        )
        assertEquals(MediaAccessLevel.DENIED, denied.level)
    }

    @Test
    fun revokedPermissionMidSession_transitionsSafelyToDenied() {
        val beforeRevoke = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            grantedPermissions = setOf(
                MediaPermissionPolicy.PERM_READ_MEDIA_IMAGES,
                MediaPermissionPolicy.PERM_READ_MEDIA_VIDEO,
                MediaPermissionPolicy.PERM_READ_MEDIA_AUDIO,
            ),
        )
        assertEquals(MediaAccessLevel.FULL, beforeRevoke.level)

        val afterRevoke = MediaPermissionPolicy.evaluate(
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            grantedPermissions = emptySet(),
        )
        assertEquals(MediaAccessLevel.DENIED, afterRevoke.level)
        assertFalse(afterRevoke.isFullAccess)
        assertTrue(afterRevoke.isDenied)
    }

    @Test
    fun restrictedSettingsGuidance_appliesOnAndroid13Plus() {
        assertFalse(MediaPermissionPolicy.isRestrictedSettingsApplicable(Build.VERSION_CODES.S))
        assertTrue(MediaPermissionPolicy.isRestrictedSettingsApplicable(Build.VERSION_CODES.TIRAMISU))
        assertTrue(MediaPermissionPolicy.isRestrictedSettingsApplicable(35))
        assertTrue(MediaPermissionPolicy.RESTRICTED_SETTINGS_GUIDE_STEPS.size >= 4)
    }
}
