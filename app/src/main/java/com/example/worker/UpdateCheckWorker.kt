package com.example.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import com.example.data.update.AppUpdateInfo
import com.example.data.update.UpdateCheckResult
import com.example.data.update.UpdateChecker
import java.util.concurrent.TimeUnit

/**
 * Periodic background check for a newer app release (token-free GitHub Releases API).
 * Notifies once per new versionCode; tapping the notification downloads the APK.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return when (val result = UpdateChecker().check()) {
            is UpdateCheckResult.Available -> {
                val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (prefs.getInt(KEY_LAST_NOTIFIED_CODE, 0) < result.info.versionCode) {
                    if (notifyUpdate(applicationContext, result.info)) {
                        prefs.edit().putInt(KEY_LAST_NOTIFIED_CODE, result.info.versionCode).apply()
                    }
                }
                Result.success()
            }
            is UpdateCheckResult.UpToDate -> Result.success()
            is UpdateCheckResult.Failed -> Result.success() // try again next period; never spam retries
        }
    }

    companion object {
        const val CHANNEL_ID = "deal_radar_app_updates"
        private const val WORK_NAME = "deal_radar_update_check"
        private const val PREFS = "app_update_prefs"
        private const val KEY_LAST_NOTIFIED_CODE = "last_notified_version_code"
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

        fun downloadIntent(info: AppUpdateInfo): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Returns true when the notification was actually posted. */
        fun notifyUpdate(context: Context, info: AppUpdateInfo): Boolean {
            ensureChannel(context)
            val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!hasPermission) return false

            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                downloadIntent(info),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("تحديث جديد متوفر: ${info.versionName}")
                .setContentText("اضغط لتنزيل أحدث إصدار من رادار العروض وتثبيته")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            return true
        }
    }
}
