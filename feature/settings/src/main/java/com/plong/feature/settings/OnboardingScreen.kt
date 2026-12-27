package com.plong.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.designsystem.components.LiquidGlassPillShape
import com.plong.core.designsystem.components.LiquidGlassSurface
import com.plong.core.designsystem.components.PlongLogo
import com.plong.core.designsystem.components.PlongPrimaryPillButton
import com.plong.core.designsystem.components.SafetyReassuranceBadge
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.theme.PlongTheme

/**
 * Concise 3-step onboarding screen shown once when `hasCompletedOnboarding == false` (FR-23).
 */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = PlongTheme.isReducedMotion

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Top header: step badge + skip action
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "${state.currentStep + 1} / ${state.totalSteps}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            if (!state.isLastStep) {
                TextButton(
                    enabled = !state.isFinishing,
                    onClick = { viewModel.completeOnboarding(onFinished) },
                ) {
                    Text("Lewati")
                }
            } else {
                Spacer(modifier = Modifier.width(64.dp))
            }
        }

        // Animated step body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = state.currentStep,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(PlongMotionTokens.enterSpec(reducedMotion = true)) togetherWith
                            fadeOut(PlongMotionTokens.exitSpec(reducedMotion = true))
                    } else {
                        val forward = targetState > initialState
                        (slideInHorizontally(PlongMotionTokens.enterSpec(reducedMotion = false)) { w ->
                            if (forward) w / 4 else -w / 4
                        } + fadeIn(PlongMotionTokens.enterSpec(reducedMotion = false))) togetherWith
                            (slideOutHorizontally(PlongMotionTokens.exitSpec(reducedMotion = false)) { w ->
                                if (forward) -w / 4 else w / 4
                            } + fadeOut(PlongMotionTokens.exitSpec(reducedMotion = false)))
                    }
                },
                label = "OnboardingStepContent",
            ) { step ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (step) {
                        0 -> OnboardingStepPhilosophy()
                        1 -> OnboardingStepModes()
                        else -> OnboardingStepPermissions()
                    }
                }
            }
        }

        // Step indicators
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(state.totalSteps) { index ->
                val selected = index == state.currentStep
                val dotWidth by animateDpAsState(
                    targetValue = if (selected) 26.dp else 8.dp,
                    animationSpec = PlongMotionTokens.springOrReducedFade(
                        reducedMotion = reducedMotion,
                        springSpec = PlongMotionTokens.expressiveSpring(),
                    ),
                    label = "OnboardingDot_$index",
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(dotWidth)
                        .clip(LiquidGlassPillShape)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .semantics { contentDescription = "Langkah ${index + 1}" }
                        .clickable { viewModel.goToStep(index) },
                )
            }
        }

        // Bottom controls (1 solid primary CTA)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.currentStep > 0) {
                TextButton(
                    enabled = !state.isFinishing,
                    onClick = viewModel::previousStep,
                    modifier = Modifier.height(52.dp),
                ) {
                    Text("Kembali")
                }
            }

            PlongPrimaryPillButton(
                text = if (state.isLastStep) "Mulai Pakai Plong" else "Lanjut",
                enabled = !state.isFinishing,
                onClick = {
                    if (state.isLastStep) {
                        viewModel.completeOnboarding(onFinished)
                    } else {
                        viewModel.nextStep()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OnboardingStepPhilosophy() {
    Box(
        modifier = Modifier
            .size(132.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        PlongLogo(size = 104.dp)
    }

    Text(
        text = "Halo! Kenalan sama Plong",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    Text(
        text = "Bantu bikin HP lebih lega dengan jujur, 100% offline, dan bebas iklan selamanya.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 8.dp),
    )

    Spacer(modifier = Modifier.height(4.dp))

    OnboardingInfoCard(
        icon = Icons.Rounded.Lock,
        title = "100% Offline & Gratis Selamanya",
        subtitle = "Tanpa izin internet, tanpa login, tanpa iklan, dan tanpa fitur Pro yang dikunci.",
    )
    OnboardingInfoCard(
        icon = Icons.Rounded.Shield,
        title = "Chat WA & Telegram Terkunci Aman",
        subtitle = "File database (msgstore) serta folder Databases & Backups tidak pernah tersentuh.",
    )
    OnboardingInfoCard(
        icon = Icons.Rounded.VerifiedUser,
        title = "Jujur Tanpa Gimmick",
        subtitle = "Semua angka ruang kosong dan suhu baterai dibaca langsung dari API sistem asli.",
    )
}

@Composable
private fun OnboardingStepModes() {
    Text(
        text = "Dua Cara Bersih-Bersih",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    Text(
        text = "Pilih cara yang paling nyaman buat kamu. Default-nya langsung siap pakai tanpa ribet.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(4.dp))

    OnboardingInfoCard(
        icon = Icons.Rounded.Shield,
        title = "Mode Standar (Default)",
        subtitle = "Ramah Google Play dan tanpa root. Memakai izin media & SAF serta pintasan Info Aplikasi.",
    )
    OnboardingInfoCard(
        icon = Icons.Rounded.Bolt,
        title = "Mode Shizuku (Opsional)",
        subtitle = "Untuk power-user: menjalankan pm trim-caches & force-stop otomatis. Otomatis balik ke Mode Standar kalau Shizuku mati.",
    )

    Spacer(modifier = Modifier.height(4.dp))
    SafetyReassuranceBadge(text = "Tenang, bisa diganti kapan saja di Pengaturan")
}

@Composable
private fun OnboardingStepPermissions() {
    Text(
        text = "Ringkasan Izin Dasar",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    Text(
        text = "Plong hanya minta izin yang benar-benar dibutuhkan. Tidak ada izin semua file atau AccessibilityService.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(4.dp))

    OnboardingInfoCard(
        icon = Icons.Rounded.PermMedia,
        title = "Izin Media",
        subtitle = "Diperlukan untuk memindai file besar, APK bekas, dan media bersama secara aman.",
    )
    OnboardingInfoCard(
        icon = Icons.Rounded.QueryStats,
        title = "Akses Penggunaan (Opsional)",
        subtitle = "Hanya untuk mendeteksi aplikasi paling aktif di layar Pendingin HP.",
    )
    OnboardingInfoCard(
        icon = Icons.Rounded.FolderOpen,
        title = "Folder SAF WA/Telegram (Opsional)",
        subtitle = "Kamu pilih sendiri folder media yang boleh dipindai di Android 11+.",
    )

    Spacer(modifier = Modifier.height(4.dp))
    SafetyReassuranceBadge(text = "Semua status izin bisa dicek di Pusat Izin")
}

@Composable
private fun OnboardingInfoCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    LiquidGlassSurface(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(21.dp),
                )
            }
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
        }
    }
}
