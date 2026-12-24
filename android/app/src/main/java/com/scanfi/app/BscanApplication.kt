package com.scanfi.app

import android.app.Application

class BscanApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Anything a run that died left half-stored is finished now, not left in a folder.
        container.startCaptureRecovery()
        // If this run dies, the next one can say why.
        com.scanfi.app.core.data.storage.CrashLog.install(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW && ::container.isInitialized) {
            container.bitmapLoader.clearMemoryCache()
        }
    }
}
