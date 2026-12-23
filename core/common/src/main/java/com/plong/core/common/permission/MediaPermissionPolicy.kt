package com.plong.core.common.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class MediaAccessLevel {
    FULL,
    PARTIAL,
    DENIED,
}

data class MediaPermissionSnapshot(
    val level: MediaAccessLevel,
    val hasImages: Boolean,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val hasPartialVisualSelected: Boolean,
    val scopeSummary: String,
) {
    val isFullAccess: Boolean get() = level == MediaAccessLevel.FULL
    val isPartialAccess: Boolean get() = level == MediaAccessLevel.PARTIAL
    val isDenied: Boolean get() = level == MediaAccessLevel.DENIED

    companion object {
        val UNKNOWN_DENIED = MediaPermissionSnapshot(
            level = MediaAccessLevel.DENIED,
            hasImages = false,
            hasVideo = false,
            hasAudio = false,
            hasPartialVisualSelected = false,
            scopeSummary = "Izin media belum aktif.",
        )
    }
}

/**
 * Unified, JVM-testable permission policy for Android 8–15 (API 26–35),
 * cleanly distinguishing full media access, Android 14+ partial visual access
 * (`READ_MEDIA_VISUAL_USER_SELECTED`), and denied/revoked states without ever
 * requesting `MANAGE_EXTERNAL_STORAGE` or `QUERY_ALL_PACKAGES`.
 */
object MediaPermissionPolicy {

    const val PERM_READ_EXTERNAL_STORAGE = Manifest.permission.READ_EXTERNAL_STORAGE
    const val PERM_READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
    const val PERM_READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
    const val PERM_READ_MEDIA_AUDIO = "android.permission.READ_MEDIA_AUDIO"
    const val PERM_READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

    val RESTRICTED_SETTINGS_GUIDE_STEPS: List<String> = listOf(
        "Buka Info Aplikasi Plong lewat tombol di bawah (atau Pengaturan → Aplikasi → Plong).",
        "Ketuk ikon titik tiga (⋮) di pojok kanan atas layar Info Aplikasi.",
        "Pilih \"Izinkan pengaturan yang dibatasi\" (Allow restricted settings) lalu konfirmasi kunci layar.",
        "Kembali ke Akses Penggunaan (Usage Access) dan aktifkan sakelar Plong.",
    )

    fun requiredMediaPermissionsForApi(sdkInt: Int): Array<String> = when {
        sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            PERM_READ_MEDIA_IMAGES,
            PERM_READ_MEDIA_VIDEO,
            PERM_READ_MEDIA_AUDIO,
            PERM_READ_MEDIA_VISUAL_USER_SELECTED,
        )

        sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            PERM_READ_MEDIA_IMAGES,
            PERM_READ_MEDIA_VIDEO,
            PERM_READ_MEDIA_AUDIO,
        )

        else -> arrayOf(PERM_READ_EXTERNAL_STORAGE)
    }

    fun evaluate(
        sdkInt: Int,
        grantedPermissions: Set<String>,
    ): MediaPermissionSnapshot {
        if (sdkInt < Build.VERSION_CODES.TIRAMISU) {
            val hasStorage = PERM_READ_EXTERNAL_STORAGE in grantedPermissions
            return if (hasStorage) {
                MediaPermissionSnapshot(
                    level = MediaAccessLevel.FULL,
                    hasImages = true,
                    hasVideo = true,
                    hasAudio = true,
                    hasPartialVisualSelected = false,
                    scopeSummary = "Cakupan scan: Penyimpanan media penuh (Android 8–12).",
                )
            } else {
                MediaPermissionSnapshot(
                    level = MediaAccessLevel.DENIED,
                    hasImages = false,
                    hasVideo = false,
                    hasAudio = false,
                    hasPartialVisualSelected = false,
                    scopeSummary = "Izin penyimpanan belum aktif. Hanya cache internal Plong & folder SAF yang bisa dicek.",
                )
            }
        }

        val hasImages = PERM_READ_MEDIA_IMAGES in grantedPermissions
        val hasVideo = PERM_READ_MEDIA_VIDEO in grantedPermissions
        val hasAudio = PERM_READ_MEDIA_AUDIO in grantedPermissions
        val hasPartialVisual = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            PERM_READ_MEDIA_VISUAL_USER_SELECTED in grantedPermissions

        // Full access requires Images + Video + Audio (partial visual selection alone is NEVER FULL).
        if (hasImages && hasVideo && hasAudio) {
            return MediaPermissionSnapshot(
                level = MediaAccessLevel.FULL,
                hasImages = true,
                hasVideo = true,
                hasAudio = true,
                hasPartialVisualSelected = false,
                scopeSummary = "Cakupan scan: Media penuh (Foto, Video & Audio).",
            )
        }

        if (hasPartialVisual || hasImages || hasVideo || hasAudio) {
            val scopes = buildList {
                if (hasImages) add("Foto penuh")
                if (hasVideo) add("Video penuh")
                if (!hasImages && !hasVideo && hasPartialVisual) add("Foto/Video pilihan saja")
                if (hasAudio) add("Audio")
            }
            val scopeText = scopes.joinToString(", ")
            return MediaPermissionSnapshot(
                level = MediaAccessLevel.PARTIAL,
                hasImages = hasImages,
                hasVideo = hasVideo,
                hasAudio = hasAudio,
                hasPartialVisualSelected = hasPartialVisual && (!hasImages || !hasVideo),
                scopeSummary = "Cakupan scan terbatas ($scopeText). Sebagian file besar mungkin belum terlihat; buka Pengaturan untuk akses penuh.",
            )
        }

        return MediaPermissionSnapshot(
            level = MediaAccessLevel.DENIED,
            hasImages = false,
            hasVideo = false,
            hasAudio = false,
            hasPartialVisualSelected = false,
            scopeSummary = "Izin media ditolak atau dicabut. Aktifkan izin media agar Plong bisa memindai file bersama.",
        )
    }

    fun inspectCurrent(context: Context): MediaPermissionSnapshot {
        val candidates = requiredMediaPermissionsForApi(Build.VERSION.SDK_INT)
        val granted = candidates.filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }.toSet()
        return evaluate(Build.VERSION.SDK_INT, granted)
    }

    fun isRestrictedSettingsApplicable(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.TIRAMISU

    fun createAppPermissionSettingsIntent(packageName: String): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
