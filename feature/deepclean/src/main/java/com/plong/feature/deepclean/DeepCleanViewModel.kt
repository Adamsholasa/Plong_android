package com.plong.feature.deepclean

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.datastore.PlongPreferences
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.scanner.deep.DeepCleanScanner
import com.plong.engine.scanner.model.DeepCleanCategory
import com.plong.engine.scanner.model.DeepCleanItem
import dagger.hilt.android.lifecycle.HiltViewModel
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
    val allItems: List<DeepCleanItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val resultMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
    val pendingConfirmationUris: List<Uri> = emptyList(),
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
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val deepCleanScanner: DeepCleanScanner,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DeepCleanUiState())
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
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    errorMessage = null,
                )
            }
            try {
                val items = deepCleanScanner.scanAll(largeFileThresholdMb = thresholdMb)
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
            _uiState.update { it.copy(isCleaning = true, errorMessage = null, resultMessage = null) }
            try {
                val result = deepCleanScanner.clean(targets)
                val freedLabel = ByteSizeFormatter.format(result.finalBytesFreed)
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        selectedIds = emptySet(),
                        resultMessage = "Plong! $freedLabel (${result.deletedItemsCount} item) berhasil diusir ✨",
                        pendingConfirmationUris = result.requiresUserConfirmationUris,
                    )
                }
                scan()
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isCleaning = false,
                        errorMessage = "Sebagian file belum bisa dihapus langsung oleh sistem.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun onSystemDeleteConfirmed(success: Boolean) {
        _uiState.update { it.copy(pendingConfirmationUris = emptyList()) }
        if (success) {
            scan()
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }
}
