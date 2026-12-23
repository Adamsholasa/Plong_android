package com.plong.engine.thermal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.database.dao.ThermalSampleDao
import com.plong.core.database.entity.ThermalSampleEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thermal severity tiers per FR-13: Normal (<38°C), Hangat (38–41°C), Panas (>=42°C).
 */
enum class ThermalLevel(
    val label: String,
    val description: String,
) {
    NORMAL(
        label = "Normal",
        description = "Suhu HP adem dan nyaman dipakai.",
    ),
    WARM(
        label = "Hangat",
        description = "HP mulai hangat, cek aplikasi latar belakang yang aktif.",
    ),
    HOT(
        label = "Panas",
        description = "Suhu HP tinggi! Istirahatkan sejenak atau hentikan aplikasi berat.",
    ),
}

data class ThermalSnapshot(
    val temperatureC: Float,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val level: ThermalLevel,
    val recordedAtEpochMs: Long,
)

object ThermalLevelMapper {
    fun fromTemperature(temperatureC: Float): ThermalLevel = when {
        temperatureC >= 42.0f -> ThermalLevel.HOT
        temperatureC >= 38.0f -> ThermalLevel.WARM
        else -> ThermalLevel.NORMAL
    }
}

/**
 * Reads real-time battery temperature via [BatteryManager.EXTRA_TEMPERATURE] and persists
 * rolling 24-hour thermal samples locally in Room (FR-13).
 */
@Singleton
class BatteryThermalMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val thermalSampleDao: ThermalSampleDao,
) {

    fun observeThermalState(): Flow<ThermalSnapshot> = callbackFlow {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                intent?.let { parseBatteryIntent(it) }?.let { trySend(it) }
            }
        }

        val stickyIntent = ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        stickyIntent?.let { parseBatteryIntent(it) }?.let { trySend(it) }

        awaitClose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }.distinctUntilChanged { old, new ->
        old.temperatureC == new.temperatureC &&
            old.batteryPercent == new.batteryPercent &&
            old.isCharging == new.isCharging
    }

    fun observeRolling24hSamples(): Flow<List<ThermalSampleEntity>> {
        val cutoff = System.currentTimeMillis() - TWENTY_FOUR_HOURS_MS
        return thermalSampleDao.observeSince(cutoff)
    }

    suspend fun recordSample(snapshot: ThermalSnapshot) = withContext(ioDispatcher) {
        val now = snapshot.recordedAtEpochMs
        thermalSampleDao.insert(
            ThermalSampleEntity(
                temperatureC = snapshot.temperatureC,
                batteryPercent = snapshot.batteryPercent,
                isCharging = snapshot.isCharging,
                recordedAt = now,
            ),
        )
        thermalSampleDao.deleteOlderThan(now - TWENTY_FOUR_HOURS_MS)
    }

    private fun parseBatteryIntent(intent: Intent): ThermalSnapshot {
        val rawTempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300)
        val temperatureC = rawTempTenths / 10f

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val batteryPercent = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return ThermalSnapshot(
            temperatureC = temperatureC,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            level = ThermalLevelMapper.fromTemperature(temperatureC),
            recordedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private companion object {
        const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L
    }
}
