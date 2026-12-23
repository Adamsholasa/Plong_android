package com.plong.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.PrivilegeEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class WhitelistTab(val label: String) {
    FOLDERS("Folder"),
    APPS("Aplikasi"),
}

@Immutable
data class InstalledAppChoice(
    val packageName: String,
    val appName: String,
)

@Immutable
data class WhitelistUiState(
    val activeTab: WhitelistTab = WhitelistTab.FOLDERS,
    val whitelistUris: List<String> = emptyList(),
    val whitelistPackages: List<String> = emptyList(),
    val installedApps: List<InstalledAppChoice> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val showAppPickerSheet: Boolean = false,
)

@HiltViewModel
class WhitelistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val privilegeEngine: PrivilegeEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WhitelistUiState())
    val uiState: StateFlow<WhitelistUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesDataSource.preferencesFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        whitelistUris = prefs.whitelistUris.sorted(),
                        whitelistPackages = prefs.whitelistPackages.sorted(),
                    )
                }
            }
        }
    }

    fun selectTab(tab: WhitelistTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun createFolderPickerIntent(): Intent = privilegeEngine.createSafTreeIntent()

    fun addFolderUri(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            withContext(ioDispatcher) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            preferencesDataSource.addWhitelistUri(uri.toString())
        }
    }

    fun removeFolderUri(uri: String) {
        viewModelScope.launch {
            preferencesDataSource.removeWhitelistUri(uri)
        }
    }

    fun restoreFolderUri(uri: String) {
        viewModelScope.launch {
            preferencesDataSource.addWhitelistUri(uri)
        }
    }

    fun openAppPicker() {
        _uiState.update { it.copy(showAppPickerSheet = true) }
        if (_uiState.value.installedApps.isEmpty()) {
            loadLaunchableApps()
        }
    }

    fun closeAppPicker() {
        _uiState.update { it.copy(showAppPickerSheet = false) }
    }

    fun addPackage(packageName: String) {
        viewModelScope.launch {
            preferencesDataSource.addWhitelistPackage(packageName)
            _uiState.update { it.copy(showAppPickerSheet = false) }
        }
    }

    fun removePackage(packageName: String) {
        viewModelScope.launch {
            preferencesDataSource.removeWhitelistPackage(packageName)
        }
    }

    fun restorePackage(packageName: String) {
        viewModelScope.launch {
            preferencesDataSource.addWhitelistPackage(packageName)
        }
    }

    private fun loadLaunchableApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingInstalledApps = true) }
            val apps = withContext(ioDispatcher) {
                val pm = context.packageManager
                val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = runCatching {
                    pm.queryIntentActivities(launcherIntent, 0)
                }.getOrDefault(emptyList())

                resolveInfos
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == context.packageName) return@mapNotNull null
                        val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
                        InstalledAppChoice(packageName = pkg, appName = label)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.appName.lowercase() }
            }
            _uiState.update {
                it.copy(
                    installedApps = apps,
                    isLoadingInstalledApps = false,
                )
            }
        }
    }
}
