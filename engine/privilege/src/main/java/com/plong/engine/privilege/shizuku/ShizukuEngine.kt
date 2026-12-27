package com.plong.engine.privilege.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.engine.privilege.CacheTrimFailureReason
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

    /**
     * Once `UserService` fails to bind or times out in the current app session (for example due to
     * the Android 16 `LoadedApk.makeApplicationInner` NPE inside `ShizukuServiceStarter`), skip
     * directly to [ShizukuShellCommandExecutor] so subsequent taps avoid another 8s wait.
     */
    @Volatile
    private var preferBinderWrapperFallback: Boolean = false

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
            val availability = shizukuController.refreshAvailability()
            if (availability != ShizukuAvailability.READY) {
                Log.w(TAG, "trimAppCaches aborted: availability=$availability")
                return@withContext standardEngine.trimAppCaches(targetBytes).copy(
                    failureReason = CacheTrimFailureReason.SHIZUKU_UNAVAILABLE_OR_DENIED,
                    summaryNote = "Shizuku belum siap atau izin Binder dicabut ($availability).",
                )
            }

            val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            if (preferBinderWrapperFallback) {
                Log.i(TAG, "trimAppCaches using cached ShizukuBinderWrapper path (skipping UserService)")
                return@withContext trimCachesViaBinderWrapper(targetBytes, beforeAvailable)
            }

            val outcome = executeWithUserService { service ->
                service.trimCaches(targetBytes)
            }

            when (outcome) {
                is UserServiceOutcome.Completed -> {
                    if (outcome.exitCode == 0) {
                        val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
                        val realDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
                        Log.i(TAG, "trimAppCaches UserService SUCCESS: delta=$realDelta bytes")
                        CacheTrimResult(
                            engineMode = PrivilegeMode.SHIZUKU,
                            bytesFreed = realDelta,
                            requiresManualAppInfo = false,
                            manualSettingsIntent = null,
                            summaryNote = "Cache sistem dibersihkan otomatis via Shizuku (pm trim-caches).",
                            failureReason = CacheTrimFailureReason.NONE,
                            commandExitCode = 0,
                        )
                    } else {
                        Log.w(TAG, "trimAppCaches UserService command FAILED: exitCode=${outcome.exitCode}")
                        standardEngine.trimAppCaches(targetBytes).copy(
                            failureReason = CacheTrimFailureReason.SHIZUKU_COMMAND_FAILED,
                            commandExitCode = outcome.exitCode,
                            summaryNote = "Perintah pm trim-caches gagal (kode ${outcome.exitCode}).",
                        )
                    }
                }

                is UserServiceOutcome.BindFailed -> {
                    Log.w(TAG, "trimAppCaches BIND_FAILED (${outcome.detail}); falling back to ShizukuBinderWrapper")
                    preferBinderWrapperFallback = true
                    trimCachesViaBinderWrapper(targetBytes, beforeAvailable)
                }

                UserServiceOutcome.BindTimeout -> {
                    Log.w(TAG, "trimAppCaches BIND_TIMEOUT after ${BIND_TIMEOUT_MS}ms; falling back to ShizukuBinderWrapper for this session")
                    preferBinderWrapperFallback = true
                    trimCachesViaBinderWrapper(targetBytes, beforeAvailable)
                }

                is UserServiceOutcome.RemoteError -> {
                    Log.e(TAG, "trimAppCaches REMOTE_ERROR: ${outcome.detail}")
                    standardEngine.trimAppCaches(targetBytes).copy(
                        failureReason = CacheTrimFailureReason.SHIZUKU_COMMAND_FAILED,
                        summaryNote = "Koneksi UserService Shizuku bermasalah: ${outcome.detail}",
                    )
                }
            }
        }

    private suspend fun trimCachesViaBinderWrapper(
        targetBytes: Long,
        beforeAvailable: Long,
    ): CacheTrimResult {
        val shellResult = ShizukuShellCommandExecutor.trimCaches(targetBytes)
        return if (shellResult.exitCode == 0) {
            val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val realDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
            Log.i(TAG, "trimAppCaches BinderWrapper SUCCESS: delta=$realDelta bytes")
            CacheTrimResult(
                engineMode = PrivilegeMode.SHIZUKU,
                bytesFreed = realDelta,
                requiresManualAppInfo = false,
                manualSettingsIntent = null,
                summaryNote = "Cache sistem dibersihkan otomatis via Shizuku (Binder).",
                failureReason = CacheTrimFailureReason.NONE,
                commandExitCode = 0,
            )
        } else {
            standardEngine.trimAppCaches(targetBytes).copy(
                failureReason = CacheTrimFailureReason.SHIZUKU_COMMAND_FAILED,
                commandExitCode = shellResult.exitCode,
                summaryNote = "Perintah trim-caches via Shizuku Binder gagal (kode ${shellResult.exitCode}).",
            )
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

            val exitCode = if (preferBinderWrapperFallback) {
                ShizukuShellCommandExecutor.forceStopFailClosed(context, packageName).exitCode
            } else {
                val outcome = executeWithUserService { service ->
                    service.forceStop(packageName)
                }
                when (outcome) {
                    is UserServiceOutcome.Completed -> outcome.exitCode
                    is UserServiceOutcome.BindFailed, UserServiceOutcome.BindTimeout -> {
                        Log.w(TAG, "forceStop UserService unavailable; falling back to ShizukuBinderWrapper")
                        preferBinderWrapperFallback = true
                        ShizukuShellCommandExecutor.forceStopFailClosed(context, packageName).exitCode
                    }
                    is UserServiceOutcome.RemoteError -> -1
                }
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

    private sealed interface UserServiceOutcome {
        data class Completed(val exitCode: Int) : UserServiceOutcome
        data class BindFailed(val detail: String) : UserServiceOutcome
        data object BindTimeout : UserServiceOutcome
        data class RemoteError(val detail: String) : UserServiceOutcome
    }

    private suspend fun executeWithUserService(
        block: (IPlongShizukuService) -> Int,
    ): UserServiceOutcome {
        val shizukuVersion = runCatching { Shizuku.getVersion() }.getOrDefault(-1)
        val shizukuUid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        Log.i(TAG, "bindUserService starting (pkg=${context.packageName}, shizukuVer=$shizukuVersion, shizukuUid=$shizukuUid)")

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
                Log.i(TAG, "onServiceConnected: component=$name, binderAlive=${binder?.isBinderAlive}")
                val service = binder?.let { IPlongShizukuService.Stub.asInterface(it) }
                if (!deferred.isCompleted) {
                    deferred.complete(service)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.w(TAG, "onServiceDisconnected: component=$name")
                if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }
        }

        val bindError = try {
            Shizuku.bindUserService(args, connection)
            null
        } catch (t: Throwable) {
            Log.e(TAG, "bindUserService threw ${t.javaClass.simpleName}: ${t.message}", t)
            "${t.javaClass.simpleName}: ${t.message}"
        }

        if (bindError != null) return UserServiceOutcome.BindFailed(bindError)

        return try {
            val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
            if (service == null) {
                return UserServiceOutcome.BindTimeout
            }
            try {
                val exitCode = block(service)
                Log.i(TAG, "UserService call completed with exitCode=$exitCode")
                UserServiceOutcome.Completed(exitCode)
            } catch (t: Throwable) {
                Log.e(TAG, "UserService block threw ${t.javaClass.simpleName}: ${t.message}", t)
                UserServiceOutcome.RemoteError("${t.javaClass.simpleName}: ${t.message}")
            }
        } finally {
            runCatching {
                Shizuku.unbindUserService(args, connection, true)
            }.onFailure { t ->
                Log.w(TAG, "unbindUserService failed: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
    }

    private companion object {
        const val TAG = "PlongShizuku"
        const val USER_SERVICE_VERSION = 1
        const val BIND_TIMEOUT_MS = 8_000L
    }
}
