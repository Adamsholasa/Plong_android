package com.plong.feature.deepclean

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.permission.MediaPermissionSnapshot
import com.plong.engine.scanner.compress.CompressiblePhotoItem
import com.plong.engine.scanner.compress.CompressionSavingsSummary
import com.plong.engine.scanner.compress.PhotoCompressionOutcome
import com.plong.engine.scanner.compress.PhotoCompressionPreset
import com.plong.engine.scanner.compress.PhotoCompressor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@Immutable
data class CompressPhotosUiState(
    val selectedPreset: PhotoCompressionPreset = PhotoCompressionPreset.BALANCED,
    val mediaPermission: MediaPermissionSnapshot = MediaPermissionSnapshot.UNKNOWN_DENIED,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val photos: List<CompressiblePhotoItem> = emptyList(),
    val previewPhoto: CompressiblePhotoItem? = null,
    val isPreviewLoading: Boolean = false,
    val previewSummary: CompressionSavingsSummary? = null,
    val previewOriginalThumbBytes: ByteArray? = null,
    val previewCompressedThumbBytes: ByteArray? = null,
    val isCompressing: Boolean = false,
    val lastSavedOutcome: PhotoCompressionOutcome.SavedCopy? = null,
    val resultMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingTrashUris: List<Uri> = emptyList(),
    val pendingTrashRequestId: Long = 0L,
) {
    val totalEligibleBytes: Long get() = photos.sumOf { it.sizeBytes }
}

