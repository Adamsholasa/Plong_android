package com.plong.feature.settings

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.oem.OemDetector
import com.plong.core.common.oem.OemType
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.core.designsystem.theme.PlongThemeMode
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.privilege.shizuku.ShizukuAvailability
import com.plong.engine.privilege.shizuku.ShizukuController
import com.plong.engine.scanner.quarantine.QuarantineRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class SettingsUiState(
    val isShizukuToggleEnabled: Boolean = false,
    val shizukuAvailability: ShizukuAvailability = ShizukuAvailability.NOT_INSTALLED,
    val activeEngineMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val themeMode: PlongThemeMode = PlongThemeMode.SYSTEM,
    val whitelistCount: Int = 0,
    val quarantineCount: Int = 0,
    val quarantineTotalBytes: Long = 0L,
    val trashRetentionDays: Int = 7,
    val totalBytesFreed: Long = 0L,
    val detectedOem: OemType = OemDetector.detectCurrent(),
    val showShizukuGuideDialog: Boolean = false,
    val shizukuFeedbackMessage: String? = null,
    val errorShakeTrigger: Int = 0,
) {
    val isShizukuEffectiveActive: Boolean
        get() = isShizukuToggleEnabled && shizukuAvailability == ShizukuAvailability.READY
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val shizukuController: ShizukuController,
    private val privilegeEngine: PrivilegeEngine,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val quarantineRepository: QuarantineRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var pendingEnableAfterPermission = false

    init {
        viewModelScope.launch {
            combine(
                combine(
                    preferencesDataSource.preferencesFlow,
                    shizukuController.availability,
                    privilegeEngine.activeModeFlow,
                    cleanupHistoryDao.observeTotalBytesFreed(),
                ) { prefs, shizukuStatus, engineMode, totalFreed ->
                    SettingsCombinedSnapshot(
                        isShizukuEnabled = prefs.isShizukuEnabled,
                        themeMode = PlongThemeMode.fromPreferenceValue(prefs.themeMode),
                        whitelistCount = prefs.whitelistUris.size + prefs.whitelistPackages.size,
                        trashRetentionDays = prefs.trashRetentionDays,
                        shizukuAvailability = shizukuStatus,
                        activeEngineMode = engineMode,
                        totalBytesFreed = totalFreed,
                    )
                },
                quarantineRepository.observeCount(),
                quarantineRepository.observeTotalSizeBytes(),
            ) { snap, qCount, qBytes ->
                Triple(snap, qCount, qBytes)
            }.collect { (snap, qCount, qBytes) ->
                _uiState.update { state ->
                    state.copy(
                        isShizukuToggleEnabled = snap.isShizukuEnabled,
                        themeMode = snap.themeMode,
                        shizukuAvailability = snap.shizukuAvailability,
                        activeEngineMode = snap.activeEngineMode,
                        whitelistCount = snap.whitelistCount,
                        trashRetentionDays = snap.trashRetentionDays,
                        quarantineCount = qCount,
                        quarantineTotalBytes = qBytes,
                        totalBytesFreed = snap.totalBytesFreed,
                    )
                }

                if (pendingEnableAfterPermission && snap.shizukuAvailability == ShizukuAvailability.READY) {
                    pendingEnableAfterPermission = false
                    preferencesDataSource.setShizukuEnabled(true)
                    _uiState.update {
                        it.copy(
                            shizukuFeedbackMessage = "Mode Shizuku aktif! Quick Clean & Pendingin siap pakai jalur otomatis.",
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            var lastEvent = shizukuController.lastPermissionDeniedEvent.value
            shizukuController.lastPermissionDeniedEvent.collect { event ->
                if (event > lastEvent) {
                    lastEvent = event
                    pendingEnableAfterPermission = false
                    preferencesDataSource.setShizukuEnabled(false)
                    _uiState.update {
                        it.copy(
                            shizukuFeedbackMessage = "Izin Binder Shizuku ditolak. Tetap aman pakai Mode Standar ya.",
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }
            }
        }
    }

    fun onToggleShizuku(wantEnable: Boolean) {
        viewModelScope.launch {
            if (!wantEnable) {
                pendingEnableAfterPermission = false
                preferencesDataSource.setShizukuEnabled(false)
                _uiState.update {
                    it.copy(
                        shizukuFeedbackMessage = "Mode Standar aktif kembali.",
                        showShizukuGuideDialog = false,
                    )
                }
                return@launch
            }

            when (shizukuController.refreshAvailability()) {
                ShizukuAvailability.NOT_INSTALLED -> {
                    preferencesDataSource.setShizukuEnabled(false)
                    _uiState.update {
                        it.copy(
                            showShizukuGuideDialog = true,
                            shizukuFeedbackMessage = "Aplikasi Shizuku belum terpasang. Plong tetap aman berjalan di Mode Standar.",
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }

                ShizukuAvailability.NOT_RUNNING -> {
                    preferencesDataSource.setShizukuEnabled(false)
                    _uiState.update {
                        it.copy(
                            showShizukuGuideDialog = true,
                            shizukuFeedbackMessage = "Layanan Shizuku sedang mati. Mulai layanan di aplikasi Shizuku dulu ya.",
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }

                ShizukuAvailability.PERMISSION_REQUIRED -> {
                    pendingEnableAfterPermission = true
                    val requested = shizukuController.requestBinderPermission()
                    if (!requested) {
                        pendingEnableAfterPermission = false
                        _uiState.update {
                            it.copy(
                                showShizukuGuideDialog = true,
                                shizukuFeedbackMessage = "Gagal meminta izin Binder Shizuku. Coba buka aplikasi Shizuku dulu.",
                                errorShakeTrigger = it.errorShakeTrigger + 1,
                            )
                        }
                    }
                }

                ShizukuAvailability.READY -> {
                    preferencesDataSource.setShizukuEnabled(true)
                    _uiState.update {
                        it.copy(
                            showShizukuGuideDialog = false,
                            shizukuFeedbackMessage = "Mode Shizuku aktif! Quick Clean & Pendingin siap otomatis.",
                        )
                    }
                }
            }
        }
    }

    fun refreshShizukuStatus() {
        val status = shizukuController.refreshAvailability()
        _uiState.update {
            it.copy(
                shizukuAvailability = status,
                shizukuFeedbackMessage = "Status Shizuku diperbarui: ${status.badgeLabel}.",
            )
        }
    }

    /**
     * Phase 3B: Silently refreshes Shizuku Binder status on ON_RESUME so external permission
     * revocation immediately reflects in UI without restarting the app.
     */
    fun onResumeRefreshShizuku() {
        val status = shizukuController.refreshAvailability()
        _uiState.update { state ->
            val revokedExternally = state.isShizukuToggleEnabled && status != ShizukuAvailability.READY
            state.copy(
                shizukuAvailability = status,
                shizukuFeedbackMessage = if (revokedExternally) {
                    "Izin atau layanan Shizuku berubah (${status.badgeLabel}). Plong otomatis kembali ke Mode Standar."
                } else {
                    state.shizukuFeedbackMessage
                },
            )
        }
    }

    fun onSelectThemeMode(mode: PlongThemeMode) {
        viewModelScope.launch {
            preferencesDataSource.setThemeMode(mode.preferenceValue)
        }
    }

    fun dismissShizukuDialog() {
        _uiState.update { it.copy(showShizukuGuideDialog = false) }
    }

    fun createLaunchShizukuIntent(): Intent? = shizukuController.createLaunchShizukuIntent()

    private data class SettingsCombinedSnapshot(
        val isShizukuEnabled: Boolean,
        val themeMode: PlongThemeMode,
        val whitelistCount: Int,
        val trashRetentionDays: Int,
        val shizukuAvailability: ShizukuAvailability,
        val activeEngineMode: PrivilegeMode,
        val totalBytesFreed: Long,
    )
}
