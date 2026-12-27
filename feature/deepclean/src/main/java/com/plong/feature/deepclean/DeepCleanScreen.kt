package com.plong.feature.deepclean

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.HoldToConfirmButton
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.PlongSlidingSegmentedBar
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.engine.scanner.deep.DeepCleanQuickFilter
import com.plong.engine.scanner.model.DeepCleanCategory
import com.plong.engine.scanner.model.DeepCleanItem

private val THRESHOLD_CHIPS_MB = listOf(50, 100, 250, 500)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeepCleanScreen(
    onOpenAnalyzer: () -> Unit = {},
    onOpenDuplicates: () -> Unit = {},
    onOpenCompress: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DeepCleanViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshMediaPermissionsOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mediaPermissions = androidx.compose.runtime.remember {
        com.plong.core.common.permission.MediaPermissionPolicy
            .requiredMediaPermissionsForApi(Build.VERSION.SDK_INT)
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        viewModel.onMediaPermissionResult(grants)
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
                        text = "Deep Clean",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Pilih manual file besar, folder kosong & residual",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = viewModel::toggleSearchExpanded) {
                    Icon(
                        imageVector = if (state.isSearchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (state.isSearchExpanded) "Tutup pencarian" else "Cari file",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            if (state.isSearchExpanded) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChanged,
                    placeholder = { Text("Cari nama file atau folder...") },
                    singleLine = true,
                    shape = LiquidGlassPillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
            }

            // Storage Analyzer, Duplicates & Photo Compress shortcut row (FR-26, FR-27, FR-28)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenAnalyzer),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PieChart,
                            contentDescription = "Storage Analyzer",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Analyzer",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Treemap",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenDuplicates),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Duplikat & Buram",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Duplikat",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Mirip/buram",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenCompress),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Compress,
                            contentDescription = "Kompres Foto",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Kompres",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Foto hemat",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Category Tabs (File Besar / Folder Kosong / Residual) — elastic sliding pill
            PlongSlidingSegmentedBar(
                labels = DeepCleanCategory.entries.map { it.label },
                selectedIndex = DeepCleanCategory.entries.indexOf(state.activeCategory).coerceAtLeast(0),
                onSelect = { index ->
                    DeepCleanCategory.entries.getOrNull(index)?.let(viewModel::selectCategory)
                },
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Honest scan scope & media permission banner (Phase 2E)
            if (state.mediaPermission.isDenied || state.mediaPermission.isPartialAccess) {
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (state.mediaPermission.isDenied) {
                                "Izin Media Diperlukan untuk File Besar"
                            } else {
                                "Akses Media Terbatas (Parsial)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.mediaPermission.scopeSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { mediaPermissionLauncher.launch(mediaPermissions) },
                                shape = LiquidGlassPillShape,
                            ) {
                                Text(
                                    if (state.mediaPermission.isDenied) "Berikan Izin" else "Pilih Ulang Media",
                                )
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            com.plong.core.common.permission.MediaPermissionPolicy
                                                .createAppPermissionSettingsIntent(context.packageName),
                                        )
                                    } catch (_: Exception) {
                                        // Settings activity unavailable
                                    }
                                },
                                shape = LiquidGlassPillShape,
                            ) {
                                Text("Pengaturan Izin")
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = state.mediaPermission.scopeSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }

            // Quick filter chips (Screenshot > 30/90 Hari & Video Besar, FR-28)
            if (state.activeCategory == DeepCleanCategory.LARGE_FILE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DeepCleanQuickFilter.entries.forEach { qf ->
                        FilterChip(
                            selected = state.quickFilter == qf,
                            onClick = { viewModel.selectQuickFilter(qf) },
                            label = { Text(qf.label, maxLines = 1) },
                        )
                    }
                }
            }

            // Threshold Chips for Large Files + Sorting Chips
            // Size threshold chips on their own clean row (when applicable)
            if (
                state.activeCategory == DeepCleanCategory.LARGE_FILE &&
                (state.quickFilter == DeepCleanQuickFilter.NONE || state.quickFilter == DeepCleanQuickFilter.LARGE_VIDEOS)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    THRESHOLD_CHIPS_MB.forEach { mb ->
                        FilterChip(
                            selected = state.thresholdMb == mb,
                            onClick = { viewModel.selectThresholdMb(mb) },
                            label = { Text(">${mb}MB") },
                        )
                    }
                }
            }

            // Dedicated Sort chips row so "Terbesar / Terbaru / Terlama" never clips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DeepCleanSortOption.entries.forEach { sort ->
                    FilterChip(
                        selected = state.sortOption == sort,
                        onClick = { viewModel.selectSort(sort) },
                        label = { Text(sort.label, maxLines = 1) },
                    )
                }
            }

            state.errorMessage?.let { msg ->
                ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }

            state.resultMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 4.dp),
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

            val visibleItems = state.visibleItems
            if (visibleItems.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${visibleItems.size} item • ${ByteSizeFormatter.format(visibleItems.sumOf { it.sizeBytes })}",
                        style = PlongTheme.numericTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = viewModel::toggleSelectAllVisible) {
                        val allSelected = visibleItems.all { it.id in state.selectedIds }
                        Text(if (allSelected) "Batal Pilih Semua" else "Pilih Semua")
                    }
                }
            }

            val reducedMotion = PlongTheme.isReducedMotion
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.scan(isRefresh = true) },
                modifier = Modifier.weight(1f),
            ) {
                AnimatedContent(
                    targetState = state.activeCategory to state.quickFilter,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(70)) togetherWith fadeOut(tween(70))
                        } else {
                            fadeIn(tween(140, delayMillis = 70)) togetherWith fadeOut(tween(70))
                        }
                    },
                    label = "DeepCleanTabContent",
                ) { (tabCategory, tabQuickFilter) ->
                    LazyColumn(
                        contentPadding = PaddingValues(top = 4.dp, bottom = 160.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (state.isLoading) {
                            items(count = 4, key = { "deep_skel_$it" }) {
                                LiquidGlassSkeletonRow()
                            }
                        } else if (visibleItems.isEmpty()) {
                            item(key = "deep_empty_${tabCategory.name}_${tabQuickFilter.name}") {
                                val emptyLabel = if (
                                    tabCategory == DeepCleanCategory.LARGE_FILE &&
                                    tabQuickFilter != DeepCleanQuickFilter.NONE
                                ) {
                                    tabQuickFilter.label.lowercase()
                                } else {
                                    tabCategory.label.lowercase()
                                }
                                PlongEmptyStateCard(
                                    title = "Bersih banget, HP kamu lagi enteng",
                                    subtitle = "Nggak ada $emptyLabel yang perlu dibuang saat ini.",
                                    actionLabel = "Scan Ulang",
                                    onAction = { viewModel.scan() },
                                )
                            }
                        } else {
                            items(
                                items = visibleItems,
                                key = { it.id },
                            ) { item ->
                                DeepCleanItemRow(
                                    item = item,
                                    checked = item.id in state.selectedIds,
                                    onToggle = { viewModel.toggleSelection(item.id) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sticky Hold-to-Confirm (1.2s) Delete Bar (FR-07)
        if (state.selectedIds.isNotEmpty()) {
            LiquidGlassSurface(
                tier = LiquidGlassTier.HERO,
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
                    SafetyReassuranceBadge(
                        text = "${state.selectedIds.size} item dipilih (${ByteSizeFormatter.format(state.selectedBytes)}) • Hapus manual penuh kendali",
                    )
                    Text(
                        text = "Foto & video galeri masuk ke Sampah Sistem Android (30 hari), file lainnya tersimpan di Karantina Plong.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.activeCategory == DeepCleanCategory.LARGE_FILE) {
                        OutlinedButton(
                            onClick = viewModel::moveSelectedToQuarantine,
                            enabled = !state.isCleaning,
                            shape = LiquidGlassPillShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Pindah ke Karantina")
                        }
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
}

@Composable
private fun DeepCleanItemRow(
    item: DeepCleanItem,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    LiquidGlassSurface(
        tier = LiquidGlassTier.ROW,
        modifier = modifier
            .fillMaxWidth()
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onToggle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.displayPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (item.category == DeepCleanCategory.EMPTY_FOLDER) {
                    "Kosong"
                } else {
                    ByteSizeFormatter.format(item.sizeBytes)
                },
                style = PlongTheme.numericTypography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
