package com.veylco.chatmate.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Dynamic WhatsApp Dark + Light palette.
 * Switching [ChatMateColors.isDark] recomposes the entire app immediately.
 */
object ChatMateColors {
    // Locked to sleek Dark-Purple Glass theme (light mode removed)
    val isDark: Boolean = true

    fun loadTheme(context: Context) { /* always dark */ }
    fun toggleTheme(context: Context) { /* always dark */ }
    fun setTheme(context: Context, dark: Boolean) { /* always dark */ }

    val Background: Color = Color(0xFF000000)
    val BackgroundElevated: Color = Color(0xFF0A0A0D)
    val Surface: Color = Color(0xFF121216)
    val SurfaceHover: Color = Color(0xFF1A1A21)
    val SurfaceGlass: Color = Color(0xE00C0C12)
    val ReceivedBubble: Color = Color(0xFF222228)
    val SentBubble: Color = Color(0xFF524FE2)
    val SentText: Color = Color(0xFFF5F5F7)
    val Border: Color = Color(0xFF2C2C35)
    val BorderSubtle: Color = Color(0x14FFFFFF)
    val Accent: Color = Color(0xFF524FE2)
    val AccentBright: Color = Color(0xFF706BF5)
    val AccentDeep: Color = Color(0xFF4B48D6)
    val AccentEnd: Color = Color(0xFF665EE9)
    val TextPrimary: Color = Color(0xFFF5F5F7)
    val TextSecondary: Color = Color(0xFFC9C9D1)
    val TextHint: Color = Color(0xFF8F8F9B)
    val Danger: Color = Color(0xFFFF5C5C)
    val DangerBg: Color = Color(0x24FF5C5C)
    val Online: Color = Color(0xFF3DDC84)
    val TickBlue: Color = Color(0xFF34B7F1)
    val StarGold: Color = Color(0xFFF5B301)

    val AccentGradient: Brush = Brush.linearGradient(colors = listOf(AccentDeep, AccentEnd))
}

@Composable
fun ChatMateTheme(content: @Composable () -> Unit) {
    val isDark = ChatMateColors.isDark
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = ChatMateColors.Accent,
            onPrimary = Color.White,
            background = ChatMateColors.Background,
            onBackground = ChatMateColors.TextPrimary,
            surface = ChatMateColors.Surface,
            onSurface = ChatMateColors.TextPrimary,
            surfaceVariant = ChatMateColors.ReceivedBubble,
            onSurfaceVariant = ChatMateColors.TextHint,
            outline = ChatMateColors.Border,
            error = ChatMateColors.Danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = ChatMateColors.Accent,
            onPrimary = Color.White,
            background = ChatMateColors.Background,
            onBackground = ChatMateColors.TextPrimary,
            surface = ChatMateColors.Surface,
            onSurface = ChatMateColors.TextPrimary,
            surfaceVariant = ChatMateColors.ReceivedBubble,
            onSurfaceVariant = ChatMateColors.TextHint,
            outline = ChatMateColors.Border,
            error = ChatMateColors.Danger,
            onError = Color.White
        )
    }

    val typography = Typography(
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
