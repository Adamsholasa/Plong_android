package com.plong.engine.privilege.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.engine.privilege.CacheTrimResult
import com.plong.engine.privilege.DeletionResult
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.ForceStopResult
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.privilege.StandardEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional Shizuku-backed [PrivilegeEngine] for power users (US-05, FR-05, FR-15).
 *
 * Executes `pm trim-caches` and `am force-stop` via an isolated Shizuku UserService.
 * Automatically falls back to [StandardEngine] without crashing whenever Shizuku is
 * uninstalled, stopped, denied, or dies mid-call.
 */
@Singleton
class ShizukuEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val shizukuController: ShizukuController,
    private val standardEngine: StandardEngine,
    private val storageStatsHelper: StorageStatsHelper,
    private val protectedPackageRegistry: ProtectedPackageRegistry,
) : PrivilegeEngine {

    override val mode: PrivilegeMode = PrivilegeMode.SHIZUKU

    override val activeModeFlow: Flow<PrivilegeMode> = shizukuController.availability.map { status ->
        if (status == ShizukuAvailability.READY) PrivilegeMode.SHIZUKU else PrivilegeMode.STANDARD
    }

    override suspend fun isAvailable(): Boolean =
        shizukuController.refreshAvailability() == ShizukuAvailability.READY

    override fun refreshAvailability() {
        shizukuController.refreshAvailability()
    }

    override suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult =
        standardEngine.deleteTargets(targets)

    override suspend fun trimAppCaches(targetBytes: Long): CacheTrimResult =
        withContext(ioDispatcher) {
            if (!isAvailable()) {
                return@withContext standardEngine.trimAppCaches(targetBytes)
            }

            val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val exitCode = executeWithUserService { service ->
                service.trimCaches(targetBytes)
            }

            if (exitCode == 0) {
                val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
                val realDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
                CacheTrimResult(
                    engineMode = PrivilegeMode.SHIZUKU,
                    bytesFreed = realDelta,
                    requiresManualAppInfo = false,
                    manualSettingsIntent = null,
                    summaryNote = "Cache sistem dibersihkan otomatis via Shizuku (pm trim-caches).",
                )
            } else {
                // Safe automatic fallback when Shizuku service disconnects or fails.
                standardEngine.trimAppCaches(targetBytes)
            }
        }

    override suspend fun forceStopPackage(packageName: String): ForceStopResult =
        withContext(ioDispatcher) {
            val protection = protectedPackageRegistry.evaluate(packageName)
            if (protection.isProtected || !ShizukuCommandValidator.isSafeToForceStop(packageName)) {
                return@withContext ForceStopResult(
                    packageName = packageName,
                    engineMode = PrivilegeMode.SHIZUKU,
                    executedAutomatically = false,
                    fallbackAppInfoIntent = null,
                    blockedByProtection = true,
                    blockedReason = protection.reason ?: "Paket sistem/kritis dilindungi dari Force Stop.",
                )
            }

            if (!isAvailable()) {
                return@withContext standardEngine.forceStopPackage(packageName)
            }

            val exitCode = executeWithUserService { service ->
                service.forceStop(packageName)
            }

            if (exitCode == 0) {
                ForceStopResult(
                    packageName = packageName,
                    engineMode = PrivilegeMode.SHIZUKU,
                    executedAutomatically = true,
                    fallbackAppInfoIntent = null,
                )
            } else if (exitCode == -10 || exitCode == -11) {
                ForceStopResult(
                    packageName = packageName,
                    engineMode = PrivilegeMode.SHIZUKU,
                    executedAutomatically = false,
                    fallbackAppInfoIntent = null,
                    blockedByProtection = true,
                    blockedReason = "Ditolak oleh validasi keamanan UserService Shizuku.",
                )
            } else {
                standardEngine.forceStopPackage(packageName)
            }
        }

    override fun createAppInfoIntent(packageName: String): Intent =
        standardEngine.createAppInfoIntent(packageName)

    override fun createSafTreeIntent(initialRelativePath: String?): Intent =
        standardEngine.createSafTreeIntent(initialRelativePath)

    private suspend fun executeWithUserService(
        block: (IPlongShizukuService) -> Int,
    ): Int {
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PlongShizukuUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("shizuku_service")
            .debuggable(false)
            .version(USER_SERVICE_VERSION)

        val deferred = CompletableDeferred<IPlongShizukuService?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val service = binder?.let { IPlongShizukuService.Stub.asInterface(it) }
                if (!deferred.isCompleted) {
                    deferred.complete(service)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }
        }

        val bound = runCatching {
            Shizuku.bindUserService(args, connection)
            true
        }.getOrDefault(false)

        if (!bound) return -1

        return try {
            val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() } ?: return -1
            runCatching { block(service) }.getOrDefault(-1)
        } finally {
            runCatching {
                Shizuku.unbindUserService(args, connection, true)
            }
        }
    }

    private companion object {
        const val USER_SERVICE_VERSION = 1
        const val BIND_TIMEOUT_MS = 4_000L
    }
}
