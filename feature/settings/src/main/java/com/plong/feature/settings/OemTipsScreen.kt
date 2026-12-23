package com.plong.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import com.plong.core.designsystem.theme.PlongTheme

@Composable
fun OemTipsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OemTipsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SettingsTopBar(title = "Tips HP Kamu", onBack = onBack)

        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "oem_quick_shortcuts") {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Terdeteksi: ${state.detectedOem.displayName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "ROM ${state.detectedOem.romName} punya manajemen baterai ketat. Ikuti panduan di bawah biar Plong nggak ikut dimatikan di tengah jalan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PlongPrimaryPillButton(
                                text = "Akses Penggunaan",
                                onClick = {
                                    runCatching { context.startActivity(viewModel.createUsageAccessIntent()) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(viewModel.createAppInfoIntent()) }
                                },
                                shape = LiquidGlassPillShape,
                            ) {
                                Text("Info Plong")
                            }
                        }
                    }
                }
            }

            item(key = "restricted_settings_sideload_guide") {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Panduan Restricted Settings (Android 13–15)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Khusus APK yang di-install manual (sideload) di luar Play Store — jika sakelar Akses Penggunaan berwarna abu-abu:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        com.plong.core.common.permission.MediaPermissionPolicy.RESTRICTED_SETTINGS_GUIDE_STEPS
                            .forEachIndexed { index, step ->
                                Text(
                                    text = "${index + 1}. $step",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(viewModel.createAppInfoIntent()) }
                            },
                            shape = LiquidGlassPillShape,
                        ) {
                            Text("Buka Info Aplikasi Plong")
                        }
                    }
                }
            }

            items(
                items = state.guides,
                key = { it.oemType.name },
            ) { guide ->
                val isCurrentDevice = guide.oemType == state.detectedOem
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = guide.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = guide.subtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (isCurrentDevice) {
                                Box(
                                    modifier = Modifier
                                        .clip(LiquidGlassPillShape)
                                        .background(PlongTheme.colors.safeBadgeContainer)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "HP Kamu",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PlongTheme.colors.safeBadgeContent,
                                    )
                                }
                            }
                        }
                        guide.steps.forEachIndexed { index, step ->
                            Text(
                                text = "${index + 1}. $step",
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
