package com.plong.feature.dashboard

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.permission.MediaAccessLevel
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.permission.MediaPermissionSnapshot
import com.plong.core.common.safety.DeleteOperationState
import com.plong.core.common.safety.DeleteOperationStateResolver
import com.plong.core.common.storage.StorageInfo
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.scanner.model.QuickCleanItem
import com.plong.engine.scanner.quick.QuickCleanScanner
import com.plong.engine.thermal.BatteryThermalMonitor
import com.plong.engine.thermal.ThermalLevel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
    AWAITING_CONFIRMATION,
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
    val thermalLevel: ThermalLevel = ThermalLevel.UNAVAILABLE,
    val engineMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val mediaPermission: MediaPermissionSnapshot = MediaPermissionSnapshot.UNKNOWN_DENIED,
    val scanPhase: QuickCleanPhase = QuickCleanPhase.IDLE,
    val deleteOperationState: DeleteOperationState = DeleteOperationState.IDLE,
    val foundItems: List<QuickCleanItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val lastEstimatedTargetBytes: Long = 0L,
    val lastReportedBytesDeleted: Long = 0L,
    val lastMeasuredStorageDeltaBytes: Long = 0L,
    val lastCacheTrimDeltaBytes: Long = 0L,
    val lastDeletedCount: Int = 0,
    val lastSkippedCount: Int = 0,
    val lastFailedCount: Int = 0,
    val failedItemNames: List<String> = emptyList(),
    val resultDetailMessage: String? = null,
    val manualAppInfoHint: Boolean = false,
    val pendingConfirmationUris: List<Uri> = emptyList(),
    val pendingConfirmationRequestId: Long = 0L,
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
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val storageStatsHelper: StorageStatsHelper,
    private val quickCleanScanner: QuickCleanScanner,
    private val privilegeEngine: PrivilegeEngine,
    private val batteryThermalMonitor: BatteryThermalMonitor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            engineMode = privilegeEngine.mode,
            mediaPermission = MediaPermissionPolicy.inspectCurrent(context),
        ),
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var activeScanJob: Job? = null

    init {
        refreshStorageSnapshot(initial = true)
        observeThermal()
        observeEngineMode()
    }

    /**
     * Phase 2E + 3B: Refresh both MediaStore permission state and Shizuku Binder availability
     * whenever the user returns to the app foreground.
     */
    fun onResumeRefresh() {
        refreshMediaPermissionState()
        privilegeEngine.refreshAvailability()
    }

    fun refreshMediaPermissionState() {
        val latest = MediaPermissionPolicy.inspectCurrent(context)
        _uiState.update { state ->
            val revokedDuringReady = latest.isDenied &&
                (state.scanPhase == QuickCleanPhase.READY_TO_CLEAN || state.scanPhase == QuickCleanPhase.EMPTY)
            state.copy(
                mediaPermission = latest,
                scanPhase = if (revokedDuringReady) QuickCleanPhase.IDLE else state.scanPhase,
            )
        }
    }

    fun onMediaPermissionResult(grants: Map<String, Boolean>) {
        val snapshot = MediaPermissionPolicy.inspectCurrent(context)
        _uiState.update { it.copy(mediaPermission = snapshot) }
        when (snapshot.level) {
            MediaAccessLevel.FULL, MediaAccessLevel.PARTIAL -> startQuickScan()
            MediaAccessLevel.DENIED -> {
                if (grants.values.any { it }) {
                    startQuickScan()
                } else {
                    onMediaPermissionDenied()
                }
            }
        }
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
                    deleteOperationState = DeleteOperationState.IDLE,
                    errorMessage = null,
                    resultDetailMessage = null,
                    failedItemNames = emptyList(),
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
        _uiState.update {
            it.copy(
                scanPhase = QuickCleanPhase.IDLE,
                deleteOperationState = DeleteOperationState.IDLE,
            )
        }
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
            _uiState.update {
                it.copy(
                    scanPhase = QuickCleanPhase.CLEANING,
                    deleteOperationState = DeleteOperationState.PROCESSING,
                    errorMessage = null,
                    resultDetailMessage = null,
                    failedItemNames = emptyList(),
                    pendingConfirmationUris = emptyList(),
                )
            }
            try {
                val result = quickCleanScanner.clean(selectedItems)
                val updatedStorage = withContext(ioDispatcher) {
                    storageStatsHelper.getInternalStorageInfo()
                }
                val opState = DeleteOperationStateResolver.resolveAfterEngineExecution(
                    deletedCount = result.deletedItemsCount,
                    skippedCount = result.skippedItemsCount,
                    failedCount = result.failedItemsCount,
                    pendingConfirmationCount = result.requiresUserConfirmationUris.size,
                )

                val nextPhase = when (opState) {
                    DeleteOperationState.AWAITING_CONFIRMATION -> QuickCleanPhase.AWAITING_CONFIRMATION
                    DeleteOperationState.FAILED -> QuickCleanPhase.ERROR
                    DeleteOperationState.SUCCESS, DeleteOperationState.PARTIAL -> QuickCleanPhase.COMPLETED
                    DeleteOperationState.CANCELLED, DeleteOperationState.IDLE -> QuickCleanPhase.READY_TO_CLEAN
                    DeleteOperationState.PROCESSING -> QuickCleanPhase.CLEANING
                }

                val detailMessage = buildResultDetail(
                    opState = opState,
                    deletedCount = result.deletedItemsCount,
                    skippedCount = result.skippedItemsCount,
                    failedCount = result.failedItemsCount,
                    unsupportedNonMediaCount = result.unsupportedNonMediaCount,
                    pendingCount = result.requiresUserConfirmationUris.size,
                )

                val remaining = if (opState == DeleteOperationState.AWAITING_CONFIRMATION || opState == DeleteOperationState.FAILED) {
                    _uiState.value.foundItems
                } else {
                    _uiState.value.foundItems.filterNot { it.id in _uiState.value.selectedIds }
                }

                _uiState.update {
                    it.copy(
                        storageInfo = updatedStorage,
                        scanPhase = nextPhase,
                        deleteOperationState = opState,
                        foundItems = remaining,
                        selectedIds = remaining.map { item -> item.id }.toSet(),
                        lastEstimatedTargetBytes = result.estimatedTargetBytes,
                        lastReportedBytesDeleted = result.reportedBytesDeleted,
                        lastMeasuredStorageDeltaBytes = result.measuredStorageDeltaBytes,
                        lastCacheTrimDeltaBytes = result.cacheTrimDeltaBytes,
                        lastDeletedCount = result.deletedItemsCount,
                        lastSkippedCount = result.skippedItemsCount,
                        lastFailedCount = result.failedItemsCount,
                        failedItemNames = result.failedTargetNames,
                        resultDetailMessage = detailMessage,
                        manualAppInfoHint = result.manualAppInfoHint,
                        pendingConfirmationUris = result.requiresUserConfirmationUris,
                        pendingConfirmationRequestId = if (result.requiresUserConfirmationUris.isNotEmpty()) {
                            it.pendingConfirmationRequestId + 1L
                        } else {
                            it.pendingConfirmationRequestId
                        },
                        errorMessage = if (opState == DeleteOperationState.FAILED) detailMessage else null,
                        errorShakeTrigger = if (opState == DeleteOperationState.FAILED) {
                            it.errorShakeTrigger + 1
                        } else {
                            it.errorShakeTrigger
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.READY_TO_CLEAN,
                        deleteOperationState = DeleteOperationState.CANCELLED,
                    )
                }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.ERROR,
                        deleteOperationState = DeleteOperationState.FAILED,
                        errorMessage = "Gagal membersihkan beberapa file. Coba cek izin penyimpanan dulu ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    /**
     * AUDIT P2: Allows running `pm trim-caches` via Shizuku directly even when Quick Clean finds 0 junk items.
     */
    fun trimSystemCachesViaShizuku() {
        viewModelScope.launch {
            privilegeEngine.refreshAvailability()
            _uiState.update {
                it.copy(
                    scanPhase = QuickCleanPhase.CLEANING,
                    deleteOperationState = DeleteOperationState.PROCESSING,
                    errorMessage = null,
                    resultDetailMessage = null,
                    failedItemNames = emptyList(),
                )
            }
            try {
                val result = quickCleanScanner.trimSystemCachesViaShizuku()
                val updatedStorage = withContext(ioDispatcher) {
                    storageStatsHelper.getInternalStorageInfo()
                }
                if (result.status == com.plong.core.database.model.CleanupStatus.SUCCESS) {
                    _uiState.update {
                        it.copy(
                            storageInfo = updatedStorage,
                            scanPhase = QuickCleanPhase.COMPLETED,
                            deleteOperationState = DeleteOperationState.SUCCESS,
                            lastEstimatedTargetBytes = 0L,
                            lastReportedBytesDeleted = 0L,
                            lastMeasuredStorageDeltaBytes = result.measuredStorageDeltaBytes,
                            lastCacheTrimDeltaBytes = result.cacheTrimDeltaBytes,
                            lastDeletedCount = 1,
                            lastSkippedCount = 0,
                            lastFailedCount = 0,
                            manualAppInfoHint = false,
                            resultDetailMessage = "Perintah trim cache sistem (Shizuku) selesai dijalankan.",
                        )
                    }
                } else {
                    val honestError = when (result.cacheTrimFailureReason) {
                        com.plong.engine.privilege.CacheTrimFailureReason.SHIZUKU_UNAVAILABLE_OR_DENIED ->
                            "Shizuku sedang tidak siap atau izin Binder dicabut. Plong kembali ke Mode Standar."
                        com.plong.engine.privilege.CacheTrimFailureReason.SHIZUKU_BIND_FAILED ->
                            "Layanan Shizuku gagal terhubung (bind gagal). Coba buka aplikasi Shizuku lalu pastikan tidak dibekukan sistem."
                        com.plong.engine.privilege.CacheTrimFailureReason.SHIZUKU_BIND_TIMEOUT ->
                            "Layanan Shizuku timeout (>8 detik) saat menyiapkan proses. Coba buka aplikasi Shizuku dulu lalu ulangi."
                        com.plong.engine.privilege.CacheTrimFailureReason.SHIZUKU_COMMAND_FAILED -> {
                            val codeSuffix = result.cacheTrimExitCode?.let { " (kode $it)" }.orEmpty()
                            "Perintah trim cache sistem gagal dijalankan lewat Shizuku$codeSuffix."
                        }
                        com.plong.engine.privilege.CacheTrimFailureReason.NONE ->
                            result.cacheTrimFailureNote ?: "Gagal menjalankan trim cache sistem via Shizuku."
                    }
                    _uiState.update {
                        it.copy(
                            storageInfo = updatedStorage,
                            scanPhase = QuickCleanPhase.ERROR,
                            deleteOperationState = DeleteOperationState.FAILED,
                            errorMessage = honestError,
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.EMPTY,
                        deleteOperationState = DeleteOperationState.CANCELLED,
                    )
                }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        scanPhase = QuickCleanPhase.ERROR,
                        deleteOperationState = DeleteOperationState.FAILED,
                        errorMessage = "Gagal menjalankan trim cache sistem via Shizuku.",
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

    fun onSystemDeleteConfirmed(confirmed: Boolean) {
        val current = _uiState.value
        val pendingCount = current.pendingConfirmationUris.size
        val opState = DeleteOperationStateResolver.resolveAfterConfirmationResult(
            confirmedByUser = confirmed,
            priorDeletedCount = current.lastDeletedCount,
            priorFailedCount = current.lastFailedCount,
            priorSkippedCount = current.lastSkippedCount,
        )

        if (confirmed) {
            val totalDeleted = current.lastDeletedCount + pendingCount
            _uiState.update {
                it.copy(
                    pendingConfirmationUris = emptyList(),
                    deleteOperationState = opState,
                    scanPhase = QuickCleanPhase.COMPLETED,
                    lastDeletedCount = totalDeleted,
                    resultDetailMessage = if (opState == DeleteOperationState.PARTIAL) {
                        "$totalDeleted item berhasil dibersihkan setelah konfirmasi, sebagian file lain gagal atau dilewati."
                    } else {
                        "$totalDeleted item berhasil dibersihkan setelah konfirmasi sistem."
                    },
                    errorMessage = null,
                )
            }
            refreshStorageSnapshot(initial = false)
            startQuickScan()
        } else {
            _uiState.update {
                it.copy(
                    pendingConfirmationUris = emptyList(),
                    deleteOperationState = opState,
                    scanPhase = if (current.lastDeletedCount > 0) {
                        QuickCleanPhase.COMPLETED
                    } else {
                        QuickCleanPhase.READY_TO_CLEAN
                    },
                    resultDetailMessage = if (current.lastDeletedCount > 0) {
                        "Konfirmasi hapus sistem dibatalkan. ${current.lastDeletedCount} item sebelumnya sudah dibersihkan, sisanya dibiarkan aman."
                    } else {
                        "Penghapusan dibatalkan di dialog sistem. Tidak ada file yang dihapus."
                    },
                    errorMessage = null,
                )
            }
        }
    }

    fun onSystemDeleteLaunchFailed(reason: String) {
        val current = _uiState.value
        val opState = DeleteOperationStateResolver.resolveAfterConfirmationLaunchError(
            priorDeletedCount = current.lastDeletedCount,
        )
        _uiState.update {
            it.copy(
                pendingConfirmationUris = emptyList(),
                deleteOperationState = opState,
                scanPhase = if (opState == DeleteOperationState.PARTIAL) {
                    QuickCleanPhase.COMPLETED
                } else {
                    QuickCleanPhase.ERROR
                },
                resultDetailMessage = reason,
                errorMessage = reason,
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    private fun buildResultDetail(
        opState: DeleteOperationState,
        deletedCount: Int,
        skippedCount: Int,
        failedCount: Int,
        unsupportedNonMediaCount: Int,
        pendingCount: Int,
    ): String {
        return when (opState) {
            DeleteOperationState.AWAITING_CONFIRMATION ->
                "Menunggu konfirmasi hapus dari Android untuk $pendingCount file media..."

            DeleteOperationState.SUCCESS ->
                "$deletedCount item aman dibersihkan berdasarkan pengukuran riil sistem."

            DeleteOperationState.PARTIAL -> buildString {
                if (deletedCount > 0) {
                    append("$deletedCount item berhasil dibersihkan. ")
                }
                if (unsupportedNonMediaCount > 0) {
                    append("$unsupportedNonMediaCount file non-media tidak bisa dihapus lewat dialog MediaStore (butuh hapus manual/SAF). ")
                } else if (failedCount > 0) {
                    append("$failedCount item gagal dihapus. ")
                }
                if (skippedCount > 0) {
                    append("$skippedCount item dilewati karena dilindungi/Whitelist.")
                }
            }.trim()

            DeleteOperationState.FAILED -> if (unsupportedNonMediaCount > 0) {
                "$unsupportedNonMediaCount file non-media (mis. APK/log/temp milik app lain) tidak didukung dialog hapus MediaStore Android 11+. Hapus lewat manajer file atau izin folder SAF."
            } else {
                "Belum ada file yang berhasil dihapus ($failedCount gagal). Cek izin penyimpanan terlebih dahulu."
            }

            DeleteOperationState.CANCELLED ->
                "Penghapusan dibatalkan. Tidak ada file yang dihapus."

            DeleteOperationState.IDLE, DeleteOperationState.PROCESSING -> ""
        }
    }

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
