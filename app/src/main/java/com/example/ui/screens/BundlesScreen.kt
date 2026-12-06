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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.bundles.BundleFeedSnapshot
import com.example.data.bundles.DiscoveredBundle
import com.example.data.prefs.BUNDLE_INTERVAL_OPTIONS_HOURS
import com.example.domain.engine.InterestCategory
import com.example.domain.model.BundleDeal
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.BundleKind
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
import com.example.ui.theme.BadgeInfoBlue
import com.example.ui.theme.BadgeInfoContainer
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.BundlePurple
import com.example.ui.theme.BundlePurpleContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurface
import com.example.ui.theme.OneUiSurfaceHighest
import com.example.ui.theme.SamsungBlue

private const val NEW_WINDOW_MS = 6L * 60L * 60L * 1000L

@Composable
fun BundlesScreen(
    state: BundlesState,
    searchResults: List<BundleDeal>,
    feed: BundleFeedSnapshot,
    feedBundles: List<DiscoveredBundle>,
    isHunting: Boolean,
    intervalHours: Int,
    onVisible: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onCancelSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onRefreshFeed: () -> Unit,
    onSelectOrigin: (StoreOriginFilter) -> Unit,
    onSelectKind: (BundleKind?) -> Unit,
    onSelectCategory: (InterestCategory?) -> Unit,
    onSelectInterval: (Int) -> Unit,
    onOpenBundle: (BundleDeal) -> Unit,
    onToggleSave: (DealItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        onSearch()
    }
    LaunchedEffect(Unit) { onVisible() }
    val now = System.currentTimeMillis()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            ScreenTitle(
                title = "عروض البندل",
                subtitle = feedSubtitle(feed, intervalHours, now)
            ) {
                FilledTonalButton(
                    onClick = onRefreshFeed,
                    enabled = !isHunting,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (isHunting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("تحديث الآن", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }

        // ---- interest chips: الكل، بي سي وقطع، كونسول، Raspberry Pi / Cyberdeck، شاشات وطرفيات، 3D Printer ----
        item(key = "categories") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFilterChip("الكل", state.categoryFilter == null, { onSelectCategory(null) })
                InterestCategory.entries.forEach { cat ->
                    AppFilterChip(cat.labelAr, state.categoryFilter == cat, { onSelectCategory(cat) })
                }
            }
        }

        item(key = "search") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.queryInput,
                        onValueChange = onQueryChange,
                        placeholder = { Text("صفِّ البندلات أو ابحث: Raspberry Pi، PS5…", maxLines = 1) },
                        leadingIcon = { Icon(Icons.Rounded.Inventory2, contentDescription = null) },
                        trailingIcon = {
                            if (state.queryInput.isNotEmpty() || state.hasSearched) {
                                IconButton(onClick = onClearSearch) { Icon(Icons.Rounded.Clear, contentDescription = "مسح") }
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
                            focusedBorderColor = BundlePurple
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    FilledIconButton(
                        onClick = if (state.isSearching) onCancelSearch else submit,
                        modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (state.isSearching) OneUiSurface else BundlePurple
                        )
                    ) {
                        if (state.isSearching) {
                            Icon(Icons.Rounded.Stop, contentDescription = "إيقاف", tint = BadgeRed)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = "بحث مباشر في المتاجر")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OriginFilterRow(selected = state.originFilter, onSelect = onSelectOrigin)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppFilterChip("كل الأنواع", state.kindFilter == null, { onSelectKind(null) })
                    BundleKind.entries.forEach { kind ->
                        AppFilterChip(kind.labelAr, state.kindFilter == kind, { onSelectKind(kind) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = SamsungBlue, modifier = Modifier.size(18.dp))
                    Text(
                        "تحديث تلقائي كل",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BUNDLE_INTERVAL_OPTIONS_HOURS.forEach { h ->
                        AppFilterChip("$h س", intervalHours == h, { onSelectInterval(h) })
                    }
                }
            }
        }

        if (isHunting) {
            item(key = "feed_progress") {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        "يجري صيد البندلات من المتاجر المحلية والدولية" +
                            (state.feedProgressLabel?.let { " • $it" } ?: "…"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = BundlePurple,
                        trackColor = OneUiSurfaceHighest
                    )
                }
            }
        }

        if (state.hasSearched) {
            // ---- live search results for the typed product ----
            item(key = "search_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "نتائج البحث عن «${state.lastQuery}»",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearSearch) { Text("العودة للبندلات المكتشفة") }
                }
            }
            item(key = "search_progress") {
                StreamingProgress(
                    isSearching = state.isSearching,
                    done = state.storesDone,
                    total = state.storesTotal,
                    resultCount = state.bundles.size,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
            if (!state.isSearching && searchResults.isEmpty()) {
                item(key = "search_empty") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Inventory2,
                        title = "لا بندلات لهذا المنتج حالياً",
                        subtitle = "جرّب اسماً أعم، أو ارجع للبندلات المكتشفة تلقائياً"
                    )
                }
            }
            items(searchResults, key = { "s_" + it.deal.uiKey }) { bundle ->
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
        } else {
            // ---- always-populated discovery feed ----
            if (feedBundles.isEmpty()) {
                item(key = "feed_empty") {
                    if (isHunting) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Inventory2,
                            title = "جارٍ جلب أحدث البندلات…",
                            subtitle = "تظهر الأطقم والحزم هنا تباعاً فور العثور عليها"
                        )
                    } else if (feed.bundles.isNotEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Search,
                            title = "لا بندلات مكتشفة تطابق التصفية",
                            subtitle = "اضغط زر البحث للبحث المباشر عن «${state.queryInput.ifBlank { "المنتج" }}» في كل المتاجر، أو غيّر التصفية"
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Inventory2,
                                title = "لم نجد بندلات بعد",
                                subtitle = "تأكد من الاتصال ثم حدّث الآن؛ يعمل الصيد تلقائياً كل $intervalHours ساعة"
                            )
                            FilledTonalButton(onClick = onRefreshFeed) { Text("تحديث الآن") }
                        }
                    }
                }
            } else {
                item(key = "feed_count") {
                    Text(
                        "${feedBundles.size} بندل مكتشف • التوفير المحسوب من أسعار حقيقية أولاً",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
            items(feedBundles, key = { "f_" + it.key }) { discovered ->
                DealCard(
                    deal = discovered.bundle.deal,
                    onClick = { onOpenBundle(discovered.bundle) },
                    onToggleSave = { onToggleSave(discovered.bundle.deal) },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .animateItem(),
                    extraLine = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BundleSavingsLine(discovered.bundle)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (now - discovered.firstSeenAt <= NEW_WINDOW_MS) {
                                    Pill("جديد", BadgeInfoBlue, BadgeInfoContainer)
                                }
                                Pill(discovered.seedQuery, MaterialTheme.colorScheme.onSurfaceVariant, OneUiSurfaceHighest)
                            }
                        }
                    }
                )
            }
        }
    }
}

