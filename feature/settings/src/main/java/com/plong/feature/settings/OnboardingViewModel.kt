package com.plong.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.datastore.PlongPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OnboardingUiState(
    val currentStep: Int = 0,
    val totalSteps: Int = 3,
    val isFinishing: Boolean = false,
) {
    val isLastStep: Boolean get() = currentStep >= totalSteps - 1
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferencesDataSource: PlongPreferencesDataSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun nextStep() {
        _uiState.update { state ->
            if (state.isLastStep) state else state.copy(currentStep = state.currentStep + 1)
        }
    }

    fun previousStep() {
        _uiState.update { state ->
            if (state.currentStep <= 0) state else state.copy(currentStep = state.currentStep - 1)
        }
    }

    fun goToStep(step: Int) {
        _uiState.update { state ->
            state.copy(currentStep = step.coerceIn(0, state.totalSteps - 1))
        }
    }

    fun completeOnboarding(onCompleted: () -> Unit) {
        if (_uiState.value.isFinishing) return
        _uiState.update { it.copy(isFinishing = true) }
        viewModelScope.launch {
            preferencesDataSource.setHasCompletedOnboarding(true)
            onCompleted()
        }
    }
}
