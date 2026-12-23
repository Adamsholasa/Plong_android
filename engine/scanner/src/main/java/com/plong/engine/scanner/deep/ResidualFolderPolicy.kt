package com.plong.engine.scanner.deep

import android.os.Build
import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.ProtectedPackagePolicy
import com.plong.core.common.safety.WhitelistMatcher

/**
 * Fail-closed eligibility policy for residual folders inside `Android/media/<packageName>`.
 *
 * Guarantees:
 * 1. WhatsApp (`com.whatsapp`, `com.whatsapp.w4b`) and Telegram (`org.telegram.*`, etc.) are
 *    ALWAYS protected even if PackageManager cannot detect them.
 * 2. Folders containing Databases, Backups, or chat DB files are NEVER eligible.
 * 3. Critical/protected system packages and whitelisted folders are NEVER eligible.
 * 4. On Android 11+ (API 30+), where package visibility restricts `getPackageInfo()` without
 *    `QUERY_ALL_PACKAGES`, unverifiable folder ownership FAILS CLOSED (never surfaced as residual).
 */
object ResidualFolderPolicy {

    enum class PackageOwnership {
        INSTALLED,
        DEFINITELY_UNINSTALLED,
        UNVERIFIABLE,
    }

    fun isEligibleResidualFolder(
        packageName: String,
        folderPath: String,
        sdkInt: Int,
        ownership: PackageOwnership,
        containsProtectedChatOrBackupFiles: Boolean,
        whitelistUris: Set<String>,
        ownPackageName: String? = null,
    ): Boolean {
        val pkg = packageName.trim()
        if (!ProtectedPackagePolicy.isValidPackageSyntax(pkg)) return false

        // Rule 1: Hardcoded WhatsApp & Telegram protection regardless of PackageManager visibility
        if (ChatDatabaseSafetyPolicy.isProtectedMessagingPackage(pkg)) return false
        if (ChatDatabaseSafetyPolicy.isProtectedMessagingAppRoot(folderPath, pkg)) return false

        // Rule 2: Hardcoded critical/system/Plong/Shizuku package protection
        if (ProtectedPackagePolicy.isHardcodedProtected(pkg, ownPackageName)) return false

        // Rule 3: Never allow folders with Databases, Backups, or chat DBs inside
        if (containsProtectedChatOrBackupFiles) return false
        if (ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(folderPath, pkg)) return false

        // Rule 4: Respect Whitelist
        if (WhitelistMatcher.isWhitelisted(folderPath, whitelistUris)) return false

        // Rule 5: Fail closed unless ownership is positively verified as DEFINITELY_UNINSTALLED
        // On Android 11+ (API 30+), PackageManager cannot reliably prove an arbitrary package is
        // uninstalled without QUERY_ALL_PACKAGES; ownership must be UNVERIFIABLE -> rejected.
        if (sdkInt >= Build.VERSION_CODES.R && ownership != PackageOwnership.DEFINITELY_UNINSTALLED) {
            return false
        }

        return ownership == PackageOwnership.DEFINITELY_UNINSTALLED
    }
}
