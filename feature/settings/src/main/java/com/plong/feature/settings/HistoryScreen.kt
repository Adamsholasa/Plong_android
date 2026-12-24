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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.RollingNumericText
import com.plong.core.designsystem.theme.PlongTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dateFormatter = remember {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SettingsTopBar(
            title = "Riwayat Pembersihan",
            onBack = onBack,
            trailing = {
                if (state.entries.isNotEmpty()) {
                    TextButton(onClick = viewModel::requestClearAll) {
                        Text("Bersihkan")
                    }
                }
            },
        )

        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Total Saved Summary Card
            item(key = "history_summary") {
                val split = remember(state.totalBytesFreed) {
                    ByteSizeFormatter.formatSplit(state.totalBytesFreed)
                }
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Total Ruang yang Pernah Dilegakan",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RollingNumericText(
                                text = split.value,
                                style = PlongTheme.numericTypography.displaySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = split.unit,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        Text(
                            text = "${state.entries.size} catatan lokal di perangkat",
                            style = PlongTheme.numericTypography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.isLoading) {
                items(count = 4, key = { "hist_skel_$it" }) {
                    LiquidGlassSkeletonRow()
                }
            } else if (state.entries.isEmpty()) {
                item(key = "hist_empty") {
                    PlongEmptyStateCard(
                        title = "Belum ada riwayat pembersihan",
                        subtitle = "Setelah kamu menjalankan Quick Clean, Sosmed, Deep Clean, atau Pendingin, catatannya bakal muncul rapi di sini.",
                    )
                }
            } else {
                items(
                    items = state.entries,
                    key = { it.id },
                ) { entry ->
                    HistoryEntryCard(
                        entry = entry,
                        formattedDate = dateFormatter.format(Date(entry.createdAt)),
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (state.showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissClearAll,
            title = { Text("Hapus Semua Riwayat?") },
            text = { Text("Catatan riwayat pembersihan di perangkat akan dikosongkan. File kamu tidak ikut terhapus.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmClearAll) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissClearAll) {
                    Text("Batal")
                }
            },
        )
    }
}

@Composable
private fun HistoryEntryCard(
    entry: CleanupHistoryEntity,
    formattedDate: String,
    modifier: Modifier = Modifier,
) {
    val categoryLabel = when (entry.category) {
        CleanupCategory.QUICK_CLEAN -> "Quick Clean"
        CleanupCategory.DEEP_CLEAN -> "Deep Clean"
        CleanupCategory.WHATSAPP -> "WhatsApp"
        CleanupCategory.TELEGRAM -> "Telegram"
        CleanupCategory.THERMAL_STOP -> "Pendingin HP"
    }
    val engineLabel = when (entry.engineUsed) {
        EngineType.STANDARD -> "Standar"
        EngineType.SHIZUKU -> "Shizuku"
    }
    val statusLabel = when (entry.status) {
        CleanupStatus.SUCCESS -> "Berhasil"
        CleanupStatus.PARTIAL -> "Sebagian"
        CleanupStatus.CANCELLED -> "Dibatalkan"
        CleanupStatus.FAILED -> "Gagal"
        CleanupStatus.UNKNOWN -> "Tidak Diketahui"
        CleanupStatus.ACTION_OPENED -> "Info Dibuka"
        CleanupStatus.STOP_CONFIRMED -> "Dihentikan"
        CleanupStatus.STOP_FAILED -> "Gagal Henti"
        CleanupStatus.STOP_UNKNOWN -> "Status Tidak Pasti"
    }

    LiquidGlassSurface(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = categoryLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (entry.category == CleanupCategory.THERMAL_STOP) {
                        when (entry.status) {
                            CleanupStatus.ACTION_OPENED -> "Aksi Manual"
                            CleanupStatus.STOP_FAILED -> "0 app"
                            CleanupStatus.STOP_UNKNOWN -> "Tidak Pasti"
                            else -> "${entry.itemsAffected} app"
                        }
                    } else {
                        ByteSizeFormatter.format(entry.bytesFreed)
                    },
                    style = PlongTheme.numericTypography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HistoryTag(text = engineLabel)
                HistoryTag(text = statusLabel)
                Text(
                    text = formattedDate,
                    style = PlongTheme.numericTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HistoryTag(text: String) {
    Box(
        modifier = Modifier
            .clip(LiquidGlassPillShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
