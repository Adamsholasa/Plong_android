package com.plong.feature.deepclean

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.components.ShimmerBox
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.withTabularNums
import com.plong.engine.scanner.analyzer.AppStorageEntry
import com.plong.engine.scanner.analyzer.StorageCategorySlice
import com.plong.engine.scanner.analyzer.StorageCategoryType
import com.plong.engine.scanner.analyzer.TreemapRect
import java.util.Locale

/**
 * Storage Analyzer & interactive Compose Canvas Treemap screen (`deepclean/analyzer`, FR-26).
 */
@Composable
fun StorageAnalyzerScreen(
    onBack: () -> Unit,
    onNavigateToDeepCleanFilter: () -> Unit,
    onNavigateToSosmed: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StorageAnalyzerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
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
        viewModel.refresh()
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Storage Analyzer",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            IconButton(
                onClick = viewModel::refresh,
                enabled = !state.isLoading,
                modifier = Modifier.semantics { contentDescription = "Pindai ulang penyimpanan" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Internal 2-tab sliding selector (Kategori / Aplikasi)
        AnalyzerTabBar(
            activeTab = state.activeTab,
            onSelectTab = viewModel::selectTab,
            modifier = Modifier.padding(bottom = 12.dp),
        )

        LazyColumn(
            contentPadding = PaddingValues(top = 2.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.errorMessage?.let { err ->
                item(key = "analyzer_error") {
                    ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }

            if (state.isLoading && state.result == null) {
                item(key = "analyzer_skel_map") {
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .padding(16.dp),
                            shape = RoundedCornerShape(18.dp),
                        )
                    }
                }
                items(count = 4, key = { "analyzer_skel_row_$it" }) {
                    LiquidGlassSkeletonRow()
                }
            } else {
                val result = state.result ?: return@LazyColumn

                when (state.activeTab) {
                    AnalyzerTab.CATEGORIES -> {
                        if (!result.mediaPermission.isFullAccess) {
                            item(key = "analyzer_media_notice") {
                                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = if (result.mediaPermission.isPartialAccess) {
                                                "Akses Media Terbatas (Parsial)"
                                            } else {
                                                "Izin Media Belum Aktif"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = result.mediaPermission.scopeSummary,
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
                                                    runCatching {
                                                        context.startActivity(viewModel.createAppPermissionSettingsIntent())
                                                    }
                                                },
                                            ) {
                                                Text("Pengaturan App")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Summary & Interactive Canvas Treemap
                        item(key = "analyzer_treemap_card") {
                            LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Peta Penyimpanan (Treemap)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Terpakai ${ByteSizeFormatter.format(result.usedBytes)}",
                                            style = PlongTheme.numericTypography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }

                                    InteractiveTreemapCanvas(
                                        rects = result.treemapRects,
                                        selectedCategory = state.selectedCategory,
                                        onSelectCategory = viewModel::selectCategory,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(216.dp),
                                    )

                                    state.selectedCategory?.let { selectedType ->
                                        val selectedSlice = result.categories.firstOrNull { it.type == selectedType }
                                        if (selectedSlice != null) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = selectedSlice.type.label,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Text(
                                                        text = "${ByteSizeFormatter.format(selectedSlice.bytes)} • ${String.format(Locale.US, "%.1f%%", selectedSlice.fractionOfUsed * 100f)}",
                                                        style = PlongTheme.numericTypography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                if (selectedSlice.type != StorageCategoryType.SYSTEM_OTHER) {
                                                    TextButton(
                                                        onClick = {
                                                            if (selectedSlice.type == StorageCategoryType.IMAGE || selectedSlice.type == StorageCategoryType.VIDEO) {
                                                                onNavigateToSosmed()
                                                            } else {
                                                                onNavigateToDeepCleanFilter()
                                                            }
                                                        },
                                                    ) {
                                                        Text("Kelola")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Category breakdown legend rows
                        items(
                            items = result.categories,
                            key = { it.type.name },
                        ) { slice ->
                            CategoryLegendRow(
                                slice = slice,
                                selected = state.selectedCategory == slice.type,
                                onClick = { viewModel.selectCategory(slice.type) },
                            )
                        }
                    }

                    AnalyzerTab.APPS -> {
                        item(key = "apps_honest_note") {
                            SafetyReassuranceBadge(
                                text = "Hanya menampilkan aplikasi berikon peluncur yang terlihat sistem (tanpa QUERY_ALL_PACKAGES)",
                            )
                        }

                        if (!result.usageAccessGranted) {
                            item(key = "apps_usage_required") {
                                PlongEmptyStateCard(
                                    title = "Akses Penggunaan Belum Aktif",
                                    subtitle = "Aktifkan Akses Penggunaan agar Plong bisa membaca ukuran aplikasi, data, dan cache lewat StorageStatsManager.",
                                    actionLabel = "Buka Akses Penggunaan",
                                    onAction = {
                                        runCatching {
                                            context.startActivity(viewModel.createUsageAccessIntent())
                                        }
                                    },
                                )
                            }
                        } else if (result.appEntries.isEmpty()) {
                            item(key = "apps_empty") {
                                PlongEmptyStateCard(
                                    title = "Belum ada data ukuran aplikasi",
                                    subtitle = "Coba muat ulang setelah izin Akses Penggunaan aktif sepenuhnya.",
                                )
                            }
                        } else {
                            items(
                                items = result.appEntries,
                                key = { it.packageName },
                            ) { app ->
                                AppStorageRow(
                                    app = app,
                                    onClick = {
                                        runCatching {
                                            context.startActivity(viewModel.createAppInfoIntent(app.packageName))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerTabBar(
    activeTab: AnalyzerTab,
    onSelectTab: (AnalyzerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = AnalyzerTab.entries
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
                label = "AnalyzerTabOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = offset)
                    .width(tabWidth)
                    .height(40.dp)
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { tab ->
                    val selected = tab == activeTab
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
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
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (tab == AnalyzerTab.CATEGORIES) Icons.Rounded.PieChart else Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveTreemapCanvas(
    rects: List<TreemapRect>,
    selectedCategory: StorageCategoryType?,
    onSelectCategory: (StorageCategoryType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = treemapPalette()
    val borderColor = MaterialTheme.colorScheme.surface

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(rects) {
                    detectTapGestures { tapOffset ->
                        val nx = (tapOffset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (tapOffset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        val hit = rects.firstOrNull { r ->
                            nx in r.left..r.right && ny in r.top..r.bottom
                        }
                        if (hit != null) {
                            onSelectCategory(hit.slice.type)
                        }
                    }
                },
        ) {
            val gapPx = 3.dp.toPx()
            val radiusPx = 10.dp.toPx()
            rects.forEach { rect ->
                val baseColor = palette[rect.slice.type] ?: Color(0xFF2B6B5A)
                val isSelected = selectedCategory == rect.slice.type
                val color = if (selectedCategory == null || isSelected) baseColor else baseColor.copy(alpha = 0.48f)

                val x = rect.left * size.width + gapPx / 2f
                val y = rect.top * size.height + gapPx / 2f
                val w = (rect.width * size.width - gapPx).coerceAtLeast(2f)
                val h = (rect.height * size.height - gapPx).coerceAtLeast(2f)

                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
                if (isSelected) {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(x, y),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }

        // Crisp Compose labels inside sufficiently large Treemap blocks
        rects.forEach { rect ->
            val rectW = boxWidth * rect.width
            val rectH = boxHeight * rect.height
            if (rectW >= 74.dp && rectH >= 46.dp) {
                Box(
                    modifier = Modifier
                        .offset(x = boxWidth * rect.left + 8.dp, y = boxHeight * rect.top + 8.dp)
                        .width((rectW - 16.dp).coerceAtLeast(0.dp))
                        .height((rectH - 16.dp).coerceAtLeast(0.dp)),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = rect.slice.type.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ByteSizeFormatter.format(rect.slice.bytes),
                            style = MaterialTheme.typography.labelSmall.withTabularNums(),
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryLegendRow(
    slice: StorageCategorySlice,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = treemapPalette()
    val swatch = palette[slice.type] ?: MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }

    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    },
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(swatch),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slice.type.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (slice.type == StorageCategoryType.SYSTEM_OTHER) {
                        "OS Android, data aplikasi & lainnya"
                    } else {
                        "${slice.itemCount} file terindeks"
                    },
                    style = PlongTheme.numericTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = ByteSizeFormatter.format(slice.bytes),
                    style = PlongTheme.numericTypography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = String.format(Locale.US, "%.1f%%", slice.fractionOfUsed * 100f),
                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppStorageRow(
    app: AppStorageEntry,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "App ${ByteSizeFormatter.format(app.appBytes)} • Data ${ByteSizeFormatter.format(app.dataBytes)} • Cache ${ByteSizeFormatter.format(app.cacheBytes)}",
                    style = MaterialTheme.typography.labelSmall.withTabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = ByteSizeFormatter.format(app.totalBytes),
                style = PlongTheme.numericTypography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Buka Info Aplikasi",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun treemapPalette(): Map<StorageCategoryType, Color> = mapOf(
    StorageCategoryType.VIDEO to Color(0xFF0E7C5F),
    StorageCategoryType.IMAGE to Color(0xFF2E6B8A),
    StorageCategoryType.AUDIO to Color(0xFF3A8A76),
    StorageCategoryType.DOCUMENT_DOWNLOAD to Color(0xFF5A738E),
    StorageCategoryType.APK to Color(0xFFB86500),
    StorageCategoryType.SYSTEM_OTHER to Color(0xFF4B635D),
)
