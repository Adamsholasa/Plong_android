package com.plong.feature.settings

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.coroutines.runCatchingCancellable
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.permission.MediaPermissionSnapshot
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.shizuku.ShizukuAvailability
import com.plong.engine.privilege.shizuku.ShizukuController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class SafGrantStatus {
    ACTIVE,
    REVOKED_OR_READ_ONLY,
    NOT_CONFIGURED,
}

enum class SafTargetPlatform(
    val label: String,
    val defaultRelativePath: String,
) {
    WHATSAPP("WhatsApp", "Android/media/com.whatsapp/WhatsApp/Media"),
    TELEGRAM("Telegram", "Android/media/org.telegram.messenger/Telegram"),
}

@Immutable
data class PermissionsUiState(
    val mediaSnapshot: MediaPermissionSnapshot = MediaPermissionSnapshot.UNKNOWN_DENIED,
    val hasUsageAccess: Boolean = false,
    val isRestrictedSettingsApplicable: Boolean = MediaPermissionPolicy.isRestrictedSettingsApplicable(),
    val waSafUri: String? = null,
    val waSafStatus: SafGrantStatus = SafGrantStatus.NOT_CONFIGURED,
    val tgSafUri: String? = null,
    val tgSafStatus: SafGrantStatus = SafGrantStatus.NOT_CONFIGURED,
    val isShizukuToggleEnabled: Boolean = false,
    val shizukuAvailability: ShizukuAvailability = ShizukuAvailability.NOT_INSTALLED,
    val feedbackMessage: String? = null,
    val errorShakeTrigger: Int = 0,
) {
    val isShizukuEffectiveActive: Boolean
        get() = isShizukuToggleEnabled && shizukuAvailability == ShizukuAvailability.READY
}

/**
 * ViewModel for Pusat Izin (`settings/permissions`, FR-23).
 * Refreshes every permission status live on ON_RESUME without adding new module dependencies.
 */
@HiltViewModel
class PermissionsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val shizukuController: ShizukuController,
    private val privilegeEngine: PrivilegeEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PermissionsUiState())
    val uiState: StateFlow<PermissionsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                preferencesDataSource.preferencesFlow,
                shizukuController.availability,
            ) { prefs, shizukuStatus ->
                prefs to shizukuStatus
            }.collect { (prefs, shizukuStatus) ->
                _uiState.update { state ->
                    state.copy(
                        waSafUri = prefs.waSafTreeUri,
                        waSafStatus = evaluateSafStatus(prefs.waSafTreeUri),
                        tgSafUri = prefs.tgSafTreeUri,
                        tgSafStatus = evaluateSafStatus(prefs.tgSafTreeUri),
                        isShizukuToggleEnabled = prefs.isShizukuEnabled,
                        shizukuAvailability = shizukuStatus,
                    )
                }
            }
        }
        refreshAll()
    }

    fun refreshAll() {
        val mediaSnapshot = MediaPermissionPolicy.inspectCurrent(context)
        val usageAccess = checkUsageStatsPermission()
        val shizukuStatus = shizukuController.refreshAvailability()
        _uiState.update { state ->
            state.copy(
                mediaSnapshot = mediaSnapshot,
                hasUsageAccess = usageAccess,
                waSafStatus = evaluateSafStatus(state.waSafUri),
                tgSafStatus = evaluateSafStatus(state.tgSafUri),
                shizukuAvailability = shizukuStatus,
            )
        }
    }

    fun onMediaPermissionResult() {
        val mediaSnapshot = MediaPermissionPolicy.inspectCurrent(context)
        _uiState.update { state ->
            state.copy(
                mediaSnapshot = mediaSnapshot,
                feedbackMessage = when {
                    mediaSnapshot.isFullAccess -> "Izin media penuh sudah aktif."
                    mediaSnapshot.isPartialAccess -> "Akses media terbatas aktif. Kamu bisa buka Pengaturan App untuk izin penuh."
                    else -> "Izin media belum diberikan. Sebagian file bersama belum bisa dipindai."
                },
                errorShakeTrigger = if (mediaSnapshot.isDenied) state.errorShakeTrigger + 1 else state.errorShakeTrigger,
            )
        }
    }

    fun onSafTreeResult(platform: SafTargetPlatform, uri: Uri?) {
        if (uri == null) {
            _uiState.update {
                it.copy(
                    feedbackMessage = "Pemilihan folder ${platform.label} dibatalkan.",
                    errorShakeTrigger = it.errorShakeTrigger + 1,
                )
            }
            return
        }

        viewModelScope.launch {
            val granted = withContext(ioDispatcher) {
                runCatchingCancellable {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                    true
                }.getOrDefault(false)
            }

            if (!granted) {
                _uiState.update {
                    it.copy(
                        feedbackMessage = "Gagal menyimpan izin permanen folder ${platform.label}. Coba pilih ulang foldernya ya.",
                        errorShakeTrigger = it.errorShakeTrigger + 1,
                    )
                }
                return@launch
            }

            when (platform) {
                SafTargetPlatform.WHATSAPP -> preferencesDataSource.setWaSafTreeUri(uri.toString())
                SafTargetPlatform.TELEGRAM -> preferencesDataSource.setTgSafTreeUri(uri.toString())
            }
            _uiState.update {
                it.copy(
                    feedbackMessage = "Folder ${platform.label} tersambung. Tenang, database chat tetap dikunci aman.",
                )
            }
            refreshAll()
        }
    }

    fun createAppDetailsIntent(): Intent =
        MediaPermissionPolicy.createAppPermissionSettingsIntent(context.packageName)

    fun createUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createSafIntent(platform: SafTargetPlatform): Intent =
        privilegeEngine.createSafTreeIntent(platform.defaultRelativePath)

    private fun checkUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun evaluateSafStatus(savedUri: String?): SafGrantStatus {
        if (savedUri.isNullOrBlank()) return SafGrantStatus.NOT_CONFIGURED
        val persisted = runCatching {
            context.contentResolver.persistedUriPermissions
        }.getOrDefault(emptyList())
        val match = persisted.firstOrNull { perm ->
            perm.uri.toString() == savedUri
        } ?: return SafGrantStatus.REVOKED_OR_READ_ONLY
        return if (match.isReadPermission && match.isWritePermission) {
            SafGrantStatus.ACTIVE
        } else {
            SafGrantStatus.REVOKED_OR_READ_ONLY
        }
    }
}
