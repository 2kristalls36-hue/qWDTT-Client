package com.wdtt.client.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.wdtt.client.R

/** Inter (SIL OFL). */
val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun inter(
    weight: FontWeight,
    size: Int,
    lineHeight: Int,
    letterSpacing: TextUnit,
) = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing,
)

/** Monospace body of terminal / log surfaces (Logs tab, deploy progress). */
val ArdttTerminalTextStyle: TextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 18.sp,
)

/** Monospace level / tag label next to a terminal line. */
val ArdttTerminalLabelStyle: TextStyle = ArdttTerminalTextStyle.copy(fontSize = 11.sp)

/**
 * Letter spacing follows Inter's own metrics: none at text sizes, a little tighter in titles.
 * The Material values (up to 0.5 sp) are made for Roboto and set Inter visibly loose.
 */
val ArdttTypography = Typography(
    displayLarge = inter(FontWeight.Bold, 57, 64, (-1.2).sp),
    displayMedium = inter(FontWeight.Bold, 45, 52, (-0.9).sp),
    displaySmall = inter(FontWeight.Bold, 36, 44, (-0.7).sp),
    headlineLarge = inter(FontWeight.SemiBold, 32, 40, (-0.6).sp),
    headlineMedium = inter(FontWeight.SemiBold, 28, 36, (-0.5).sp),
    headlineSmall = inter(FontWeight.SemiBold, 24, 32, (-0.4).sp),
    titleLarge = inter(FontWeight.SemiBold, 22, 28, (-0.35).sp),
    titleMedium = inter(FontWeight.SemiBold, 16, 24, (-0.1).sp),
    titleSmall = inter(FontWeight.Medium, 14, 20, 0.sp),
    bodyLarge = inter(FontWeight.Normal, 16, 24, (-0.1).sp),
    bodyMedium = inter(FontWeight.Normal, 14, 20, 0.sp),
    bodySmall = inter(FontWeight.Normal, 12, 16, 0.sp),
    labelLarge = inter(FontWeight.Medium, 14, 20, 0.sp),
    labelMedium = inter(FontWeight.Medium, 12, 16, 0.sp),
    labelSmall = inter(FontWeight.Medium, 11, 16, 0.sp),
)

/** Label shared by filled, outlined and text buttons. */
val ArdttButtonLabelStyle: TextStyle = ArdttTypography.titleSmall.copy(
    fontWeight = FontWeight.SemiBold,
)

/** Two-line caption of a bottom navigation item. */
val ArdttNavigationLabelStyle: TextStyle = ArdttTypography.labelMedium.copy(
    fontSize = 12.sp,
    lineHeight = 16.sp,
)

/** Main title in the shared page header. */
val ArdttPageTitleStyle: TextStyle = ArdttTypography.headlineMedium.copy(
    fontWeight = FontWeight.Bold,
)

/** Heading of a section or centered state block. */
val ArdttSectionTitleStyle: TextStyle = ArdttTypography.titleMedium

/** Emphasized body-sized value in label/value rows. */
val ArdttValueTextStyle: TextStyle = ArdttTypography.bodyMedium.copy(
    fontWeight = FontWeight.SemiBold,
)
