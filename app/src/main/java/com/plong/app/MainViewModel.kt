package com.plong.app

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.core.designsystem.theme.PlongThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class AppStartupState(
    val isLoaded: Boolean = false,
    val themeMode: PlongThemeMode = PlongThemeMode.SYSTEM,
    val hasCompletedOnboarding: Boolean = false,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    preferencesDataSource: PlongPreferencesDataSource,
) : ViewModel() {

    val startupState: StateFlow<AppStartupState> = preferencesDataSource.preferencesFlow
        .map { prefs ->
            AppStartupState(
                isLoaded = true,
                themeMode = PlongThemeMode.fromPreferenceValue(prefs.themeMode),
                hasCompletedOnboarding = prefs.hasCompletedOnboarding,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppStartupState(),
        )
}
