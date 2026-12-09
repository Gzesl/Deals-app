package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PriceObservationEntity
import com.example.domain.engine.ProductSummary
import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleDeal
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.ComponentPriceStatus
import com.example.domain.model.DealBadgeType
import com.example.domain.model.DealItem
import com.example.ui.components.DealThumbnail
import com.example.ui.components.HonestBadgePill
import com.example.ui.components.Pill
import com.example.ui.components.PriceHistoryLineChart
import com.example.ui.components.SectionCard
import com.example.ui.components.StorePill
import com.example.ui.components.formatSar
import com.example.ui.components.icon
import com.example.ui.components.openDealInCustomTab
import com.example.ui.components.shareDeal
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeAmberContainer
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeGreenContainer
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.BadgeRedContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.SamsungBlue
import com.example.ui.theme.SamsungBlueContainer
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealDetailsSheet(
    deal: DealItem,
    bundle: BundleDeal?,
    history: List<PriceObservationEntity>,
    customsRatePercent: Double,
    isPricingParts: Boolean = false,
    onRecheckParts: () -> Unit = {},
    onDismiss: () -> Unit,
    onWatchPrice: (DealItem) -> Unit,
    onToggleSave: (DealItem) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AmoledBlack,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---- header ----
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DealThumbnail(deal.imageUrl, deal.title, Modifier.size(96.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(deal.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StorePill(deal)
                        HonestBadgePill(deal.badge)
                        Pill(deal.category.labelAr, SamsungBlue, SamsungBlueContainer, icon = deal.category.icon)
                    }
                }
            }

            // ---- price headline ----
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    formatSar(deal.breakdown.totalLandedSar),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (deal.isDomestic) "السعر النهائي" else "السعر الواصل لباب البيت",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            TrustCard(deal)

            // ---- description ----
            SectionCard(title = "الوصف") {
                Text(
                    bundle?.summaryAr?.takeIf { it.isNotBlank() } ?: ProductSummary.build(deal.title, null, emptyList()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (bundle != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "النوع: ${bundle.kind.labelAr}" + if (bundle.packCount > 1) " ×${bundle.packCount}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---- landed cost ----
            SectionCard(title = "تفصيل التكلفة الواصلة") {
                val b = deal.breakdown
                if (!deal.isDomestic || !deal.originalCurrency.equals("SAR", ignoreCase = true)) {
                    BreakdownRow("سعر المنتج الأصلي", formatMoney(deal.originalPrice, deal.originalCurrency))
                    if (!deal.originalCurrency.equals("SAR", ignoreCase = true)) {
                        BreakdownRow(
                            "تحويل العملة",
                            "1 ${deal.originalCurrency} = ${formatRate(b.fxRateToSar)} ر.س",
                            muted = true
                        )
                    }
                }
                BreakdownRow("سعر المنتج بالريال", formatSar(b.itemPriceSar))
                BreakdownRow("الشحن", if (b.shippingSar <= 0.0) "مجاني" else formatSar(b.shippingSar))
                if (!deal.isDomestic) {
                    BreakdownRow(
                        "الجمارك (${formatRate(customsRatePercent)}%)",
                        if (b.customsWaived) "معفاة" else formatSar(b.customsSar)
                    )
                    if (b.customsWaived) {
                        Text(
                            "قيمة الشحنة أقل من 1,000 ر.س فلا تُحتسب رسوم جمركية",
                            style = MaterialTheme.typography.bodySmall,
                            color = BadgeGreen
                        )
                    }
                    BreakdownRow("ضريبة القيمة المضافة 15%", formatSar(b.vatSar))
                } else {
                    Text(
                        "أسعار المتاجر المحلية تشمل ضريبة القيمة المضافة 15%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = OneUiOutline, modifier = Modifier.padding(vertical = 8.dp))
                BreakdownRow("الإجمالي", formatSar(b.totalLandedSar), bold = true)
            }

            // ---- parts + real-price comparison ----
            if (bundle != null) {
                SectionCard(title = "أسماء القطع والأسعار الحقيقية") {
                    bundle.components.forEach { c -> ComponentRow(c) }
                    HorizontalDivider(color = OneUiOutline, modifier = Modifier.padding(vertical = 8.dp))
                    BundleTotals(bundle, isPricingParts)
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onRecheckParts, enabled = !isPricingParts, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPricingParts) "جارٍ البحث عن أسعار القطع…" else "إعادة فحص أسعار القطع")
                    }
                }
            }

            // ---- price history ----
            SectionCard(title = "سجل السعر (90 يوماً)") {
                val lowest = deal.min90dSar
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (deal.badge == DealBadgeType.ALL_TIME_LOW ||
                        (lowest != null && deal.breakdown.totalLandedSar <= lowest + 0.5)
                    ) {
                        Pill("أدنى سعر مسجل", BadgeGreen, BadgeGreenContainer, icon = Icons.AutoMirrored.Rounded.TrendingDown)
                    }
                    lowest?.let { Pill("الأدنى: ${formatSar(it)}", SamsungBlue, SamsungBlueContainer) }
                    deal.median90dSar?.let { Pill("الوسيط: ${formatSar(it)}", SamsungBlue, SamsungBlueContainer) }
                }
                Spacer(Modifier.height(10.dp))
                PriceHistoryLineChart(observations = history)
                Spacer(Modifier.height(8.dp))
                Text(
                    badgeExplanation(deal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---- specs ----
            if (deal.specs.isNotEmpty()) {
                SectionCard(title = "المواصفات") {
                    deal.specs.forEach { spec -> BreakdownRow(spec.labelAr, spec.value) }
                }
            }

            // ---- actions ----
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onWatchPrice(deal) },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SamsungBlue)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("مراقبة السعر", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { onToggleSave(deal) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(
                        if (deal.isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (deal.isSaved) "محفوظ" else "حفظ", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = { shareDeal(context, deal) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("مشاركة", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            // Optional, secondary: leaving the app is never the primary action
            TextButton(
                onClick = { openDealInCustomTab(context, deal.url.ifBlank { deal.liveSearchUrl }) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("فتح في المتجر / شراء الآن", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ComponentRow(c: BundleComponent) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${c.labelAr}: ${c.partName}" + if (c.quantity > 1) " ×${c.quantity}" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (c.status == ComponentPriceStatus.FOUND && c.sourceStoreAr != null) {
                Text(
                    "من ${c.sourceStoreAr}" + (c.sourceTitle?.let { " — ${it.take(70)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
        when (c.status) {
            ComponentPriceStatus.PENDING -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            ComponentPriceStatus.FOUND -> Text(
                formatSar((c.priceSar ?: 0.0) * c.quantity),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            ComponentPriceStatus.NOT_FOUND -> Text(
                "غير متوفر سعره حالياً",
                style = MaterialTheme.typography.bodySmall,
                color = BadgeAmber
            )
            ComponentPriceStatus.UNSPECIFIED -> Text(
                "طراز غير محدد",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BundleTotals(bundle: BundleDeal, isPricing: Boolean) {
    val priced = bundle.components.count { it.status == ComponentPriceStatus.FOUND }
    BreakdownRow("سعر البندل", formatSar(bundle.deal.breakdown.totalLandedSar), bold = true)
    bundle.separateTotalSar?.let {
        BreakdownRow(
            if (bundle.comparison == ComparisonStatus.COMPLETE) "مجموع القطع منفصلة" else "مجموع القطع المسعّرة ($priced من ${bundle.components.size})",
            formatSar(it)
        )
    }
    val note: Pair<String, Color> = when {
        isPricing || bundle.comparison == ComparisonStatus.NOT_CHECKED ->
            "نبحث عن سعر حقيقي لكل قطعة في المتاجر المفعّلة…" to MaterialTheme.colorScheme.onSurfaceVariant
        bundle.comparison == ComparisonStatus.UNAVAILABLE ->
            "لا تتوفر أسعار حقيقية لقطع هذا البندل حالياً، لذلك لا نعرض توفيراً." to MaterialTheme.colorScheme.onSurfaceVariant
        bundle.comparison == ComparisonStatus.UNRELIABLE ->
            "الفرق كبير بشكل غير منطقي — غالباً القطع المطابقة ليست نفس المواصفات، لذلك أخفينا التوفير." to BadgeAmber
        bundle.comparison == ComparisonStatus.PARTIAL && (bundle.savingsSar ?: 0.0) > 0.0 ->
            "توفير لا يقل عن ${formatSar(bundle.savingsSar!!)} (بعض القطع بلا سعر متاح)" to BadgeGreen
        bundle.comparison == ComparisonStatus.PARTIAL ->
            "بعض القطع بلا سعر متاح، فلا يمكن حساب التوفير بدقة." to MaterialTheme.colorScheme.onSurfaceVariant
        (bundle.savingsSar ?: 0.0) > 0.5 ->
            "توفيرك ${formatSar(bundle.savingsSar!!)}" + (bundle.savingsPercent?.let { " ($it%)" } ?: "") to BadgeGreen
        else -> "البندل أغلى من شراء القطع منفصلة بـ ${formatSar(-(bundle.savingsSar ?: 0.0))}" to BadgeAmber
    }
    Spacer(Modifier.height(4.dp))
    Text(note.first, style = MaterialTheme.typography.titleSmall, color = note.second)
    Text(
        "الأسعار من نتائج حقيقية في المتاجر بعد احتساب الشحن والجمارك والضريبة؛ لا نستخدم أسعاراً تقديرية.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun TrustCard(deal: DealItem) {
    val isAli = deal.storeId == "aliexpress"
    val (icon, color, container, title, detail) = when {
        isAli && deal.isAliExpressTrusted -> TrustInfo(
            Icons.Rounded.VerifiedUser, BadgeGreen, BadgeGreenContainer, "بائع موثوق",
            listOfNotNull(
                deal.sellerBadge,
                deal.sellerRating?.let { "تقييم $it" },
                deal.sellerOrders?.let { "$it طلب" }
            ).joinToString(" • ").ifBlank { "يطابق شروط الثقة في الإعدادات" }
        )
        isAli -> TrustInfo(
            Icons.Rounded.GppMaybe, BadgeRed, BadgeRedContainer, "بائع غير مؤكد",
            "لا يحقق الحد الأدنى للتقييم أو عدد الطلبات المحدد في الإعدادات — تحقق قبل الشراء"
        )
        deal.isDomestic -> TrustInfo(
            Icons.Rounded.VerifiedUser, BadgeGreen, BadgeGreenContainer, "متجر محلي",
            "شحن داخل المملكة وضمان محلي، والسعر شامل الضريبة"
        )
        else -> TrustInfo(
            Icons.Rounded.VerifiedUser, SamsungBlue, SamsungBlueContainer, "متجر دولي معروف",
            "يُشحن دولياً؛ احسب مدة التوصيل وسياسة الإرجاع"
        )
    }
    androidx.compose.material3.Surface(shape = RoundedCornerShape(20.dp), color = container) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = color)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

private data class TrustInfo(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: Color,
    val container: Color,
    val title: String,
    val detail: String
)

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    bold: Boolean = false,
    muted: Boolean = false,
    valueColor: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = valueColor ?: if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun badgeExplanation(deal: DealItem): String = when (deal.badge) {
    DealBadgeType.ALL_TIME_LOW -> "هذا أدنى سعر سجّله الرادار لهذا المنتج خلال 90 يوماً."
    DealBadgeType.GENUINE_DROP -> "السعر أقل فعلاً من متوسط الأسعار المسجلة، والتخفيض حقيقي."
    DealBadgeType.FAKE_WAS_PRICE -> "\"السعر قبل الخصم\" المعروض لم يُسجَّل فعلياً — الخصم مبالغ فيه."
    DealBadgeType.ARTIFICIAL_HIKE -> "رُفع السعر مؤخراً قبل إعلان الخصم؛ التوفير الحقيقي أقل مما يبدو."
    DealBadgeType.ABOVE_AVERAGE -> "السعر الحالي أعلى من المعتاد لهذا المنتج؛ قد يكون الانتظار أفضل."
    DealBadgeType.NEW_TRACKED -> "بدأ تتبع هذا المنتج الآن؛ يزداد الحكم دقة مع كل بحث أو فحص في الخلفية."
}

private fun formatMoney(value: Double, currency: String): String {
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
    }
    return "${nf.format(value)} $currency"
}

private fun formatRate(value: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = if (value >= 10) 2 else 4
        minimumFractionDigits = 0
    }
    return nf.format(value)
}
