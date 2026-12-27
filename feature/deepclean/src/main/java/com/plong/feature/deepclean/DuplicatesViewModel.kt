package com.plong.feature.deepclean

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.permission.MediaPermissionSnapshot
import com.plong.engine.privilege.safety.MediaStoreUriClassifier
import com.plong.engine.scanner.duplicates.DuplicateCandidateItem
import com.plong.engine.scanner.duplicates.DuplicateDetectionPolicy
import com.plong.engine.scanner.duplicates.DuplicateGroup
import com.plong.engine.scanner.duplicates.DuplicateScanProgress
import com.plong.engine.scanner.duplicates.DuplicateScanner
import com.plong.engine.scanner.duplicates.VisualScanScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DuplicatesTab(val label: String) {
    EXACT("Duplikat"),
    SIMILAR("Mirip"),
    BLURRY("Buram"),
}

@Immutable
data class DuplicatesUiState(
    val activeTab: DuplicatesTab = DuplicatesTab.EXACT,
    val visualScanScope: VisualScanScope = VisualScanScope.RECENT_300,
    val totalAvailablePhotos: Int = 0,
    val mediaPermission: MediaPermissionSnapshot = MediaPermissionSnapshot.UNKNOWN_DENIED,
    val isScanningExact: Boolean = false,
    val isScanningVisual: Boolean = false,
    val hasScannedExact: Boolean = false,
    val hasScannedVisual: Boolean = false,
    val progress: DuplicateScanProgress? = null,
    val exactGroups: List<DuplicateGroup> = emptyList(),
    val similarGroups: List<DuplicateGroup> = emptyList(),
    val blurryPhotos: List<DuplicateCandidateItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val previewGroup: DuplicateGroup? = null,
    val previewBlurryItem: DuplicateCandidateItem? = null,
    val isBusyAction: Boolean = false,
    val pendingTrashUris: List<Uri> = emptyList(),
    val pendingTrashRequestId: Long = 0L,
    val pendingDeleteUris: List<Uri> = emptyList(),
    val pendingDeleteRequestId: Long = 0L,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
) {
    val isScanning: Boolean get() = isScanningExact || isScanningVisual

    val allCandidateMap: Map<String, DuplicateCandidateItem>
        get() = buildMap {
            exactGroups.forEach { g -> g.items.forEach { put(it.id, it) } }
            similarGroups.forEach { g -> g.items.forEach { put(it.id, it) } }
            blurryPhotos.forEach { put(it.id, it) }
        }

    val selectedBytes: Long
        get() {
            val map = allCandidateMap
            return selectedIds.sumOf { id -> map[id]?.sizeBytes ?: 0L }
        }
}

