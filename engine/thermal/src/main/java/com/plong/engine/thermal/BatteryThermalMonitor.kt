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
 * Thermal severity tiers per FR-13: Normal (<38°C), Hangat (38–41°C), Panas (>=42°C),
 * plus [UNAVAILABLE] when the battery temperature sensor is absent or reports invalid data.
 */
enum class ThermalLevel(
    val label: String,
    val description: String,
) {
    UNAVAILABLE(
        label = "Tidak Tersedia",
        description = "Sensor suhu baterai belum terbaca atau tidak tersedia di perangkat ini.",
    ),
    NORMAL(
        label = "Normal",
        description = "Suhu baterai adem dan nyaman dipakai.",
    ),
    WARM(
        label = "Hangat",
        description = "Suhu baterai mulai hangat, cek aplikasi latar belakang yang aktif.",
    ),
    HOT(
        label = "Panas",
        description = "Suhu baterai tinggi! Istirahatkan sejenak atau hentikan aplikasi berat.",
    ),
}

enum class ThermalSensorStatus {
    AVAILABLE,
    UNAVAILABLE,
    INVALID_READING,
}

data class ThermalSnapshot(
    val temperatureC: Float?,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val level: ThermalLevel,
    val sensorStatus: ThermalSensorStatus = if (temperatureC != null) {
        ThermalSensorStatus.AVAILABLE
    } else {
        ThermalSensorStatus.UNAVAILABLE
    },
    val recordedAtEpochMs: Long,
)

object ThermalLevelMapper {
    const val MIN_VALID_TEMP_C = 0.1f
    const val MAX_VALID_TEMP_C = 100.0f

    fun isValidTemperature(temperatureC: Float?): Boolean {
        return temperatureC != null &&
            temperatureC.isFinite() &&
            temperatureC >= MIN_VALID_TEMP_C &&
            temperatureC <= MAX_VALID_TEMP_C
    }

    /**
     * Parses Android `BatteryManager.EXTRA_TEMPERATURE` (in tenths of °C).
     * Never falls back to a fake 30.0°C value.
     */
    fun parseExtraTemperature(
        hasExtra: Boolean,
        rawTenths: Int,
    ): Pair<Float?, ThermalSensorStatus> {
        if (!hasExtra || rawTenths == Int.MIN_VALUE) {
            return null to ThermalSensorStatus.UNAVAILABLE
        }
        val tempC = rawTenths / 10f
        if (!isValidTemperature(tempC)) {
            return null to ThermalSensorStatus.INVALID_READING
        }
        return tempC to ThermalSensorStatus.AVAILABLE
    }

    fun fromTemperature(temperatureC: Float?): ThermalLevel {
        if (!isValidTemperature(temperatureC)) return ThermalLevel.UNAVAILABLE
        val valid = temperatureC!!
        return when {
            valid >= 42.0f -> ThermalLevel.HOT
            valid >= 38.0f -> ThermalLevel.WARM
            else -> ThermalLevel.NORMAL
        }
    }
}

/**
 * Reads real-time battery temperature via [BatteryManager.EXTRA_TEMPERATURE] and persists
 * valid rolling 24-hour thermal samples locally in Room (FR-13).
 *
 * Never fabricates fallback readings when the sensor is unavailable or invalid.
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
        if (stickyIntent != null) {
            trySend(parseBatteryIntent(stickyIntent))
        } else {
            trySend(
                ThermalSnapshot(
                    temperatureC = null,
                    batteryPercent = 0,
                    isCharging = false,
                    level = ThermalLevel.UNAVAILABLE,
                    sensorStatus = ThermalSensorStatus.UNAVAILABLE,
                    recordedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }

        awaitClose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }.distinctUntilChanged { old, new ->
        old.temperatureC == new.temperatureC &&
            old.sensorStatus == new.sensorStatus &&
            old.batteryPercent == new.batteryPercent &&
            old.isCharging == new.isCharging
    }

    fun observeRolling24hSamples(): Flow<List<ThermalSampleEntity>> {
        val cutoff = System.currentTimeMillis() - TWENTY_FOUR_HOURS_MS
        return thermalSampleDao.observeSince(cutoff)
    }

    suspend fun recordSample(snapshot: ThermalSnapshot) = withContext(ioDispatcher) {
        val validTemp = snapshot.temperatureC
        if (
            snapshot.sensorStatus != ThermalSensorStatus.AVAILABLE ||
            !ThermalLevelMapper.isValidTemperature(validTemp) ||
            validTemp == null
        ) {
            // Never persist unavailable or invalid temperature readings into Room history.
            return@withContext
        }

        val now = snapshot.recordedAtEpochMs
        thermalSampleDao.insert(
            ThermalSampleEntity(
                temperatureC = validTemp,
                batteryPercent = snapshot.batteryPercent,
                isCharging = snapshot.isCharging,
                recordedAt = now,
            ),
        )
        thermalSampleDao.deleteOlderThan(now - TWENTY_FOUR_HOURS_MS)
    }

    private fun parseBatteryIntent(intent: Intent): ThermalSnapshot {
        val hasExtra = intent.hasExtra(BatteryManager.EXTRA_TEMPERATURE)
        val rawTempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val (temperatureC, sensorStatus) = ThermalLevelMapper.parseExtraTemperature(
            hasExtra = hasExtra,
            rawTenths = rawTempTenths,
        )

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
            sensorStatus = sensorStatus,
            recordedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private companion object {
        const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L
    }
}
