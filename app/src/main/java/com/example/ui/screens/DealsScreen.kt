package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.engine.CategoryClassifier
import com.example.domain.model.DealCategory
import com.example.ui.components.CategoryChipRow
import com.example.ui.components.icon
import androidx.compose.material3.AssistChip
import com.example.domain.model.DealItem
import com.example.domain.model.StoreScanOutcome
import com.example.domain.model.StoreScanStatus
import com.example.ui.BadgeFilter
import com.example.ui.DealSort
import com.example.ui.DealsFeedState
import com.example.ui.StoreOriginFilter
import com.example.ui.components.AppFilterChip
import com.example.ui.components.DealCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.OriginFilterRow
import com.example.ui.components.ScreenTitle
import com.example.ui.components.SectionCard
import com.example.ui.components.StreamingProgress
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer

private val QUICK_SUGGESTIONS = listOf(
    "Raspberry Pi 5 8GB",
    "سامسونج زد فولد 8",
    "PS5 Slim",
    "iPhone 17 Pro",
    "RTX 5070",
    "portable monitor USB-C",
    "AirPods Pro"
)

@Composable
fun DealsScreen(
    state: DealsFeedState,
    deals: List<DealItem>,
    onQueryChange: (String) -> Unit,
    onMaxPriceChange: (String) -> Unit,
    onToggleStrictMode: () -> Unit,
    onSearch: () -> Unit,
    onCancelSearch: () -> Unit,
    onQuickSuggestion: (String) -> Unit,
    onSelectCategory: (DealCategory) -> Unit,
    onFilterCategory: (DealCategory) -> Unit,
    onSelectOrigin: (StoreOriginFilter) -> Unit,
    onSelectBadgeFilter: (BadgeFilter) -> Unit,
    onSelectSort: (DealSort) -> Unit,
    onWatchCurrentQuery: () -> Unit,
    onOpenDeal: (DealItem) -> Unit,
    onToggleSaveDeal: (DealItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showStoreReport by rememberSaveable { mutableStateOf(false) }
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
                title = stringResource(R.string.deals_header_title),
                subtitle = "أفضل سعر واصل بالريال من ${if (state.storesTotal > 0) state.storesTotal else "30+"} متجر"
            )
        }

        item(key = "search") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.queryInput,
                        onValueChange = onQueryChange,
                        placeholder = {
                            Text(
                                "ابحث: فولد 8، ps5، rpi5…",
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.queryInput.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "مسح")
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = RoundedCornerShape(20.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = OneUiSurface,
                            unfocusedContainerColor = OneUiSurface,
                            unfocusedBorderColor = OneUiOutline,
                            focusedBorderColor = SamsungBlue
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_input")
                    )
                    Spacer(Modifier.width(10.dp))
                    if (state.isSearching) {
                        FilledIconButton(
                            onClick = onCancelSearch,
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = OneUiSurface)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "إيقاف", tint = BadgeRed)
                        }
                    } else {
                        FilledIconButton(
                            onClick = submit,
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("search_button"),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = SamsungBlue)
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search_button))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OriginFilterRow(
                    selected = state.originFilter,
                    onSelect = onSelectOrigin
                ) {
                    AppFilterChip(
                        label = if (state.strictMode) "مطابقة دقيقة" else "مطابقة مرنة",
                        selected = state.strictMode,
                        onClick = onToggleStrictMode
                    )
                    TextButton(onClick = { showFilters = !showFilters }) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("فلاتر", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // ---- categories (always visible) + a suggestion for what is typed ----
        item(key = "categories") {
            val counts = remember(state.rawDeals) { state.rawDeals.groupingBy { it.category }.eachCount() }
            val suggested = remember(state.queryInput) { CategoryClassifier.suggest(state.queryInput) }
            Column {
                CategoryChipRow(selected = state.selectedCategory, counts = counts, onSelect = onSelectCategory)
                if (suggested != null && suggested != state.selectedCategory) {
                    Spacer(Modifier.height(6.dp))
                    AssistChip(
                        onClick = { onFilterCategory(suggested) },
                        label = { Text("تصنيف مقترح: ${suggested.labelAr}", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = { Icon(suggested.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }

        item(key = "filters") {
            AnimatedVisibility(visible = showFilters) {
                SectionCard(modifier = Modifier.padding(horizontal = 16.dp), title = "تصفية وترتيب") {
                    OutlinedTextField(
                        value = state.maxPriceInput,
                        onValueChange = { v -> onMaxPriceChange(v.filter { it.isDigit() || it == '.' }) },
                        label = { Text(stringResource(R.string.max_price_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    ChipLine(label = "الترتيب") {
                        DealSort.entries.forEach { s ->
                            AppFilterChip(s.labelAr, state.sort == s, { onSelectSort(s) })
                        }
                    }
                    ChipLine(label = "التصنيف الحقيقي") {
                        BadgeFilter.entries.forEach { b ->
                            AppFilterChip(b.labelAr, state.badgeFilter == b, { onSelectBadgeFilter(b) })
                        }
                    }
                }
            }
        }

        item(key = "progress") {
            StreamingProgress(
                isSearching = state.isSearching,
                done = state.storesDone,
                total = state.storesTotal,
                resultCount = state.rawDeals.size,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        if (!state.hasSearchedOnce) {
            item(key = "suggestions") {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        "اقتراحات سريعة",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QUICK_SUGGESTIONS.forEach { s -> AppFilterChip(s, false, { onQuickSuggestion(s) }) }
                    }
                }
            }
            item(key = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = stringResource(R.string.empty_deals_title),
                    subtitle = "تصل النتائج تباعاً من كل متجر فور استجابته، مع السعر الواصل شامل الشحن والجمارك والضريبة"
                )
            }
        } else {
            if (!state.isSearching && state.statusMessage != null) {
                item(key = "summary") {
                    SummaryRow(
                        message = state.statusMessage,
                        errors = state.storesWithErrors,
                        onToggleReport = { showStoreReport = !showStoreReport },
                        onWatch = onWatchCurrentQuery,
                        reportOpen = showStoreReport
                    )
                }
            }
            if (showStoreReport && state.storeStatuses.isNotEmpty()) {
                item(key = "report") { StoreReport(state.storeStatuses) }
            }

            if (deals.isEmpty() && !state.isSearching) {
                item(key = "noresults") {
                    EmptyStateCard(
                        icon = Icons.Rounded.SearchOff,
                        title = stringResource(R.string.no_results_title),
                        subtitle = stringResource(R.string.no_results_subtitle)
                    )
                }
            }

            items(deals, key = { it.uiKey }) { deal ->
                DealCard(
                    deal = deal,
                    onClick = { onOpenDeal(deal) },
                    onToggleSave = { onToggleSaveDeal(deal) },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .animateItem()
                )
            }
        }
    }
}

@Composable
private fun ChipLine(label: String, content: @Composable () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SummaryRow(
    message: String,
    errors: Int,
    reportOpen: Boolean,
    onToggleReport: () -> Unit,
    onWatch: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = onWatch) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.watch_this_query), style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onToggleReport) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (errors > 0) BadgeAmber else SamsungBlue
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (reportOpen) "إخفاء تقرير المتاجر" else "تقرير المتاجر" + if (errors > 0) " ($errors تعذر)" else "",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun StoreReport(statuses: List<StoreScanStatus>) {
    SectionCard(modifier = Modifier.padding(horizontal = 16.dp), title = "استجابة المتاجر") {
        statuses.sortedBy { it.elapsedMs }.forEach { s ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (label, color) = when {
                    s.timedOut -> "مهلة" to BadgeAmber
                    s.outcome == StoreScanOutcome.FOUND_MATCHES -> "${s.matchedCount} نتيجة" to BadgeGreen
                    s.outcome == StoreScanOutcome.ZERO_MATCHES -> "لا تطابق (${s.rawExtractedCount})" to MaterialTheme.colorScheme.onSurfaceVariant
                    else -> "تعذر" to BadgeRed
                }
                Text(
                    s.storeNameAr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Text(
                    String.format(java.util.Locale.US, "%.1fث", s.elapsedMs / 1000.0),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                androidx.compose.material3.Surface(shape = CircleShape, color = SamsungBlueContainer.copy(alpha = 0.4f)) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = color,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
            s.errorMessage?.takeIf { s.outcome == StoreScanOutcome.FAILED }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
    }
}
