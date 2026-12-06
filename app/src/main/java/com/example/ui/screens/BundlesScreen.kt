package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.domain.model.BundleDeal
import com.example.domain.model.DealItem
import com.example.ui.BundlesState
import com.example.ui.StoreOriginFilter
import com.example.ui.components.AppFilterChip
import com.example.ui.components.DealCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.OriginFilterRow
import com.example.ui.components.Pill
import com.example.ui.components.ScreenTitle
import com.example.ui.components.StreamingProgress
import com.example.ui.components.formatSar
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeAmberContainer
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeGreenContainer
import com.example.ui.theme.BundlePurple
import com.example.ui.theme.BundlePurpleContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.BadgeRed

private val BUNDLE_SUGGESTIONS = listOf(
    "Raspberry Pi 5",
    "PS5",
    "Nintendo Switch 2",
    "gaming pc RTX 4060",
    "Arduino",
    "Xbox Series X",
    "AA batteries"
)

@Composable
fun BundlesScreen(
    state: BundlesState,
    bundles: List<BundleDeal>,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
    onSuggestion: (String) -> Unit,
    onSelectOrigin: (StoreOriginFilter) -> Unit,
    onOpenBundle: (BundleDeal) -> Unit,
    onToggleSave: (DealItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        onSearch()
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            ScreenTitle(
                title = "عروض البندل",
                subtitle = "أطقم البداية، الحزم، التجميعات الجاهزة والعبوات المتعددة مقارنةً بالشراء منفصلاً"
            )
        }
        item(key = "search") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.queryInput,
                        onValueChange = onQueryChange,
                        placeholder = { Text("مثال: Raspberry Pi 5 أو PS5", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Rounded.Inventory2, contentDescription = null) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = RoundedCornerShape(20.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = OneUiSurface,
                            unfocusedContainerColor = OneUiSurface,
                            unfocusedBorderColor = OneUiOutline,
                            focusedBorderColor = BundlePurple
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    FilledIconButton(
                        onClick = if (state.isSearching) onCancel else submit,
                        modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (state.isSearching) OneUiSurface else BundlePurple
                        )
                    ) {
                        if (state.isSearching) {
                            Icon(Icons.Rounded.Stop, contentDescription = "إيقاف", tint = BadgeRed)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = "بحث")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OriginFilterRow(selected = state.originFilter, onSelect = onSelectOrigin)
            }
        }
        item(key = "progress") {
            StreamingProgress(
                isSearching = state.isSearching,
                done = state.storesDone,
                total = state.storesTotal,
                resultCount = state.bundles.size,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        if (!state.hasSearched) {
            item(key = "suggest") {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BUNDLE_SUGGESTIONS.forEach { s -> AppFilterChip(s, false, { onSuggestion(s) }) }
                }
            }
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Inventory2,
                    title = "اصطد أفضل البندلات",
                    subtitle = "نبحث عن الأطقم والحزم في كل المتاجر بالتوازي، ونحسب كم توفر مقارنةً بشراء المنتج وملحقاته منفصلة"
                )
            }
        } else {
            state.baseSinglePriceSar?.let { base ->
                item(key = "base") {
                    Text(
                        "أرخص سعر للمنتج منفرداً: ${formatSar(base)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
            if (!state.isSearching && state.statusMessage != null) {
                item(key = "status") {
                    Text(
                        state.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
            items(bundles, key = { it.deal.uiKey }) { bundle ->
                DealCard(
                    deal = bundle.deal,
                    onClick = { onOpenBundle(bundle) },
                    onToggleSave = { onToggleSave(bundle.deal) },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .animateItem(),
                    extraLine = { BundleSavingsLine(bundle) }
                )
            }
        }
    }
}

@Composable
fun BundleSavingsLine(bundle: BundleDeal) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Pill(
            text = if (bundle.packCount > 1) "${bundle.kind.labelAr} ×${bundle.packCount}" else bundle.kind.labelAr,
            color = BundlePurple,
            container = BundlePurpleContainer
        )
        val savings = bundle.savingsSar
        when {
            savings == null -> Pill("لا يوجد سعر مفرد للمقارنة", MaterialTheme.colorScheme.onSurfaceVariant, OneUiSurface)
            savings > 0.5 -> Pill(
                "توفير ${formatSar(savings)}" + (bundle.savingsPercent?.let { " ($it%)" } ?: ""),
                BadgeGreen,
                BadgeGreenContainer
            )
            else -> Pill("أغلى من الشراء منفصلاً بـ ${formatSar(-savings)}", BadgeAmber, BadgeAmberContainer)
        }
        if (bundle.components.isNotEmpty()) {
            Text(
                bundle.components.joinToString(" • ") { it.labelAr },
                style = MaterialTheme.typography.labelSmall,
                color = SamsungBlue,
                maxLines = 1
            )
        }
    }
}
