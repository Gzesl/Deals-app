package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.StoreEntity
import com.example.ui.components.OneUiHeader
import com.example.ui.components.openDealInCustomTab
import com.example.ui.StoreOriginFilter
import com.example.ui.components.AppFilterChip
import com.example.ui.components.OriginFilterRow
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeGreenContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.OneUiSurfaceElevated
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer

@Composable
fun StoresScreen(
    stores: List<StoreEntity>,
    activeSearchQuery: String,
    testingStoreIds: Set<String>,
    buildLiveSearchUrl: (StoreEntity, String) -> String,
    onToggleStore: (String, Boolean) -> Unit,
    onUpdateShipping: (String, Double, Double?) -> Unit,
    onTestStore: (StoreEntity) -> Unit,
    onAddCustomStore: (name: String, url: String, currency: String, isDomestic: Boolean, shipping: Double) -> Unit,
    onDeleteCustomStore: (String) -> Unit,
    onSetStoresEnabled: (List<String>, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var originFilter by remember { mutableStateOf(StoreOriginFilter.ALL) }
    val visibleStores = stores.filter {
        when (originFilter) {
            StoreOriginFilter.ALL -> true
            StoreOriginFilter.DOMESTIC -> it.isDomestic
            StoreOriginFilter.INTERNATIONAL -> !it.isDomestic
        }
    }
    val enabledCount = stores.count { it.isEnabled }
    var editingShippingStore by remember { mutableStateOf<StoreEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OneUiHeader(
            title = stringResource(R.string.nav_stores),
            subtitle = "$enabledCount من ${stores.size} متجر مفعّل • ${stores.count { it.isDomestic }} محلي و${stores.count { !it.isDomestic }} دولي"
        )

        OriginFilterRow(
            selected = originFilter,
            onSelect = { originFilter = it },
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            val allOn = visibleStores.isNotEmpty() && visibleStores.all { it.isEnabled }
            AppFilterChip(
                label = if (allOn) "تعطيل الكل" else "تفعيل الكل",
                selected = false,
                onClick = { onSetStoresEnabled(visibleStores.map { it.id }, !allOn) }
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = { showAddDialog = true },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(48.dp)
                .testTag("add_custom_store_button")
        ) {
            Icon(Icons.Rounded.AddLink, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.add_custom_url))
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(visibleStores, key = { it.id }) { store ->
                val liveUrl = buildLiveSearchUrl(store, activeSearchQuery)
                StoreCard(
                    store = store,
                    liveSearchUrl = liveUrl,
                    isTesting = store.id in testingStoreIds,
                    onToggle = { enabled -> onToggleStore(store.id, enabled) },
                    onEditShipping = { editingShippingStore = store },
                    onTest = { onTestStore(store) },
                    onDeleteCustom = { onDeleteCustomStore(store.id) }
                )
            }
        }
    }

    if (showAddDialog) {
        AddCustomStoreDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, url, currency, isDomestic, shipping ->
                onAddCustomStore(name, url, currency, isDomestic, shipping)
                showAddDialog = false
            }
        )
    }

    editingShippingStore?.let { store ->
        EditShippingDialog(
            store = store,
            onDismiss = { editingShippingStore = null },
            onSave = { fee, threshold ->
                onUpdateShipping(store.id, fee, threshold)
                editingShippingStore = null
            }
        )
    }
}

@Composable
private fun StoreCard(
    store: StoreEntity,
    liveSearchUrl: String,
    isTesting: Boolean,
    onToggle: (Boolean) -> Unit,
    onEditShipping: () -> Unit,
    onTest: () -> Unit,
    onDeleteCustom: () -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("store_card_${store.id}"),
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (store.isDomestic) BadgeGreenContainer else SamsungBlueContainer,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = if (store.isDomestic) Icons.Rounded.Storefront else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = if (store.isDomestic) BadgeGreen else SamsungBlue,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = store.nameAr,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${store.domain} • ${store.currencyCode} • ${if (store.isDomestic) "محلي" else "دولي (+جمارك و١٥٪ ضريبة)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = store.isEnabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("store_switch_${store.id}")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = liveSearchUrl,
                style = MaterialTheme.typography.labelSmall,
                color = SamsungBlue,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            val thresholdLabel = store.freeShippingThresholdOriginal?.let {
                "مجاني فوق $it ${store.currencyCode}"
            } ?: "بدون حد مجاني"

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OneUiSurfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الشحن: ${store.shippingFeeOriginal} ${store.currencyCode} ($thresholdLabel)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onEditShipping, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.edit_shipping),
                            modifier = Modifier.size(18.dp),
                            tint = SamsungBlue
                        )
                    }
                }
            }

            store.lastTestStatus?.let { status ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status.contains("متصل")) BadgeGreen else MaterialTheme.colorScheme.tertiary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isTesting,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_store_${store.id}")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.test_store))
                }

                Button(
                    onClick = { openDealInCustomTab(context, liveSearchUrl) },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_live_search_${store.id}")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("بحث مباشر")
                }

                if (store.isCustom) {
                    IconButton(onClick = onDeleteCustom) {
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
private fun EditShippingDialog(
    store: StoreEntity,
    onDismiss: () -> Unit,
    onSave: (Double, Double?) -> Unit
) {
    var fee by remember { mutableStateOf(store.shippingFeeOriginal.toString()) }
    var threshold by remember { mutableStateOf(store.freeShippingThresholdOriginal?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OneUiSurface,
        title = { Text("${stringResource(R.string.edit_shipping)} — ${store.nameAr}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = fee,
                    onValueChange = { fee = it },
                    label = { Text("${stringResource(R.string.shipping_fee_label)} (${store.currencyCode})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = threshold,
                    onValueChange = { threshold = it },
                    label = { Text("${stringResource(R.string.free_threshold_label)} (${store.currencyCode})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val f = fee.toDoubleOrNull() ?: store.shippingFeeOriginal
                    val t = threshold.trim().toDoubleOrNull()
                    onSave(f, t)
                }
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun AddCustomStoreDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, String, Boolean, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("SAR") }
    var isDomestic by remember { mutableStateOf(true) }
    var shipping by remember { mutableStateOf("0") }
    val currencies = listOf("SAR", "USD", "AED", "EUR", "GBP")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OneUiSurface,
        title = { Text(stringResource(R.string.add_custom_url)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.custom_store_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.custom_store_url)) },
                    placeholder = { Text("https://example.com/search?q={q}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    currencies.forEach { code ->
                        FilterChip(
                            selected = currency == code,
                            onClick = { currency = code },
                            label = { Text(code) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isDomestic) "متجر محلي (شامل الضريبة)" else "متجر دولي (جمارك + ١٥٪ ضريبة)")
                    Switch(checked = isDomestic, onCheckedChange = { isDomestic = it })
                }
                OutlinedTextField(
                    value = shipping,
                    onValueChange = { shipping = it },
                    label = { Text("${stringResource(R.string.shipping_fee_label)} ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(name, url, currency, isDomestic, shipping.toDoubleOrNull() ?: 0.0)
                },
                enabled = name.isNotBlank() && url.isNotBlank()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
