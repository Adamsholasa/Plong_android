package com.plong.engine.thermal

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.datastore.PlongPreferencesDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveAppUsage(
    val packageName: String,
    val appName: String,
    val foregroundTimeMs: Long,
    val lastTimeUsedEpochMs: Long,
)

/**
 * Queries recently active apps using [UsageStatsManager] on [Dispatchers.IO] when Usage Access
 * special permission is granted, excluding Plong itself, critical system packages, and user whitelist (FR-14).
 */
@Singleton
class UsageStatsTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
) {

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun createUsageAccessSettingsIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun getRecentActiveApps(
        windowMillis: Long = DEFAULT_WINDOW_MS,
    ): List<ActiveAppUsage> = withContext(ioDispatcher) {
        if (!hasUsageStatsPermission()) return@withContext emptyList()

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@withContext emptyList()

        val whitelistPackages = preferencesDataSource.preferencesFlow.first().whitelistPackages
        val now = System.currentTimeMillis()
        val start = now - windowMillis

        val rawStats = runCatching {
            usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now)
        }.getOrDefault(emptyList())

        val pm = context.packageManager

        rawStats
            .asSequence()
            .filter { it.lastTimeUsed >= start }
            .filter { it.packageName != context.packageName }
            .filter { it.packageName !in whitelistPackages }
            .groupBy { it.packageName }
            .mapNotNull { (packageName, entries) ->
                val appInfo = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
                    ?: return@mapNotNull null

                // Skip core non-updated system components to avoid unsafe suggestions.
                val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystemApp = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (isSystemApp && !isUpdatedSystemApp) return@mapNotNull null

                val totalForeground = entries.sumOf { it.totalTimeInForeground }
                val latestUsed = entries.maxOf { it.lastTimeUsed }
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(packageName)

                ActiveAppUsage(
                    packageName = packageName,
                    appName = label,
                    foregroundTimeMs = totalForeground,
                    lastTimeUsedEpochMs = latestUsed,
                )
            }
            .sortedWith(
                compareByDescending<ActiveAppUsage> { it.foregroundTimeMs }
                    .thenByDescending { it.lastTimeUsedEpochMs },
            )
            .take(MAX_REPORTED_APPS)
            .toList()
    }

    private companion object {
        const val DEFAULT_WINDOW_MS = 60L * 60L * 1000L // Last 60 minutes
        const val MAX_REPORTED_APPS = 20
    }
}
