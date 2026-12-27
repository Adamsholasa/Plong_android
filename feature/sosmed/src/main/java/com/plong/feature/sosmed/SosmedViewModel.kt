package com.plong.feature.sosmed

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.safety.DeleteOperationState
import com.plong.core.common.safety.DeleteOperationStateResolver
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.safety.MediaStoreUriClassifier
import com.plong.engine.scanner.model.SocialMediaCategory
import com.plong.engine.scanner.model.SocialMediaItem
import com.plong.engine.scanner.model.SocialPlatform
import com.plong.engine.scanner.quarantine.QuarantineMoveResult
import com.plong.engine.scanner.quarantine.QuarantineRepository
import com.plong.engine.scanner.social.SocialMediaScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class SosmedUiState(
    val activePlatform: SocialPlatform = SocialPlatform.WHATSAPP,
    val waSafTreeUri: String? = null,
    val tgSafTreeUri: String? = null,
    val selectedCategory: SocialMediaCategory? = null,
    val searchQuery: String = "",
    val debouncedQuery: String = "",
    val isSearchExpanded: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isCleaning: Boolean = false,
    val deleteOperationState: DeleteOperationState = DeleteOperationState.IDLE,
    val allItems: List<SocialMediaItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val previewItem: SocialMediaItem? = null,
    val lastDeletedCount: Int = 0,
    val lastSkippedCount: Int = 0,
    val lastFailedCount: Int = 0,
    val failedItemNames: List<String> = emptyList(),
    val resultMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingConfirmationUris: List<Uri> = emptyList(),
    val pendingConfirmationRequestId: Long = 0L,
    val pendingTrashUris: List<Uri> = emptyList(),
    val pendingTrashRequestId: Long = 0L,
) {
    val isCurrentPlatformSafGranted: Boolean
        get() = when (activePlatform) {
            SocialPlatform.WHATSAPP -> !waSafTreeUri.isNullOrBlank()
            SocialPlatform.TELEGRAM -> !tgSafTreeUri.isNullOrBlank()
        }

    val filteredItems: List<SocialMediaItem>
        get() = allItems.filter { item ->
            val matchesCategory = selectedCategory == null || item.category == selectedCategory
            val q = debouncedQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.name.contains(q, ignoreCase = true) ||
                item.displayPath.contains(q, ignoreCase = true)
            matchesCategory && matchesQuery
        }

    val selectedBytes: Long
        get() = allItems.filter { it.id in selectedIds }.sumOf { it.sizeBytes }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class SosmedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val socialMediaScanner: SocialMediaScanner,
    private val privilegeEngine: PrivilegeEngine,
    private val quarantineRepository: QuarantineRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SosmedUiState())
    val uiState: StateFlow<SosmedUiState> = _uiState.asStateFlow()

    private val rawSearchQuery = MutableStateFlow("")
    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesDataSource.preferencesFlow.collect { prefs ->
                val wasUnloaded = _uiState.value.isLoading
                _uiState.update {
                    it.copy(
                        waSafTreeUri = prefs.waSafTreeUri,
                        tgSafTreeUri = prefs.tgSafTreeUri,
                    )
                }
                if (wasUnloaded) {
                    scanCurrentPlatform()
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

    fun selectPlatform(platform: SocialPlatform) {
        if (_uiState.value.activePlatform == platform) return
        _uiState.update {
            it.copy(
                activePlatform = platform,
                selectedIds = emptySet(),
                deleteOperationState = DeleteOperationState.IDLE,
                failedItemNames = emptyList(),
                resultMessage = null,
                errorMessage = null,
            )
        }
        scanCurrentPlatform()
    }

    fun selectCategory(category: SocialMediaCategory?) {
        _uiState.update { it.copy(selectedCategory = category) }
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

    fun createSafIntentForActivePlatform(): Intent {
        val platform = _uiState.value.activePlatform
        return privilegeEngine.createSafTreeIntent(platform.defaultSafRelativePath)
    }

    fun onSafTreeResult(uri: Uri?) {
        if (uri == null) {
            _uiState.update {
                it.copy(
                    errorMessage = "Akses folder belum dipilih. Pilih folder Media biar Plong bisa scan tanpa ganggu chat.",
                    errorShakeTrigger = it.errorShakeTrigger + 1,
                )
            }
            return
        }

        viewModelScope.launch {
            val permissionGranted = withContext(ioDispatcher) {
                try {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                    true
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }
            if (!permissionGranted) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Gagal menyimpan izin permanen folder SAF. Coba pilih ulang foldernya ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
                return@launch
            }
            when (_uiState.value.activePlatform) {
                SocialPlatform.WHATSAPP -> preferencesDataSource.setWaSafTreeUri(uri.toString())
                SocialPlatform.TELEGRAM -> preferencesDataSource.setTgSafTreeUri(uri.toString())
            }
            _uiState.update { it.copy(errorMessage = null) }
            scanCurrentPlatform(overrideSafUri = uri.toString())
        }
    }

    fun scanCurrentPlatform(
        isRefresh: Boolean = false,
        overrideSafUri: String? = null,
    ) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val state = _uiState.value
            val safUri = overrideSafUri ?: when (state.activePlatform) {
                SocialPlatform.WHATSAPP -> state.waSafTreeUri
                SocialPlatform.TELEGRAM -> state.tgSafTreeUri
            }
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    errorMessage = null,
                )
            }
            try {
                val items = socialMediaScanner.scan(
                    platform = state.activePlatform,
                    safTreeUriString = safUri,
                )
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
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
                        errorMessage = "Gagal membaca folder media. Coba pilih ulang izin folder SAF ya.",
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
            val visibleIds = state.filteredItems.map { it.id }.toSet()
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

    fun openPreview(item: SocialMediaItem) {
        _uiState.update { it.copy(previewItem = item) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewItem = null) }
    }

    /**
     * Moves SAF documents to local Quarantine and sends public MediaStore media (Images/Video/Audio)
     * to Android 11+ system Trash via `MediaStore.createTrashRequest()` without duplicating storage (FR-25).
     */
    fun moveSelectedToQuarantine() {
        val state = _uiState.value
        val targets = state.allItems.filter { it.id in state.selectedIds }
        if (targets.isEmpty() || state.isCleaning) return

        val parentSafUri = when (state.activePlatform) {
            SocialPlatform.WHATSAPP -> state.waSafTreeUri
            SocialPlatform.TELEGRAM -> state.tgSafTreeUri
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCleaning = true,
                    deleteOperationState = DeleteOperationState.PROCESSING,
                    errorMessage = null,
                    resultMessage = null,
                    pendingTrashUris = emptyList(),
                )
            }

            var movedCount = 0
            var blockedCount = 0
            var spaceErrorCount = 0
            var failedCount = 0
            val trashUris = mutableListOf<Uri>()
            var lastReason: String? = null

            for (item in targets) {
                val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: continue
                val kind = MediaStoreUriClassifier.classify(
                    uriString = item.uriString,
                    isSafDocument = item.isSafDocument,
                    mimeType = item.mimeType,
                    fileName = item.name,
                )
                if (kind == MediaStoreUriClassifier.UriKind.SAF_DOCUMENT) {
                    val moveResult = quarantineRepository.moveToQuarantine(
                        target = DeletionTarget.UriTarget(
                            uri = uri,
                            expectedBytes = item.sizeBytes,
                            isSafDocument = true,
                            expectedName = item.name,
                            expectedLastModifiedMs = item.lastModifiedEpochMs,
                            displayPath = item.displayPath,
                            mimeType = item.mimeType,
                        ),
                        originalParentUri = parentSafUri,
                        mimeType = item.mimeType,
                    )
                    when (moveResult) {
                        is QuarantineMoveResult.Success -> movedCount++
                        is QuarantineMoveResult.BlockedBySafety -> {
                            blockedCount++
                            lastReason = moveResult.reason
                        }
                        is QuarantineMoveResult.InsufficientSpace -> {
                            spaceErrorCount++
                            lastReason = "Ruang kosong tidak cukup (perlu +16 MB cadangan aman)."
                        }
                        is QuarantineMoveResult.CopyVerificationFailed -> {
                            failedCount++
                            lastReason = moveResult.reason
                        }
                        is QuarantineMoveResult.SourceDeleteFailedRolledBack -> {
                            failedCount++
                            lastReason = moveResult.reason
                        }
                        is QuarantineMoveResult.Failed -> {
                            failedCount++
                            lastReason = moveResult.reason
                        }
                    }
                } else if (MediaStoreUriClassifier.supportsCreateDeleteRequest(kind)) {
                    val canonical = MediaStoreUriClassifier
                        .toCanonicalMediaDeleteUriString(item.uriString, kind)
                        ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                        ?: uri
                    trashUris.add(canonical)
                } else {
                    failedCount++
                    lastReason = "Dokumen non-media memerlukan izin folder SAF untuk masuk Karantina."
                }
            }

            val summary = buildString {
                if (movedCount > 0) append("$movedCount file dipindahkan ke Karantina Plong. ")
                if (trashUris.isNotEmpty()) {
                    append("Menunggu konfirmasi Sampah Sistem Android (${trashUris.size} foto/video galeri, otomatis terhapus 30 hari).")
                }
            }.trim().ifEmpty { null }

            val err = if (blockedCount > 0 || spaceErrorCount > 0 || failedCount > 0) {
                buildString {
                    if (spaceErrorCount > 0) append("$spaceErrorCount item batal (ruang kosong tidak cukup, perlu +16 MB cadangan). ")
                    if (blockedCount > 0) append("$blockedCount item diblokir aturan keamanan. ")
                    if (failedCount > 0) append("$failedCount item gagal dipindahkan. ")
                    if (lastReason != null) append(lastReason)
                }.trim()
            } else {
                null
            }

            _uiState.update {
                it.copy(
                    isCleaning = false,
                    deleteOperationState = if (trashUris.isNotEmpty()) {
                        DeleteOperationState.AWAITING_CONFIRMATION
                    } else if (movedCount > 0) {
                        DeleteOperationState.SUCCESS
                    } else {
                        DeleteOperationState.FAILED
                    },
                    resultMessage = summary,
                    errorMessage = err,
                    errorShakeTrigger = if (err != null) it.errorShakeTrigger + 1 else it.errorShakeTrigger,
                    pendingTrashUris = trashUris.distinct(),
                    pendingTrashRequestId = if (trashUris.isNotEmpty()) System.currentTimeMillis() else it.pendingTrashRequestId,
                    selectedIds = emptySet(),
                )
            }
            if (movedCount > 0 && trashUris.isEmpty()) {
                scanCurrentPlatform(isRefresh = true)
            }
        }
    }

    fun onSystemTrashConfirmed(confirmed: Boolean) {
        val count = _uiState.value.pendingTrashUris.size
        _uiState.update {
            it.copy(
                pendingTrashUris = emptyList(),
                deleteOperationState = if (confirmed) DeleteOperationState.SUCCESS else DeleteOperationState.CANCELLED,
                resultMessage = if (confirmed) {
                    "$count media galeri dipindahkan ke Sampah Sistem Android (otomatis terhapus 30 hari)."
                } else {
                    "Pemindahan ke Sampah Sistem dibatalkan. Tidak ada media yang berubah."
                },
                errorMessage = null,
            )
        }
        if (confirmed) {
            scanCurrentPlatform(isRefresh = true)
        }
    }

    fun onSystemTrashLaunchFailed(reason: String) {
        _uiState.update {
            it.copy(
                pendingTrashUris = emptyList(),
                deleteOperationState = DeleteOperationState.FAILED,
                errorMessage = reason,
                errorShakeTrigger = it.errorShakeTrigger + 1,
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
                val result = socialMediaScanner.clean(
                    platform = state.activePlatform,
                    items = targets,
                )
                val opState = DeleteOperationStateResolver.resolveAfterEngineExecution(
                    deletedCount = result.deletedItemsCount,
                    skippedCount = result.skippedItemsCount,
                    failedCount = result.failedItemsCount,
                    pendingConfirmationCount = result.requiresUserConfirmationUris.size,
                )
                val deletedText = ByteSizeFormatter.format(result.reportedBytesDeleted)
                val statFsNote = if (result.measuredStorageDeltaBytes > 0L) {
                    " • Delta ruang sistem (StatFs): +${ByteSizeFormatter.format(result.measuredStorageDeltaBytes)}"
                } else {
                    ""
                }

                val resultMsg = when (opState) {
                    DeleteOperationState.AWAITING_CONFIRMATION ->
                        "Menunggu konfirmasi hapus Android (${result.requiresUserConfirmationUris.size} media ${state.activePlatform.label})..."

                    DeleteOperationState.SUCCESS ->
                        "Plong! $deletedText media ${state.activePlatform.label} terverifikasi terhapus$statFsNote ✨"

                    DeleteOperationState.PARTIAL -> buildString {
                        if (result.deletedItemsCount > 0) {
                            append("$deletedText (${result.deletedItemsCount} item) terverifikasi terhapus$statFsNote. ")
                        }
                        if (result.unsupportedNonMediaCount > 0) {
                            append("${result.unsupportedNonMediaCount} dokumen non-media butuh izin folder SAF. ")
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
                        "${result.unsupportedNonMediaCount} file non-media tidak didukung dialog MediaStore. Berikan izin folder SAF ${state.activePlatform.label} di atas ya."
                    } else {
                        "Belum ada media yang berhasil dihapus (${result.failedItemsCount} gagal). Pastikan izin folder masih aktif ya."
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

                if (opState != DeleteOperationState.AWAITING_CONFIRMATION) {
                    scanCurrentPlatform()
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
                        errorMessage = "Sebagian media belum bisa dihapus. Pastikan izin folder masih aktif ya.",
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
                        "$totalDeleted media ${current.activePlatform.label} berhasil dihapus setelah konfirmasi, sebagian gagal/dilewati."
                    } else {
                        "Plong! $totalDeleted media ${current.activePlatform.label} berhasil dihapus setelah konfirmasi ✨"
                    },
                    errorMessage = null,
                )
            }
            scanCurrentPlatform()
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
                scanCurrentPlatform()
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
