package com.plong.feature.cooler

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.oem.OemType
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSkeletonRow
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.LiquidGlassTier
import com.plong.core.designsystem.components.LiveStatusRadarDot
import com.plong.core.designsystem.components.PlongEmptyStateCard
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import com.plong.core.designsystem.components.RollingNumericText
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.engine.thermal.ActiveAppUsage
import com.plong.engine.thermal.ThermalLevel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoolerScreen(
    modifier: Modifier = Modifier,
    viewModel: CoolerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshActiveApps()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val usageAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshActiveApps(fromPermissionReturn = true)
    }

    LaunchedEffect(state.pendingAppInfoIntent) {
        val intent = state.pendingAppInfoIntent ?: return@LaunchedEffect
        try {
            context.startActivity(intent)
            viewModel.consumePendingAppInfoIntent()
        } catch (_: Exception) {
            viewModel.onAppInfoLaunchFailed()
        }
    }

    val statusColor = when (state.thermalLevel) {
        ThermalLevel.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
        ThermalLevel.NORMAL -> PlongTheme.colors.thermalNormal
        ThermalLevel.WARM -> PlongTheme.colors.thermalWarm
        ThermalLevel.HOT -> PlongTheme.colors.thermalHot
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 10.dp),
        ) {
            Text(
                text = "Pendingin HP",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Pantau suhu baterai asli & aplikasi latar belakang",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val pullRefreshState = rememberPullToRefreshState()
        val isPullVisible = state.isRefreshing || pullRefreshState.distanceFraction > 0.08f
        val reducedMotion = PlongTheme.isReducedMotion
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
                    text = if (state.isRefreshing) "Memperbarui suhu..." else "Lepas untuk muat ulang",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = { viewModel.refreshActiveApps(isRefresh = true) },
            state = pullRefreshState,
            indicator = {},
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            // 1. Live Thermal Hero Card
            item(key = "thermal_hero") {
                LiquidGlassSurface(
                    tier = LiquidGlassTier.HERO,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Suhu Baterai Saat Ini",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeviceThermostat,
                                    contentDescription = "Suhu Baterai",
                                    tint = statusColor,
                                    modifier = Modifier.size(28.dp),
                                )
                                RollingNumericText(
                                    text = state.temperatureC?.let {
                                        String.format(Locale.US, "%.1f°C", it)
                                    } ?: "--.-°C",
                                    style = PlongTheme.numericTypography.displayLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(LiquidGlassPillShape)
                                    .background(statusColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (state.thermalLevel == ThermalLevel.HOT) {
                                    LiveStatusRadarDot(
                                        color = statusColor,
                                        active = true,
                                        dotSize = 6.dp,
                                    )
                                }
                                Text(
                                    text = state.thermalLevel.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = statusColor,
                                )
                            }
                        }

                        Text(
                            text = state.thermalLevel.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (state.isCharging) {
                                    Icons.Rounded.BatteryChargingFull
                                } else {
                                    Icons.Rounded.BatteryStd
                                },
                                contentDescription = "Baterai",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Baterai ${state.batteryPercent}% • ${if (state.isCharging) "Sedang dicas" else "Tidak dicas"}",
                                style = PlongTheme.numericTypography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Compact Thermal Trend Chart
                        if (state.trendTemperatures.size >= 2) {
                            ThermalTrendSparkline(
                                samples = state.trendTemperatures,
                                lineColor = statusColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            )
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item(key = "cooler_status") {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // 2. Usage Access Permission Card or Active Apps List
            if (!state.hasUsagePermission) {
                item(key = "usage_permission_card") {
                    ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Memory,
                                        contentDescription = "Akses Penggunaan",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Aktifkan Akses Penggunaan",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = "Supaya Plong bisa nunjukin aplikasi latar belakang yang paling aktif dan memicu HP hangat.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (state.detectedOem.hasStrictBackgroundRestriction) {
                                    Text(
                                        text = oemQuickHint(state.detectedOem),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (com.plong.core.common.permission.MediaPermissionPolicy.isRestrictedSettingsApplicable()) {
                                    Text(
                                        text = "Install APK di luar Play Store (Android 13–15)? Jika tombol Akses Penggunaan abu-abu (Restricted Settings), buka Info Aplikasi Plong → ketuk ⋮ di kanan atas → \"Izinkan pengaturan yang dibatasi\", lalu kembali ke sini.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                PlongPrimaryPillButton(
                                    text = "Buka Pengaturan Akses Penggunaan",
                                    onClick = {
                                        usageAccessLauncher.launch(viewModel.createUsageAccessIntent())
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (com.plong.core.common.permission.MediaPermissionPolicy.isRestrictedSettingsApplicable()) {
                                    OutlinedButton(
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
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Buka Info Plong (Restricted Settings)")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "apps_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Aplikasi Aktif 1 Jam Terakhir",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        OutlinedButton(
                            onClick = { viewModel.refreshActiveApps() },
                            shape = LiquidGlassPillShape,
                        ) {
                            Text("Muat Ulang")
                        }
                    }
                }

                if (state.isLoadingApps) {
                    items(count = 4, key = { "cooler_skel_$it" }) {
                        LiquidGlassSkeletonRow()
                    }
                } else if (state.activeApps.isEmpty()) {
                    item(key = "cooler_empty") {
                        PlongEmptyStateCard(
                            title = "Santai, nggak ada aplikasi boros aktif",
                            subtitle = "Aktivitas latar belakang perangkatmu sedang adem.",
                            actionLabel = "Cek Lagi",
                            onAction = { viewModel.refreshActiveApps() },
                        )
                    }
                } else {
                    item(key = "cooler_primary_cta") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlongPrimaryPillButton(
                                text = "Dinginkan Aplikasi Teratas",
                                onClick = {
                                    state.activeApps.firstOrNull()?.let(viewModel::forceStopApp)
                                },
                                enabled = !state.isBatchStopping,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (state.engineMode == com.plong.engine.privilege.PrivilegeMode.SHIZUKU) {
                                OutlinedButton(
                                    onClick = viewModel::forceStopAllViaShizuku,
                                    enabled = !state.isBatchStopping,
                                    shape = LiquidGlassPillShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (state.isBatchStopping) {
                                            "Menghentikan aplikasi..."
                                        } else {
                                            "Hentikan Semua (Mode Shizuku)"
                                        },
                                    )
                                }
                            }
                        }
                    }
                    items(
                        items = state.activeApps,
                        key = { it.packageName },
                    ) { app ->
                        ActiveAppRow(
                            app = app,
                            onForceStop = { viewModel.forceStopApp(app) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ActiveAppRow(
    app: ActiveAppUsage,
    onForceStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeMinutes = (app.foregroundTimeMs / 60_000L).coerceAtLeast(1L)
    LiquidGlassSurface(
        tier = LiquidGlassTier.ROW,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Aktif ~${activeMinutes} menit • ${app.packageName}",
                    style = PlongTheme.numericTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            OutlinedButton(
                onClick = onForceStop,
                shape = LiquidGlassPillShape,
            ) {
                Text("Force Stop")
            }
        }
    }
}

@Composable
private fun ThermalTrendSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = PlongTheme.isReducedMotion
    val drawProgress = androidx.compose.runtime.remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(samples.size, reducedMotion) {
        if (reducedMotion) {
            drawProgress.snapTo(1f)
        } else {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            )
        }
    }

    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val minVal = (samples.minOrNull() ?: 25f) - 1f
        val maxVal = (samples.maxOrNull() ?: 45f) + 1f
        val range = (maxVal - minVal).coerceAtLeast(2f)
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

        val fullPath = Path()
        samples.forEachIndexed { index, temp ->
            val x = index * stepX
            val normalizedY = ((temp - minVal) / range).coerceIn(0f, 1f)
            val y = size.height - (normalizedY * size.height)
            if (index == 0) fullPath.moveTo(x, y) else fullPath.lineTo(x, y)
        }

        val progress = drawProgress.value.coerceIn(0f, 1f)
        val segment = Path()
        val measure = PathMeasure().apply { setPath(fullPath, false) }
        measure.getSegment(0f, measure.length * progress, segment, true)

        drawPath(
            path = segment,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )
        if (progress > 0.92f) {
            val lastTemp = samples.last()
            val lastY = size.height - (((lastTemp - minVal) / range).coerceIn(0f, 1f) * size.height)
            drawCircle(
                color = lineColor,
                radius = 4.dp.toPx(),
                center = Offset(size.width, lastY),
            )
        }
    }
}

private fun oemQuickHint(oem: OemType): String = when (oem) {
    OemType.XIAOMI -> "Tips ${oem.romName}: Cari 'Plong' lalu aktifkan 'Izinkan akses penggunaan'."
    OemType.INFINIX_TRANSSION -> "Tips ${oem.romName}: Di Pengaturan > Privasi > Akses Penggunaan, aktifkan Plong."
    OemType.OPPO_COLOROS -> "Tips ${oem.romName}: Pilih Plong dan nyalakan izin pelacakan penggunaan."
    OemType.OTHER -> ""
}
