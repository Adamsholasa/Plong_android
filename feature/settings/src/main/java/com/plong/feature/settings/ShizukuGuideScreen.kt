package com.plong.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import com.plong.engine.privilege.shizuku.ShizukuAvailability

@Composable
fun ShizukuGuideScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launchIntent = remember(state.shizukuAvailability) {
        viewModel.createLaunchShizukuIntent()
    }

    val isInstalled = state.shizukuAvailability != ShizukuAvailability.NOT_INSTALLED
    val isRunning = state.shizukuAvailability == ShizukuAvailability.PERMISSION_REQUIRED ||
        state.shizukuAvailability == ShizukuAvailability.READY
    val isPermitted = state.shizukuAvailability == ShizukuAvailability.READY

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SettingsTopBar(title = "Mode Shizuku", onBack = onBack)

        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "shizuku_status_card") {
                ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Aktifkan Mode Shizuku",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                PlongSquashToggle(
                                    checked = state.isShizukuEffectiveActive,
                                    onCheckedChange = viewModel::onToggleShizuku,
                                    contentDescription = "Toggle Mode Shizuku",
                                )
                            }

                            ShizukuStatusBadge(
                                isActive = state.isShizukuEffectiveActive,
                                availability = state.shizukuAvailability,
                            )

                            ShizukuChecklistRow("1. Aplikasi Shizuku terpasang", isInstalled)
                            ShizukuChecklistRow("2. Layanan Binder Shizuku berjalan", isRunning)
                            ShizukuChecklistRow("3. Izin Binder untuk Plong disetujui", isPermitted)

                            state.shizukuFeedbackMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                PlongPrimaryPillButton(
                                    text = "Cek Ulang Status",
                                    onClick = viewModel::refreshShizukuStatus,
                                    modifier = Modifier.weight(1f),
                                )
                                if (launchIntent != null) {
                                    OutlinedButton(
                                        onClick = { runCatching { context.startActivity(launchIntent) } },
                                        shape = LiquidGlassPillShape,
                                    ) {
                                        Text("Buka Shizuku")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "shizuku_steps_card") {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Panduan Ringkas Power-User",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val steps = listOf(
                            "1. Pasang aplikasi Shizuku resmi (opsional — tidak perlu root).",
                            "2. Aktifkan Wireless Debugging di Opsi Pengembang, lalu mulai layanan Shizuku.",
                            "3. Kembali ke Plong dan nyalakan toggle Mode Shizuku di atas, lalu pilih 'Izinkan selalu'.",
                            "4. Jika sewaktu-waktu Shizuku mati, Plong otomatis kembali ke Mode Standar tanpa crash.",
                        )
                        steps.forEach { step ->
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuChecklistRow(label: String, passed: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (passed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (passed) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
