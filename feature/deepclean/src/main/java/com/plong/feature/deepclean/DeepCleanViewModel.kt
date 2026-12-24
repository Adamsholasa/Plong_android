package com.plong.feature.deepclean

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.permission.MediaPermissionSnapshot
import com.plong.core.common.safety.DeleteOperationState
import com.plong.core.common.safety.DeleteOperationStateResolver
import com.plong.core.datastore.PlongPreferences
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.scanner.deep.DeepCleanScanner
import com.plong.engine.scanner.model.DeepCleanCategory
import com.plong.engine.scanner.model.DeepCleanItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DeepCleanSortOption(val label: String) {
    LARGEST("Terbesar"),
    NEWEST("Terbaru"),
    OLDEST("Terlama"),
}

@Immutable
data class DeepCleanUiState(
    val activeCategory: DeepCleanCategory = DeepCleanCategory.LARGE_FILE,
    val thresholdMb: Int = PlongPreferences.DEFAULT_LARGE_FILE_THRESHOLD_MB,
    val sortOption: DeepCleanSortOption = DeepCleanSortOption.LARGEST,
    val searchQuery: String = "",
    val debouncedQuery: String = "",
    val isSearchExpanded: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isCleaning: Boolean = false,
    val mediaPermission: MediaPermissionSnapshot = MediaPermissionSnapshot.UNKNOWN_DENIED,
    val deleteOperationState: DeleteOperationState = DeleteOperationState.IDLE,
    val allItems: List<DeepCleanItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val lastDeletedCount: Int = 0,
    val lastSkippedCount: Int = 0,
    val lastFailedCount: Int = 0,
    val failedItemNames: List<String> = emptyList(),
    val resultMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingConfirmationUris: List<Uri> = emptyList(),
    val pendingConfirmationRequestId: Long = 0L,
) {
    val visibleItems: List<DeepCleanItem>
        get() {
            val q = debouncedQuery.trim()
            val filtered = allItems.filter { item ->
                val matchesCategory = item.category == activeCategory
                val matchesQuery = q.isEmpty() ||
                    item.name.contains(q, ignoreCase = true) ||
                    item.displayPath.contains(q, ignoreCase = true)
                matchesCategory && matchesQuery
            }
            return when (sortOption) {
                DeepCleanSortOption.LARGEST -> filtered.sortedByDescending { it.sizeBytes }
                DeepCleanSortOption.NEWEST -> filtered.sortedByDescending { it.lastModifiedEpochMs }
                DeepCleanSortOption.OLDEST -> filtered.sortedBy { it.lastModifiedEpochMs }
            }
        }

    val selectedBytes: Long
        get() = allItems.filter { it.id in selectedIds }.sumOf { it.sizeBytes }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class DeepCleanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val deepCleanScanner: DeepCleanScanner,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DeepCleanUiState(
            mediaPermission = MediaPermissionPolicy.inspectCurrent(context),
        ),
    )
    val uiState: StateFlow<DeepCleanUiState> = _uiState.asStateFlow()

    private val rawSearchQuery = MutableStateFlow("")
    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesDataSource.preferencesFlow.collect { prefs ->
                val thresholdChanged = prefs.largeFileThresholdMb != _uiState.value.thresholdMb
                val initial = _uiState.value.isLoading
                _uiState.update { it.copy(thresholdMb = prefs.largeFileThresholdMb) }
                if (initial || thresholdChanged) {
                    scan(thresholdMb = prefs.largeFileThresholdMb)
                }
            }
        }

        viewModelScope.launch {
            rawSearchQuery
                .debounce(300L)
                .distinctUntilChanged()
                .collect { query ->
                    _uiState.update { it.copy(debouncedQuery = query) }
                }
        }
    }

    fun refreshMediaPermissionsOnResume() {
        val previous = _uiState.value.mediaPermission
        val latest = MediaPermissionPolicy.inspectCurrent(context)
        if (latest != previous) {
            _uiState.update { it.copy(mediaPermission = latest) }
            scan(isRefresh = true)
        }
    }

    fun onMediaPermissionResult(grants: Map<String, Boolean>) {
        val latest = MediaPermissionPolicy.inspectCurrent(context)
        _uiState.update { state ->
            state.copy(
                mediaPermission = latest,
                errorMessage = if (latest.isDenied && grants.values.none { it }) {
                    "Izin media ditolak. Aktifkan di Pengaturan agar Deep Clean bisa memindai file besar."
                } else {
                    null
                },
                errorShakeTrigger = if (latest.isDenied && grants.values.none { it }) {
                    state.errorShakeTrigger + 1
                } else {
                    state.errorShakeTrigger
                },
            )
        }
        scan(isRefresh = false)
    }

    fun selectCategory(category: DeepCleanCategory) {
        _uiState.update { it.copy(activeCategory = category) }
    }

    fun selectSort(option: DeepCleanSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun selectThresholdMb(thresholdMb: Int) {
        if (thresholdMb !in PlongPreferences.ALLOWED_LARGE_FILE_THRESHOLDS_MB) return
        viewModelScope.launch {
            preferencesDataSource.setLargeFileThresholdMb(thresholdMb)
        }
    }

    fun toggleSearchExpanded() {
        _uiState.update { state ->
            val next = !state.isSearchExpanded
            if (!next) rawSearchQuery.value = ""
            state.copy(
                isSearchExpanded = next,
                searchQuery = if (next) state.searchQuery else "",
                debouncedQuery = if (next) state.debouncedQuery else "",
            )
        }
    }

    fun onSearchQueryChanged(value: String) {
        val sanitized = value.take(64)
        _uiState.update { it.copy(searchQuery = sanitized) }
        rawSearchQuery.value = sanitized
    }

    fun scan(
        isRefresh: Boolean = false,
        thresholdMb: Int = _uiState.value.thresholdMb,
    ) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val permissionSnapshot = MediaPermissionPolicy.inspectCurrent(context)
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    mediaPermission = permissionSnapshot,
                    errorMessage = null,
                )
            }
            try {
                // Never run full shared-media scan pretending all files are accessible when permission is denied.
                val items = deepCleanScanner.scanAll(
                    largeFileThresholdMb = thresholdMb,
                    includeSharedMediaScan = !permissionSnapshot.isDenied,
                )
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        mediaPermission = permissionSnapshot,
                        allItems = items,
                        selectedIds = it.selectedIds.intersect(items.map { item -> item.id }.toSet()),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = "Gagal memindai Deep Clean. Pastikan izin media aktif ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun toggleSelection(itemId: String) {
        _uiState.update { state ->
            val next = if (itemId in state.selectedIds) {
                state.selectedIds - itemId
            } else {
                state.selectedIds + itemId
            }
            state.copy(selectedIds = next)
        }
    }

    fun toggleSelectAllVisible() {
        _uiState.update { state ->
            val visibleIds = state.visibleItems.map { it.id }.toSet()
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedIds }
            state.copy(
                selectedIds = if (allSelected) {
                    state.selectedIds - visibleIds
                } else {
                    state.selectedIds + visibleIds
                },
            )
        }
    }

    fun deleteSelected() {
        val state = _uiState.value
        val targets = state.allItems.filter { it.id in state.selectedIds }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCleaning = true,
                    deleteOperationState = DeleteOperationState.PROCESSING,
                    errorMessage = null,
                    resultMessage = null,
                    failedItemNames = emptyList(),
                    pendingConfirmationUris = emptyList(),
                )
            }
            try {
                val result = deepCleanScanner.clean(targets)
                val opState = DeleteOperationStateResolver.resolveAfterEngineExecution(
                    deletedCount = result.deletedItemsCount,
                    skippedCount = result.skippedItemsCount,
                    failedCount = result.failedItemsCount,
                    pendingConfirmationCount = result.requiresUserConfirmationUris.size,
                )
                val reportedLabel = ByteSizeFormatter.format(result.reportedBytesDeleted)
                val statFsNote = if (result.measuredStorageDeltaBytes > 0L) {
                    " • Delta ruang sistem (StatFs): +${ByteSizeFormatter.format(result.measuredStorageDeltaBytes)}"
                } else {
                    ""
                }

                val resultMsg = when (opState) {
                    DeleteOperationState.AWAITING_CONFIRMATION ->
                        "Menunggu konfirmasi hapus Android (${result.requiresUserConfirmationUris.size} media)..."

                    DeleteOperationState.SUCCESS ->
                        "Plong! $reportedLabel (${result.deletedItemsCount} item) terverifikasi terhapus$statFsNote ✨"

                    DeleteOperationState.PARTIAL -> buildString {
                        if (result.deletedItemsCount > 0) {
                            append("$reportedLabel (${result.deletedItemsCount} item) terverifikasi terhapus$statFsNote. ")
                        }
                        if (result.unsupportedNonMediaCount > 0) {
                            append("${result.unsupportedNonMediaCount} file non-media butuh hapus manual/SAF. ")
                        } else if (result.failedItemsCount > 0) {
                            append("${result.failedItemsCount} item gagal dihapus. ")
                        }
                        if (result.skippedItemsCount > 0) {
                            append("${result.skippedItemsCount} item dilewati (dilindungi/Whitelist).")
                        }
                    }.trim()

                    DeleteOperationState.FAILED, DeleteOperationState.CANCELLED,
                    DeleteOperationState.IDLE, DeleteOperationState.PROCESSING -> null
                }

                val errorMsg = if (opState == DeleteOperationState.FAILED) {
                    if (result.unsupportedNonMediaCount > 0) {
                        "${result.unsupportedNonMediaCount} file non-media tidak didukung dialog hapus MediaStore Android 11+. Hapus lewat manajer file atau izin folder SAF."
                    } else {
                        "Belum ada file yang berhasil dihapus (${result.failedItemsCount} gagal). Cek izin penyimpanan ya."
                    }
                } else {
                    null
                }

                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        deleteOperationState = opState,
                        selectedIds = if (opState == DeleteOperationState.AWAITING_CONFIRMATION) {
                            it.selectedIds
                        } else {
                            emptySet()
                        },
                        lastDeletedCount = result.deletedItemsCount,
                        lastSkippedCount = result.skippedItemsCount,
                        lastFailedCount = result.failedItemsCount,
                        failedItemNames = result.failedTargetNames,
                        resultMessage = resultMsg,
                        errorMessage = errorMsg,
                        errorShakeTrigger = if (errorMsg != null) it.errorShakeTrigger + 1 else it.errorShakeTrigger,
                        pendingConfirmationUris = result.requiresUserConfirmationUris,
                        pendingConfirmationRequestId = if (result.requiresUserConfirmationUris.isNotEmpty()) {
                            it.pendingConfirmationRequestId + 1L
                        } else {
                            it.pendingConfirmationRequestId
                        },
                    )
                }

                // Wait for user confirmation before re-scanning when dialog is pending
                if (opState != DeleteOperationState.AWAITING_CONFIRMATION) {
                    scan()
                }
            } catch (cancelled: CancellationException) {
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        deleteOperationState = DeleteOperationState.CANCELLED,
                    )
                }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        deleteOperationState = DeleteOperationState.FAILED,
                        errorMessage = "Sebagian file belum bisa dihapus langsung oleh sistem.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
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
                    selectedIds = emptySet(),
                    deleteOperationState = opState,
                    lastDeletedCount = totalDeleted,
                    resultMessage = if (opState == DeleteOperationState.PARTIAL) {
                        "$totalDeleted item berhasil dihapus setelah konfirmasi, sebagian lainnya gagal atau dilewati."
                    } else {
                        "Plong! $totalDeleted item berhasil dihapus setelah konfirmasi sistem ✨"
                    },
                    errorMessage = null,
                )
            }
            scan()
        } else {
            _uiState.update {
                it.copy(
                    pendingConfirmationUris = emptyList(),
                    deleteOperationState = opState,
                    resultMessage = if (current.lastDeletedCount > 0) {
                        "Dialog hapus dibatalkan. ${current.lastDeletedCount} item sebelumnya sudah terhapus, sisanya tetap aman."
                    } else {
                        "Penghapusan dibatalkan di dialog sistem. Tidak ada file yang dihapus."
                    },
                    errorMessage = null,
                )
            }
            if (current.lastDeletedCount > 0) {
                scan()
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
                resultMessage = if (opState == DeleteOperationState.PARTIAL) {
                    "${current.lastDeletedCount} item sebelumnya sudah terhapus, namun konfirmasi sistem gagal dibuka."
                } else {
                    null
                },
                errorMessage = reason,
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }
}
