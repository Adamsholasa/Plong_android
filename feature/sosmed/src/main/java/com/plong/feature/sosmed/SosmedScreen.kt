package com.plong.feature.sosmed

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.HoldToConfirmButton
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.engine.scanner.model.SocialMediaCategory
import com.plong.engine.scanner.model.SocialMediaItem
import com.plong.engine.scanner.model.SocialPlatform

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SosmedScreen(
    modifier: Modifier = Modifier,
    viewModel: SosmedViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        viewModel.onSafTreeResult(uri)
    }

    val deleteConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemDeleteConfirmed(result.resultCode == Activity.RESULT_OK)
    }

    val trashConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemTrashConfirmed(result.resultCode == Activity.RESULT_OK)
    }

    var lastLaunchedRequestId by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableLongStateOf(0L)
    }
    var lastLaunchedTrashRequestId by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableLongStateOf(0L)
    }

    LaunchedEffect(state.pendingTrashRequestId, state.pendingTrashUris) {
        if (
            state.pendingTrashUris.isNotEmpty() &&
            state.pendingTrashRequestId != lastLaunchedTrashRequestId
        ) {
            lastLaunchedTrashRequestId = state.pendingTrashRequestId
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                viewModel.onSystemTrashLaunchFailed(
                    "Sampah Sistem Android (createTrashRequest) hanya tersedia di Android 11 ke atas.",
                )
            } else {
                try {
                    val pendingIntent = MediaStore.createTrashRequest(
                        context.contentResolver,
                        state.pendingTrashUris,
                        true,
                    )
                    trashConfirmLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                    )
                } catch (_: android.content.ActivityNotFoundException) {
                    viewModel.onSystemTrashLaunchFailed(
                        "Dialog Sampah Sistem tidak tersedia di perangkat ini.",
                    )
                } catch (_: SecurityException) {
                    viewModel.onSystemTrashLaunchFailed(
                        "Izin sistem ditolak saat meminta pemindahan ke Sampah Sistem.",
                    )
                } catch (_: IllegalArgumentException) {
                    viewModel.onSystemTrashLaunchFailed(
                        "Sebagian file non-media tidak didukung Sampah Sistem MediaStore.",
                    )
                } catch (_: Exception) {
                    viewModel.onSystemTrashLaunchFailed(
                        "Gagal membuka dialog Sampah Sistem Android.",
                    )
                }
            }
        }
    }

    LaunchedEffect(state.pendingConfirmationRequestId, state.pendingConfirmationUris) {
        if (
            state.pendingConfirmationUris.isNotEmpty() &&
            state.pendingConfirmationRequestId != lastLaunchedRequestId
        ) {
            lastLaunchedRequestId = state.pendingConfirmationRequestId
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                viewModel.onSystemDeleteLaunchFailed(
                    "Dialog konfirmasi hapus MediaStore membutuhkan Android 11 ke atas.",
                )
            } else {
                try {
                    val pendingIntent = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        state.pendingConfirmationUris,
                    )
                    deleteConfirmLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                    )
                } catch (_: android.content.ActivityNotFoundException) {
                    viewModel.onSystemDeleteLaunchFailed(
                        "Dialog konfirmasi hapus sistem tidak tersedia di perangkat ini.",
                    )
                } catch (_: SecurityException) {
                    viewModel.onSystemDeleteLaunchFailed(
                        "Izin sistem ditolak saat meminta konfirmasi hapus media.",
                    )
                } catch (_: IllegalArgumentException) {
                    viewModel.onSystemDeleteLaunchFailed(
                        "Sebagian file non-media tidak didukung dialog hapus MediaStore.",
                    )
                } catch (_: Exception) {
                    viewModel.onSystemDeleteLaunchFailed(
                        "Gagal membuka dialog konfirmasi hapus dari sistem Android.",
                    )
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pembersih Sosmed",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Pisahkan media berat WhatsApp & Telegram",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = viewModel::toggleSearchExpanded) {
                    Icon(
                        imageVector = if (state.isSearchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (state.isSearchExpanded) "Tutup pencarian" else "Cari file sosmed",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            if (state.isSearchExpanded) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChanged,
                    placeholder = { Text("Cari nama file media...") },
                    singleLine = true,
                    shape = LiquidGlassPillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
            }

            // Segmented Platform Tabs (WhatsApp / Telegram)
            LiquidGlassSurface(
                shape = LiquidGlassPillShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SocialPlatform.entries.forEach { platform ->
                        val selected = state.activePlatform == platform
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(LiquidGlassPillShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                    },
                                )
                                .clickable { viewModel.selectPlatform(platform) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = platform.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hardcoded Safety Reassurance Banner (FR-11)
            SafetyReassuranceBadge(
                text = "Database chat (msgstore/Databases) dikunci aman & tidak pernah disentuh",
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // SAF Permission Header
            ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Izin Folder SAF",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isCurrentPlatformSafGranted) {
                                    "Akses folder ${state.activePlatform.label} aktif"
                                } else {
                                    "Beri izin folder ${state.activePlatform.label} (SAF)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = state.errorMessage
                                    ?: state.activePlatform.defaultSafRelativePath,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.errorMessage != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                safLauncher.launch(viewModel.createSafIntentForActivePlatform())
                            },
                            shape = LiquidGlassPillShape,
                        ) {
                            Text(if (state.isCurrentPlatformSafGranted) "Ubah" else "Pilih")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Category Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedCategory == null,
                    onClick = { viewModel.selectCategory(null) },
                    label = { Text("Semua") },
                )
                SocialMediaCategory.entries.forEach { category ->
                    FilterChip(
                        selected = state.selectedCategory == category,
                        onClick = { viewModel.selectCategory(category) },
                        label = { Text(category.label) },
                    )
                }
            }

            if (state.filteredItems.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.filteredItems.size} file • ${ByteSizeFormatter.format(state.filteredItems.sumOf { it.sizeBytes })}",
                        style = PlongTheme.numericTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = viewModel::toggleSelectAllVisible) {
                        val allSelected = state.filteredItems.all { it.id in state.selectedIds }
                        Text(if (allSelected) "Batal Pilih Semua" else "Pilih Semua")
                    }
                }
            }

            state.resultMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }

            if (state.failedItemNames.isNotEmpty()) {
                Text(
                    text = "Gagal dihapus (${state.failedItemNames.size}): ${state.failedItemNames.take(3).joinToString(", ")}" +
                        if (state.failedItemNames.size > 3) " +${state.failedItemNames.size - 3} lainnya" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.scanCurrentPlatform(isRefresh = true) },
                modifier = Modifier.weight(1f),
            ) {
                val visibleItems = state.filteredItems
                LazyColumn(
                    contentPadding = PaddingValues(top = 4.dp, bottom = 160.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.isLoading) {
                        items(count = 4, key = { "sosmed_skel_$it" }) {
                            LiquidGlassSkeletonRow()
                        }
                    } else if (visibleItems.isEmpty()) {
                        item(key = "sosmed_empty") {
                            PlongEmptyStateCard(
                                title = "Bersih banget, HP kamu lagi enteng ✨",
                                subtitle = if (state.isCurrentPlatformSafGranted) {
                                    "Tidak ada media ${state.activePlatform.label} yang cocok dengan filter ini."
                                } else {
                                    "Pilih folder Media ${state.activePlatform.label} di atas untuk memindai di Android 11+."
                                },
                                actionLabel = if (state.isCurrentPlatformSafGranted) "Scan Ulang" else "Pilih Folder",
                                onAction = {
                                    if (state.isCurrentPlatformSafGranted) {
                                        viewModel.scanCurrentPlatform()
                                    } else {
                                        safLauncher.launch(viewModel.createSafIntentForActivePlatform())
                                    }
                                },
                            )
                        }
                    } else {
                        items(
                            items = visibleItems,
                            key = { it.id },
                        ) { item ->
                            SocialMediaItemRow(
                                item = item,
                                checked = item.id in state.selectedIds,
                                onToggle = { viewModel.toggleSelection(item.id) },
                                onPreview = { viewModel.openPreview(item) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }

        // Sticky Hold-to-Confirm Delete Bar (FR-07 / US-03)
        if (state.selectedIds.isNotEmpty()) {
            LiquidGlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${state.selectedIds.size} item dipilih (${ByteSizeFormatter.format(state.selectedBytes)}) • Chat tetap aman",
                        style = PlongTheme.numericTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Foto & video galeri masuk ke Sampah Sistem Android (30 hari), file lainnya tersimpan di Karantina Plong.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = viewModel::moveSelectedToQuarantine,
                        enabled = !state.isCleaning,
                        shape = LiquidGlassPillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pindah ke Karantina")
                    }
                    HoldToConfirmButton(
                        label = "Tahan 1,2 dtk untuk Hapus Permanen",
                        holdingLabel = "Tahan terus sampai penuh...",
                        enabled = !state.isCleaning,
                        onConfirmed = viewModel::deleteSelected,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // Preview Bottom Sheet (FR-12)
    state.previewItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = viewModel::closePreview,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (item.category == SocialMediaCategory.IMAGE || item.category == SocialMediaCategory.STICKER_GIF) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(item.uriString)
                            .size(512)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${item.category.label} • ${ByteSizeFormatter.format(item.sizeBytes)}",
                    style = PlongTheme.numericTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = item.displayPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SocialMediaItemRow(
    item: SocialMediaItem,
    checked: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val interactionSource = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onPreview),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
            Spacer(modifier = Modifier.width(6.dp))

            // Downsampled thumbnail (NFR-03 memory-safe)
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                when (item.category) {
                    SocialMediaCategory.IMAGE, SocialMediaCategory.STICKER_GIF -> {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.uriString)
                                .size(128)
                                .crossfade(true)
                                .build(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    SocialMediaCategory.VIDEO -> Icon(
                        imageVector = Icons.Rounded.VideoFile,
                        contentDescription = "Video",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    SocialMediaCategory.VOICE_NOTE_AUDIO -> Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = "Voice Note",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = "Dokumen",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.category.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ByteSizeFormatter.format(item.sizeBytes),
                style = PlongTheme.numericTypography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
