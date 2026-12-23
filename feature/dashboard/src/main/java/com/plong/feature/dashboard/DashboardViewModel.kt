package com.plong.feature.dashboard

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.storage.StorageInfo
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.scanner.model.QuickCleanItem
import com.plong.engine.scanner.quick.QuickCleanScanner
import com.plong.engine.thermal.BatteryThermalMonitor
import com.plong.engine.thermal.ThermalLevel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class QuickCleanPhase {
    IDLE,
    SCANNING,
    READY_TO_CLEAN,
    CLEANING,
    COMPLETED,
    EMPTY,
    ERROR,
}

@Immutable
data class DashboardUiState(
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val storageInfo: StorageInfo = StorageInfo.EMPTY,
    val temperatureC: Float? = null,
    val batteryPercent: Int = 0,
    val thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
    val engineMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val scanPhase: QuickCleanPhase = QuickCleanPhase.IDLE,
    val foundItems: List<QuickCleanItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val lastFreedBytes: Long = 0L,
    val lastDeletedCount: Int = 0,
    val manualAppInfoHint: Boolean = false,
    val pendingConfirmationUris: List<Uri> = emptyList(),
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
) {
    val totalFoundBytes: Long
        get() = foundItems.sumOf { it.sizeBytes }

    val selectedBytes: Long
        get() = foundItems.filter { it.id in selectedIds }.sumOf { it.sizeBytes }
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val storageStatsHelper: StorageStatsHelper,
    private val quickCleanScanner: QuickCleanScanner,
    private val privilegeEngine: PrivilegeEngine,
    private val batteryThermalMonitor: BatteryThermalMonitor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DashboardUiState(engineMode = privilegeEngine.mode),
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var activeScanJob: Job? = null

    init {
        refreshStorageSnapshot(initial = true)
        observeThermal()
        observeEngineMode()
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
                .catch { /* Ignore transient broadcast glitches */ }
                .collect { snapshot ->
                    _uiState.update { state ->
                        state.copy(
                            temperatureC = snapshot.temperatureC,
                            batteryPercent = snapshot.batteryPercent,
                            thermalLevel = snapshot.level,
                        )
                    }
                }
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            val storage = withContext(ioDispatcher) {
                storageStatsHelper.getInternalStorageInfo()
            }
            _uiState.update { it.copy(storageInfo = storage, isRefreshing = false) }
            startQuickScan()
        }
    }

    fun startQuickScan() {
        activeScanJob?.cancel()
        activeScanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    scanPhase = QuickCleanPhase.SCANNING,
                    errorMessage = null,
                    manualAppInfoHint = false,
                    pendingConfirmationUris = emptyList(),
                )
            }
            try {
                val storage = withContext(ioDispatcher) {
                    storageStatsHelper.getInternalStorageInfo()
                }
                val result = quickCleanScanner.scan()
                val nextPhase = if (result.items.isEmpty()) {
                    QuickCleanPhase.EMPTY
                } else {
                    QuickCleanPhase.READY_TO_CLEAN
                }
                _uiState.update {
                    it.copy(
                        isInitialLoading = false,
                        storageInfo = storage,
                        scanPhase = nextPhase,
                        foundItems = result.items,
                        selectedIds = result.items.map { item -> item.id }.toSet(),
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.IDLE,
                    )
                }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.ERROR,
                        errorMessage = "Waduh, pemindaian ketahan izin atau sistem. Coba lagi sebentar ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun cancelScan() {
        activeScanJob?.cancel()
        activeScanJob = null
        _uiState.update { it.copy(scanPhase = QuickCleanPhase.IDLE) }
    }

    fun toggleItemSelection(itemId: String) {
        _uiState.update { state ->
            val updated = if (itemId in state.selectedIds) {
                state.selectedIds - itemId
            } else {
                state.selectedIds + itemId
            }
            state.copy(selectedIds = updated)
        }
    }

    fun confirmQuickClean() {
        val selectedItems = _uiState.value.foundItems.filter { it.id in _uiState.value.selectedIds }
        if (selectedItems.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(scanPhase = QuickCleanPhase.CLEANING, errorMessage = null) }
            try {
                val result = quickCleanScanner.clean(selectedItems)
                val updatedStorage = withContext(ioDispatcher) {
                    storageStatsHelper.getInternalStorageInfo()
                }
                val remaining = _uiState.value.foundItems.filterNot { it.id in _uiState.value.selectedIds }
                _uiState.update {
                    it.copy(
                        storageInfo = updatedStorage,
                        scanPhase = QuickCleanPhase.COMPLETED,
                        foundItems = remaining,
                        selectedIds = remaining.map { item -> item.id }.toSet(),
                        lastFreedBytes = result.finalBytesFreed,
                        lastDeletedCount = result.deletedItemsCount,
                        manualAppInfoHint = result.manualAppInfoHint,
                        pendingConfirmationUris = result.requiresUserConfirmationUris,
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.ERROR,
                        errorMessage = "Gagal membersihkan beberapa file. Coba cek izin penyimpanan dulu ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun onMediaPermissionDenied() {
        _uiState.update {
            it.copy(
                scanPhase = QuickCleanPhase.ERROR,
                errorMessage = "Izin media belum dibuka nih. Aktifkan biar Plong bisa deteksi APK bekas & thumbnail.",
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    fun onSystemDeleteConfirmed(success: Boolean) {
        _uiState.update { it.copy(pendingConfirmationUris = emptyList()) }
        if (success) {
            refreshStorageSnapshot(initial = false)
            startQuickScan()
        }
    }

    fun createStorageSettingsIntent() = privilegeEngine.createAppInfoIntent("com.plong.app")

    private fun refreshStorageSnapshot(initial: Boolean) {
        viewModelScope.launch {
            val storage = withContext(ioDispatcher) {
                storageStatsHelper.getInternalStorageInfo()
            }
            _uiState.update {
                it.copy(
                    isInitialLoading = if (initial) false else it.isInitialLoading,
                    storageInfo = storage,
                )
            }
        }
    }

    override fun onCleared() {
        activeScanJob?.cancel()
        super.onCleared()
    }
}
