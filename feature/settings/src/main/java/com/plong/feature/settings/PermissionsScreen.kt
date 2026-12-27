package com.plong.feature.settings

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.permission.MediaAccessLevel
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.engine.privilege.shizuku.ShizukuAvailability

/**
 * Pusat Izin (`settings/permissions`, FR-23):
 * live real-time permission dashboard auto-refreshing on `ON_RESUME`.
 */
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    onOpenShizukuGuide: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PermissionsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mediaPermissions = remember {
        MediaPermissionPolicy.requiredMediaPermissionsForApi(Build.VERSION.SDK_INT)
    }
    val mediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onMediaPermissionResult()
    }

    val waSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        viewModel.onSafTreeResult(SafTargetPlatform.WHATSAPP, uri)
    }
    val tgSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        viewModel.onSafTreeResult(SafTargetPlatform.TELEGRAM, uri)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SettingsTopBar(title = "Pusat Izin", onBack = onBack)

        LazyColumn(
            contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "permissions_intro") {
                SafetyReassuranceBadge(
                    text = "Status dicek otomatis tiap kembali ke layar ini",
                )
            }

            state.feedbackMessage?.let { msg ->
                item(key = "permissions_feedback") {
                    ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                        LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }

            // 1. Izin Media (MediaPermissionPolicy)
            item(key = "perm_media") {
                val (badgeLabel, badgeTone) = when (state.mediaSnapshot.level) {
                    MediaAccessLevel.FULL -> "Aktif Penuh" to PermissionBadgeTone.OK
                    MediaAccessLevel.PARTIAL -> "Terbatas" to PermissionBadgeTone.WARN
                    MediaAccessLevel.DENIED -> "Belum Aktif" to PermissionBadgeTone.OFF
                }
                PermissionStatusCard(
                    icon = Icons.Rounded.PermMedia,
                    title = "Izin Media",
                    badgeLabel = badgeLabel,
                    badgeTone = badgeTone,
                    description = state.mediaSnapshot.scopeSummary,
                    actions = {
                        if (!state.mediaSnapshot.isFullAccess) {
                            OutlinedButton(
                                onClick = { mediaLauncher.launch(mediaPermissions) },
                                shape = LiquidGlassPillShape,
                            ) {
                                Text("Minta Izin")
                            }
                            TextButton(
                                onClick = {
                                    runCatching { context.startActivity(viewModel.createAppDetailsIntent()) }
                                },
                            ) {
                                Text("Pengaturan App")
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    runCatching { context.startActivity(viewModel.createAppDetailsIntent()) }
                                },
                            ) {
                                Text("Kelola")
                            }
                        }
                    },
                )
            }

            // 2. Akses Penggunaan + panduan Restricted Settings Android 13-15
            item(key = "perm_usage_stats") {
                PermissionStatusCard(
                    icon = Icons.Rounded.QueryStats,
                    title = "Akses Penggunaan",
                    badgeLabel = if (state.hasUsageAccess) "Aktif" else "Belum Aktif",
                    badgeTone = if (state.hasUsageAccess) PermissionBadgeTone.OK else PermissionBadgeTone.OFF,
                    description = if (state.hasUsageAccess) {
                        "Plong bisa menampilkan aplikasi paling aktif di tab Pendingin HP."
                    } else {
                        "Opsional untuk melihat aplikasi yang paling sering aktif di tab Pendingin HP."
                    },
                    extraContent = if (!state.hasUsageAccess && state.isRestrictedSettingsApplicable) {
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Jika sakelar abu-abu (APK sideload Android 13–15):",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                MediaPermissionPolicy.RESTRICTED_SETTINGS_GUIDE_STEPS.forEachIndexed { i, step ->
                                    Text(
                                        text = "${i + 1}. $step",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    },
                    actions = {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(viewModel.createUsageAccessIntent()) }
                            },
                            shape = LiquidGlassPillShape,
                        ) {
                            Text(if (state.hasUsageAccess) "Buka Akses" else "Aktifkan")
                        }
                        if (!state.hasUsageAccess && state.isRestrictedSettingsApplicable) {
                            TextButton(
                                onClick = {
                                    runCatching { context.startActivity(viewModel.createAppDetailsIntent()) }
                                },
                            ) {
                                Text("Info Plong")
                            }
                        }
                    },
                )
            }

            // 3. SAF WhatsApp & Telegram
            item(key = "perm_saf") {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = "Akses Folder SAF",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Akses Folder SAF Sosmed",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Hanya untuk media WhatsApp & Telegram. File database chat dikunci permanen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        SafPlatformRow(
                            label = "WhatsApp",
                            status = state.waSafStatus,
                            onConfigure = {
                                runCatching {
                                    waSafLauncher.launch(viewModel.createSafIntent(SafTargetPlatform.WHATSAPP))
                                }
                            },
                        )

                        SafPlatformRow(
                            label = "Telegram",
                            status = state.tgSafStatus,
                            onConfigure = {
                                runCatching {
                                    tgSafLauncher.launch(viewModel.createSafIntent(SafTargetPlatform.TELEGRAM))
                                }
                            },
                        )
                    }
                }
            }

            // 4. Status Shizuku
            item(key = "perm_shizuku") {
                val (badgeLabel, badgeTone) = when {
                    state.isShizukuEffectiveActive -> "Aktif" to PermissionBadgeTone.OK
                    state.shizukuAvailability == ShizukuAvailability.READY -> "Siap Dipakai" to PermissionBadgeTone.WARN
                    else -> state.shizukuAvailability.badgeLabel to PermissionBadgeTone.OFF
                }
                PermissionStatusCard(
                    icon = Icons.Rounded.Bolt,
                    title = "Mode Shizuku (Opsional)",
                    badgeLabel = badgeLabel,
                    badgeTone = badgeTone,
                    description = if (state.isShizukuEffectiveActive) {
                        "Izin Binder aktif. Quick Clean & Pendingin bisa memakai jalur otomatis."
                    } else {
                        "Plong tetap berjalan aman dengan Mode Standar tanpa Shizuku."
                    },
                    actions = {
                        OutlinedButton(
                            onClick = onOpenShizukuGuide,
                            shape = LiquidGlassPillShape,
                        ) {
                            Text("Panduan & Status")
                        }
                    },
                )
            }

            item(key = "perm_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

private enum class PermissionBadgeTone { OK, WARN, OFF }

@Composable
private fun PermissionStatusCard(
    icon: ImageVector,
    title: String,
    badgeLabel: String,
    badgeTone: PermissionBadgeTone,
    description: String,
    extraContent: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit,
) {
    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                PermissionBadge(label = badgeLabel, tone = badgeTone)
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            extraContent?.invoke()
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions()
            }
        }
    }
}