@HiltViewModel
class DuplicatesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val duplicateScanner: DuplicateScanner,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DuplicatesUiState(
            mediaPermission = MediaPermissionPolicy.inspectCurrent(context),
        ),
    )
    val uiState: StateFlow<DuplicatesUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    init {
        startScanForTab(DuplicatesTab.EXACT)
    }

    fun selectTab(tab: DuplicatesTab) {
        _uiState.update { it.copy(activeTab = tab, selectedIds = emptySet(), statusMessage = null, errorMessage = null) }
        val state = _uiState.value
        if (tab == DuplicatesTab.EXACT && !state.hasScannedExact && !state.isScanningExact) {
            startScanForTab(DuplicatesTab.EXACT)
        } else if ((tab == DuplicatesTab.SIMILAR || tab == DuplicatesTab.BLURRY) && !state.hasScannedVisual && !state.isScanningVisual) {
            startScanForTab(tab)
        }
    }

    fun selectVisualScanScope(scope: VisualScanScope) {
        if (_uiState.value.visualScanScope == scope) return
        _uiState.update {
            it.copy(
                visualScanScope = scope,
                hasScannedVisual = false,
                selectedIds = emptySet(),
                statusMessage = null,
                errorMessage = null,
            )
        }
        val active = _uiState.value.activeTab
        if (active == DuplicatesTab.SIMILAR || active == DuplicatesTab.BLURRY) {
            startScanForTab(active)
        }
    }

    fun refreshPermissionsAndRescanIfNeeded() {
        val current = MediaPermissionPolicy.inspectCurrent(context)
        val wasDenied = _uiState.value.mediaPermission.isDenied
        _uiState.update { it.copy(mediaPermission = current) }
        if (wasDenied && !current.isDenied) {
            startScanForTab(_uiState.value.activeTab)
        }
    }

    fun startScanForTab(tab: DuplicatesTab = _uiState.value.activeTab) {
        scanJob?.cancel()
        val mediaPermission = MediaPermissionPolicy.inspectCurrent(context)
        _uiState.update {
            it.copy(
                mediaPermission = mediaPermission,
                isScanningExact = tab == DuplicatesTab.EXACT,
                isScanningVisual = tab != DuplicatesTab.EXACT,
                progress = DuplicateScanProgress("Menyiapkan pemindaian...", 0, 0),
                errorMessage = null,
                statusMessage = null,
                selectedIds = emptySet(),
            )
        }

        if (mediaPermission.isDenied) {
            _uiState.update {
                it.copy(
                    isScanningExact = false,
                    isScanningVisual = false,
                    progress = null,
                    errorMessage = "Izin media belum aktif. Aktifkan dulu supaya Plong bisa mengecek duplikat & foto buram.",
                    errorShakeTrigger = it.errorShakeTrigger + 1,
                )
            }
            return
        }

        scanJob = viewModelScope.launch {
            try {
                if (tab == DuplicatesTab.EXACT) {
                    val outcome = duplicateScanner.scanExactDuplicates { p ->
                        _uiState.update { it.copy(progress = p) }
                    }
                    _uiState.update {
                        it.copy(
                            isScanningExact = false,
                            hasScannedExact = true,
                            progress = null,
                            exactGroups = outcome.groups,
                            statusMessage = if (outcome.groups.isEmpty()) {
                                "Dicek ${outcome.totalScannedCount} file — belum ada duplikat persis."
                            } else {
                                "Ketemu ${outcome.groups.size} grup duplikat dari ${outcome.totalScannedCount} file."
                            },
                        )
                    }
                } else {
                    val scope = _uiState.value.visualScanScope
                    val outcome = duplicateScanner.scanSimilarAndBlurryPhotos(scope = scope) { p ->
                        _uiState.update {
                            it.copy(
                                progress = p,
                                totalAvailablePhotos = p.totalAvailablePhotos.coerceAtLeast(it.totalAvailablePhotos),
                            )
                        }
                    }
                    val scopeNote = if (outcome.totalAvailablePhotos > outcome.totalScannedPhotos) {
                        "${outcome.totalScannedPhotos} dari ${outcome.totalAvailablePhotos} foto terbaru"
                    } else {
                        "${outcome.totalScannedPhotos} foto"
                    }
                    _uiState.update {
                        it.copy(
                            isScanningVisual = false,
                            hasScannedVisual = true,
                            progress = null,
                            totalAvailablePhotos = outcome.totalAvailablePhotos,
                            similarGroups = outcome.similarGroups,
                            blurryPhotos = outcome.blurryPhotos,
                            statusMessage = "Selesai cek $scopeNote: ${outcome.similarGroups.size} grup mirip & ${outcome.blurryPhotos.size} saran buram.",
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isScanningExact = false,
                        isScanningVisual = false,
                        progress = null,
                        statusMessage = "Pemindaian dibatalkan dengan bersih.",
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningExact = false,
                        isScanningVisual = false,
                        progress = null,
                        errorMessage = "Pemindaian gagal diselesaikan. Coba ulangi lagi ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    fun toggleSelectItem(itemId: String) {
        _uiState.update { state ->
            val next = if (itemId in state.selectedIds) state.selectedIds - itemId else state.selectedIds + itemId
            state.copy(selectedIds = next)
        }
    }

    /**
     * Smart selection: selects ONLY copies in Exact/Similar groups, strictly keeping >= 1 original
     * unselected in every group.
     */
    fun selectSmartCopies() {
        val state = _uiState.value
        val picks = when (state.activeTab) {
            DuplicatesTab.EXACT -> state.exactGroups.flatMap { DuplicateDetectionPolicy.selectSmartCopies(it) }.toSet()
            DuplicatesTab.SIMILAR -> state.similarGroups.flatMap { DuplicateDetectionPolicy.selectSmartCopies(it) }.toSet()
            DuplicatesTab.BLURRY -> state.blurryPhotos.map { it.id }.toSet()
        }
        _uiState.update {
            it.copy(
                selectedIds = picks,
                statusMessage = if (state.activeTab == DuplicatesTab.BLURRY) {
                    "Semua saran buram dipilih — cek preview dulu sebelum dihapus ya."
                } else {
                    "Pilih cerdas aktif: ${picks.size} salinan dipilih, minimal 1 file asli tetap aman."
                },
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun openGroupPreview(group: DuplicateGroup) {
        _uiState.update { it.copy(previewGroup = group, previewBlurryItem = null) }
    }

    fun openBlurryPreview(item: DuplicateCandidateItem) {
        _uiState.update { it.copy(previewBlurryItem = item, previewGroup = null) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewGroup = null, previewBlurryItem = null) }
    }

    fun moveSelectedToSystemTrash() {
        val state = _uiState.value
        val selectedItems = state.selectedIds.mapNotNull { state.allCandidateMap[it] }
        if (selectedItems.isEmpty() || state.isBusyAction) return

        // Safety check: warn if user manually selected ALL items inside a duplicate/similar group.
        val groupsToCheck = when (state.activeTab) {
            DuplicatesTab.EXACT -> state.exactGroups
            DuplicatesTab.SIMILAR -> state.similarGroups
            DuplicatesTab.BLURRY -> emptyList()
        }
        val wouldEraseEntireGroup = groupsToCheck.any { group ->
            group.items.isNotEmpty() && group.items.all { it.id in state.selectedIds }
        }
        if (wouldEraseEntireGroup) {
            _uiState.update {
                it.copy(
                    errorMessage = "Sisakan minimal 1 file asli di setiap grup duplikat/mirip ya.",
                    errorShakeTrigger = it.errorShakeTrigger + 1,
                )
            }
            return
        }

        val uris = selectedItems.mapNotNull { item ->
            val kind = MediaStoreUriClassifier.classify(item.uriString, false, item.mimeType, item.name)
            if (MediaStoreUriClassifier.supportsCreateDeleteRequest(kind)) {
                MediaStoreUriClassifier.toCanonicalMediaDeleteUriString(item.uriString, kind)
                    ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            } else {
                null
            }
        }.distinct()

        if (uris.isEmpty()) {
            _uiState.update {
                it.copy(
                    errorMessage = "File non-media tidak didukung Sampah Sistem Android; gunakan Hapus Permanen atau folder SAF.",
                    errorShakeTrigger = it.errorShakeTrigger + 1,
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                pendingTrashUris = uris,
                pendingTrashRequestId = System.currentTimeMillis(),
                statusMessage = "Menunggu konfirmasi Sampah Sistem Android (${uris.size} item, otomatis terhapus 30 hari)...",
                errorMessage = null,
            )
        }
    }

    fun onSystemTrashConfirmed(confirmed: Boolean) {
        val count = _uiState.value.pendingTrashUris.size
        _uiState.update {
            it.copy(
                pendingTrashUris = emptyList(),
                selectedIds = if (confirmed) emptySet() else it.selectedIds,
                statusMessage = if (confirmed) {
                    "$count item dipindahkan ke Sampah Sistem Android (otomatis terhapus 30 hari)."
                } else {
                    "Pemindahan ke Sampah Sistem dibatalkan."
                },
            )
        }
        if (confirmed) {
            startScanForTab(_uiState.value.activeTab)
        }
    }

    fun onSystemTrashLaunchFailed(reason: String) {
        _uiState.update {
            it.copy(
                pendingTrashUris = emptyList(),
                errorMessage = reason,
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    fun deleteSelectedPermanently() {
        val state = _uiState.value
        val selectedItems = state.selectedIds.mapNotNull { state.allCandidateMap[it] }
        if (selectedItems.isEmpty() || state.isBusyAction) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, statusMessage = null, errorMessage = null) }
            val result = duplicateScanner.deletePermanentWithSafety(selectedItems)
            if (result.requiresUserConfirmationUris.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        isBusyAction = false,
                        pendingDeleteUris = result.requiresUserConfirmationUris.distinct(),
                        pendingDeleteRequestId = System.currentTimeMillis(),
                        statusMessage = "Menunggu konfirmasi hapus permanen Android (${result.requiresUserConfirmationUris.size} media)...",
                    )
                }
            } else {
                val freed = ByteSizeFormatter.format(result.reportedBytesDeleted)
                _uiState.update {
                    it.copy(
                        isBusyAction = false,
                        selectedIds = emptySet(),
                        statusMessage = if (result.deletedCount > 0) {
                            "${result.deletedCount} item ($freed) terverifikasi terhapus."
                        } else {
                            null
                        },
                        errorMessage = if (result.blockedBySafetyCount > 0 || result.failedCount > 0) {
                            "${result.blockedBySafetyCount} item diblokir keamanan, ${result.failedCount} gagal."
                        } else {
                            null
                        },
                        errorShakeTrigger = if (result.blockedBySafetyCount > 0 || result.failedCount > 0) {
                            it.errorShakeTrigger + 1
                        } else {
                            it.errorShakeTrigger
                        },
                    )
                }
                if (result.deletedCount > 0) {
                    startScanForTab(_uiState.value.activeTab)
                }
            }
        }
    }

    fun onSystemDeleteConfirmed(confirmed: Boolean) {
        val count = _uiState.value.pendingDeleteUris.size
        _uiState.update {
            it.copy(
                pendingDeleteUris = emptyList(),
                selectedIds = if (confirmed) emptySet() else it.selectedIds,
                statusMessage = if (confirmed) {
                    "$count media telah dihapus permanen."
                } else {
                    "Penghapusan permanen dibatalkan."
                },
            )
        }
        if (confirmed) {
            startScanForTab(_uiState.value.activeTab)
        }
    }

    fun onSystemDeleteLaunchFailed(reason: String) {
        _uiState.update {
            it.copy(
                pendingDeleteUris = emptyList(),
                errorMessage = reason,
                errorShakeTrigger = it.errorShakeTrigger + 1,
            )
        }
    }

    fun createAppPermissionSettingsIntent(): Intent =
        MediaPermissionPolicy.createAppPermissionSettingsIntent(context.packageName)

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }
}
