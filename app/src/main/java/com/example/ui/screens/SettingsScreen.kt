package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.prefs.AppSettings
import com.example.domain.engine.InterestCategory
import com.example.ui.UpdateUiState
import com.example.data.prefs.BUNDLE_INTERVAL_OPTIONS_HOURS
import com.example.ui.components.OneUiHeader
import com.example.ui.components.formatRelativeDateAr
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.SamsungBlue
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onIntervalChange: (Int) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onBatteryNotLowChange: (Boolean) -> Unit,
    onAddMutedWord: (String) -> Unit,
    onRemoveMutedWord: (String) -> Unit,
    onUpdateAliExpressTrust: (Double, Int) -> Unit,
    onUpdateCustomsRate: (Double) -> Unit,
    onBundleIntervalChange: (Int) -> Unit,
    onBundleNotificationsChange: (Boolean) -> Unit,
    onToggleInterestCategory: (InterestCategory, Boolean) -> Unit,
    onAddCustomInterest: (String) -> Unit,
    onRemoveCustomInterest: (String) -> Unit,
    onExportJson: suspend () -> String,
    onImportJson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val jsonText = onExportJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!content.isNullOrBlank()) {
                    onImportJson(content)
                }
            }
        }
    }

    var newMutedWord by remember { mutableStateOf("") }
    var ratingSlider by remember(settings.aliExpressMinRating) {
        mutableFloatStateOf(settings.aliExpressMinRating.toFloat())
    }
    var ordersSlider by remember(settings.aliExpressMinOrders) {
        mutableFloatStateOf(settings.aliExpressMinOrders.toFloat())
    }
    var customsSlider by remember(settings.customsRatePercent) {
        mutableFloatStateOf(settings.customsRatePercent.toFloat())
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OneUiHeader(
                title = stringResource(R.string.nav_settings),
                subtitle = "تخصيص التنبيهات، حماية البائعين، والنسخ الاحتياطي"
            )
        }

        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item {
                SettingsSectionCard(title = "تنبيهات النظام") {
                    Button(
                        onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("request_notifications_button")
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.request_notifications_permission))
                    }
                }
            }
        }

        // Token-free in-app update check (GitHub Releases); background checks run via UpdateCheckWorker
        item {
            SettingsSectionCard(title = "تحديث التطبيق") {
                AppUpdateCardContent(state = updateState, onCheck = onCheckUpdate, onOpenDialog = onOpenUpdateDialog)
            }
        }

        // Background Check Settings
        item {
            SettingsSectionCard(title = stringResource(R.string.settings_background_title)) {
                Text(
                    text = stringResource(R.string.settings_interval_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 30, 60, 180, 360).forEach { mins ->
                        val label = if (mins < 60) "$mins دقيقة" else "${mins / 60} ساعة"
                        FilterChip(
                            selected = settings.checkIntervalMinutes == mins,
                            onClick = { onIntervalChange(mins) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("interval_chip_$mins")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_wifi_only))
                    Switch(checked = settings.wifiOnly, onCheckedChange = onWifiOnlyChange)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_battery_not_low))
                    Switch(checked = settings.batteryNotLow, onCheckedChange = onBatteryNotLowChange)
                }

                if (settings.lastBackgroundCheckAt > 0L) {
                    Text(
                        text = "آخر فحص تلقائي: ${formatRelativeDateAr(settings.lastBackgroundCheckAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Background bundle hunting
        item {
            SettingsSectionCard(title = "صيد البندلات التلقائي") {
                Text(
                    "يبحث التطبيق في الخلفية عن أطقم وبندلات جديدة في المتاجر المحلية والدولية",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BUNDLE_INTERVAL_OPTIONS_HOURS.forEach { h ->
                        FilterChip(
                            selected = settings.bundleIntervalHours == h,
                            onClick = { onBundleIntervalChange(h) },
                            label = { Text("كل $h ساعة") }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("إشعار عند العثور على بندلات جديدة", modifier = Modifier.weight(1f))
                    Switch(checked = settings.bundleNotifications, onCheckedChange = onBundleNotificationsChange)
                }
            }
        }

        // My interests: what the automatic hunter looks for
        item {
            var newInterest by remember { mutableStateOf("") }
            SettingsSectionCard(title = "اهتماماتي") {
                Text(
                    "يركّز الصيد التلقائي على هذه المجالات فقط، ويتجاهل الإكسسوارات الرخيصة مثل أغطية عصا التحكم والبطاريات والملصقات",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InterestCategory.entries.forEach { cat ->
                        val on = cat.name in settings.interestCategories
                        FilterChip(
                            selected = on,
                            // The last enabled area cannot be switched off
                            enabled = !on || settings.interestCategories.size > 1,
                            onClick = { onToggleInterestCategory(cat, !on) },
                            label = { Text(cat.labelAr) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newInterest,
                        onValueChange = { newInterest = it },
                        label = { Text("أضف اهتماماً: Steam Deck، Pimoroni، RTX 5080…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        if (newInterest.isNotBlank()) {
                            onAddCustomInterest(newInterest)
                            newInterest = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "إضافة اهتمام", tint = SamsungBlue)
                    }
                }
                if (settings.customInterests.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        settings.customInterests.sorted().forEach { q ->
                            InputChip(
                                selected = false,
                                onClick = { onRemoveCustomInterest(q) },
                                label = { Text(q) },
                                trailingIcon = {
                                    Icon(Icons.Rounded.Close, contentDescription = "حذف", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }
        }

        // Muted Words
        item {
            SettingsSectionCard(title = stringResource(R.string.settings_muted_words)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newMutedWord,
                        onValueChange = { newMutedWord = it },
                        label = { Text(stringResource(R.string.settings_add_muted_word)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("muted_word_input")
                    )
                    IconButton(
                        onClick = {
                            if (newMutedWord.isNotBlank()) {
                                onAddMutedWord(newMutedWord)
                                newMutedWord = ""
                            }
                        },
                        modifier = Modifier.testTag("add_muted_word_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "إضافة", tint = SamsungBlue)
                    }
                }

                if (settings.mutedWords.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        settings.mutedWords.forEach { word ->
                            InputChip(
                                selected = false,
                                onClick = { onRemoveMutedWord(word) },
                                label = { Text(word) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "حذف",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // AliExpress Seller Trust Thresholds & Customs %
        item {
            SettingsSectionCard(title = stringResource(R.string.settings_aliexpress_trust)) {
                Text(
                    text = "${stringResource(R.string.settings_min_rating)}: ${String.format(java.util.Locale.US, "%.1f", ratingSlider)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = ratingSlider,
                    onValueChange = { ratingSlider = it },
                    onValueChangeFinished = {
                        onUpdateAliExpressTrust((ratingSlider * 10).roundToInt() / 10.0, ordersSlider.roundToInt())
                    },
                    valueRange = 3.5f..5.0f
                )

                Text(
                    text = "${stringResource(R.string.settings_min_orders)}: ${ordersSlider.roundToInt()} طلب",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = ordersSlider,
                    onValueChange = { ordersSlider = it },
                    onValueChangeFinished = {
                        onUpdateAliExpressTrust((ratingSlider * 10).roundToInt() / 10.0, ordersSlider.roundToInt())
                    },
                    valueRange = 0f..500f
                )

                Text(
                    text = "${stringResource(R.string.settings_customs_title)}: ${customsSlider.roundToInt()}% (+ ضريبة القيمة المضافة ١٥٪)",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = customsSlider,
                    onValueChange = { customsSlider = it },
                    onValueChangeFinished = {
                        onUpdateCustomsRate(customsSlider.roundToInt().toDouble())
                    },
                    valueRange = 0f..25f
                )
                Text(
                    text = "تُعفى الشحنات الدولية التي تقل قيمتها عن 1,000 ر.س من الجمارك، وتُضاف ضريبة 15% دائماً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // JSON Backup & Restore
        item {
            SettingsSectionCard(title = stringResource(R.string.settings_backup_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { createBackupLauncher.launch("deal_radar_backup.json") },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_json_button")
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.export_json))
                    }
                    OutlinedButton(
                        onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("import_json_button")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.import_json))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface),
        border = BorderStroke(1.dp, OneUiOutline.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = SamsungBlue
            )
            content()
        }
    }
}
