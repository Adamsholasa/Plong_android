package com.plong.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.entity.CleanupHistoryEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class HistoryUiState(
    val isLoading: Boolean = true,
    val entries: List<CleanupHistoryEntity> = emptyList(),
    val totalBytesFreed: Long = 0L,
    val showClearConfirmDialog: Boolean = false,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val cleanupHistoryDao: CleanupHistoryDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                cleanupHistoryDao.observeAll(),
                cleanupHistoryDao.observeTotalBytesFreed(),
            ) { list, totalBytes ->
                list to totalBytes
            }.collect { (list, totalBytes) ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        entries = list,
                        totalBytesFreed = totalBytes,
                    )
                }
            }
        }
    }

    fun requestClearAll() {
        _uiState.update { it.copy(showClearConfirmDialog = true) }
    }

    fun dismissClearAll() {
        _uiState.update { it.copy(showClearConfirmDialog = false) }
    }

    fun confirmClearAll() {
        viewModelScope.launch {
            cleanupHistoryDao.clearAll()
            _uiState.update { it.copy(showClearConfirmDialog = false) }
        }
    }
}
