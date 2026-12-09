package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.domain.model.DealCategory

/** Icon shown next to each deal category in chips and the details sheet. */
val DealCategory.icon: ImageVector
    get() = when (this) {
        DealCategory.ALL -> Icons.Rounded.Apps
        DealCategory.VR -> Icons.Rounded.ViewInAr
        DealCategory.GAMING -> Icons.Rounded.SportsEsports
        DealCategory.COMPUTING -> Icons.Rounded.Computer
        DealCategory.PERIPHERALS_AUDIO -> Icons.Rounded.Headphones
        DealCategory.MOBILE_TABLETS -> Icons.Rounded.PhoneAndroid
        DealCategory.NETWORKING -> Icons.Rounded.Router
        DealCategory.TV_ENTERTAINMENT -> Icons.Rounded.Tv
        DealCategory.HOME_APPLIANCES -> Icons.Rounded.Kitchen
        DealCategory.CAR -> Icons.Rounded.DirectionsCar
        DealCategory.PERFUME_CARE -> Icons.Rounded.Spa
        DealCategory.FASHION_SPORT -> Icons.Rounded.Checkroom
        DealCategory.MAKER -> Icons.Rounded.Memory
        DealCategory.GENERAL -> Icons.Rounded.LocalOffer
    }

/**
 * Scrollable category chips with icons; [counts] (deals per category in the current results) are
 * shown next to each label, and categories with no results are listed after the ones that have some.
 */
@Composable
fun CategoryChipRow(
    selected: DealCategory,
    counts: Map<DealCategory, Int>,
    onSelect: (DealCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasResults = counts.values.sum() > 0
    val ordered = if (!hasResults) {
        DealCategory.entries
    } else {
        listOf(DealCategory.ALL) + DealCategory.entries.drop(1).sortedByDescending { (counts[it] ?: 0) > 0 }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ordered.forEach { c ->
            val n = if (c == DealCategory.ALL) counts.values.sum() else counts[c] ?: 0
            AppFilterChip(
                label = if (hasResults && n > 0) "${c.labelAr} ($n)" else c.labelAr,
                selected = selected == c,
                onClick = { onSelect(c) },
                icon = c.icon
            )
        }
    }
}
