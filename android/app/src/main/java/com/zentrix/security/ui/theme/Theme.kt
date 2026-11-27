package com.zentrix.security.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ZentrixBlack = Color(0xFF06090D)
val ZentrixSurface = Color(0xFF0D131A)
val ZentrixSurfaceElevated = Color(0xFF131C26)
val ZentrixCardGlass = Color(0xFF101920)
val ZentrixBorder = Color(0xFF212C38)
val ZentrixBorderActive = Color(0xFF2B4A38)
val ZentrixNeonGreen = Color(0xFF39FF14)
val ZentrixCyan = Color(0xFF00E5FF)
val ZentrixGreenMuted = Color(0xFF16A34A)
val ZentrixGreenSoft = Color(0xFF0E2218)
val ZentrixSilver = Color(0xFFE6EDF5)
val ZentrixSilverMuted = Color(0xFF8C9AAD)
val ZentrixWarning = Color(0xFFF59E0B)
val ZentrixDanger = Color(0xFFFF4D6A)

private val ZentrixDarkColorScheme = darkColorScheme(
    primary = ZentrixNeonGreen,
    onPrimary = ZentrixBlack,
    secondary = ZentrixCyan,
    onSecondary = ZentrixBlack,
    background = ZentrixBlack,
    onBackground = ZentrixSilver,
    surface = ZentrixSurface,
    onSurface = ZentrixSilver,
    surfaceVariant = ZentrixSurfaceElevated,
    onSurfaceVariant = ZentrixSilverMuted,
    outline = ZentrixBorder,
    error = ZentrixDanger,
    onError = Color.White
)

private val ZentrixTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun ZentrixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZentrixDarkColorScheme,
        typography = ZentrixTypography,
        content = content
    )
}
