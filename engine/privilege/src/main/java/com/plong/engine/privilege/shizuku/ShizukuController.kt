package com.plong.engine.privilege.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton

enum class ShizukuAvailability(val badgeLabel: String) {
    NOT_INSTALLED("Belum Terpasang"),
    NOT_RUNNING("Layanan Mati"),
    PERMISSION_REQUIRED("Perlu Izin Binder"),
    READY("Aktif"),
}

/**
 * Encapsulates all Shizuku installation, Binder liveness, and permission checks behind a
 * crash-safe controller so UI layers never invoke Shizuku APIs directly (FR-16, Principle #4).
 */
@Singleton
class ShizukuController @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _availability = MutableStateFlow(ShizukuAvailability.NOT_INSTALLED)
    val availability: StateFlow<ShizukuAvailability> = _availability.asStateFlow()

    private val _lastPermissionDeniedEvent = MutableStateFlow(0)
    val lastPermissionDeniedEvent: StateFlow<Int> = _lastPermissionDeniedEvent.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshAvailability()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshAvailability()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                refreshAvailability()
                if (grantResult != PackageManager.PERMISSION_GRANTED) {
                    _lastPermissionDeniedEvent.value += 1
                }
            }
        }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshAvailability()
    }

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    SHIZUKU_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun refreshAvailability(): ShizukuAvailability {
        val status = computeAvailability(
            installed = isShizukuInstalled(),
            binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false),
            preV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false),
            permissionGranted = runCatching {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false),
        )
        _availability.value = status
        return status
    }

    fun requestBinderPermission(): Boolean {
        val current = refreshAvailability()
        if (current != ShizukuAvailability.PERMISSION_REQUIRED) return false
        return runCatching {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
                true
            }
        }.getOrDefault(false)
    }

    fun createLaunchShizukuIntent(): Intent? {
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE_NAME)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    companion object {
        const val SHIZUKU_PACKAGE_NAME = "moe.shizuku.privileged.api"
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 2026

        fun computeAvailability(
            installed: Boolean,
            binderAlive: Boolean,
            preV11: Boolean,
            permissionGranted: Boolean,
        ): ShizukuAvailability = when {
            !installed && !binderAlive -> ShizukuAvailability.NOT_INSTALLED
            !binderAlive || preV11 -> ShizukuAvailability.NOT_RUNNING
            !permissionGranted -> ShizukuAvailability.PERMISSION_REQUIRED
            else -> ShizukuAvailability.READY
        }
    }
}
