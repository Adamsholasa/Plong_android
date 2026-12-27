package com.plong.feature.deepclean

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.HoldToConfirmButton
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.withTabularNums
import com.plong.engine.scanner.duplicates.DuplicateCandidateItem
import com.plong.engine.scanner.duplicates.DuplicateGroup
import com.plong.engine.scanner.duplicates.VisualScanScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Offline Exact Duplicate, Similar (`dHash`), and Blur (`Laplacian variance`) screen (`deepclean/duplicates`, FR-27).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DuplicatesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndRescanIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mediaPermissions = remember {
        MediaPermissionPolicy.requiredMediaPermissionsForApi(Build.VERSION.SDK_INT)
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshPermissionsAndRescanIfNeeded()
    }

    val trashConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemTrashConfirmed(result.resultCode == Activity.RESULT_OK)
    }
    val deleteConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemDeleteConfirmed(result.resultCode == Activity.RESULT_OK)
    }

    var lastTrashReqId by rememberSaveable { mutableLongStateOf(0L) }
    var lastDeleteReqId by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(state.pendingTrashRequestId, state.pendingTrashUris) {
        if (state.pendingTrashUris.isNotEmpty() && state.pendingTrashRequestId != lastTrashReqId) {
            lastTrashReqId = state.pendingTrashRequestId
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                viewModel.onSystemTrashLaunchFailed("Sampah Sistem Android membutuhkan Android 11 ke atas.")
            } else {
                try {
                    val pendingIntent = MediaStore.createTrashRequest(
                        context.contentResolver,
                        state.pendingTrashUris,
                        true,
                    )
                    trashConfirmLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                } catch (_: android.content.ActivityNotFoundException) {
                    viewModel.onSystemTrashLaunchFailed("Dialog Sampah Sistem tidak tersedia di perangkat ini.")
                } catch (_: SecurityException) {
                    viewModel.onSystemTrashLaunchFailed("Izin sistem ditolak saat meminta pemindahan ke Sampah Sistem.")
                } catch (_: IllegalArgumentException) {
                    viewModel.onSystemTrashLaunchFailed("Sebagian file non-media tidak didukung Sampah Sistem MediaStore.")
                } catch (_: Exception) {
                    viewModel.onSystemTrashLaunchFailed("Gagal membuka dialog Sampah Sistem Android.")
                }
            }
        }
    }

    LaunchedEffect(state.pendingDeleteRequestId, state.pendingDeleteUris) {
        if (state.pendingDeleteUris.isNotEmpty() && state.pendingDeleteRequestId != lastDeleteReqId) {
            lastDeleteReqId = state.pendingDeleteRequestId
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                viewModel.onSystemDeleteLaunchFailed("Dialog konfirmasi hapus membutuhkan Android 11 ke atas.")
            } else {
                try {
                    val pendingIntent = MediaStore.createDeleteRequest(
                        context.contentResolver,
                        state.pendingDeleteUris,
                    )
                    deleteConfirmLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                } catch (_: android.content.ActivityNotFoundException) {
                    viewModel.onSystemDeleteLaunchFailed("Dialog hapus sistem tidak tersedia di perangkat ini.")
                } catch (_: SecurityException) {
                    viewModel.onSystemDeleteLaunchFailed("Izin sistem ditolak saat meminta konfirmasi hapus.")
                } catch (_: IllegalArgumentException) {
                    viewModel.onSystemDeleteLaunchFailed("Sebagian file non-media tidak didukung dialog hapus MediaStore.")
                } catch (_: Exception) {
                    viewModel.onSystemDeleteLaunchFailed("Gagal membuka dialog hapus sistem Android.")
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
                    .padding(top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    text = "Duplikat & Buram",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { viewModel.startScanForTab(state.activeTab) },
                    enabled = !state.isScanning,
                    modifier = Modifier.semantics { contentDescription = "Pindai ulang" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Pindai ulang",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            // 3 Internal Tabs
            DuplicatesTabBar(
                activeTab = state.activeTab,
                onSelectTab = viewModel::selectTab,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            // Fast visual scan scope selector (300 terbaru vs Semua foto) for Similar & Blurry
            if (state.activeTab == DuplicatesTab.SIMILAR || state.activeTab == DuplicatesTab.BLURRY) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VisualScanScope.entries.forEach { scope ->
                        val chipLabel = if (scope == VisualScanScope.ALL && state.totalAvailablePhotos > 0) {
                            "${scope.label} (${state.totalAvailablePhotos})"
                        } else {
                            scope.label
                        }
                        FilterChip(
                            selected = state.visualScanScope == scope,
                            onClick = { viewModel.selectVisualScanScope(scope) },
                            label = { Text(chipLabel, maxLines = 1) },
                        )
                    }
                }
            }

            // Honest auto-detection notice
            SafetyReassuranceBadge(
                text = "Saran deteksi otomatis: cek dulu sebelum dihapus",
                modifier = Modifier.padding(bottom = 10.dp),
            )

            // Step-by-step cancellable progress bar (X/Y foto + live interim counts)
            if (state.isScanning) {
                val p = state.progress
                LiquidGlassSurface(
                    tier = LiquidGlassTier.HERO,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (p != null && p.totalCount > 0) {
                                    "${p.stageLabel} (${p.processedCount}/${p.totalCount})"
                                } else {
                                    p?.stageLabel ?: "Memindai..."
                                },
                                style = PlongTheme.numericTypography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::cancelScan) {
                                Text("Batal")
                            }
                        }
                        if (p != null && p.totalCount > 0) {
                            val interimSummary = if (state.isScanningVisual) {
                                "Sementara: ${p.foundSimilarGroupsCount} grup mirip • ${p.foundBlurryCount} saran buram"
                            } else if (p.foundExactGroupsCount > 0) {
                                "Sementara: ${p.foundExactGroupsCount} grup duplikat terverifikasi"
                            } else {
                                null
                            }
                            if (interimSummary != null) {
                                Text(
                                    text = interimSummary,
                                    style = PlongTheme.numericTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (p.processedCount.toFloat() / p.totalCount.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    top = 2.dp,
                    bottom = if (state.selectedIds.isNotEmpty()) 196.dp else 36.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.mediaPermission.isFullAccess) {
                    item(key = "dup_perm_notice") {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = state.mediaPermission.scopeSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { mediaPermissionLauncher.launch(mediaPermissions) },
                                        shape = LiquidGlassPillShape,
                                    ) {
                                        Text("Minta Izin")
                                    }
                                    TextButton(
                                        onClick = {
                                            runCatching { context.startActivity(viewModel.createAppPermissionSettingsIntent()) }
                                        },
                                    ) {
                                        Text("Pengaturan App")
                                    }
                                }
                            }
                        }
                    }
                }

                state.statusMessage?.let { msg ->
                    item(key = "dup_status") {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = PlongTheme.colors.safeBadgeContent,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    item(key = "dup_error") {
                        ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                            LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }

                when (state.activeTab) {
                    DuplicatesTab.EXACT -> {
                        if (state.exactGroups.isNotEmpty()) {
                            item(key = "exact_smart_select") {
                                SmartSelectHeaderRow(
                                    label = "${state.exactGroups.size} grup duplikat",
                                    onSmartSelect = viewModel::selectSmartCopies,
                                )
                            }
                            items(items = state.exactGroups, key = { it.groupId }) { group ->
                                DuplicateGroupCard(
                                    group = group,
                                    selectedIds = state.selectedIds,
                                    onToggleSelect = viewModel::toggleSelectItem,
                                    onPreviewGroup = { viewModel.openGroupPreview(group) },
                                )
                            }
                        } else if (!state.isScanning && state.hasScannedExact) {
                            item(key = "exact_empty") {
                                PlongEmptyStateCard(
                                    title = "Tidak ada duplikat persis",
                                    subtitle = "Belum ditemukan file identik (> 1 KB) dengan hash SHA-256 yang sama.",
                                )
                            }
                        }
                    }

                    DuplicatesTab.SIMILAR -> {
                        if (state.similarGroups.isNotEmpty()) {
                            item(key = "similar_smart_select") {
                                SmartSelectHeaderRow(
                                    label = "${state.similarGroups.size} grup foto mirip",
                                    onSmartSelect = viewModel::selectSmartCopies,
                                )
                            }
                            items(items = state.similarGroups, key = { it.groupId }) { group ->
                                DuplicateGroupCard(
                                    group = group,
                                    selectedIds = state.selectedIds,
                                    onToggleSelect = viewModel::toggleSelectItem,
                                    onPreviewGroup = { viewModel.openGroupPreview(group) },
                                )
                            }
                        } else if (!state.isScanning && state.hasScannedVisual) {
                            item(key = "similar_empty") {
                                PlongEmptyStateCard(
                                    title = "Tidak ada foto mirip",
                                    subtitle = "Galeri kamu cukup beragam — belum ada pasangan foto dengan kemiripan dHash tinggi.",
                                )
                            }
                        }
                    }

                    DuplicatesTab.BLURRY -> {
                        if (state.blurryPhotos.isNotEmpty()) {
                            item(key = "blurry_smart_select") {
                                SmartSelectHeaderRow(
                                    label = "${state.blurryPhotos.size} saran foto buram",
                                    onSmartSelect = viewModel::selectSmartCopies,
                                )
                            }
                            items(items = state.blurryPhotos, key = { it.id }) { photo ->
                                BlurryPhotoRow(
                                    item = photo,
                                    checked = photo.id in state.selectedIds,
                                    onToggle = { viewModel.toggleSelectItem(photo.id) },
                                    onPreview = { viewModel.openBlurryPreview(photo) },
                                )
                            }
                        } else if (!state.isScanning && state.hasScannedVisual) {
                            item(key = "blurry_empty") {
                                PlongEmptyStateCard(
                                    title = "Tidak ada foto buram terdeteksi",
                                    subtitle = "Ambang Laplacian disetel konservatif agar foto bokeh lembut tidak salah ditandai.",
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sticky action bar: System Trash (API 30+) + Hold-to-Confirm permanent delete
        if (state.selectedIds.isNotEmpty()) {
            LiquidGlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${state.selectedIds.size} dipilih (${ByteSizeFormatter.format(state.selectedBytes)}) • Foto/video masuk Sampah Sistem Android (30 hari)",
                        style = PlongTheme.numericTypography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = viewModel::moveSelectedToSystemTrash,
                        enabled = !state.isBusyAction,
                        shape = LiquidGlassPillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pindah ke Sampah Sistem")
                    }
                    HoldToConfirmButton(
                        label = "Tahan 1,2 dtk untuk Hapus Permanen",
                        holdingLabel = "Tahan terus sampai penuh...",
                        enabled = !state.isBusyAction,
                        onConfirmed = viewModel::deleteSelectedPermanently,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // Side-by-side comparison preview bottom sheet
    state.previewGroup?.let { group ->
        ModalBottomSheet(onDismissRequest = viewModel::closePreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Preview Perbandingan (${group.items.size} item)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                SafetyReassuranceBadge(text = "Saran deteksi otomatis: cek dulu sebelum dihapus")
                val previewRefIndex = group.items.indexOfFirst { it.id == group.referenceItemId }.takeIf { it >= 0 } ?: 0
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(items = group.items.withIndex().toList(), key = { "${it.index}_${it.value.id}" }) { (idx, item) ->
                        val isRef = idx == previewRefIndex
                        Column(
                            modifier = Modifier.width(156.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            DownsampledThumbnail(
                                item = item,
                                size = 148.dp,
                            )
                            Text(
                                text = if (isRef) "Asli (Disimpan)" else "Salinan",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isRef) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${ByteSizeFormatter.format(item.sizeBytes)} • ${item.width}×${item.height}",
                                style = MaterialTheme.typography.labelSmall.withTabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    state.previewBlurryItem?.let { item ->
        ModalBottomSheet(onDismissRequest = viewModel::closePreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Preview Foto (Skor Ketajaman ${String.format(Locale.US, "%.1f", item.blurVariance ?: 0.0)})",
                    style = PlongTheme.numericTypography.titleMedium,
                )
                DownsampledThumbnail(item = item, size = 220.dp)
                Text(
                    text = "${item.name} • ${ByteSizeFormatter.format(item.sizeBytes)}",
                    style = PlongTheme.numericTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SafetyReassuranceBadge(text = "Saran deteksi otomatis — cek dulu sebelum dihapus")
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun DuplicatesTabBar(
    activeTab: DuplicatesTab,
    onSelectTab: (DuplicatesTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = DuplicatesTab.entries
    val selectedIndex = tabs.indexOf(activeTab).coerceAtLeast(0)
    val reducedMotion = PlongTheme.isReducedMotion

    LiquidGlassSurface(
        shape = LiquidGlassPillShape,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val tabWidth = maxWidth / tabs.size
            val offset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = PlongMotionTokens.springOrReducedFade(
                    reducedMotion = reducedMotion,
                    springSpec = PlongMotionTokens.standardSpring(),
                ),
                label = "DuplicatesTabOffset",
            )
            Box(
                modifier = Modifier
                    .offset(x = offset)
                    .width(tabWidth)
                    .height(38.dp)
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { tab ->
                    val selected = tab == activeTab
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(LiquidGlassPillShape)
                            .tactilePress(interactionSource)
                            .semantics {
                                role = Role.Tab
                                contentDescription = tab.label
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartSelectHeaderRow(
    label: String,
    onSmartSelect: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = PlongTheme.numericTypography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onSmartSelect) {
            Icon(
                imageVector = Icons.Rounded.AutoFixHigh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Pilih Cerdas")
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onPreviewGroup: () -> Unit,
) {
    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${group.items.size} file • Hemat ~${ByteSizeFormatter.format(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.titleSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(onClick = onPreviewGroup) {
                    Text("Bandingkan")
                }
            }

            val referenceIndex = group.items.indexOfFirst { it.id == group.referenceItemId }.takeIf { it >= 0 } ?: 0
            group.items.forEachIndexed { index, item ->
                val isRef = index == referenceIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleSelect(item.id) }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        checked = item.id in selectedIds,
                        onCheckedChange = { onToggleSelect(item.id) },
                    )
                    DownsampledThumbnail(item = item, size = 44.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${if (isRef) "Asli" else "Salinan"} • ${ByteSizeFormatter.format(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall.withTabularNums(),
                            color = if (isRef) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlurryPhotoRow(
    item: DuplicateCandidateItem,
    checked: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit,
) {
    LiquidGlassSurface(
        tier = LiquidGlassTier.ROW,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            DownsampledThumbnail(item = item, size = 50.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${ByteSizeFormatter.format(item.sizeBytes)} • Tajam ${String.format(Locale.US, "%.1f", item.blurVariance ?: 0.0)}",
                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onPreview) {
                Text("Cek")
            }
        }
    }
}

@Composable
private fun DownsampledThumbnail(
    item: DuplicateCandidateItem,
    size: Dp,
) {
    val context = LocalContext.current
    val targetPx = (size.value * 2.5f).toInt().coerceIn(64, 320)
    var bitmap by remember(item.uriString, item.isImage) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uriString, item.isImage) {
        if (!item.isImage) {
            bitmap = null
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(item.uriString)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while ((maxOf(bounds.outWidth, bounds.outHeight) / sample) > targetPx * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
