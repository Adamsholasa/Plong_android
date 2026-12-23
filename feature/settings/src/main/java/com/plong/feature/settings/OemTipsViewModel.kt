package com.plong.feature.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plong.core.common.oem.OemDetector
import com.plong.core.common.oem.OemType
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.PrivilegeEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OemTipGuide(
    val oemType: OemType,
    val title: String,
    val subtitle: String,
    val steps: List<String>,
)

@Immutable
data class OemTipsUiState(
    val detectedOem: OemType = OemDetector.detectCurrent(),
    val guides: List<OemTipGuide> = emptyList(),
)

object OemTipsProvider {
    fun buildOrderedGuides(detectedOem: OemType): List<OemTipGuide> {
        val allGuides = listOf(
            OemTipGuide(
                oemType = OemType.XIAOMI,
                title = "Xiaomi / Redmi / POCO",
                subtitle = "HyperOS / MIUI",
                steps = listOf(
                    "Buka Info Aplikasi Plong → Penghemat baterai → pilih 'Tidak ada pembatasan'.",
                    "Buka Pengaturan → Perlindungan privasi → Izin khusus → Akses penggunaan → aktifkan Plong.",
                    "Jika ingin pembersihan berjalan stabil tanpa dihentikan sistem, aktifkan Mulai Otomatis (Autostart) untuk Plong.",
                ),
            ),
            OemTipGuide(
                oemType = OemType.INFINIX_TRANSSION,
                title = "Infinix / Tecno / itel",
                subtitle = "XOS / HiOS",
                steps = listOf(
                    "Buka Pengaturan → Privasi → Akses penggunaan khusus → aktifkan Plong.",
                    "Di aplikasi Phone Master → Pengelolaan mulai otomatis → izinkan Plong agar pemindaian tidak dihentikan di tengah jalan.",
                    "Pada pengaturan Baterai / Marathon Power, kecualikan Plong dari optimasi paksa.",
                ),
            ),
            OemTipGuide(
                oemType = OemType.OPPO_COLOROS,
                title = "Oppo / Realme / OnePlus",
                subtitle = "ColorOS / Realme UI",
                steps = listOf(
                    "Buka Pengaturan → Privasi / Aplikasi → Akses penggunaan → aktifkan Plong.",
                    "Masuk ke Info Aplikasi Plong → Penggunaan baterai → aktifkan 'Izinkan aktivitas latar belakang'.",
                    "Untuk akses folder WhatsApp/Telegram di Android 11+, pastikan memilih folder Media saat dialog SAF muncul.",
                ),
            ),
            OemTipGuide(
                oemType = OemType.OTHER,
                title = "Android Standar & Merek Lain",
                subtitle = "AOSP / Samsung / Pixel / Vivo",
                steps = listOf(
                    "Buka Pengaturan → Aplikasi → Akses aplikasi khusus → Akses penggunaan → aktifkan Plong.",
                    "Di Info Aplikasi → Baterai, pilih 'Tidak dibatasi' bila pemindaian file besar sering terpotong.",
                ),
            ),
        )

        return allGuides.sortedByDescending { it.oemType == detectedOem }
    }
}

@HiltViewModel
class OemTipsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val privilegeEngine: PrivilegeEngine,
) : ViewModel() {

    private val detected = OemDetector.detectCurrent()
    private val _uiState = MutableStateFlow(
        OemTipsUiState(
            detectedOem = detected,
            guides = OemTipsProvider.buildOrderedGuides(detected),
        ),
    )
    val uiState: StateFlow<OemTipsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesDataSource.setHasSeenOemTips(true)
        }
    }

    fun createUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createAppInfoIntent(): Intent = privilegeEngine.createAppInfoIntent(context.packageName)
}
