package com.plong.feature.sosmed

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.scanner.model.SocialMediaCategory
import com.plong.engine.scanner.model.SocialMediaItem
import com.plong.engine.scanner.model.SocialPlatform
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
    val allItems: List<SocialMediaItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val previewItem: SocialMediaItem? = null,
    val resultMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingConfirmationUris: List<Uri> = emptyList(),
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
            withContext(ioDispatcher) {
                runCatching {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                }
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

    fun deleteSelected() {
        val state = _uiState.value
        val targets = state.allItems.filter { it.id in state.selectedIds }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCleaning = true, errorMessage = null, resultMessage = null) }
            try {
                val result = socialMediaScanner.clean(
                    platform = state.activePlatform,
                    items = targets,
                )
                val deletedText = com.plong.core.common.format.ByteSizeFormatter.format(result.finalBytesFreed)
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        selectedIds = emptySet(),
                        resultMessage = "Plong! $deletedText media ${state.activePlatform.label} berhasil diusir ✨",
                        pendingConfirmationUris = result.requiresUserConfirmationUris,
                    )
                }
                scanCurrentPlatform()
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        errorMessage = "Sebagian media belum bisa dihapus. Pastikan izin folder masih aktif ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun onSystemDeleteConfirmed(success: Boolean) {
        _uiState.update { it.copy(pendingConfirmationUris = emptyList()) }
        if (success) {
            scanCurrentPlatform()
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }
}
