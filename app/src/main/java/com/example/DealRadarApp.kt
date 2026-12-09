package com.example

import android.app.Application
import com.example.data.prefs.SettingsRepository
import com.example.data.repository.DealRepository
import com.example.worker.BundleHuntWorker
import com.example.worker.DealCheckWorker
import com.example.worker.UpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DealRadarApp : Application() {
    lateinit var repository: DealRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repository = DealRepository(this)
        DealCheckWorker.ensureChannel(this)
        UpdateCheckWorker.ensureChannel(this)
        BundleHuntWorker.ensureChannel(this)

        // Feed files from older bundle formats; nothing reads them any more
        appScope.launch { runCatching { listOf("bundle_feed.json", "bundle_feed_v2.json").forEach { java.io.File(filesDir, it).delete() } } }

        appScope.launch {
            // Scheduling must never crash app startup (e.g. WorkManager not initialized in tests)
            runCatching {
                val settings = SettingsRepository(this@DealRadarApp).getSettingsSync()
                DealCheckWorker.schedulePeriodic(this@DealRadarApp, settings)
            }
            runCatching { UpdateCheckWorker.schedulePeriodic(this@DealRadarApp) }
            runCatching { BundleHuntWorker.scheduleFromSettings(this@DealRadarApp) }
        }
    }
}
