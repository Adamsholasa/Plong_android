package com.plong.core.common.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectedPackagePolicyTest {

    @Test
    fun hardcodedPolicy_protectsPlongShizukuAndCriticalSystemComponents() {
        val mustProtect = listOf(
            "com.plong.app",
            "com.plong.app.debug",
            "moe.shizuku.privileged.api",
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.gms",
            "com.android.vending",
            "com.android.phone",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.miui.clock",
            "com.google.android.inputmethod.latin",
            "com.touchtype.swiftkey",
            "com.google.android.apps.nexuslauncher",
            "com.miui.home",
            "com.oppo.launcher",
            "com.transsion.XOSLauncher",
            "com.android.providers.media",
            "com.qualcomm.qti.telephonyservice",
        )

        for (pkg in mustProtect) {
            assertTrue("Expected $pkg to be protected", ProtectedPackagePolicy.isHardcodedProtected(pkg))
        }
    }

    @Test
    fun hardcodedPolicy_protectsCustomOwnPackageAndRejectsInvalidSyntax() {
        assertTrue(ProtectedPackagePolicy.isHardcodedProtected("com.custom.plong", ownPackageName = "com.custom.plong"))
        assertTrue(ProtectedPackagePolicy.isHardcodedProtected(""))
        assertTrue(ProtectedPackagePolicy.isHardcodedProtected(null))
        assertTrue(ProtectedPackagePolicy.isHardcodedProtected("invalid_no_dot"))
        assertTrue(ProtectedPackagePolicy.isHardcodedProtected("com.example.app; rm -rf /"))
    }

    @Test
    fun hardcodedPolicy_allowsNormalUserApplication() {
        assertFalse(ProtectedPackagePolicy.isHardcodedProtected("com.example.casualgame"))
        assertFalse(ProtectedPackagePolicy.isHardcodedProtected("com.spotify.music"))
        assertFalse(ProtectedPackagePolicy.isHardcodedProtected("com.zhiliaoapp.musically"))
    }

    @Test
    fun extractPackageFromComponentString_parsesImeAndLauncherComponents() {
        assertEquals(
            "com.google.android.inputmethod.latin",
            ProtectedPackagePolicy.extractPackageFromComponentString(
                "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME",
            ),
        )
        assertEquals(
            "com.miui.home",
            ProtectedPackagePolicy.extractPackageFromComponentString("com.miui.home/.launcher.Launcher"),
        )
        assertNull(ProtectedPackagePolicy.extractPackageFromComponentString("null"))
        assertNull(ProtectedPackagePolicy.extractPackageFromComponentString(""))
    }
}
