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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.withTabularNums
import com.plong.engine.scanner.compress.CompressiblePhotoItem
import com.plong.engine.scanner.compress.PhotoCompressionPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Offline, non-destructive photo compression screen (`deepclean/compress`, FR-28).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressPhotosScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CompressPhotosViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndScanIfNeeded()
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
        viewModel.refreshPermissionsAndScanIfNeeded()
    }

    val trashConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemTrashConfirmed(result.resultCode == Activity.RESULT_OK)
    }

    var lastTrashRequestId by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(state.pendingTrashRequestId, state.pendingTrashUris) {
        if (state.pendingTrashUris.isNotEmpty() && state.pendingTrashRequestId != lastTrashRequestId) {
            lastTrashRequestId = state.pendingTrashRequestId
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                viewModel.onSystemTrashLaunchFailed(
                    "Sampah Sistem Android (createTrashRequest) membutuhkan Android 11 ke atas.",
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
                        "Foto ini tidak didukung dialog Sampah Sistem MediaStore.",
                    )
                } catch (_: Exception) {
                    viewModel.onSystemTrashLaunchFailed(
                        "Gagal membuka dialog Sampah Sistem Android.",
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Kompres Foto",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Offline • Foto asli tidak pernah ditimpa",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = { viewModel.scanPhotos(isRefresh = true) },
                enabled = !state.isLoading && !state.isRefreshing,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang foto",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Non-destructive reassurance banner
        SafetyReassuranceBadge(
            text = "Mode aman: salinan baru disimpan di Pictures/Plong Compressed. Foto asli tetap utuh kecuali kamu pilih pindahkan ke Sampah Sistem.",
            modifier = Modifier.padding(bottom = 10.dp),
        )

        // Preset selector
        Text(
            text = "Pilih Preset Kompresi",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PhotoCompressionPreset.entries.forEach { preset ->
                FilterChip(
                    selected = state.selectedPreset == preset,
                    onClick = { viewModel.selectPreset(preset) },
                    label = {
                        Text(
                            text = preset.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        Text(
            text = "${state.selectedPreset.description} (maks ${state.selectedPreset.maxDimensionPx}px, kualitas ${state.selectedPreset.quality})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        if (state.mediaPermission.isDenied || state.mediaPermission.isPartialAccess) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (state.mediaPermission.isDenied) {
                            "Izin Media Diperlukan"
                        } else {
                            "Akses Media Parsial Aktif"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.mediaPermission.scopeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { mediaPermissionLauncher.launch(mediaPermissions) },
                        shape = LiquidGlassPillShape,
                    ) {
                        Text(if (state.mediaPermission.isDenied) "Berikan Izin" else "Pilih Ulang Media")
                    }
                }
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

        // Last saved copy result + optional explicit trash original action
        state.lastSavedOutcome?.let { saved ->
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Salinan tersimpan: ${saved.savedDisplayName}",
                        style = MaterialTheme.typography.titleSmall.withTabularNums(),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val pct = String.format(Locale.US, "%.1f%%", saved.summary.savedPercent)
                    Text(
                        text = "${ByteSizeFormatter.format(saved.summary.originalBytes)} → ${ByteSizeFormatter.format(saved.summary.compressedBytes)} (hemat ${ByteSizeFormatter.format(saved.summary.savedBytes)} / $pct)",
                        style = MaterialTheme.typography.bodySmall.withTabularNums(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            OutlinedButton(
                                onClick = viewModel::requestTrashOriginalFromLastSaved,
                                shape = LiquidGlassPillShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Pindah Asli ke Sampah Sistem",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = viewModel::dismissLastSavedCard) {
                            Text("Tutup")
                        }
                    }
                }
            }
        } ?: state.resultMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        if (state.photos.isNotEmpty()) {
            Text(
                text = "${state.photos.size} foto > 1 MB • Total ${ByteSizeFormatter.format(state.totalEligibleBytes)}",
                style = PlongTheme.numericTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { viewModel.scanPhotos(isRefresh = true) },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.isLoading) {
                    items(count = 4, key = { "comp_skel_$it" }) {
                        LiquidGlassSkeletonRow()
                    }
                } else if (state.photos.isEmpty()) {
                    item(key = "comp_empty") {
                        PlongEmptyStateCard(
                            title = "Belum ada foto besar (> 1 MB)",
                            subtitle = "Semua fotomu sudah ramping atau izin galeri belum aktif.",
                            actionLabel = "Scan Ulang",
                            onAction = { viewModel.scanPhotos() },
                        )
                    }
                } else {
                    items(items = state.photos, key = { it.id }) { item ->
                        CompressPhotoRow(
                            item = item,
                            onClick = { viewModel.openPreview(item) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    // Preview & honest before/after confirmation sheet
    val preview = state.previewPhoto
    if (preview != null) {
        ModalBottomSheet(onDismissRequest = viewModel::closePreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PhotoThumbPreview(
                        uriString = preview.uriString,
                        sizeDp = 72,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preview.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(ByteSizeFormatter.format(preview.sizeBytes))
                                if (preview.width > 0 && preview.height > 0) {
                                    append(" • ${preview.width}×${preview.height}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.withTabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = preview.displayPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Preset toggle inside sheet
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PhotoCompressionPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.selectedPreset == preset,
                            onClick = { viewModel.selectPreset(preset) },
                            label = { Text(preset.label, maxLines = 1) },
                        )
                    }
                }

                // Interactive Before/After slider using downsampled real previews (RAM-safe, FR-28)
                val origBytes = state.previewOriginalThumbBytes
                val compBytes = state.previewCompressedThumbBytes
                if (!state.isPreviewLoading && origBytes != null && compBytes != null) {
                    BeforeAfterComparisonSlider(
                        originalBytes = origBytes,
                        compressedBytes = compBytes,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                    )
                }

                // Honest before vs after card
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (state.isPreviewLoading) {
                            Text(
                                text = "Menghitung ukuran hasil kompresi asli...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            val summary = state.previewSummary
                            if (summary == null) {
                                Text(
                                    text = "Estimasi belum tersedia untuk foto ini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                val pct = String.format(Locale.US, "%.1f%%", summary.savedPercent)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = "Ukuran Asli",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = ByteSizeFormatter.format(summary.originalBytes),
                                            style = PlongTheme.numericTypography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Setelah Kompres",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = ByteSizeFormatter.format(summary.compressedBytes),
                                            style = PlongTheme.numericTypography.titleMedium,
                                            color = if (summary.isSmaller) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            },
                                        )
                                    }
                                }
                                Text(
                                    text = if (summary.isSmaller) {
                                        "Hemat ${ByteSizeFormatter.format(summary.savedBytes)} ($pct) • Orientasi EXIF dijaga"
                                    } else {
                                        "Hasil tidak lebih kecil dari asli — penyimpanan otomatis ditolak."
                                    },
                                    style = MaterialTheme.typography.bodySmall.withTabularNums(),
                                    color = if (summary.isSmaller) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                        }
                    }
                }

                SafetyReassuranceBadge(
                    text = "Tenang, foto asli tidak ditimpa. Salinan baru disimpan terpisah.",
                )

                Button(
                    onClick = viewModel::compressPreviewPhoto,
                    enabled = !state.isCompressing && !state.isPreviewLoading && (state.previewSummary?.isSmaller == true),
                    shape = LiquidGlassPillShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compress,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (state.isCompressing) "Menyimpan salinan..." else "Kompres & Simpan Salinan",
                    )
                }
            }
        }
    }
}

@Composable
private fun CompressPhotoRow(
    item: CompressiblePhotoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    LiquidGlassSurface(
        tier = LiquidGlassTier.ROW,
        modifier = modifier
            .fillMaxWidth()
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PhotoThumbPreview(uriString = item.uriString, sizeDp = 52)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        if (item.width > 0 && item.height > 0) {
                            append("${item.width}×${item.height} • ")
                        }
                        append(item.displayPath)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = ByteSizeFormatter.format(item.sizeBytes),
                style = PlongTheme.numericTypography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun BeforeAfterComparisonSlider(
    originalBytes: ByteArray,
    compressedBytes: ByteArray,
    modifier: Modifier = Modifier,
) {
    var splitFraction by remember(originalBytes, compressedBytes) { mutableFloatStateOf(0.5f) }
    var originalBitmap by remember(originalBytes) { mutableStateOf<Bitmap?>(null) }
    var compressedBitmap by remember(compressedBytes) { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(originalBytes) {
        val bmp = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size)
        originalBitmap = bmp
        onDispose {
            if (originalBitmap === bmp) originalBitmap = null
            bmp?.recycle()
        }
    }
    DisposableEffect(compressedBytes) {
        val bmp = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.size)
        compressedBitmap = bmp
        onDispose {
            if (compressedBitmap === bmp) compressedBitmap = null
            bmp?.recycle()
        }
    }

    val beforeBmp = originalBitmap
    val afterBmp = compressedBitmap
    if (beforeBmp == null || afterBmp == null) return

    val dividerColor = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                contentDescription = "Perbandingan foto sebelum dan sesudah kompresi. Geser ke kiri atau kanan."
            }
            .pointerInput(originalBytes, compressedBytes) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    splitFraction = (change.position.x / width).coerceIn(0.05f, 0.95f)
                }
            },
    ) {
        val totalWidthDp = maxWidth
        // Full compressed image as base
        Image(
            bitmap = afterBmp.asImageBitmap(),
            contentDescription = "Foto sesudah kompres",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Original clipped to left side of split handle
        Image(
            bitmap = beforeBmp.asImageBitmap(),
            contentDescription = "Foto asli",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(LeftFractionClipShape(splitFraction)),
        )

        // Labels (high contrast scrims)
        Text(
            text = "Asli",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(LiquidGlassPillShape)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Text(
            text = "Kompres",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(LiquidGlassPillShape)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )

        // Divider line + drag handle
        val handleX = totalWidthDp * splitFraction
        Box(
            modifier = Modifier
                .offset(x = handleX - 1.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.92f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = handleX - 16.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(dividerColor)
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                contentDescription = "Geser pembanding",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private class LeftFractionClipShape(private val fraction: Float) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val clippedWidth = (size.width * fraction.coerceIn(0f, 1f))
        return Outline.Rectangle(Rect(left = 0f, top = 0f, right = clippedWidth, bottom = size.height))
    }
}

@Composable
private fun PhotoThumbPreview(
    uriString: String,
    sizeDp: Int,
) {
    val context = LocalContext.current
    var bitmap by remember(uriString) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uriString) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Pratinjau foto",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
