package com.example

import android.app.Application
import com.example.data.prefs.SettingsRepository
import com.example.data.repository.DealRepository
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
        UpdateCheckWorker.schedulePeriodic(this)

        appScope.launch {
            val settings = SettingsRepository(this@DealRadarApp).getSettingsSync()
            DealCheckWorker.schedulePeriodic(this@DealRadarApp, settings)
        }
    }
}
