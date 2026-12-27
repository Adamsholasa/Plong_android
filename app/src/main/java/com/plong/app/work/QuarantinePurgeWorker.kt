package com.plong.app.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.plong.engine.scanner.quarantine.QuarantineRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Periodic 24-hour background purge for expired local quarantine items (FR-25).
 * Uses Hilt `@EntryPoint` instead of `hilt-work` to keep APK dependencies minimal.
 */
class QuarantinePurgeWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface QuarantineWorkerEntryPoint {
        fun quarantineRepository(): QuarantineRepository
    }

    override suspend fun doWork(): Result {
        return try {
            val entryPoint = EntryPointAccessors.fromApplication(
                applicationContext,
                QuarantineWorkerEntryPoint::class.java,
            )
            val result = entryPoint.quarantineRepository().purgeExpired()
            Log.i(
                TAG,
                "Expired quarantine purge done: purged=${result.purgedCount}, freed=${result.freedBytes}, skippedSafety=${result.skippedSafetyCount}, failed=${result.failedCount}",
            )
            Result.success()
        } catch (t: Throwable) {
            Log.w(TAG, "Quarantine purge failed: ${t.javaClass.simpleName}: ${t.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "PlongQuarantine"
        private const val UNIQUE_WORK_NAME = "plong_quarantine_daily_purge"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<QuarantinePurgeWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
