package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.prefs.AppSettings
import com.example.data.repository.DealRepository
import com.example.domain.model.DealBadgeType
import com.example.domain.model.DealItem
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Periodic WorkManager worker that checks enabled product watches across enabled stores
 * and emits grouped high-priority Arabic notifications only on verified target hits or genuine drops
 * that have never been notified at that price before.
 */
class DealCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = DealRepository(applicationContext)
        val watches = repo.getEnabledWatchesSync()
        val nowMs = System.currentTimeMillis()
        repo.settingsRepository.updateLastBackgroundCheck(nowMs)

        if (watches.isEmpty()) return Result.success()

        val alertsToNotify = mutableListOf<Pair<String, DealItem>>()

        for (watch in watches) {
            val report = repo.searchDeals(
                rawQuery = watch.query,
                strictMode = watch.strictMode,
                explicitMaxPriceSar = watch.targetPriceSar,
                watchId = watch.id
            )
            repo.updateWatchLastChecked(watch.id, nowMs)

            // Pick best verified deal (exclude untrusted AliExpress listings)
            val bestDeal = report.deals
                .filter { it.isAliExpressTrusted }
                .minByOrNull { it.breakdown.totalLandedSar }
                ?: continue

            val currentPrice = bestDeal.breakdown.totalLandedSar
            val hitTarget = watch.targetPriceSar != null && currentPrice <= watch.targetPriceSar
            val genuineDrop = bestDeal.badge == DealBadgeType.ALL_TIME_LOW ||
                bestDeal.badge == DealBadgeType.GENUINE_DROP

            val neverNotifiedAtThisPrice = watch.lastNotifiedPriceSar == null ||
                currentPrice < (watch.lastNotifiedPriceSar - 1.0)

            if ((hitTarget || genuineDrop) && neverNotifiedAtThisPrice) {
                repo.updateWatchLastNotified(watch.id, currentPrice, nowMs)
                alertsToNotify += watch.query to bestDeal
            }
        }

        if (alertsToNotify.isNotEmpty()) {
            sendGroupedNotifications(applicationContext, alertsToNotify)
        }

        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "deal_radar_price_drops"
        private const val WORK_NAME = "deal_radar_periodic_check"
        private const val GROUP_KEY = "com.aistudio.dealradar.GROUP_PRICE_DROPS"
        private const val SUMMARY_ID = 9000

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        fun schedulePeriodic(context: Context, settings: AppSettings) {
            val intervalMinutes = settings.checkIntervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .setRequiresBatteryNotLow(settings.batteryNotLow)
                .build()

            val request = PeriodicWorkRequestBuilder<DealCheckWorker>(
                intervalMinutes,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<DealCheckWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun sendGroupedNotifications(
            context: Context,
            alerts: List<Pair<String, DealItem>>
        ) {
            ensureChannel(context)
            val hasPermission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            if (!hasPermission) return

            val manager = NotificationManagerCompat.from(context)
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            alerts.forEachIndexed { index, (_, deal) ->
                val priceRounded = deal.breakdown.totalLandedSar.roundToInt()
                val title = "🔥 عرض جديد: ${deal.storeNameAr}"
                val body = "${deal.title} — $priceRounded ر.س واصل (${deal.badge.labelAr})"

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setGroup(GROUP_KEY)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()

                manager.notify(9100 + index, notification)
            }

            if (alerts.size > 1) {
                val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("رادار العروض: ${alerts.size} تخفيضات جديدة")
                    .setContentText("اضغط لاستعراض أفضل الأسعار الواصلة بالريال")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setGroup(GROUP_KEY)
                    .setGroupSummary(true)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()
                manager.notify(SUMMARY_ID, summary)
            }
        }
    }
}
