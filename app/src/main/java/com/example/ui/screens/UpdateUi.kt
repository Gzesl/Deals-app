package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.update.ApkInstaller
import com.example.data.update.AppUpdateInfo
import com.example.ui.UpdateUiState
import com.example.ui.components.openDealInCustomTab
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.OneUiSurfaceHighest
import com.example.ui.theme.SamsungBlue

/** Arabic status line for an update state; null while idle. */
fun updateStatusText(state: UpdateUiState): String? = when (state) {
    UpdateUiState.Idle -> null
    UpdateUiState.Checking -> "جارٍ البحث عن تحديث…"
    is UpdateUiState.UpToDate -> "أنت تستخدم أحدث إصدار ✓"
    is UpdateUiState.Available -> "يتوفر إصدار جديد: ${state.info.versionName}"
    is UpdateUiState.NoApk -> "صدر الإصدار ${state.versionName} لكن لم يُرفع ملف APK بعد، حاول لاحقاً"
    is UpdateUiState.Failed -> state.messageAr
    is UpdateUiState.Downloading -> if (state.progress < 0f) "جارٍ التنزيل…" else "جارٍ التنزيل… ${(state.progress * 100).toInt()}%"
    is UpdateUiState.ReadyToInstall -> "اكتمل التنزيل، جاهز للتثبيت"
}

/** Starts the system installer, sending the user to "install unknown apps" first when needed. */
fun launchInstaller(context: Context, state: UpdateUiState.ReadyToInstall): String? {
    return try {
        if (!ApkInstaller.canInstall(context)) {
            context.startActivity(ApkInstaller.unknownSourcesSettingsIntent(context))
            "اسمح لرادار العروض بتثبيت التطبيقات ثم اضغط «تثبيت» مرة أخرى"
        } else {
            context.startActivity(ApkInstaller.installIntent(context, state.apk))
            null
        }
    } catch (_: Exception) {
        "تعذر فتح أداة التثبيت"
    }
}

@Composable
fun AppUpdateCardContent(
    state: UpdateUiState,
    onCheck: () -> Unit,
    onOpenDialog: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Button(
            onClick = onCheck,
            enabled = state !is UpdateUiState.Checking && state !is UpdateUiState.Downloading,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("check_update_button")
        ) {
            if (state is UpdateUiState.Checking) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
            }
            Spacer(Modifier.width(8.dp))
            Text("البحث عن تحديث", style = MaterialTheme.typography.labelLarge)
        }
        updateStatusText(state)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = when (state) {
                    is UpdateUiState.UpToDate -> BadgeGreen
                    is UpdateUiState.Failed -> BadgeRed
                    is UpdateUiState.Available, is UpdateUiState.ReadyToInstall -> SamsungBlue
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        if (state is UpdateUiState.Available || state is UpdateUiState.Downloading || state is UpdateUiState.ReadyToInstall) {
            TextButton(onClick = onOpenDialog) { Text("عرض التفاصيل والتثبيت") }
        }
        Text(
            "يفحص التطبيق التحديثات تلقائياً كل 12 ساعة ويرسل إشعاراً عند صدور إصدار جديد.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OneUiSurface,
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = SamsungBlue) },
        title = {
            Text(
                when (state) {
                    is UpdateUiState.Available, is UpdateUiState.Downloading, is UpdateUiState.ReadyToInstall ->
                        "يتوفر تحديث جديد للتطبيق"
                    else -> "تحديث التطبيق"
                },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val info = when (state) {
                    is UpdateUiState.Available -> state.info
                    is UpdateUiState.Downloading -> state.info
                    is UpdateUiState.ReadyToInstall -> state.info
                    else -> null
                }
                if (info != null) {
                    Text(
                        "${BuildConfig.VERSION_NAME}  ←  ${info.versionName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = SamsungBlue
                    )
                    info.apkSizeBytes?.let {
                        Text(
                            "الحجم: ${String.format(java.util.Locale.US, "%.1f", it / 1_048_576.0)} م.ب",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (info.notes.isNotBlank()) {
                        Text("ما الجديد", style = MaterialTheme.typography.titleSmall)
                        Column(
                            modifier = Modifier
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(info.notes, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    updateStatusText(state)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (state is UpdateUiState.Checking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
                if (state is UpdateUiState.Downloading) {
                    if (state.progress < 0f) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = SamsungBlue,
                            trackColor = OneUiSurfaceHighest
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = SamsungBlue,
                            trackColor = OneUiSurfaceHighest
                        )
                    }
                    Text(updateStatusText(state).orEmpty(), style = MaterialTheme.typography.bodySmall)
                }
                if (state is UpdateUiState.ReadyToInstall) {
                    Text(updateStatusText(state).orEmpty(), style = MaterialTheme.typography.bodySmall, color = BadgeGreen)
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateUiState.Available -> Button(onClick = { onDownload(state.info) }) { Text("تنزيل وتثبيت") }
                is UpdateUiState.Downloading -> TextButton(onClick = onCancelDownload) { Text("إلغاء التنزيل") }
                is UpdateUiState.ReadyToInstall -> Button(onClick = {
                    launchInstaller(context, state)?.let(onMessage)
                }) { Text("تثبيت") }
                is UpdateUiState.NoApk -> TextButton(onClick = {
                    openDealInCustomTab(context, state.releasePageUrl)
                }) { Text("صفحة الإصدار") }
                is UpdateUiState.Failed -> TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
                else -> TextButton(onClick = onDismiss) { Text("حسناً") }
            }
        },
        dismissButton = {
            if (state !is UpdateUiState.Idle && state !is UpdateUiState.UpToDate && state !is UpdateUiState.Checking) {
                TextButton(onClick = onDismiss) { Text("لاحقاً") }
            }
        }
    )
}
