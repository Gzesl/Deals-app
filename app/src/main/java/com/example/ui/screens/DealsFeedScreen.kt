package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.DealCategory
import com.example.domain.model.DealItem
import com.example.domain.model.StoreScanOutcome
import com.example.domain.model.StoreScanStatus
import com.example.ui.BadgeFilter
import com.example.ui.DealsFeedState
import com.example.ui.StoreOriginFilter
import com.example.ui.components.HonestBadgePill
import com.example.ui.components.OneUiHeader
import com.example.ui.components.formatSar
import com.example.ui.components.openDealInCustomTab
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeAmberContainer
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeGreenContainer
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.BadgeRedContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.OneUiSurfaceElevated
import com.example.ui.theme.OneUiSurfaceHighest
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsFeedScreen(
    state: DealsFeedState,
    deals: List<DealItem>,
    hasGeminiKey: Boolean,
    onQueryChange: (String) -> Unit,
    onMaxPriceChange: (String) -> Unit,
    onToggleStrictMode: () -> Unit,
    onSearch: () -> Unit,
    onQuickSuggestion: (String) -> Unit,
    onSelectCategory: (DealCategory) -> Unit,
    onSelectOrigin: (StoreOriginFilter) -> Unit,
    onSelectBadgeFilter: (BadgeFilter) -> Unit,
    onWatchCurrentQuery: () -> Unit,
    onToggleSaveDeal: (DealItem) -> Unit,
    onScoreDealWithAi: (DealItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val quickSuggestions = listOf(
        "Raspberry Pi 5 8GB",
        "CrowView Note",
        "portable monitor USB-C",
        "foldable keyboard",
        "USB-C hub HDMI PD",
        "samsung s26+"
    )

    PullToRefreshBox(
        isRefreshing = state.isSearching,
        onRefresh = { if (state.queryInput.isNotBlank()) onSearch() },
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                OneUiHeader(
                    title = stringResource(R.string.deals_header_title),
                    subtitle = stringResource(R.string.deals_header_subtitle),
                    trailingContent = {
                        if (state.queryInput.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = SamsungBlueContainer,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onWatchCurrentQuery() }
                                    .testTag("watch_current_query_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = stringResource(R.string.watch_this_query),
                                        tint = SamsungBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "راقب",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SamsungBlue
                                    )
                                }
                            }
                        }
                    }
                )
            }

            // Search bar & Strict/MaxPrice controls
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = state.queryInput,
                        onValueChange = onQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("deals_search_input"),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = SamsungBlue)
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (state.queryInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onQueryChange("") },
                                        modifier = Modifier.testTag("clear_search_button")
                                    ) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "مسح")
                                    }
                                }
                                Button(
                                    onClick = {
                                        keyboard?.hide()
                                        onSearch()
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .testTag("search_submit_button")
                                ) {
                                    Text(stringResource(R.string.search_button))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = OneUiSurfaceElevated,
                            unfocusedContainerColor = OneUiSurface,
                            focusedBorderColor = SamsungBlue,
                            unfocusedBorderColor = OneUiOutline
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                onSearch()
                            }
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.strictMode,
                            onClick = onToggleStrictMode,
                            label = {
                                Text(
                                    text = if (state.strictMode) {
                                        stringResource(R.string.strict_mode)
                                    } else {
                                        stringResource(R.string.loose_mode)
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SamsungBlueContainer,
                                selectedLabelColor = SamsungBlue,
                                selectedLeadingIconColor = SamsungBlue
                            ),
                            modifier = Modifier.testTag("strict_mode_toggle")
                        )

                        OutlinedTextField(
                            value = state.maxPriceInput,
                            onValueChange = onMaxPriceChange,
                            placeholder = { Text(stringResource(R.string.max_price_hint)) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboard?.hide()
                                    onSearch()
                                }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = OneUiSurfaceElevated,
                                unfocusedContainerColor = OneUiSurface,
                                focusedBorderColor = SamsungBlue,
                                unfocusedBorderColor = OneUiOutline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("max_price_input")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StoreOriginFilter.entries.forEach { origin ->
                            FilterChip(
                                selected = state.originFilter == origin,
                                onClick = { onSelectOrigin(origin) },
                                label = { Text(origin.labelAr) }
                            )
                        }
                        BadgeFilter.entries.filter { it != BadgeFilter.ALL }.forEach { bf ->
                            FilterChip(
                                selected = state.badgeFilter == bf,
                                onClick = {
                                    onSelectBadgeFilter(
                                        if (state.badgeFilter == bf) BadgeFilter.ALL else bf
                                    )
                                },
                                label = { Text(bf.labelAr) }
                            )
                        }
                        DealCategory.entries.filter { it != DealCategory.ALL }.forEach { cat ->
                            FilterChip(
                                selected = state.selectedCategory == cat,
                                onClick = {
                                    onSelectCategory(
                                        if (state.selectedCategory == cat) DealCategory.ALL else cat
                                    )
                                },
                                label = { Text(cat.labelAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SamsungBlueContainer,
                                    selectedLabelColor = SamsungBlue
                                )
                            )
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = SamsungBlue,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }

            // Live Store Status Bar (shows exact real-time status for every scanned store + direct Chrome Custom Tab links)
            if (state.hasSearchedOnce && state.storeStatuses.isNotEmpty()) {
                item {
                    StoreStatusBarCard(
                        statuses = state.storeStatuses,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            if (state.isSearching && deals.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = SamsungBlue)
                        Text(
                            text = stringResource(R.string.searching_stores),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (!state.hasSearchedOnce) {
                item {
                    DealsEmptyPromptCard(
                        suggestions = quickSuggestions,
                        onSelectSuggestion = onQuickSuggestion
                    )
                }
            } else if (deals.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(containerColor = OneUiSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = stringResource(R.string.no_results_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.no_results_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(items = deals, key = { it.uiKey }) { deal ->
                    DealCard(
                        deal = deal,
                        hasGeminiKey = hasGeminiKey,
                        isScoringAi = deal.uiKey in state.scoringDealIds,
                        onToggleSave = { onToggleSaveDeal(deal) },
                        onScoreAi = { onScoreDealWithAi(deal) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreStatusBarCard(
    statuses: List<StoreScanStatus>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    val foundCount = statuses.count { it.outcome == StoreScanOutcome.FOUND_MATCHES }
    val zeroCount = statuses.count { it.outcome == StoreScanOutcome.ZERO_MATCHES }
    val failedCount = statuses.count { it.outcome == StoreScanOutcome.FAILED }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("store_status_bar_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface),
        border = BorderStroke(1.dp, OneUiOutline.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "حالة المتاجر المباشرة (${statuses.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$foundCount نتائج • $zeroCount بدون تطابق • $failedCount تعذر (اضغط لفتح البحث المباشر)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = SamsungBlue
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Horizontal scrollable status pills — tapping any store opens its live search page
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                statuses.forEach { st ->
                    val (bg, fg, icon) = when (st.outcome) {
                        StoreScanOutcome.FOUND_MATCHES -> Triple(BadgeGreenContainer, BadgeGreen, Icons.Rounded.CheckCircle)
                        StoreScanOutcome.ZERO_MATCHES -> Triple(BadgeAmberContainer, BadgeAmber, Icons.Rounded.HourglassEmpty)
                        StoreScanOutcome.FAILED -> Triple(BadgeRedContainer, BadgeRed, Icons.Rounded.ErrorOutline)
                    }
                    val countLabel = when (st.outcome) {
                        StoreScanOutcome.FOUND_MATCHES -> "${st.matchedCount}"
                        StoreScanOutcome.ZERO_MATCHES -> "0"
                        StoreScanOutcome.FAILED -> "✕"
                    }
                    Surface(
                        shape = CircleShape,
                        color = bg,
                        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { openDealInCustomTab(context, st.liveSearchUrl) }
                            .testTag("store_status_pill_${st.storeId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                            Text(
                                text = "${st.storeNameAr} ($countLabel)",
                                style = MaterialTheme.typography.labelSmall,
                                color = fg
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "فتح البحث",
                                tint = fg.copy(alpha = 0.85f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = OneUiOutline)
                    statuses.forEach { st ->
                        val statusText = when (st.outcome) {
                            StoreScanOutcome.FOUND_MATCHES ->
                                "تم استخراج ${st.matchedCount} عرض مطابق" +
                                    (if (st.usedWebViewFallback) " (WebView)" else "") +
                                    (if (st.implausiblePriceCount > 0) " • استُبعد ${st.implausiblePriceCount} بسعر غير منطقي" else "")
                            StoreScanOutcome.ZERO_MATCHES -> when {
                                st.implausiblePriceCount > 0 ->
                                    "استخرج ${st.rawExtractedCount} عنصر، استُبعد ${st.implausiblePriceCount} بسعر غير منطقي والباقي لا يطابق البحث"
                                st.rawExtractedCount > 0 ->
                                    "استخرج ${st.rawExtractedCount} عنصر لكنها إكسسوارات أو موديلات أخرى — جرّب المطابقة المرنة"
                                else -> "لا توجد نتائج حالياً"
                            }
                            StoreScanOutcome.FAILED ->
                                st.errorMessage ?: "تعذر الاتصال"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { openDealInCustomTab(context, st.liveSearchUrl) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = st.storeNameAr,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "فتح البحث",
                                style = MaterialTheme.typography.labelMedium,
                                color = SamsungBlue
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DealsEmptyPromptCard(
    suggestions: List<String>,
    onSelectSuggestion: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_radar_1796332248457),
                contentDescription = stringResource(R.string.empty_deals_title),
                modifier = Modifier
                    .size(150.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop
            )
            Text(
                text = stringResource(R.string.empty_deals_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.empty_deals_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                suggestions.forEach { query ->
                    Surface(
                        shape = CircleShape,
                        color = SamsungBlueContainer,
                        border = BorderStroke(1.dp, SamsungBlue.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSelectSuggestion(query) }
                            .testTag("quick_suggestion_$query")
                    ) {
                        Text(
                            text = query,
                            style = MaterialTheme.typography.labelLarge,
                            color = SamsungBlue,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DealCard(
    deal: DealItem,
    hasGeminiKey: Boolean,
    isScoringAi: Boolean,
    onToggleSave: () -> Unit,
    onScoreAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showBreakdown by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("deal_card_${deal.storeId}"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = OneUiSurface),
        border = BorderStroke(1.dp, OneUiOutline.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = OneUiSurfaceHighest
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (deal.isDomestic) Icons.Rounded.Storefront else Icons.Rounded.Public,
                                contentDescription = null,
                                tint = if (deal.isDomestic) BadgeGreen else SamsungBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = deal.storeNameAr,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (deal.isDomestic) BadgeGreenContainer else SamsungBlueContainer
                    ) {
                        Text(
                            text = if (deal.isDomestic) stringResource(R.string.domestic_badge) else stringResource(R.string.international_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (deal.isDomestic) BadgeGreen else SamsungBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onToggleSave,
                    modifier = Modifier.testTag("save_deal_button_${deal.storeId}")
                ) {
                    Icon(
                        imageVector = if (deal.isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = stringResource(R.string.save_deal),
                        tint = if (deal.isSaved) SamsungBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(OneUiSurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!deal.imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = deal.imageUrl,
                            contentDescription = deal.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Storefront,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = deal.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatSar(deal.breakdown.totalLandedSar),
                            style = MaterialTheme.typography.headlineSmall,
                            color = SamsungBlue,
                            fontWeight = FontWeight.Bold
                        )

                        if (deal.wasPriceSar != null && deal.wasPriceSar > deal.breakdown.totalLandedSar) {
                            Text(
                                text = formatSar(deal.wasPriceSar),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = TextDecoration.LineThrough
                            )
                        }

                        if (deal.discountPercent > 0) {
                            Surface(
                                shape = CircleShape,
                                color = BadgeGreenContainer
                            ) {
                                Text(
                                    text = "-${deal.discountPercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BadgeGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    HonestBadgePill(badge = deal.badge)
                }
            }

            if (deal.storeId == "aliexpress") {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (deal.isAliExpressTrusted) BadgeGreenContainer else BadgeAmberContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (deal.isAliExpressTrusted) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (deal.isAliExpressTrusted) BadgeGreen else BadgeAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        val infoText = if (deal.isAliExpressTrusted) {
                            buildString {
                                append("بائع موثوق في AliExpress")
                                deal.sellerBadge?.let { append(" • $it") }
                                deal.sellerRating?.let { append(" • تقييم $it") }
                                deal.sellerOrders?.let { append(" • $it طلب") }
                            }
                        } else {
                            "تم حجب رابط الشراء: البائع لم يستوفِ شروط الثقة (Choice أو تقييم ≥ 4.7 و 50 طلب)"
                        }
                        Text(
                            text = infoText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (deal.isAliExpressTrusted) BadgeGreen else BadgeAmber
                        )
                    }
                }
            }

            if (deal.aiScore != null && !deal.aiVerdictAr.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SamsungBlueContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SamsungBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "تقييم Gemini: ${deal.aiScore}/100 — ${deal.aiVerdictAr}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showBreakdown = !showBreakdown }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.landed_breakdown),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (showBreakdown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = showBreakdown) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OneUiSurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BreakdownLine(
                            label = "${stringResource(R.string.item_price_label)} (${deal.originalPrice} ${deal.originalCurrency})",
                            value = formatSar(deal.breakdown.itemPriceSar)
                        )
                        BreakdownLine(
                            label = stringResource(R.string.shipping_label),
                            value = if (deal.breakdown.shippingSar == 0.0) stringResource(R.string.free_shipping) else formatSar(deal.breakdown.shippingSar)
                        )
                        if (!deal.isDomestic) {
                            BreakdownLine(
                                label = stringResource(R.string.customs_label),
                                value = formatSar(deal.breakdown.customsSar)
                            )
                            BreakdownLine(
                                label = stringResource(R.string.vat_label),
                                value = formatSar(deal.breakdown.vatSar)
                            )
                        }
                        HorizontalDivider(color = OneUiOutline)
                        BreakdownLine(
                            label = stringResource(R.string.total_landed_label),
                            value = formatSar(deal.breakdown.totalLandedSar),
                            highlight = true
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (deal.isAliExpressTrusted) {
                    Button(
                        onClick = { openDealInCustomTab(context, deal.url) },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("buy_now_button_${deal.storeId}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.buy_now))
                    }
                }

                OutlinedButton(
                    onClick = { openDealInCustomTab(context, deal.liveSearchUrl) },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("open_store_search_${deal.storeId}")
                ) {
                    Text("بحث المتجر")
                }

                OutlinedButton(
                    onClick = onToggleSave,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("save_text_button_${deal.storeId}")
                ) {
                    Text(
                        text = if (deal.isSaved) stringResource(R.string.saved_deal) else stringResource(R.string.save_deal),
                        color = if (deal.isSaved) SamsungBlue else MaterialTheme.colorScheme.onSurface
                    )
                }

                if (hasGeminiKey && deal.aiScore == null) {
                    TextButton(
                        onClick = onScoreAi,
                        enabled = !isScoringAi,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("ai_score_button_${deal.storeId}")
                    ) {
                        if (isScoringAi) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.ai_analyze),
                                tint = SamsungBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownLine(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            color = if (highlight) SamsungBlue else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal
        )
    }
}
