package com.plong.feature.deepclean

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.scanner.analyzer.StorageAnalysisResult
import com.plong.engine.scanner.analyzer.StorageAnalyzer
import com.plong.engine.scanner.analyzer.StorageCategoryType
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

enum class AnalyzerTab(val label: String) {
    CATEGORIES("Kategori"),
    APPS("Aplikasi"),
}

@Immutable
data class StorageAnalyzerUiState(
    val activeTab: AnalyzerTab = AnalyzerTab.CATEGORIES,
    val isLoading: Boolean = true,
    val result: StorageAnalysisResult? = null,
    val selectedCategory: StorageCategoryType? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
)

@HiltViewModel
class StorageAnalyzerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storageAnalyzer: StorageAnalyzer,
    private val privilegeEngine: PrivilegeEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StorageAnalyzerUiState())
    val uiState: StateFlow<StorageAnalyzerUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    init {
        refresh()
    }

    fun selectTab(tab: AnalyzerTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectCategory(type: StorageCategoryType?) {
        _uiState.update { state ->
            state.copy(
                selectedCategory = if (state.selectedCategory == type) null else type,
            )
        }
    }

    fun refresh() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val analysis = storageAnalyzer.analyze()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        result = analysis,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Gagal menganalisis penyimpanan. Coba ulangi beberapa saat lagi.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun createAppInfoIntent(packageName: String): Intent =
        privilegeEngine.createAppInfoIntent(packageName)

    fun createAppPermissionSettingsIntent(): Intent =
        MediaPermissionPolicy.createAppPermissionSettingsIntent(context.packageName)

    fun createUsageAccessIntent(): Intent =
        storageAnalyzer.createUsageAccessIntent()

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }
}
