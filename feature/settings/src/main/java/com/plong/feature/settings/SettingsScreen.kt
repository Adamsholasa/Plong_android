package com.plong.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.format.ByteSizeFormatter
import com.plong.core.designsystem.components.ErrorShakeContainer
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongLogo
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.PlongThemeMode
import com.plong.engine.privilege.shizuku.ShizukuAvailability

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenShizukuGuide: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenOemTips: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeRefreshShizuku()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        SettingsTopBar(title = "Pengaturan", onBack = onBack)

        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Optional Shizuku Power-User Toggle Card (US-05, FR-16)
            item(key = "shizuku_toggle_card") {
                ErrorShakeContainer(shakeTrigger = state.errorShakeTrigger) {
                    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = "Mode Shizuku",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column {
                                        Text(
                                            text = "Mode Shizuku (Opsional)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Auto pm trim-caches & force-stop tanpa root",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                PlongSquashToggle(
                                    checked = state.isShizukuEffectiveActive,
                                    onCheckedChange = viewModel::onToggleShizuku,
                                    contentDescription = "Toggle Mode Shizuku",
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ShizukuStatusBadge(
                                    isActive = state.isShizukuEffectiveActive,
                                    availability = state.shizukuAvailability,
                                )
                                TextButton(onClick = onOpenShizukuGuide) {
                                    Text("Panduan & Status")
                                }
                            }

                            state.shizukuFeedbackMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 1b. Manual Theme Selector (FR-24: Sistem | Terang | Gelap)
            item(key = "theme_selector_card") {
                ThemeModeSelectorCard(
                    selectedMode = state.themeMode,
                    onSelectMode = viewModel::onSelectThemeMode,
                )
            }

            // 1c. Permissions Center Navigation Card (FR-23)
            item(key = "nav_permissions") {
                SettingsMenuCard(
                    icon = Icons.Rounded.VerifiedUser,
                    title = "Pusat Izin",
                    subtitle = "Cek status izin media, akses penggunaan, SAF sosmed & Shizuku",
                    onClick = onOpenPermissions,
                )
            }

            // 1d. Local Quarantine / Temporary Trash Shortcut (FR-25)
            item(key = "nav_trash") {
                val trashSubtitle = if (state.quarantineCount == 0) {
                    "Kosong • Auto-hapus tiap ${state.trashRetentionDays} hari"
                } else {
                    "${state.quarantineCount} item (${ByteSizeFormatter.format(state.quarantineTotalBytes)}) • Auto-hapus ${state.trashRetentionDays} hari"
                }
                SettingsMenuCard(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Karantina / Sampah Sementara",
                    subtitle = trashSubtitle,
                    onClick = onOpenTrash,
                )
            }

            // 2. Whitelist Navigation Card
            item(key = "nav_whitelist") {
                SettingsMenuCard(
                    icon = Icons.Rounded.Shield,
                    title = "Whitelist",
                    subtitle = "${state.whitelistCount} folder/aplikasi dilindungi dari scan & force-stop",
                    onClick = onOpenWhitelist,
                )
            }

            // 3. Cleanup History Navigation Card
            item(key = "nav_history") {
                SettingsMenuCard(
                    icon = Icons.Rounded.History,
                    title = "Riwayat Pembersihan",
                    subtitle = "Total ${ByteSizeFormatter.format(state.totalBytesFreed)} pernah dilegakan",
                    onClick = onOpenHistory,
                )
            }

            // 4. Auto-detected OEM Tips Card
            item(key = "nav_oem_tips") {
                SettingsMenuCard(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = "Tips HP Kamu (${state.detectedOem.romName})",
                    subtitle = "Panduan izin & background untuk ${state.detectedOem.displayName}",
                    onClick = onOpenOemTips,
                )
            }

            // 5. Privacy & Permission Transparency Card (AUDIT P2)
            item(key = "privacy_transparency_card") {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Transparansi Izin & Privasi",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "• 100% Offline — tidak punya izin INTERNET, jadi data kamu tidak pernah keluar dari HP.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "• Tanpa AccessibilityService & tanpa akses semua file (MANAGE_EXTERNAL_STORAGE).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "• 100% Gratis selamanya — tanpa iklan, tanpa akun/login, dan tanpa pelacak.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "• Database & backup chat WhatsApp/Telegram dikunci permanen agar selalu aman.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 6. Required Offline Footer Info with Brand Logo
            item(key = "footer_info") {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlongLogo(size = 24.dp, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "100% Offline • Tanpa Iklan • v2.2.0",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    // Concise non-crashing guide dialog when Shizuku is not installed or stopped (US-05)
    if (state.showShizukuGuideDialog) {
        val launchIntent = remember(state.shizukuAvailability) {
            viewModel.createLaunchShizukuIntent()
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissShizukuDialog,
            title = {
                Text(
                    text = if (state.shizukuAvailability == ShizukuAvailability.NOT_INSTALLED) {
                        "Shizuku Belum Terpasang"
                    } else {
                        "Layanan Shizuku Belum Jalan"
                    },
                )
            },
            text = {
                Text(
                    text = if (state.shizukuAvailability == ShizukuAvailability.NOT_INSTALLED) {
                        "Mode Shizuku bersifat opsional buat power-user. Pasang aplikasi Shizuku lalu aktifkan via Wireless Debugging. Tanpa Shizuku, Plong tetap berjalan aman dengan Mode Standar."
                    } else {
                        "Aplikasi Shizuku sudah ada, tapi layanannya masih mati. Buka Shizuku dan tekan Mulai (Start), lalu balik ke sini untuk menyalakan toggle."
                    },
                )
            },
            confirmButton = {
                if (launchIntent != null) {
                    TextButton(
                        onClick = {
                            viewModel.dismissShizukuDialog()
                            runCatching { context.startActivity(launchIntent) }
                        },
                    ) {
                        Text("Buka Shizuku")
                    }
                } else {
                    TextButton(
                        onClick = {
                            viewModel.dismissShizukuDialog()
                            onOpenShizukuGuide()
                        },
                    ) {
                        Text("Lihat Panduan")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissShizukuDialog) {
                    Text("Pakai Mode Standar")
                }
            },
        )
    }
}

@Composable
internal fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
) {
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
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
internal fun ShizukuStatusBadge(
    isActive: Boolean,
    availability: ShizukuAvailability,
) {
    val label = if (isActive) {
        "Aktif • Mode Shizuku"
    } else if (availability == ShizukuAvailability.READY) {
        "Nonaktif • Siap Dipakai"
    } else {
        "Nonaktif • ${availability.badgeLabel}"
    }
    val bgColor = if (isActive) {
        PlongTheme.colors.safeBadgeContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isActive) {
        PlongTheme.colors.safeBadgeContent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .clip(LiquidGlassPillShape)
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
        )
    }
}

/**
 * Custom squash-and-stretch toggle knob using Plong's expressive spring physics (US-05).
 */
@Composable
internal fun PlongSquashToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = PlongTheme.isReducedMotion
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = PlongMotionTokens.springOrReducedFade(reducedMotion),
        label = "ShizukuToggleTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = PlongMotionTokens.springOrReducedFade(
            reducedMotion = reducedMotion,
            springSpec = PlongMotionTokens.expressiveSpring(),
        ),
        label = "ShizukuToggleThumb",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (checked) 1.06f else 1.0f,
        animationSpec = PlongMotionTokens.springOrReducedFade(
            reducedMotion = reducedMotion,
            springSpec = PlongMotionTokens.expressiveSpring(),
        ),
        label = "ShizukuToggleStretch",
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            .clip(LiquidGlassPillShape)
            .background(trackColor)
            .semantics {
                role = Role.Switch
                this.contentDescription = contentDescription
            }
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .graphicsLayer {
                    if (!reducedMotion) {
                        scaleX = stretchX
                        scaleY = 1f / stretchX
                    }
                }
                .clip(CircleShape)
                .background(
                    if (checked) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
        )
    }
}

@Composable
private fun ThemeModeSelectorCard(
    selectedMode: PlongThemeMode,
    onSelectMode: (PlongThemeMode) -> Unit,
) {
    val options = PlongThemeMode.entries
    val selectedIndex = options.indexOf(selectedMode).coerceAtLeast(0)
    val reducedMotion = PlongTheme.isReducedMotion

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
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = "Tampilan Tema",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = "Tampilan Tema",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Pilih ikut sistem, terang, atau gelap kapan saja",
                        style = MaterialTheme.typography.bodySmall,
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
                val segmentWidth = maxWidth / options.size
                val indicatorOffset by animateDpAsState(
                    targetValue = segmentWidth * selectedIndex,
                    animationSpec = PlongMotionTokens.springOrReducedFade(
                        reducedMotion = reducedMotion,
                        springSpec = PlongMotionTokens.expressiveSpring(),
                    ),
                    label = "ThemeModeIndicatorOffset",
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(segmentWidth)
                        .height(38.dp)
                        .clip(LiquidGlassPillShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    options.forEach { mode ->
                        val selected = mode == selectedMode
                        val interactionSource = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(LiquidGlassPillShape)
                                .tactilePress(interactionSource)
                                .semantics {
                                    role = Role.RadioButton
                                    contentDescription = "Tema ${mode.label}"
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectMode(mode) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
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
}

@Composable
private fun SettingsMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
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
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