private fun feedSubtitle(feed: BundleFeedSnapshot, intervalHours: Int, now: Long): String {
    val last = feed.lastRefreshAt
    val age = if (last == 0L) "لم يُحدَّث بعد" else "آخر تحديث ${relativeAgeAr(now - last)}"
    return "$age • تلقائي كل $intervalHours س"
}

private fun relativeAgeAr(ms: Long): String {
    val minutes = (ms / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "الآن"
        minutes < 60 -> "منذ $minutes د"
        minutes < 24 * 60 -> "منذ ${minutes / 60} س"
        else -> "منذ ${minutes / (24 * 60)} يوم"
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
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        when (bundle.comparison) {
            ComparisonStatus.NOT_CHECKED -> Pill("افتح لحساب أسعار القطع", muted, OneUiSurface)
            ComparisonStatus.UNAVAILABLE -> Pill("أسعار القطع غير متوفرة حالياً", muted, OneUiSurface)
            ComparisonStatus.UNRELIABLE -> Pill("مقارنة غير موثوقة — التوفير مخفي", BadgeAmber, BadgeAmberContainer)
            ComparisonStatus.PARTIAL -> if (savings != null && savings > 0.5) {
                Pill("توفير لا يقل عن ${formatSar(savings)}", BadgeGreen, BadgeGreenContainer)
            } else {
                Pill("بعض القطع بلا سعر متاح", muted, OneUiSurface)
            }
            ComparisonStatus.COMPLETE -> when {
                savings != null && savings > 0.5 -> Pill(
                    "وفّر ${formatSar(savings)}" + (bundle.savingsPercent?.let { " ($it%)" } ?: "") + " عن شراء القطع منفصلة",
                    BadgeGreen,
                    BadgeGreenContainer
                )
                else -> Pill("أغلى من شراء القطع منفصلة بـ ${formatSar(-(savings ?: 0.0))}", BadgeAmber, BadgeAmberContainer)
            }
        }
        if (bundle.components.isNotEmpty()) {
            Text(
                bundle.components.joinToString(" • ") { "${it.labelAr} ${it.partName}" },
                style = MaterialTheme.typography.labelSmall,
                color = SamsungBlue,
                maxLines = 1
            )
        }
    }
}
