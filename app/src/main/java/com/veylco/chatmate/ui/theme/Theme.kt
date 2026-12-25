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
    var isDark by mutableStateOf(true)
        private set

    fun loadTheme(context: Context) {
        val prefs = context.getSharedPreferences("chatmate_wa_prefs", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_mode", true)
    }

    fun toggleTheme(context: Context) {
        setTheme(context, !isDark)
    }

    fun setTheme(context: Context, dark: Boolean) {
        isDark = dark
        context.getSharedPreferences("chatmate_wa_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("dark_mode", dark)
            .apply()
    }

    val Background: Color get() = if (isDark) Color(0xFF000000) else Color(0xFFF6F6FB)
    val BackgroundElevated: Color get() = if (isDark) Color(0xFF0A0A0D) else Color(0xFFEFEFF8)
    val Surface: Color get() = if (isDark) Color(0xFF121216) else Color(0xFFFFFFFF)
    val SurfaceHover: Color get() = if (isDark) Color(0xFF1A1A21) else Color(0xFFF2F2FA)
    val SurfaceGlass: Color get() = if (isDark) Color(0xCC0C0C10) else Color(0xDCFFFFFF)
    val ReceivedBubble: Color get() = if (isDark) Color(0xFF222228) else Color(0xFFECECF5)
    val SentBubble: Color get() = Color(0xFF524FE2)
    val SentText: Color get() = Color(0xFFF5F5F7)
    val Border: Color get() = if (isDark) Color(0xFF2C2C35) else Color(0xFFD9D9EA)
    val BorderSubtle: Color get() = if (isDark) Color(0x14FFFFFF) else Color(0x1412121C)
    val Accent: Color get() = Color(0xFF524FE2)
    val AccentBright: Color get() = if (isDark) Color(0xFF706BF5) else Color(0xFF665EE9)
    val AccentDeep: Color get() = Color(0xFF4B48D6)
    val AccentEnd: Color get() = Color(0xFF665EE9)
    val TextPrimary: Color get() = if (isDark) Color(0xFFF5F5F7) else Color(0xFF12121C)
    val TextSecondary: Color get() = if (isDark) Color(0xFFC9C9D1) else Color(0xFF3C3C4F)
    val TextHint: Color get() = if (isDark) Color(0xFF8F8F9B) else Color(0xFF6B6B80)
    val Danger: Color get() = if (isDark) Color(0xFFFF5C5C) else Color(0xFFE03E52)
    val DangerBg: Color get() = if (isDark) Color(0x24FF5C5C) else Color(0x1EE03E52)
    val Online: Color get() = if (isDark) Color(0xFF3DDC84) else Color(0xFF16A34A)
    val TickBlue: Color get() = Color(0xFF34B7F1)
    val StarGold: Color get() = Color(0xFFF5B301)

    val AccentGradient: Brush
        get() = Brush.linearGradient(colors = listOf(AccentDeep, AccentEnd))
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