@Composable
private fun SafPlatformRow(
    label: String,
    status: SafGrantStatus,
    onConfigure: () -> Unit,
) {
    val (badgeLabel, badgeTone, buttonLabel) = when (status) {
        SafGrantStatus.ACTIVE -> Triple("Aktif", PermissionBadgeTone.OK, "Ganti Folder")
        SafGrantStatus.REVOKED_OR_READ_ONLY -> Triple("Perlu Izin Ulang", PermissionBadgeTone.WARN, "Pilih Ulang")
        SafGrantStatus.NOT_CONFIGURED -> Triple("Belum Ada", PermissionBadgeTone.OFF, "Pilih Folder")
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            PermissionBadge(label = badgeLabel, tone = badgeTone)
        }
        OutlinedButton(
            onClick = onConfigure,
            shape = LiquidGlassPillShape,
        ) {
            Text(buttonLabel)
        }
    }
}

@Composable
private fun PermissionBadge(
    label: String,
    tone: PermissionBadgeTone,
) {
    val bg: Color
    val fg: Color
    when (tone) {
        PermissionBadgeTone.OK -> {
            bg = PlongTheme.colors.safeBadgeContainer
            fg = PlongTheme.colors.safeBadgeContent
        }
        PermissionBadgeTone.WARN -> {
            bg = MaterialTheme.colorScheme.tertiaryContainer
            fg = MaterialTheme.colorScheme.onTertiaryContainer
        }
        PermissionBadgeTone.OFF -> {
            bg = MaterialTheme.colorScheme.surfaceVariant
            fg = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }
    Box(
        modifier = Modifier
            .clip(LiquidGlassPillShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}
