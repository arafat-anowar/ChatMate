package com.veylco.chatmate.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ChatMateColors {
    val Background = Color(0xFF000000)
    val BackgroundElevated = Color(0xFF0A0A0D)
    val Surface = Color(0xFF121216)
    val SurfaceHover = Color(0xFF1A1A21)
    val SurfaceGlass = Color(0xCC0C0C10)
    val ReceivedBubble = Color(0xFF222228)
    val Border = Color(0xFF2C2C35)
    val BorderSubtle = Color(0x14FFFFFF)
    val Accent = Color(0xFF524FE2)
    val AccentBright = Color(0xFF706BF5)
    val AccentDeep = Color(0xFF4B48D6)
    val AccentEnd = Color(0xFF665EE9)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFC9C9D1)
    val TextHint = Color(0xFF8F8F9B)
    val Danger = Color(0xFFFF5C5C)
    val DangerBg = Color(0x24FF5C5C)
    val Online = Color(0xFF3DDC84)

    val AccentGradient = Brush.linearGradient(
        colors = listOf(AccentDeep, AccentEnd)
    )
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
        fontWeight = FontWeight.Bold,
        fontSize = 31.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
        color = ChatMateColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
        color = ChatMateColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        color = ChatMateColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 21.sp,
        color = ChatMateColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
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
