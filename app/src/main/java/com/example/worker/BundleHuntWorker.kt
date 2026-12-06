package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.data.bundles.BundleFeedStore
import com.example.data.bundles.BundleHuntRunner
import com.example.data.bundles.ComponentPriceResolver
import com.example.data.bundles.DiscoveredBundle
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsRepository
import com.example.data.repository.DealRepository
import com.example.ui.components.formatSar
import java.util.concurrent.TimeUnit

/**
 * Periodic background bundle hunter (default every 2 hours). Rotates through curated discovery
 * queries, refreshes the local bundle feed across local and international stores, prices bundle parts
 * from real listings, and notifies only when every part was priced and the savings are real.
 */
class BundleHuntWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repository = DealRepository(context)
        val settings = repository.settingsRepository.getSettingsSync()
        val outcome = runCatching {
            BundleHuntRunner(repository, BundleFeedStore.get(context), ComponentPriceResolver.create(context, repository)).hunt(seedCount = SEEDS_PER_RUN)
        }.getOrElse { return Result.success() } // never retry-storm the stores; next period tries again

        if (outcome.ran && settings.bundleNotifications && outcome.newHighValue.isNotEmpty()) {
            notifyNewBundles(context, outcome.newHighValue)
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "deal_radar_bundles"
        const val EXTRA_OPEN_BUNDLES = "com.example.extra.OPEN_BUNDLES"
        private const val WORK_NAME = "deal_radar_bundle_hunt"
        private const val ONE_TIME_WORK_NAME = "deal_radar_bundle_hunt_now"
        private const val NOTIFICATION_ID = 9600
        const val SEEDS_PER_RUN = 3

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "بندلات جديدة", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "تنبيه عند العثور على بندلات توفيرها محسوب من أسعار حقيقية لكل قطعة"
                }
            )
        }

        private fun constraints(settings: AppSettings) = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(settings.batteryNotLow)
            .build()

        /** [replace] = true applies a changed interval right away; false keeps the existing schedule. */
        fun schedulePeriodic(context: Context, settings: AppSettings, replace: Boolean = false) {
            val hours = settings.bundleIntervalHours.coerceIn(1, 24).toLong()
            val request = PeriodicWorkRequestBuilder<BundleHuntWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints(settings))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        /** One-off hunt, e.g. on first launch so the Bundles tab is already filled when opened. */
        fun runOnce(context: Context, settings: AppSettings) {
            val request = OneTimeWorkRequestBuilder<BundleHuntWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(
                        if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                    ).build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        suspend fun scheduleFromSettings(context: Context) {
            val settings = SettingsRepository(context).getSettingsSync()
            schedulePeriodic(context, settings)
            if (BundleFeedStore.get(context).feed.value.lastRefreshAt == 0L) runOnce(context, settings)
        }

        fun notifyNewBundles(context: Context, bundles: List<DiscoveredBundle>): Boolean {
            ensureChannel(context)
            val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false

            val best = bundles.sortedByDescending { it.bundle.savingsSar ?: 0.0 }
            val top = best.first().bundle
            val title = if (bundles.size == 1) "بندل جديد بتوفير ${formatSar(top.savingsSar ?: 0.0)}"
            else "${bundles.size} بندلات جديدة بتوفير ملحوظ"
            val lines = best.take(5).map {
                "${it.bundle.deal.storeNameAr}: ${it.bundle.deal.title.take(60)} — وفّر ${formatSar(it.bundle.savingsSar ?: 0.0)} مقارنة بأسعار القطع"
            }
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_BUNDLES, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(
                context, NOTIFICATION_ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_agenda)
                .setContentTitle(title)
                .setContentText(lines.first())
                .setStyle(style)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            return try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
