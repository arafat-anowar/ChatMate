package com.veylco.chatmate.desktop.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object DesktopColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF121212)
    val ReceivedBubble = Color(0xFF262626)
    val Border = Color(0xFF363636)
    val Accent = Color(0xFF4B48D6)
    val TextPrimary = Color(0xFFF5F5F5)
    val TextHint = Color(0xFFA8A8A8)
    val Danger = Color(0xFFEF5350)
    val Online = Color(0xFF44D17A)
}

private val DesktopColorScheme = darkColorScheme(
    primary = DesktopColors.Accent,
    onPrimary = DesktopColors.TextPrimary,
    background = DesktopColors.Background,
    onBackground = DesktopColors.TextPrimary,
    surface = DesktopColors.Surface,
    onSurface = DesktopColors.TextPrimary,
    surfaceVariant = DesktopColors.ReceivedBubble,
    onSurfaceVariant = DesktopColors.TextHint,
    outline = DesktopColors.Border,
    error = DesktopColors.Danger,
    onError = DesktopColors.TextPrimary
)

private val DesktopTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        color = DesktopColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = DesktopColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = DesktopColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = DesktopColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = DesktopColors.TextHint
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = DesktopColors.TextHint
    )
)

@Composable
fun ChatMateDesktopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DesktopColorScheme,
        typography = DesktopTypography,
        content = content
    )
}
