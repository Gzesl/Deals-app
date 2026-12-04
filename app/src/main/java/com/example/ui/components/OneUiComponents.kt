package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PriceObservationEntity
import com.example.domain.model.DealBadgeType
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BadgeAmber
import com.example.ui.theme.BadgeAmberContainer
import com.example.ui.theme.BadgeGreen
import com.example.ui.theme.BadgeGreenContainer
import com.example.ui.theme.BadgeInfoBlue
import com.example.ui.theme.BadgeInfoContainer
import com.example.ui.theme.BadgeRed
import com.example.ui.theme.BadgeRedContainer
import com.example.ui.theme.OneUiOutline
import com.example.ui.theme.OneUiSurfaceElevated
import com.example.ui.theme.SamsungBlue
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun openDealInCustomTab(context: Context, url: String) {
    val safeUrl = url.trim().let {
        if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
    }
    try {
        val colorParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(AmoledBlack.toArgb())
            .build()
        val intent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colorParams)
            .setShowTitle(true)
            .build()
        intent.launchUrl(context, Uri.parse(safeUrl))
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
        }
    }
}

fun formatSar(value: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = if (value % 1.0 == 0.0) 0 else 2
        minimumFractionDigits = 0
    }
    return "${nf.format(value)} ر.س"
}

fun formatRelativeDateAr(timestampMs: Long): String {
    val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.US)
    return fmt.format(Date(timestampMs))
}

@Composable
fun HonestBadgePill(
    badge: DealBadgeType,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (badge) {
        DealBadgeType.ALL_TIME_LOW, DealBadgeType.GENUINE_DROP -> BadgeGreenContainer to BadgeGreen
        DealBadgeType.FAKE_WAS_PRICE, DealBadgeType.ARTIFICIAL_HIKE -> BadgeRedContainer to BadgeRed
        DealBadgeType.ABOVE_AVERAGE -> BadgeAmberContainer to BadgeAmber
        DealBadgeType.NEW_TRACKED -> BadgeInfoContainer to BadgeInfoBlue
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(text = badge.emoji, style = MaterialTheme.typography.labelSmall)
            Text(
                text = badge.labelAr,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun OneUiHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailingContent: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailingContent()
        }
    }
}

/**
 * 90-day Price History Line Chart drawn with Jetpack Compose Canvas.
 */
@Composable
fun PriceHistoryLineChart(
    observations: List<PriceObservationEntity>,
    modifier: Modifier = Modifier
) {
    if (observations.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(OneUiSurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "لا توجد قراءات تاريخية كافية بعد — سيبدأ التسجيل مع أول فحص",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        return
    }

    val sorted = observations.sortedBy { it.observedAt }
    val prices = sorted.map { it.landedPriceSar }
    val minPrice = prices.minOrNull() ?: 0.0
    val maxPrice = prices.maxOrNull() ?: 0.0
    val avgPrice = prices.average()
    val latestPrice = prices.last()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(OneUiSurfaceElevated)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ChartStatChip(label = "الأدنى", value = formatSar(minPrice), color = BadgeGreen)
            ChartStatChip(label = "المتوسط", value = formatSar(avgPrice), color = SamsungBlue)
            ChartStatChip(label = "الأعلى", value = formatSar(maxPrice), color = BadgeAmber)
            ChartStatChip(label = "الأخير", value = formatSar(latestPrice), color = MaterialTheme.colorScheme.onSurface)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
        ) {
            val padX = 16f
            val padY = 20f
            val chartW = (size.width - padX * 2).coerceAtLeast(1f)
            val chartH = (size.height - padY * 2).coerceAtLeast(1f)
            val range = (maxPrice - minPrice).takeIf { it > 0.5 } ?: 1.0

            // Horizontal dashed reference lines
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            for (step in 0..2) {
                val y = padY + (chartH * step / 2f)
                drawLine(
                    color = OneUiOutline,
                    start = Offset(padX, y),
                    end = Offset(size.width - padX, y),
                    strokeWidth = 1.5f,
                    pathEffect = dashEffect
                )
            }

            val points = sorted.mapIndexed { idx, obs ->
                val xFraction = if (sorted.size == 1) 0.5f else idx.toFloat() / (sorted.size - 1).toFloat()
                val yFraction = ((obs.landedPriceSar - minPrice) / range).toFloat()
                Offset(
                    x = padX + xFraction * chartW,
                    y = padY + chartH * (1f - yFraction)
                )
            }

            if (points.size >= 2) {
                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(points.last().x, padY + chartH)
                    lineTo(points.first().x, padY + chartH)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            SamsungBlue.copy(alpha = 0.35f),
                            Color.Transparent
                        ),
                        startY = padY,
                        endY = padY + chartH
                    )
                )
                drawPath(
                    path = linePath,
                    color = SamsungBlue,
                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            points.forEachIndexed { idx, pt ->
                val isMin = sorted[idx].landedPriceSar <= minPrice + 0.5
                drawCircle(
                    color = if (isMin) BadgeGreen else SamsungBlue,
                    radius = if (isMin || idx == points.lastIndex) 9f else 5f,
                    center = pt
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "البداية: ${formatRelativeDateAr(sorted.first().observedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${sorted.size} قراءة مسجلة",
                style = MaterialTheme.typography.labelSmall,
                color = SamsungBlue
            )
            Text(
                text = "الأحدث: ${formatRelativeDateAr(sorted.last().observedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChartStatChip(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}
