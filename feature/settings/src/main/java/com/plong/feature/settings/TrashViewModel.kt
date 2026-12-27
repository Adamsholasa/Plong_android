package com.plong.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.database.entity.QuarantineItemEntity
import com.plong.core.datastore.PlongPreferences
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.scanner.quarantine.QuarantinePolicy
import com.plong.engine.scanner.quarantine.QuarantineRepository
import com.plong.engine.scanner.quarantine.QuarantineRestoreResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class TrashItemUiModel(
    val entity: QuarantineItemEntity,
    val remainingDays: Int,
)

@Immutable
data class TrashUiState(
    val isLoading: Boolean = true,
    val items: List<TrashItemUiModel> = emptyList(),
    val totalSizeBytes: Long = 0L,
    val retentionDays: Int = PlongPreferences.DEFAULT_TRASH_RETENTION_DAYS,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val errorShakeTrigger: Int = 0,
)

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val quarantineRepository: QuarantineRepository,
    private val preferencesDataSource: PlongPreferencesDataSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TrashUiState())
    val uiState: StateFlow<TrashUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                quarantineRepository.observeItems(),
                quarantineRepository.observeTotalSizeBytes(),
                preferencesDataSource.preferencesFlow,
            ) { items, totalBytes, prefs ->
                val now = System.currentTimeMillis()
                Triple(
                    items.map { TrashItemUiModel(it, QuarantinePolicy.computeRemainingDays(it.expiresAt, now)) },
                    totalBytes,
                    prefs.trashRetentionDays,
                )
            }.collect { (uiItems, totalBytes, retention) ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        items = uiItems,
                        totalSizeBytes = totalBytes,
                        retentionDays = retention,
                    )
                }
            }
        }
    }

    fun onSelectRetentionDays(days: Int) {
        if (days !in PlongPreferences.ALLOWED_TRASH_RETENTION_DAYS) return
        // Optimistic UI update so the sliding segment pill responds instantly (<16ms).
        _uiState.update {
            it.copy(
                retentionDays = days,
                statusMessage = "Masa simpan karantina diubah ke $days hari (berlaku untuk item baru).",
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            preferencesDataSource.setTrashRetentionDays(days)
        }
    }

    fun onRestoreItem(itemId: Long) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            val result = quarantineRepository.restore(itemId)
            when (result) {
                is QuarantineRestoreResult.Success -> {
                    val renameNote = if (result.renamedDueToCollision) {
                        " (diberi nama '${result.restoredDisplayName}' karena nama lama sudah terpakai)"
                    } else {
                        ""
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "Berhasil dipulihkan: ${result.restoredDisplayName}$renameNote.",
                        )
                    }
                }

                is QuarantineRestoreResult.PermissionRevoked -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = result.reason,
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }

                is QuarantineRestoreResult.ParentMissing -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = result.reason,
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }

                is QuarantineRestoreResult.MissingQuarantineFile -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = result.reason,
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }

                is QuarantineRestoreResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = result.reason,
                            errorShakeTrigger = it.errorShakeTrigger + 1,
                        )
                    }
                }
            }
        }
    }

    fun onDeletePermanently(itemId: Long) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            val ok = quarantineRepository.deletePermanently(itemId)
            _uiState.update {
                if (ok) {
                    it.copy(isBusy = false, statusMessage = "Item berhasil dihapus permanen.")
                } else {
                    it.copy(
                        isBusy = false,
                        errorMessage = "Gagal menghapus permanen item karantina.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }

    fun onEmptyQuarantine() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            val result = quarantineRepository.purgeAll()
            _uiState.update {
                val freed = ByteSizeFormatter.format(result.freedBytes)
                if (result.failedCount == 0 && result.skippedSafetyCount == 0) {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Karantina dikosongkan (${result.purgedCount} item, $freed dilegakan).",
                    )
                } else {
                    it.copy(
                        isBusy = false,
                        statusMessage = if (result.purgedCount > 0) {
                            "${result.purgedCount} item ($freed) berhasil dihapus."
                        } else {
                            null
                        },
                        errorMessage = "${result.failedCount + result.skippedSafetyCount} item dilewati/gagal demi keamanan.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
            }
        }
    }
}
