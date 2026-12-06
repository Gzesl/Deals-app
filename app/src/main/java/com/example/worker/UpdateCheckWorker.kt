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
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.data.update.AppUpdateInfo
import com.example.data.update.UpdateCheckResult
import com.example.data.update.UpdateChecker
import java.util.concurrent.TimeUnit

/**
 * Periodic background check for a newer app release (token-free GitHub Releases API).
 * Notifies once per new version; tapping the notification opens the app straight into the update dialog.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return when (val result = UpdateChecker().check()) {
            is UpdateCheckResult.Available -> {
                val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (prefs.getString(KEY_LAST_NOTIFIED_VERSION, null) != result.info.versionName) {
                    if (notifyUpdate(applicationContext, result.info)) {
                        prefs.edit().putString(KEY_LAST_NOTIFIED_VERSION, result.info.versionName).apply()
                    }
                }
                Result.success()
            }
            is UpdateCheckResult.UpToDate, is UpdateCheckResult.NoApkPublished -> Result.success()
            is UpdateCheckResult.Failed -> Result.success() // try again next period; never spam retries
        }
    }

    companion object {
        const val CHANNEL_ID = "deal_radar_app_updates"
        private const val WORK_NAME = "deal_radar_update_check"
        private const val PREFS = "app_update_prefs"
        private const val KEY_LAST_NOTIFIED_VERSION = "last_notified_version_name"
        const val EXTRA_OPEN_UPDATE = "com.example.extra.OPEN_UPDATE"
        private const val NOTIFICATION_ID = 9500

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تحديثات التطبيق",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "تنبيه عند توفر إصدار جديد من رادار العروض"
            }
            nm.createNotificationChannel(channel)
        }

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun openUpdateIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        /** Returns true when the notification was actually posted. */
        fun notifyUpdate(context: Context, info: AppUpdateInfo): Boolean {
            ensureChannel(context)
            val runtimeGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            val hasPermission = runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (!hasPermission) return false

            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                openUpdateIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("يتوفر تحديث جديد للتطبيق")
                .setContentText("الإصدار ${info.versionName} جاهز — اضغط لعرض التفاصيل والتثبيت")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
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
