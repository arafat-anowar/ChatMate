package com.veylco.chatmate.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ChatMateColors {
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

private val DarkColorScheme = darkColorScheme(
    primary = ChatMateColors.Accent,
    onPrimary = ChatMateColors.TextPrimary,
    background = ChatMateColors.Background,
    onBackground = ChatMateColors.TextPrimary,
    surface = ChatMateColors.Surface,
    onSurface = ChatMateColors.TextPrimary,
    surfaceVariant = ChatMateColors.ReceivedBubble,
    onSurfaceVariant = ChatMateColors.TextHint,
    outline = ChatMateColors.Border,
    error = ChatMateColors.Danger,
    onError = ChatMateColors.TextPrimary
)

private val ChatMateTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        color = ChatMateColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = ChatMateColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = ChatMateColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = ChatMateColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = ChatMateColors.TextHint
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = ChatMateColors.TextHint
    )
)

@Composable
fun ChatMateTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = ChatMateTypography,
        content = content
    )
}
