package com.plong.engine.privilege

import android.content.Intent
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.shizuku.ShizukuAvailability
import com.plong.engine.privilege.shizuku.ShizukuController
import com.plong.engine.privilege.shizuku.ShizukuEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Strategy router bound as the app-wide [PrivilegeEngine].
 *
 * Automatically uses [ShizukuEngine] ONLY when the user enabled the Shizuku toggle in DataStore
 * AND Shizuku is actively running with Binder permission granted; otherwise safely delegates to
 * [StandardEngine] with zero crashes (FR-05, Principle #4).
 */
@Singleton
class DelegatingPrivilegeEngine @Inject constructor(
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val shizukuController: ShizukuController,
    private val standardEngine: StandardEngine,
    private val shizukuEngine: ShizukuEngine,
) : PrivilegeEngine {

    @Volatile
    private var latestMode: PrivilegeMode = PrivilegeMode.STANDARD

    override val mode: PrivilegeMode
        get() = latestMode

    override val activeModeFlow: Flow<PrivilegeMode> = combine(
        preferencesDataSource.preferencesFlow,
        shizukuController.availability,
    ) { prefs, shizukuStatus ->
        val resolved = resolveMode(
            isShizukuToggleEnabled = prefs.isShizukuEnabled,
            shizukuAvailability = shizukuStatus,
        )
        latestMode = resolved
        resolved
    }.distinctUntilChanged()

    override suspend fun isAvailable(): Boolean = true

    override fun refreshAvailability() {
        shizukuController.refreshAvailability()
    }

    override suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult =
        resolveActiveEngine().deleteTargets(targets)

    override suspend fun trimAppCaches(targetBytes: Long): CacheTrimResult =
        resolveActiveEngine().trimAppCaches(targetBytes)

    override suspend fun forceStopPackage(packageName: String): ForceStopResult =
        resolveActiveEngine().forceStopPackage(packageName)

    override fun createAppInfoIntent(packageName: String): Intent =
        standardEngine.createAppInfoIntent(packageName)

    override fun createSafTreeIntent(initialRelativePath: String?): Intent =
        standardEngine.createSafTreeIntent(initialRelativePath)

    private suspend fun resolveActiveEngine(): PrivilegeEngine {
        val shizukuEnabled = com.plong.core.common.coroutines.runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().isShizukuEnabled
        }.getOrDefault(false)

        val shizukuStatus = shizukuController.refreshAvailability()
        val resolvedMode = resolveMode(shizukuEnabled, shizukuStatus)
        latestMode = resolvedMode

        return if (resolvedMode == PrivilegeMode.SHIZUKU) {
            shizukuEngine
        } else {
            standardEngine
        }
    }

    companion object {
        fun resolveMode(
            isShizukuToggleEnabled: Boolean,
            shizukuAvailability: ShizukuAvailability,
        ): PrivilegeMode = if (
            isShizukuToggleEnabled && shizukuAvailability == ShizukuAvailability.READY
        ) {
            PrivilegeMode.SHIZUKU
        } else {
            PrivilegeMode.STANDARD
        }
    }
}