@HiltViewModel
class CompressPhotosViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val photoCompressor: PhotoCompressor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CompressPhotosUiState(
            mediaPermission = MediaPermissionPolicy.inspectCurrent(context),
        ),
    )
    val uiState: StateFlow<CompressPhotosUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var previewJob: Job? = null

    init {
        scanPhotos()
    }

    fun refreshPermissionsAndScanIfNeeded() {
        val prev = _uiState.value.mediaPermission
        val latest = MediaPermissionPolicy.inspectCurrent(context)
        if (latest != prev) {
            _uiState.update { it.copy(mediaPermission = latest) }
            scanPhotos(isRefresh = true)
        }
    }

    fun scanPhotos(isRefresh: Boolean = false) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val permission = MediaPermissionPolicy.inspectCurrent(context)
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    mediaPermission = permission,
                    errorMessage = null,
                )
            }
            try {
                val items = if (permission.isDenied) {
                    emptyList()
                } else {
                    photoCompressor.scanCompressiblePhotos()
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        photos = items,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = "Gagal membaca daftar foto. Pastikan izin media aktif ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun selectPreset(preset: PhotoCompressionPreset) {
        if (_uiState.value.selectedPreset == preset) return
        _uiState.update {
            it.copy(
                selectedPreset = preset,
                previewSummary = null,
                previewOriginalThumbBytes = null,
                previewCompressedThumbBytes = null,
            )
        }
        val active = _uiState.value.previewPhoto
        if (active != null) {
            loadPreview(active, preset)
        }
    }

    fun openPreview(item: CompressiblePhotoItem) {
        _uiState.update {
            it.copy(
                previewPhoto = item,
                previewSummary = null,
                previewOriginalThumbBytes = null,
                previewCompressedThumbBytes = null,
                errorMessage = null,
            )
        }
        loadPreview(item, _uiState.value.selectedPreset)
    }

    fun closePreview() {
        previewJob?.cancel()
        _uiState.update {
            it.copy(
                previewPhoto = null,
                previewSummary = null,
                previewOriginalThumbBytes = null,
                previewCompressedThumbBytes = null,
                isPreviewLoading = false,
            )
        }
    }

    private fun loadPreview(item: CompressiblePhotoItem, preset: PhotoCompressionPreset) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPreviewLoading = true,
                    previewSummary = null,
                    previewOriginalThumbBytes = null,
                    previewCompressedThumbBytes = null,
                )
            }
            try {
                val preview = photoCompressor.previewCompressionWithVisuals(item, preset)
                _uiState.update {
                    it.copy(
                        isPreviewLoading = false,
                        previewSummary = preview?.summary,
                        previewOriginalThumbBytes = preview?.originalThumbBytes,
                        previewCompressedThumbBytes = preview?.compressedThumbBytes,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isPreviewLoading = false,
                        errorMessage = "Gagal menghitung estimasi kompresi foto ini.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun compressPreviewPhoto() {
        val state = _uiState.value
        val item = state.previewPhoto ?: return
        if (state.isCompressing) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCompressing = true,
                    errorMessage = null,
                    resultMessage = null,
                )
            }
            try {
                when (val outcome = photoCompressor.compressAndSaveCopy(item, state.selectedPreset)) {
                    is PhotoCompressionOutcome.SavedCopy -> {
                        val savedText = ByteSizeFormatter.format(outcome.summary.savedBytes)
                        val percentText = String.format(Locale.US, "%.1f%%", outcome.summary.savedPercent)
                        val afterText = ByteSizeFormatter.format(outcome.summary.compressedBytes)
                        _uiState.update {
                            it.copy(
                                isCompressing = false,
                                previewPhoto = null,
                                previewSummary = null,
                                previewOriginalThumbBytes = null,
                                previewCompressedThumbBytes = null,
                                lastSavedOutcome = outcome,
                                resultMessage = "Salinan baru tersimpan: ${outcome.savedDisplayName} ($afterText, hemat $savedText / $percentText). Foto asli tetap aman.",
                                errorMessage = null,
                            )
                        }
                    }

                    is PhotoCompressionOutcome.NotSmaller -> {
                        val orig = ByteSizeFormatter.format(outcome.summary.originalBytes)
                        val est = ByteSizeFormatter.format(outcome.summary.compressedBytes)
                        _uiState.update {
                            it.copy(
                                isCompressing = false,
                                previewSummary = outcome.summary,
                                errorMessage = "Hasil kompresi ($est) tidak lebih kecil dari asli ($orig). Tidak ada salinan disimpan.",
                                errorShakeTrigger = it.errorShakeTrigger + 1,
                            )
                        }
                    }

                    is PhotoCompressionOutcome.Failed -> {
                        _uiState.update {
                            it.copy(
                                isCompressing = false,
                                errorMessage = outcome.reason,
                                errorShakeTrigger = it.errorShakeTrigger + 1,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isCompressing = false) }
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCompressing = false,
                        errorMessage = "Gagal menyimpan salinan kompresi foto.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun requestTrashOriginalFromLastSaved() {
        val last = _uiState.value.lastSavedOutcome ?: return
        val uri = runCatching { Uri.parse(last.originalItem.uriString) }.getOrNull() ?: return
        _uiState.update {
            it.copy(
                pendingTrashUris = listOf(uri),
                pendingTrashRequestId = System.currentTimeMillis(),
            )
        }
    }

    fun onSystemTrashConfirmed(confirmed: Boolean) {
        val trashedName = _uiState.value.lastSavedOutcome?.originalItem?.name.orEmpty()
        _uiState.update {
            it.copy(
                pendingTrashUris = emptyList(),
                lastSavedOutcome = if (confirmed) null else it.lastSavedOutcome,
                resultMessage = if (confirmed) {
                    "Foto asli ($trashedName) dipindahkan ke Sampah Sistem Android (otomatis terhapus 30 hari). Salinan hemat tetap tersimpan."
                } else {
                    "Pemindahan foto asli dibatalkan. Foto asli & salinan sama-sama tetap aman."
                },
                errorMessage = null,
            )
        }
        if (confirmed) {
            scanPhotos(isRefresh = true)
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

    fun dismissLastSavedCard() {
        _uiState.update { it.copy(lastSavedOutcome = null) }
    }

    override fun onCleared() {
        scanJob?.cancel()
        previewJob?.cancel()
        super.onCleared()
    }
}
