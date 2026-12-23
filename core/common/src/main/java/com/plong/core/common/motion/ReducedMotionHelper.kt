package com.plong.core.common.motion

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Reads and observes Android's global ANIMATOR_DURATION_SCALE setting so Plong
 * respects system reduced-motion accessibility preferences (NFR-07).
 */
object ReducedMotionHelper {

    fun isReducedMotion(animatorDurationScale: Float): Boolean = animatorDurationScale == 0f

    fun readAnimatorDurationScale(context: Context): Float {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }

    fun isReducedMotionEnabled(context: Context): Boolean =
        isReducedMotion(readAnimatorDurationScale(context))

    fun observeReducedMotion(context: Context): Flow<Boolean> = callbackFlow {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(isReducedMotionEnabled(context))
            }
        }

        trySend(isReducedMotionEnabled(context))
        runCatching {
            resolver.registerContentObserver(uri, false, observer)
        }

        awaitClose {
            runCatching {
                resolver.unregisterContentObserver(observer)
            }
        }
    }.distinctUntilChanged()
}
