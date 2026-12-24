package com.plong.feature.cooler

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.oem.OemDetector
import com.plong.core.common.oem.OemType
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.thermal.ActiveAppUsage
import com.plong.engine.thermal.BatteryThermalMonitor
import com.plong.engine.thermal.ThermalLevel
import com.plong.engine.thermal.UsageStatsTracker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class CoolerUiState(
    val temperatureC: Float? = null,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val thermalLevel: ThermalLevel = ThermalLevel.UNAVAILABLE,
    val trendTemperatures: List<Float> = emptyList(),
    val hasUsagePermission: Boolean = false,
    val isLoadingApps: Boolean = true,
    val isRefreshing: Boolean = false,
    val isBatchStopping: Boolean = false,
    val activeApps: List<ActiveAppUsage> = emptyList(),
    val detectedOem: OemType = OemDetector.detectCurrent(),
    val engineMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val statusMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingAppInfoIntent: Intent? = null,
)

@HiltViewModel
class CoolerViewModel @Inject constructor(
    private val batteryThermalMonitor: BatteryThermalMonitor,
    private val usageStatsTracker: UsageStatsTracker,
    private val privilegeEngine: PrivilegeEngine,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val protectedPackageRegistry: ProtectedPackageRegistry,
    private val preferencesDataSource: PlongPreferencesDataSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CoolerUiState(
            hasUsagePermission = usageStatsTracker.hasUsageStatsPermission(),
            engineMode = privilegeEngine.mode,
        ),
    )
    val uiState: StateFlow<CoolerUiState> = _uiState.asStateFlow()

    private var lastRecordedAtMs: Long = 0L

    init {
        observeThermal()
        observeThermalHistory()
        observeEngineMode()
        refreshActiveApps()
    }

    /**
     * Phase 2E + 3B: Refresh both Usage Access permission and Shizuku availability when returning to foreground.
     */
    fun onResumeRefresh() {
        privilegeEngine.refreshAvailability()
        refreshActiveApps()
    }

    private fun observeEngineMode() {
        viewModelScope.launch {
            privilegeEngine.activeModeFlow.collect { mode ->
                _uiState.update { it.copy(engineMode = mode) }
            }
        }
    }

    private fun observeThermal() {
        viewModelScope.launch {
            batteryThermalMonitor.observeThermalState()
                .catch { /* Ignore transient broadcast error */ }
                .collect { snapshot ->
                    val validTemp = snapshot.temperatureC?.takeIf {
                        com.plong.engine.thermal.ThermalLevelMapper.isValidTemperature(it)
                    }
                    _uiState.update { state ->
                        val updatedTrend = if (validTemp != null) {
                            (state.trendTemperatures + validTemp).takeLast(24)
                        } else {
                            state.trendTemperatures
                        }
                        state.copy(
                            temperatureC = validTemp,
                            batteryPercent = snapshot.batteryPercent,
                            isCharging = snapshot.isCharging,
                            thermalLevel = snapshot.level,
                            trendTemperatures = updatedTrend,
                        )
                    }
                    val now = snapshot.recordedAtEpochMs
                    if (validTemp != null && now - lastRecordedAtMs >= SAMPLE_RECORD_MIN_INTERVAL_MS) {
                        lastRecordedAtMs = now
                        com.plong.core.common.coroutines.runCatchingCancellable {
                            batteryThermalMonitor.recordSample(snapshot)
                        }
                    }
                }
        }
    }

    private fun observeThermalHistory() {
        viewModelScope.launch {
            batteryThermalMonitor.observeRolling24hSamples()
                .catch { /* Ignore */ }
                .collect { samples ->
                    val validSamples = samples
                        .map { it.temperatureC }
                        .filter { com.plong.engine.thermal.ThermalLevelMapper.isValidTemperature(it) }
                        .takeLast(24)
                    if (validSamples.isNotEmpty()) {
                        _uiState.update { state ->
                            state.copy(
                                trendTemperatures = validSamples,
                            )
                        }
                    }
                }
        }
    }

    fun refreshActiveApps(
        fromPermissionReturn: Boolean = false,
        isRefresh: Boolean = false,
    ) {
        viewModelScope.launch {
            val granted = usageStatsTracker.hasUsageStatsPermission()
            if (!granted) {
                _uiState.update { state ->
                    state.copy(
                        hasUsagePermission = false,
                        isLoadingApps = false,
                        isRefreshing = false,
                        activeApps = emptyList(),
                        errorShakeTrigger = if (fromPermissionReturn) {
                            state.errorShakeTrigger + 1
                        } else {
                            state.errorShakeTrigger
                        },
                        statusMessage = if (fromPermissionReturn) {
                            "Izin Akses Penggunaan belum aktif. Aktifkan untuk melihat aplikasi boros."
                        } else {
                            state.statusMessage
                        },
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    hasUsagePermission = true,
                    isLoadingApps = !isRefresh,
                    isRefreshing = isRefresh,
                )
            }
            val apps = usageStatsTracker.getRecentActiveApps()
            _uiState.update {
                it.copy(
                    hasUsagePermission = true,
                    isLoadingApps = false,
                    isRefreshing = false,
                    activeApps = apps,
                )
            }
        }
    }

    fun createUsageAccessIntent(): Intent = usageStatsTracker.createUsageAccessSettingsIntent()

    fun forceStopApp(app: ActiveAppUsage) {
        viewModelScope.launch {
            privilegeEngine.refreshAvailability()
            val protection = protectedPackageRegistry.evaluate(app.packageName)
            if (protection.isProtected) {
                _uiState.update {
                    it.copy(
                        statusMessage = "${app.appName} dilindungi sistem dan tidak boleh di-force-stop.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
                return@launch
            }

            val latestWhitelist = com.plong.core.common.coroutines.runCatchingCancellable {
                preferencesDataSource.preferencesFlow.first().whitelistPackages
            }.getOrDefault(emptySet())
            if (app.packageName in latestWhitelist) {
                _uiState.update {
                    it.copy(
                        statusMessage = "${app.appName} ada di Whitelist kamu, dilewati ya.",
                    )
                }
                return@launch
            }

            val result = privilegeEngine.forceStopPackage(app.packageName)
            val resolvedStatus = com.plong.core.database.model.ForceStopHistoryStatusMapper.resolveStatus(
                executedAutomatically = result.executedAutomatically,
                hasFallbackAppInfoIntent = result.fallbackAppInfoIntent != null,
                blockedByProtection = result.blockedByProtection,
            )

            val now = System.currentTimeMillis()
            val historyNote = when (resolvedStatus) {
                CleanupStatus.STOP_CONFIRMED ->
                    "${app.appName} dihentikan otomatis via Shizuku"
                CleanupStatus.ACTION_OPENED ->
                    "Membuka Info Aplikasi ${app.appName} (pengguna menekan Paksa Berhenti secara manual)"
                CleanupStatus.STOP_FAILED ->
                    result.blockedReason ?: "Gagal menghentikan ${app.appName}"
                else ->
                    "Status penghentian ${app.appName} tidak dapat dipastikan"
            }

            cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    category = CleanupCategory.THERMAL_STOP,
                    engineUsed = if (result.engineMode == PrivilegeMode.SHIZUKU) {
                        EngineType.SHIZUKU
                    } else {
                        EngineType.STANDARD
                    },
                    itemsAffected = if (resolvedStatus == CleanupStatus.STOP_CONFIRMED) 1 else 0,
                    bytesFreed = 0L,
                    status = resolvedStatus,
                    note = historyNote,
                    createdAt = now,
                    updatedAt = now,
                ),
            )

            if (result.blockedByProtection) {
                _uiState.update {
                    it.copy(
                        statusMessage = result.blockedReason
                            ?: "${app.appName} dilindungi sistem dan tidak dihentikan.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    pendingAppInfoIntent = result.fallbackAppInfoIntent,
                    statusMessage = when (resolvedStatus) {
                        CleanupStatus.STOP_CONFIRMED ->
                            "${app.appName} berhasil dihentikan otomatis."
                        CleanupStatus.ACTION_OPENED ->
                            "Membuka Info Aplikasi ${app.appName} — ketuk 'Paksa Berhenti' untuk mendinginkan."
                        CleanupStatus.STOP_FAILED ->
                            "Gagal menghentikan ${app.appName}."
                        else ->
                            "Status penghentian ${app.appName} belum dapat dipastikan."
                    },
                )
            }
        }
    }

    /**
     * AUDIT P2: Batch force-stop exclusively in Shizuku mode, obeying [ProtectedPackageRegistry]
     * and latest user whitelist for every single package.
     */
    fun forceStopAllViaShizuku() {
        val currentState = _uiState.value
        if (currentState.isBatchStopping || currentState.activeApps.isEmpty()) return

        viewModelScope.launch {
            privilegeEngine.refreshAvailability()
            if (_uiState.value.engineMode != PrivilegeMode.SHIZUKU) {
                _uiState.update {
                    it.copy(
                        statusMessage = "Hentikan Semua hanya tersedia saat Mode Shizuku aktif.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isBatchStopping = true, statusMessage = "Menghentikan aplikasi latar belakang via Shizuku...") }
            try {
                val latestWhitelist = com.plong.core.common.coroutines.runCatchingCancellable {
                    preferencesDataSource.preferencesFlow.first().whitelistPackages
                }.getOrElse {
                    _uiState.update {
                        it.copy(
                            isBatchStopping = false,
                            statusMessage = "Gagal membaca Whitelist terbaru. Operasi dibatalkan demi keamanan.",
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                    return@launch
                }

                var confirmedCount = 0
                var skippedCount = 0
                var failedCount = 0

                for (app in currentState.activeApps) {
                    if (protectedPackageRegistry.isProtected(app.packageName) || app.packageName in latestWhitelist) {
                        skippedCount++
                        continue
                    }

                    val result = privilegeEngine.forceStopPackage(app.packageName)
                    when {
                        result.executedAutomatically -> confirmedCount++
                        result.blockedByProtection -> skippedCount++
                        else -> failedCount++
                    }
                }

                val batchStatus = when {
                    confirmedCount > 0 && failedCount == 0 && skippedCount == 0 -> CleanupStatus.STOP_CONFIRMED
                    confirmedCount > 0 -> CleanupStatus.PARTIAL
                    failedCount > 0 -> CleanupStatus.STOP_FAILED
                    skippedCount > 0 -> CleanupStatus.PARTIAL
                    else -> CleanupStatus.STOP_UNKNOWN
                }

                val now = System.currentTimeMillis()
                cleanupHistoryDao.insert(
                    CleanupHistoryEntity(
                        category = CleanupCategory.THERMAL_STOP,
                        engineUsed = EngineType.SHIZUKU,
                        itemsAffected = confirmedCount,
                        bytesFreed = 0L,
                        status = batchStatus,
                        note = "Hentikan Semua (Shizuku): $confirmedCount dihentikan, $skippedCount dilindungi/Whitelist, $failedCount gagal",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )

                _uiState.update {
                    it.copy(
                        isBatchStopping = false,
                        statusMessage = "Selesai: $confirmedCount app dihentikan otomatis" +
                            (if (skippedCount > 0) ", $skippedCount dilindungi/Whitelist" else "") +
                            (if (failedCount > 0) ", $failedCount gagal." else "."),
                    )
                }
                refreshActiveApps(isRefresh = true)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(isBatchStopping = false) }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isBatchStopping = false,
                        statusMessage = "Gagal menjalankan Hentikan Semua via Shizuku.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun onAppInfoLaunchFailed() {
        _uiState.update {
            it.copy(
                pendingAppInfoIntent = null,
                statusMessage = "Gagal membuka halaman Info Aplikasi di perangkat ini.",
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    fun consumePendingAppInfoIntent() {
        _uiState.update { it.copy(pendingAppInfoIntent = null) }
    }

    private companion object {
        const val SAMPLE_RECORD_MIN_INTERVAL_MS = 60_000L
    }
}
