package com.plong.core.common.safety

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralized fail-closed registry deciding whether a package must be protected from
 * force-stop or destructive operations.
 *
 * Dynamically resolves active Home Launcher (`Intent.CATEGORY_HOME`), active & enabled
 * IMEs (`Settings.Secure.DEFAULT_INPUT_METHOD` + `InputMethodManager`), Plong's own package,
 * Shizuku, persistent/non-launchable system services, and [ProtectedPackagePolicy].
 */
@Singleton
class ProtectedPackageRegistry @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    data class ProtectionDecision(
        val isProtected: Boolean,
        val reason: String? = null,
    )

    fun evaluate(packageName: String?): ProtectionDecision {
        val normalized = packageName?.trim().orEmpty()
        if (!ProtectedPackagePolicy.isValidPackageSyntax(normalized)) {
            return ProtectionDecision(true, "Nama paket tidak valid atau kosong")
        }

        if (ProtectedPackagePolicy.isHardcodedProtected(normalized, context.packageName)) {
            return ProtectionDecision(true, "Paket sistem atau komponen kritis dilindungi")
        }

        val dynamicProtected = collectDynamicProtectedPackages()
        if (normalized.lowercase() in dynamicProtected) {
            return ProtectionDecision(true, "Launcher atau keyboard aktif dilindungi")
        }

        // Fail-closed: verify ApplicationInfo exists and is a regular user-facing app.
        val appInfo = getApplicationInfoOrNull(normalized)
            ?: return ProtectionDecision(true, "Paket tidak dapat diverifikasi oleh PackageManager")

        val isPersistent = (appInfo.flags and ApplicationInfo.FLAG_PERSISTENT) != 0
        if (isPersistent) {
            return ProtectionDecision(true, "Proses sistem persisten dilindungi")
        }

        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (isSystem || isUpdatedSystem) {
            // Even updated system apps are rejected unless they are explicitly a user-launchable app
            // and NOT already caught by our critical denylist/launcher/IME checks.
            val launchIntent = runCatching {
                context.packageManager.getLaunchIntentForPackage(normalized)
            }.getOrNull()
            if (launchIntent == null) {
                return ProtectionDecision(true, "Layanan sistem latar belakang dilindungi")
            }
        }

        return ProtectionDecision(false, null)
    }

    fun isProtected(packageName: String?): Boolean = evaluate(packageName).isProtected

    /**
     * Dynamically discovers active/installed Home launchers and active/enabled IME keyboards.
     */
    fun collectDynamicProtectedPackages(): Set<String> {
        val protectedSet = mutableSetOf<String>()
        protectedSet += context.packageName.lowercase()
        protectedSet += ProtectedPackagePolicy.SHIZUKU_PACKAGE

        // 1. Active default & installed Home Launchers via Intent.CATEGORY_HOME
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        runCatching {
            val defaultHome = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            defaultHome?.activityInfo?.packageName?.lowercase()?.let(protectedSet::add)
        }
        runCatching {
            val allHomes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(homeIntent, 0)
            }
            allHomes.mapNotNull { it.activityInfo?.packageName?.lowercase() }
                .forEach(protectedSet::add)
        }

        // 2. Active default IME via Settings.Secure.DEFAULT_INPUT_METHOD
        runCatching {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD,
            )
            ProtectedPackagePolicy.extractPackageFromComponentString(defaultIme)
                ?.lowercase()
                ?.let(protectedSet::add)
        }

        // 3. Enabled IMEs via InputMethodManager
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList
                ?.mapNotNull { it.packageName?.lowercase() }
                ?.forEach(protectedSet::add)
        }

        return protectedSet
    }

    private fun getApplicationInfoOrNull(packageName: String): ApplicationInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()
    }
}
