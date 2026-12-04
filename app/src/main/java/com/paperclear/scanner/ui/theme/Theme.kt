package com.paperclear.scanner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

private val Ink = Color(0xFF122018)
private val Paper = Color(0xFFF3F0E8)
private val Moss = Color(0xFF2F6B4F)
private val MossDark = Color(0xFF1E4634)
private val Brass = Color(0xFFC6A15B)
private val Mist = Color(0xFFD7DED6)
private val Night = Color(0xFF0F1419)

private val LightColors = lightColorScheme(
    primary = Moss,
    onPrimary = Color.White,
    primaryContainer = Mist,
    onPrimaryContainer = Ink,
    secondary = Brass,
    onSecondary = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFF8F6F0),
    onSurface = Ink,
    surfaceVariant = Color(0xFFE4E8E1),
    onSurfaceVariant = Color(0xFF3D4A42),
    outline = Color(0xFF8A948C),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FCBAD),
    onPrimary = Night,
    primaryContainer = MossDark,
    onPrimaryContainer = Mist,
    secondary = Brass,
    onSecondary = Night,
    background = Night,
    onBackground = Mist,
    surface = Color(0xFF171D22),
    onSurface = Mist,
    surfaceVariant = Color(0xFF243029),
    onSurfaceVariant = Color(0xFFB7C2BA),
    outline = Color(0xFF748078),
    error = Color(0xFFFFB4AB)
)

private val AppTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp
    )
)

@Composable
fun PaperClearTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
