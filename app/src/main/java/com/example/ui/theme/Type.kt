package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val ThmanyahSansFontFamily = FontFamily(
    Font(resId = R.font.thmanyah_sans_light, weight = FontWeight.Light),
    Font(resId = R.font.thmanyah_sans_regular, weight = FontWeight.Normal),
    Font(resId = R.font.thmanyah_sans_medium, weight = FontWeight.Medium),
    Font(resId = R.font.thmanyah_sans_bold, weight = FontWeight.SemiBold),
    Font(resId = R.font.thmanyah_sans_bold, weight = FontWeight.Bold),
    Font(resId = R.font.thmanyah_sans_black, weight = FontWeight.Black)
)

val ThmanyahSerifDisplayFontFamily = FontFamily(
    Font(resId = R.font.thmanyah_serif_display_light, weight = FontWeight.Light),
    Font(resId = R.font.thmanyah_serif_display_regular, weight = FontWeight.Normal),
    Font(resId = R.font.thmanyah_serif_display_medium, weight = FontWeight.Medium),
    Font(resId = R.font.thmanyah_serif_display_bold, weight = FontWeight.SemiBold),
    Font(resId = R.font.thmanyah_serif_display_bold, weight = FontWeight.Bold),
    Font(resId = R.font.thmanyah_serif_display_black, weight = FontWeight.Black)
)

val Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = ThmanyahSerifDisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 34.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = ThmanyahSerifDisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = ThmanyahSerifDisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = ThmanyahSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)
