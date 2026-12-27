package com.plong.app

import android.app.Application
import com.plong.app.work.QuarantinePurgeWorker
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PlongApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        QuarantinePurgeWorker.schedule(this)
    }
}
