package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PriceObservationEntity
import com.example.data.local.SavedDealEntity
import com.example.data.local.WatchEntity
import com.example.domain.model.DealBadgeType
import com.example.ui.components.HonestBadgePill
import com.example.ui.components.OneUiHeader
import com.example.ui.components.PriceHistoryLineChart
import com.example.ui.components.formatRelativeDateAr
import com.example.ui.components.formatSar
import com.example.ui.components.openDealInCustomTab
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.OneUiSurfaceElevated
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchesAndSavedScreen(
    watches: List<WatchEntity>,
    savedDeals: List<SavedDealEntity>,
    selectedWatchForChart: WatchEntity?,
    selectedWatchHistory: List<PriceObservationEntity>,
    onSaveWatch: (existing: WatchEntity?, query: String, targetPriceSar: Double?, strictMode: Boolean) -> Unit,
    onToggleWatchEnabled: (WatchEntity, Boolean) -> Unit,
    onDeleteWatch: (Long) -> Unit,
    onOpenHistoryChart: (WatchEntity) -> Unit,
    onCloseHistoryChart: () -> Unit,
    onRunCheckNow: () -> Unit,
    onRemoveSavedDeal: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSegment by remember { mutableIntStateOf(0) } // 0 = Watches, 1 = Saved
    var showWatchDialog by remember { mutableStateOf(false) }
    var editingWatch by remember { mutableStateOf<WatchEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OneUiHeader(
            title = stringResource(R.string.nav_watches),
            subtitle = "تتبع الأسعار التلقائي والرسوم البيانية لـ ٩٠ يوماً",
            trailingContent = {
                OutlinedButton(
                    onClick = onRunCheckNow,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("run_background_check_now")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.run_check_now),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("فحص الآن", style = MaterialTheme.typography.labelMedium)
                }
            }
        )

        // One UI 7 Segmented Pill Bar
        Surface(
            shape = CircleShape,
            color = OneUiSurface,
            border = BorderStroke(1.dp, OneUiOutline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(modifier = Modifier.padding(4.dp)) {
                SegmentTabPill(
                    title = "${stringResource(R.string.watches_tab_active)} (${watches.size})",
                    selected = selectedSegment == 0,
                    onClick = { selectedSegment = 0 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("segment_watches")
                )
                SegmentTabPill(
                    title = "${stringResource(R.string.watches_tab_saved)} (${savedDeals.size})",
                    selected = selectedSegment == 1,
                    onClick = { selectedSegment = 1 },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("segment_saved")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedSegment == 0) {
            Button(
                onClick = {
                    editingWatch = null
                    showWatchDialog = true
                },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp)
                    .testTag("add_watch_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.add_watch))
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (watches.isEmpty()) {
                EmptyStateOneUiCard(
                    icon = Icons.Rounded.NotificationsActive,
                    title = stringResource(R.string.empty_watches_title),
                    subtitle = stringResource(R.string.empty_watches_subtitle)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(watches, key = { it.id }) { watch ->
                        WatchCard(
                            watch = watch,
                            onClick = { onOpenHistoryChart(watch) },
                            onToggle = { enabled -> onToggleWatchEnabled(watch, enabled) },
                            onEdit = {
                                editingWatch = watch
                                showWatchDialog = true
                            },
                            onDelete = { onDeleteWatch(watch.id) }
                        )
                    }
                }
            }
        } else {
            if (savedDeals.isEmpty()) {
                EmptyStateOneUiCard(
                    icon = Icons.Rounded.Bookmark,
                    title = stringResource(R.string.empty_saved_title),
                    subtitle = stringResource(R.string.empty_saved_subtitle)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(savedDeals, key = { it.id }) { saved ->
                        SavedDealCard(
                            deal = saved,
                            onRemove = { onRemoveSavedDeal(saved.id) }
                        )
                    }
                }
            }
        }
    }

    if (showWatchDialog) {
        WatchEditorDialog(
            existing = editingWatch,
            onDismiss = { showWatchDialog = false },
            onSave = { query, target, strict ->
                onSaveWatch(editingWatch, query, target, strict)
                showWatchDialog = false
            }
        )
    }

    if (selectedWatchForChart != null) {
        ModalBottomSheet(
            onDismissRequest = onCloseHistoryChart,
            containerColor = OneUiSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.price_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = SamsungBlue
                )
                Text(
                    text = selectedWatchForChart.query,
                    style = MaterialTheme.typography.titleMedium
                )
                PriceHistoryLineChart(observations = selectedWatchHistory)
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SegmentTabPill(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = if (selected) SamsungBlue else OneUiSurface,
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun WatchCard(
    watch: WatchEntity,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("watch_card_${watch.id}"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface),
        border = BorderStroke(1.dp, OneUiOutline.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = watch.query,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        watch.targetPriceSar?.let { target ->
                            Surface(shape = CircleShape, color = SamsungBlueContainer) {
                                Text(
                                    text = "الهدف: ${formatSar(target)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SamsungBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Surface(shape = CircleShape, color = OneUiSurfaceElevated) {
                            Text(
                                text = if (watch.strictMode) "مطابقة دقيقة" else "مطابقة مرنة",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Switch(
                    checked = watch.isEnabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ShowChart,
                        contentDescription = null,
                        tint = BadgeGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    val meta = buildString {
                        append("اضغط لعرض السجل")
                        watch.lastCheckedAt?.let { append(" • فُحص ${formatRelativeDateAr(it)}") }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_watch))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedDealCard(
    deal: SavedDealEntity,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val badge = DealBadgeType.entries.firstOrNull { it.name == deal.badgeType } ?: DealBadgeType.NEW_TRACKED

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface),
        border = BorderStroke(1.dp, OneUiOutline.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = deal.storeNameAr,
                    style = MaterialTheme.typography.labelLarge,
                    color = SamsungBlue
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Text(
                text = deal.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = formatSar(deal.landedPriceSar),
                    style = MaterialTheme.typography.titleLarge,
                    color = SamsungBlue,
                    fontWeight = FontWeight.Bold
                )
                HonestBadgePill(badge = badge)
            }

            Button(
                onClick = { openDealInCustomTab(context, deal.url) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.buy_now))
            }
        }
    }
}

@Composable
private fun WatchEditorDialog(
    existing: WatchEntity?,
    onDismiss: () -> Unit,
    onSave: (String, Double?, Boolean) -> Unit
) {
    var query by remember { mutableStateOf(existing?.query.orEmpty()) }
    var targetPrice by remember { mutableStateOf(existing?.targetPriceSar?.toString().orEmpty()) }
    var strictMode by remember { mutableStateOf(existing?.strictMode ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OneUiSurface,
        title = {
            Text(
                text = if (existing == null) stringResource(R.string.add_watch) else stringResource(R.string.edit_watch)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.watch_query_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetPrice,
                    onValueChange = { targetPrice = it },
                    label = { Text(stringResource(R.string.watch_target_price_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.strict_mode))
                    Switch(checked = strictMode, onCheckedChange = { strictMode = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(query, targetPrice.trim().toDoubleOrNull(), strictMode) },
                enabled = query.isNotBlank()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun EmptyStateOneUiCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SamsungBlue,
                modifier = Modifier.size(44.dp)
            )
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
