package com.plong.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.app.navigation.PlongAppRoot
import com.plong.core.designsystem.theme.PlongTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val startupState by mainViewModel.startupState.collectAsStateWithLifecycle()
            PlongTheme(themeMode = startupState.themeMode) {
                PlongAppRoot(
                    isPreferencesLoaded = startupState.isLoaded,
                    hasCompletedOnboarding = startupState.hasCompletedOnboarding,
                )
            }
        }
    }
}
