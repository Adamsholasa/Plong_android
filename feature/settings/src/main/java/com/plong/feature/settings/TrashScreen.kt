package com.plong.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.database.model.QuarantineSourceType
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.HoldToConfirmButton
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.withTabularNums

private val RETENTION_OPTIONS = listOf(7, 14, 30)

/**
 * Local Quarantine / Temporary Trash screen (`settings/trash`, FR-25).
 * Mandatory Hold-to-Confirm (1.2s) protects every permanent deletion and empty-all action.
 */
@Composable
fun TrashScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrashViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            SettingsTopBar(title = "Karantina", onBack = onBack)

            LazyColumn(
                contentPadding = PaddingValues(
                    top = 6.dp,
                    bottom = if (state.items.isNotEmpty()) 136.dp else 36.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "trash_honest_info") {
                    SafetyReassuranceBadge(
                        text = "Foto & video galeri publik masuk ke Sampah Sistem Android (30 hari)",
                    )
                }

                item(key = "trash_retention_card") {
                    RetentionPickerCard(
                        selectedDays = state.retentionDays,
                        totalItems = state.items.size,
                        totalSizeBytes = state.totalSizeBytes,
                        onSelectDays = viewModel::onSelectRetentionDays,
                    )
                }

                state.statusMessage?.let { msg ->
                    item(key = "trash_status") {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = PlongTheme.colors.safeBadgeContent,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    item(key = "trash_error") {
                        ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                            LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }

                when {
                    state.isLoading -> {
                        items(count = 3, key = { "trash_skel_$it" }) {
                            LiquidGlassSkeletonRow()
                        }
                    }

                    state.items.isEmpty() -> {
                        item(key = "trash_empty") {
                            PlongEmptyStateCard(
                                title = "Karantina lagi kosong nih ✨",
                                subtitle = "File lokal & dokumen SAF yang kamu pindahkan ke Karantina akan muncul di sini sebelum terhapus otomatis.",
                            )
                        }
                    }

                    else -> {
                        items(
                            items = state.items,
                            key = { it.entity.id },
                        ) { uiItem ->
                            TrashItemCard(
                                uiItem = uiItem,
                                enabled = !state.isBusy,
                                onRestore = { viewModel.onRestoreItem(uiItem.entity.id) },
                                onDeletePermanently = { viewModel.onDeletePermanently(uiItem.entity.id) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }

        // Sticky Empty Quarantine bar with mandatory Hold-to-Confirm (1.2s)
        if (state.items.isNotEmpty()) {
            LiquidGlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${state.items.size} item • ${ByteSizeFormatter.format(state.totalSizeBytes)} di Karantina lokal",
                        style = PlongTheme.numericTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HoldToConfirmButton(
                        label = "Tahan 1,2 dtk untuk Kosongkan Karantina",
                        holdingLabel = "Tahan terus sampai penuh...",
                        enabled = !state.isBusy,
                        onConfirmed = viewModel::onEmptyQuarantine,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun RetentionPickerCard(
    selectedDays: Int,
    totalItems: Int,
    totalSizeBytes: Long,
    onSelectDays: (Int) -> Unit,
) {
    val selectedIndex = RETENTION_OPTIONS.indexOf(selectedDays).coerceAtLeast(0)
    val reducedMotion = PlongTheme.isReducedMotion

    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoDelete,
                    contentDescription = "Masa Simpan Karantina",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Masa Simpan Otomatis",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (totalItems == 0) {
                            "Dibersihkan otomatis di latar tiap 24 jam"
                        } else {
                            "$totalItems item (${ByteSizeFormatter.format(totalSizeBytes)}) • auto-hapus tiap 24 jam"
                        },
                        style = PlongTheme.numericTypography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .padding(4.dp),
            ) {
                val segmentWidth = maxWidth / RETENTION_OPTIONS.size
                val indicatorOffset by animateDpAsState(
                    targetValue = segmentWidth * selectedIndex,
                    animationSpec = PlongMotionTokens.springOrReducedFade(
                        reducedMotion = reducedMotion,
                        springSpec = PlongMotionTokens.standardSpring(),
                    ),
                    label = "RetentionSegmentOffset",
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(segmentWidth)
                        .height(36.dp)
                        .clip(LiquidGlassPillShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RETENTION_OPTIONS.forEach { days ->
                        val selected = days == selectedDays
                        val interactionSource = remember { MutableInteractionSource() }
                        val textColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = PlongMotionTokens.springOrReducedFade(reducedMotion),
                            label = "RetentionLabelColor_$days",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(LiquidGlassPillShape)
                                .tactilePress(interactionSource)
                                .semantics {
                                    role = Role.RadioButton
                                    contentDescription = "Simpan $days hari"
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectDays(days) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$days Hari",
                                style = PlongTheme.numericTypography.labelLarge,
                                color = textColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashItemCard(
    uiItem: TrashItemUiModel,
    enabled: Boolean,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = uiItem.entity
    val originLabel = when (item.sourceType) {
        QuarantineSourceType.LOCAL_FILE -> "File Lokal"
        QuarantineSourceType.SAF_DOCUMENT -> "Dokumen SAF"
    }
    val expiryLabel = if (uiItem.remainingDays <= 0) {
        "Segera terhapus"
    } else {
        "Sisa ${uiItem.remainingDays} hari"
    }

    LiquidGlassSurface(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = item.originalDisplayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$originLabel • ${ByteSizeFormatter.format(item.sizeBytes)}",
                        style = PlongTheme.numericTypography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(LiquidGlassPillShape)
                        .background(
                            if (uiItem.remainingDays <= 1) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = expiryLabel,
                        style = MaterialTheme.typography.labelSmall.withTabularNums(),
                        color = if (uiItem.remainingDays <= 1) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onRestore,
                    enabled = enabled,
                    shape = LiquidGlassPillShape,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pulihkan")
                }

                HoldToConfirmButton(
                    label = "Tahan Hapus",
                    holdingLabel = "Tahan 1,2 dtk...",
                    enabled = enabled,
                    onConfirmed = onDeletePermanently,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
