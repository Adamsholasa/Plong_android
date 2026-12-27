package com.plong.feature.dashboard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.LiveStatusRadarDot
import com.plong.core.designsystem.components.MorphCtaVisualState
import com.plong.core.designsystem.components.MorphQuickCleanButton
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.PlongLogo
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import com.plong.core.designsystem.components.RollingNumericText
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.components.ShimmerBox
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.engine.scanner.model.QuickCleanItem
import com.plong.engine.thermal.ThermalLevel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenSosmed: () -> Unit,
    onOpenDeepClean: () -> Unit,
    onOpenCooler: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshMediaPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mediaPermissions = remember {
        com.plong.core.common.permission.MediaPermissionPolicy
            .requiredMediaPermissionsForApi(Build.VERSION.SDK_INT)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        viewModel.onMediaPermissionResult(grants)
    }

    val deleteConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemDeleteConfirmed(result.resultCode == Activity.RESULT_OK)
    }

    var lastLaunchedRequestId by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableLongStateOf(0L)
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

    val reducedMotion = PlongTheme.isReducedMotion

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
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlongLogo(size = 36.dp, contentDescription = "Logo Plong")
                Column {
                    Text(
                        text = "Plong",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "100% Offline • Tanpa Iklan",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.semantics { contentDescription = "Buka Pengaturan" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Pengaturan",
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        // Dynamic Status Pill during scan (FR-03)
        AnimatedVisibility(
            visible = state.scanPhase == QuickCleanPhase.SCANNING || state.scanPhase == QuickCleanPhase.CLEANING,
            enter = fadeIn(PlongMotionTokens.enterSpec(reducedMotion)) +
                slideInVertically(PlongMotionTokens.enterSpec(reducedMotion)) { -it / 2 },
            exit = fadeOut(PlongMotionTokens.exitSpec(reducedMotion)) +
                slideOutVertically(PlongMotionTokens.exitSpec(reducedMotion)) { -it / 2 },
        ) {
            LiquidGlassSurface(
                tier = LiquidGlassTier.HERO,
                shape = LiquidGlassPillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LiveStatusRadarDot(
                        color = MaterialTheme.colorScheme.primary,
                        active = true,
                    )
                    Text(
                        text = if (state.scanPhase == QuickCleanPhase.SCANNING) {
                            "Sabar yaa, lagi ngorek-ngorek sisa masa lalu (cache)..."
                        } else {
                            "Lagi nyapu sampah aman..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.scanPhase == QuickCleanPhase.SCANNING) {
                        TextButton(onClick = viewModel::cancelScan) {
                            Text("Batal")
                        }
                    }
                }
            }
        }

        val pullRefreshState = rememberPullToRefreshState()
        val isPullVisible = state.isRefreshing || pullRefreshState.distanceFraction > 0.08f
        AnimatedVisibility(
            visible = isPullVisible,
            enter = fadeIn(PlongMotionTokens.enterSpec(reducedMotion)),
            exit = fadeOut(PlongMotionTokens.exitSpec(reducedMotion)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isRefreshing) "Memperbarui penyimpanan..." else "Lepas untuk muat ulang",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refreshAll,
            state = pullRefreshState,
            indicator = {},
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Hero Storage Card
                item(key = "hero_storage") {
                    if (state.isInitialLoading) {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            ShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(148.dp)
                                    .padding(20.dp),
                            )
                        }
                    } else {
                        HeroStorageBentoCard(
                            state = state,
                            onRefresh = viewModel::refreshAll,
                        )
                    }
                }

                // 2. Mini Bento Row: Thermal + Engine Status
                item(key = "bento_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ThermalMiniCard(
                            temperatureC = state.temperatureC,
                            level = state.thermalLevel,
                            onClick = onOpenCooler,
                            modifier = Modifier.weight(1f),
                        )
                        EngineStatusMiniCard(
                            engineMode = state.engineMode,
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // 3. Quick Shortcuts Card (WhatsApp/Telegram & Deep Clean)
                item(key = "shortcuts") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BentoShortcutCard(
                            title = "Pembersih Sosmed",
                            subtitle = "WA & Telegram aman",
                            icon = Icons.Rounded.Forum,
                            onClick = onOpenSosmed,
                            modifier = Modifier.weight(1f),
                        )
                        BentoShortcutCard(
                            title = "Deep Clean",
                            subtitle = "File besar & kosong",
                            icon = Icons.Rounded.CleaningServices,
                            onClick = onOpenDeepClean,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // 4. Primary Action / Morph CTA Card
                item(key = "quick_clean_cta") {
                    QuickCleanCtaCard(
                        state = state,
                        onStartScan = { permissionLauncher.launch(mediaPermissions) },
                        onConfirmClean = viewModel::confirmQuickClean,
                        onCancelScan = viewModel::cancelScan,
                        onTrimShizukuCache = viewModel::trimSystemCachesViaShizuku,
                        onOpenStorageSettings = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        },
                        onOpenAppSettings = {
                            runCatching {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                                context.startActivity(intent)
                            }
                        },
                    )
                }

                // 5. Scanning Skeleton or Found Safe Junk Items
                if (state.scanPhase == QuickCleanPhase.SCANNING) {
                    items(count = 3, key = { "scan_skel_$it" }) {
                        LiquidGlassSkeletonRow()
                    }
                } else if (state.scanPhase == QuickCleanPhase.READY_TO_CLEAN && state.foundItems.isNotEmpty()) {
                    items(
                        items = state.foundItems,
                        key = { it.id },
                    ) { item ->
                        QuickCleanItemRow(
                            item = item,
                            checked = item.id in state.selectedIds,
                            onToggle = { viewModel.toggleItemSelection(item.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStorageBentoCard(
    state: DashboardUiState,
    onRefresh: () -> Unit,
) {
    val freeSplit = remember(state.storageInfo.availableBytes) {
        ByteSizeFormatter.formatSplit(state.storageInfo.availableBytes)
    }
    val usedText = remember(state.storageInfo.usedBytes) {
        ByteSizeFormatter.format(state.storageInfo.usedBytes)
    }
    val totalText = remember(state.storageInfo.totalBytes) {
        ByteSizeFormatter.format(state.storageInfo.totalBytes)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = state.storageInfo.usedFraction,
        animationSpec = PlongMotionTokens.springOrReducedFade(PlongTheme.isReducedMotion),
        label = "StorageRingProgress",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.primary

    LiquidGlassSurface(
        tier = LiquidGlassTier.HERO,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke,
                    )
                    drawArc(
                        color = activeColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedFraction,
                        useCenter = false,
                        style = stroke,
                    )
                }
                RollingNumericText(
                    text = "${(animatedFraction * 100).toInt()}%",
                    style = PlongTheme.numericTypography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Ruang Kosong Tersedia",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing && state.scanPhase != QuickCleanPhase.SCANNING,
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = "Muat ulang penyimpanan" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Muat ulang",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RollingNumericText(
                        text = freeSplit.value,
                        style = PlongTheme.numericTypography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = freeSplit.unit,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = "Terpakai $usedText dari $totalText",
                    style = PlongTheme.numericTypography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThermalMiniCard(
    temperatureC: Float?,
    level: ThermalLevel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val statusColor = when (level) {
        ThermalLevel.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
        ThermalLevel.NORMAL -> PlongTheme.colors.thermalNormal
        ThermalLevel.WARM -> PlongTheme.colors.thermalWarm
        ThermalLevel.HOT -> PlongTheme.colors.thermalHot
    }
    val tempDisplay = temperatureC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--.-°C"

    LiquidGlassSurface(
        modifier = modifier
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeviceThermostat,
                    contentDescription = "Suhu Baterai",
                    tint = statusColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Suhu Baterai",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RollingNumericText(
                text = tempDisplay,
                style = PlongTheme.numericTypography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = level.label,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
            )
        }
    }
}

@Composable
private fun EngineStatusMiniCard(
    engineMode: com.plong.engine.privilege.PrivilegeMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    LiquidGlassSurface(
        modifier = modifier
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = "Status Engine",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Engine",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = engineMode.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (engineMode == com.plong.engine.privilege.PrivilegeMode.SHIZUKU) {
                    "Auto trim-caches aktif"
                } else {
                    "Ramah Play Store"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BentoShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    LiquidGlassSurface(
        modifier = modifier
            .tactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickCleanCtaCard(
    state: DashboardUiState,
    onStartScan: () -> Unit,
    onConfirmClean: () -> Unit,
    onCancelScan: () -> Unit,
    onTrimShizukuCache: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    when (state.scanPhase) {
        QuickCleanPhase.EMPTY -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PlongEmptyStateCard(
                    title = "Bersih banget, HP kamu lagi enteng",
                    subtitle = "Nggak ada cache aman, APK bekas, atau file temp yang numpuk sekarang.",
                    actionLabel = "Scan Ulang",
                    onAction = onStartScan,
                )
                if (state.engineMode == com.plong.engine.privilege.PrivilegeMode.SHIZUKU) {
                    OutlinedButton(
                        onClick = onTrimShizukuCache,
                        shape = LiquidGlassPillShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Text("Bersihkan Cache Sistem (Shizuku)")
                    }
                }
            }
        }

        QuickCleanPhase.ERROR -> {
            ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = state.errorMessage ?: "Ada kendala saat memindai.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (state.failedItemNames.isNotEmpty()) {
                            Text(
                                text = "File gagal dihapus (${state.failedItemNames.size}): ${state.failedItemNames.take(3).joinToString(", ")}" +
                                    if (state.failedItemNames.size > 3) " +${state.failedItemNames.size - 3} lainnya" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlongPrimaryPillButton(
                                text = "Coba Lagi",
                                onClick = onStartScan,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                shape = LiquidGlassPillShape,
                                modifier = Modifier.height(52.dp),
                            ) {
                                Text("Pengaturan")
                            }
                        }
                    }
                }
            }
        }

        else -> {
            LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (state.scanPhase) {
                        QuickCleanPhase.IDLE -> {
                            Text(
                                text = "Quick Clean Sekali Ketuk",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Pindai file temp, log, cache thumbnail, dan APK bekas tanpa drama.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        QuickCleanPhase.SCANNING -> {
                            Text(
                                text = "Lagi memindai penyimpanan...",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        QuickCleanPhase.READY_TO_CLEAN -> {
                            val totalLabel = ByteSizeFormatter.format(state.totalFoundBytes)
                            Text(
                                text = "Waduh, ketemu $totalLabel beban hidup HP nih.",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = state.mediaPermission.scopeSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.mediaPermission.isPartialAccess) {
                                OutlinedButton(
                                    onClick = onOpenAppSettings,
                                    shape = LiquidGlassPillShape,
                                ) {
                                    Text("Pengaturan Izin Penuh")
                                }
                            }
                            SafetyReassuranceBadge(text = "Tenang, foto & chat aman kok")
                        }

                        QuickCleanPhase.CLEANING -> {
                            Text(
                                text = "Lagi nyapu sampah pilihanmu...",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        QuickCleanPhase.AWAITING_CONFIRMATION -> {
                            Text(
                                text = "Menunggu konfirmasi sistem Android...",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = state.resultDetailMessage
                                    ?: "Konfirmasi hapus sedang ditampilkan oleh sistem Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        QuickCleanPhase.COMPLETED -> {
                            val reportedLabel = ByteSizeFormatter.format(state.lastReportedBytesDeleted)
                            val isPartial = state.deleteOperationState ==
                                com.plong.core.common.safety.DeleteOperationState.PARTIAL
                            val headline = when {
                                state.lastReportedBytesDeleted == 0L && state.lastCacheTrimDeltaBytes > 0L ->
                                    "Cache sistem dibersihkan (delta StatFs +${ByteSizeFormatter.format(state.lastCacheTrimDeltaBytes)})"
                                isPartial ->
                                    "Selesai sebagian ($reportedLabel terverifikasi terhapus)"
                                else ->
                                    "Plong! $reportedLabel terverifikasi terhapus"
                            }
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isPartial) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                            Text(
                                text = state.resultDetailMessage
                                    ?: "${state.lastDeletedCount} item aman dibersihkan berdasarkan hasil operasi nyata.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.lastEstimatedTargetBytes > 0L) {
                                Text(
                                    text = "Estimasi awal: ${ByteSizeFormatter.format(state.lastEstimatedTargetBytes)} • Terverifikasi terhapus: $reportedLabel",
                                    style = PlongTheme.numericTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.lastMeasuredStorageDeltaBytes > 0L) {
                                Text(
                                    text = "Perubahan ruang kosong sistem (StatFs): +${ByteSizeFormatter.format(state.lastMeasuredStorageDeltaBytes)} (bisa dipengaruhi aktivitas aplikasi lain)",
                                    style = PlongTheme.numericTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (state.failedItemNames.isNotEmpty()) {
                                Text(
                                    text = "Gagal dihapus (${state.failedItemNames.size}): ${state.failedItemNames.take(3).joinToString(", ")}" +
                                        if (state.failedItemNames.size > 3) " +${state.failedItemNames.size - 3} lainnya" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (state.manualAppInfoHint) {
                                OutlinedButton(
                                    onClick = onOpenStorageSettings,
                                    shape = LiquidGlassPillShape,
                                ) {
                                    Text("Buka Penyimpanan Sistem (Mode Standar)")
                                }
                            }
                        }

                        else -> Unit
                    }

                    val morphState = when (state.scanPhase) {
                        QuickCleanPhase.SCANNING,
                        QuickCleanPhase.CLEANING,
                        QuickCleanPhase.AWAITING_CONFIRMATION -> MorphCtaVisualState.BUSY
                        QuickCleanPhase.READY_TO_CLEAN -> MorphCtaVisualState.CONFIRM
                        QuickCleanPhase.COMPLETED -> MorphCtaVisualState.COMPLETED
                        else -> MorphCtaVisualState.IDLE
                    }

                    val ctaText = when (state.scanPhase) {
                        QuickCleanPhase.IDLE -> "Gas Sikat!"
                        QuickCleanPhase.SCANNING, QuickCleanPhase.CLEANING -> "Lagi nyapu..."
                        QuickCleanPhase.AWAITING_CONFIRMATION -> "Menunggu konfirmasi..."
                        QuickCleanPhase.READY_TO_CLEAN ->
                            "Sikat ${ByteSizeFormatter.format(state.selectedBytes)}"
                        QuickCleanPhase.COMPLETED -> if (
                            state.deleteOperationState == com.plong.core.common.safety.DeleteOperationState.PARTIAL
                        ) {
                            "Scan Ulang"
                        } else {
                            "Mantap, Kelar!"
                        }
                        else -> "Gas Sikat!"
                    }

                    val ctaEnabled = when (state.scanPhase) {
                        QuickCleanPhase.SCANNING,
                        QuickCleanPhase.CLEANING,
                        QuickCleanPhase.AWAITING_CONFIRMATION -> false
                        QuickCleanPhase.READY_TO_CLEAN -> state.selectedIds.isNotEmpty()
                        else -> true
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MorphQuickCleanButton(
                            visualState = morphState,
                            label = ctaText,
                            enabled = ctaEnabled,
                            onClick = {
                                when (state.scanPhase) {
                                    QuickCleanPhase.READY_TO_CLEAN -> onConfirmClean()
                                    else -> onStartScan()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (state.scanPhase == QuickCleanPhase.READY_TO_CLEAN) {
                            OutlinedButton(
                                onClick = onCancelScan,
                                shape = LiquidGlassPillShape,
                                modifier = Modifier.height(54.dp),
                            ) {
                                Text("Batal")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickCleanItemRow(
    item: QuickCleanItem,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                    text = "${item.category.label} • ${item.displayPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = ByteSizeFormatter.format(item.sizeBytes),
                style = PlongTheme.numericTypography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
