package com.plong.engine.scanner.deep

import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResidualFolderPolicyTest {

    @Test
    fun whatsappAndTelegram_areAlwaysProtectedEvenWhenNotDetectedByPackageManager() {
        val protectedMessagingPkgs = listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.telegram.plus",
            "org.thunderdog.challegram",
        )

        for (pkg in protectedMessagingPkgs) {
            assertFalse(
                "Expected $pkg to be protected even if reported DEFINITELY_UNINSTALLED",
                ResidualFolderPolicy.isEligibleResidualFolder(
                    packageName = pkg,
                    folderPath = "/storage/emulated/0/Android/media/$pkg",
                    sdkInt = Build.VERSION_CODES.Q,
                    ownership = ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED,
                    containsProtectedChatOrBackupFiles = false,
                    whitelistUris = emptySet(),
                ),
            )
        }
    }

    @Test
    fun android11Plus_unverifiableOwnership_failsClosed() {
        assertFalse(
            ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = "com.example.someapp",
                folderPath = "/storage/emulated/0/Android/media/com.example.someapp",
                sdkInt = Build.VERSION_CODES.R,
                ownership = ResidualFolderPolicy.PackageOwnership.UNVERIFIABLE,
                containsProtectedChatOrBackupFiles = false,
                whitelistUris = emptySet(),
            ),
        )
    }

    @Test
    fun folderContainingProtectedDatabasesOrBackups_isRejected() {
        assertFalse(
            ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = "com.example.oldchat",
                folderPath = "/storage/emulated/0/Android/media/com.example.oldchat",
                sdkInt = Build.VERSION_CODES.Q,
                ownership = ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED,
                containsProtectedChatOrBackupFiles = true,
                whitelistUris = emptySet(),
            ),
        )
    }

    @Test
    fun whitelistedAndCriticalPackages_areRejected() {
        assertFalse(
            ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = "com.example.uninstalled",
                folderPath = "/storage/emulated/0/Android/media/com.example.uninstalled",
                sdkInt = Build.VERSION_CODES.Q,
                ownership = ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED,
                containsProtectedChatOrBackupFiles = false,
                whitelistUris = setOf("Android/media/com.example.uninstalled"),
            ),
        )
        assertFalse(
            ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = "com.plong.app",
                folderPath = "/storage/emulated/0/Android/media/com.plong.app",
                sdkInt = Build.VERSION_CODES.Q,
                ownership = ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED,
                containsProtectedChatOrBackupFiles = false,
                whitelistUris = emptySet(),
            ),
        )
    }

    @Test
    fun activeWhatsappAndTelegramFolders_neverEnterResidualCandidates() {
        val activeMessaging = listOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger")
        for (pkg in activeMessaging) {
            assertFalse(
                ResidualFolderPolicy.isEligibleResidualFolder(
                    packageName = pkg,
                    folderPath = "/storage/emulated/0/Android/media/$pkg",
                    sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    ownership = ResidualFolderPolicy.PackageOwnership.INSTALLED,
                    containsProtectedChatOrBackupFiles = false,
                    whitelistUris = emptySet(),
                ),
            )
        }
    }

    @Test
    fun verifiedUninstalledNormalAppOnLegacyAndroid_isAllowed() {
        assertTrue(
            ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = "com.example.oldgame",
                folderPath = "/storage/emulated/0/Android/media/com.example.oldgame",
                sdkInt = Build.VERSION_CODES.Q,
                ownership = ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED,
                containsProtectedChatOrBackupFiles = false,
                whitelistUris = emptySet(),
            ),
        )
    }
}
