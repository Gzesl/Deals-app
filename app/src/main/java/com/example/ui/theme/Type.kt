package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val CairoFontFamily = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold)
)

val TajawalFontFamily = FontFamily(
    Font(R.font.tajawal, FontWeight.Normal),
    Font(R.font.tajawal, FontWeight.Medium),
    Font(R.font.tajawal, FontWeight.Bold)
)

// Arabic glyphs (Cairo/Tajawal) have tall ascenders/descenders: keep font padding and generous line
// heights so headers, chips and badges never clip.
private val ArabicSafePlatformStyle = PlatformTextStyle(includeFontPadding = true)
private val ArabicSafeLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

private fun arabicStyle(family: FontFamily, weight: FontWeight, size: Int, lineHeight: Int) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    platformStyle = ArabicSafePlatformStyle,
    lineHeightStyle = ArabicSafeLineHeight
)

val AppTypography = Typography(
    displaySmall = arabicStyle(CairoFontFamily, FontWeight.Bold, 28, 42),
    headlineMedium = arabicStyle(CairoFontFamily, FontWeight.Bold, 24, 36),
    headlineSmall = arabicStyle(CairoFontFamily, FontWeight.Bold, 20, 31),
    titleLarge = arabicStyle(CairoFontFamily, FontWeight.Bold, 18, 28),
    titleMedium = arabicStyle(CairoFontFamily, FontWeight.SemiBold, 16, 25),
    titleSmall = arabicStyle(CairoFontFamily, FontWeight.SemiBold, 14, 22),
    bodyLarge = arabicStyle(TajawalFontFamily, FontWeight.Normal, 15, 24),
    bodyMedium = arabicStyle(TajawalFontFamily, FontWeight.Normal, 14, 21),
    bodySmall = arabicStyle(TajawalFontFamily, FontWeight.Normal, 12, 18),
    labelLarge = arabicStyle(CairoFontFamily, FontWeight.SemiBold, 14, 21),
    labelMedium = arabicStyle(CairoFontFamily, FontWeight.Medium, 12, 19),
    labelSmall = arabicStyle(CairoFontFamily, FontWeight.Medium, 11, 17)
)
