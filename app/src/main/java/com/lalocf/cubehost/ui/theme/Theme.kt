package com.lalocf.cubehost.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class Accent(val name: String, val primary: Color, val secondary: Color)

val Accents = listOf(
    Accent("Esmeralda", Color(0xFF34D399), Color(0xFF22D3EE)),
    Accent("Amatista", Color(0xFFA78BFA), Color(0xFFF472B6)),
    Accent("Ámbar", Color(0xFFFBBF24), Color(0xFFFB7185)),
    Accent("Océano", Color(0xFF38BDF8), Color(0xFF818CF8)),
    Accent("Lava", Color(0xFFFB7185), Color(0xFFF97316)),
    Accent("Menta", Color(0xFFA3E635), Color(0xFF2DD4BF)),
)

object Palette {
    val Bg = Color(0xFF070B10)
    val Card = Color(0xFF111821)
    val CardHi = Color(0xFF17202B)
    val Line = Color(0xFF243040)
    val Text = Color(0xFFE7EEF5)
    val TextDim = Color(0xFF8D9AA8)
    val OnAccent = Color(0xFF06120E)
    val Ok = Color(0xFF34D399)
    val Warn = Color(0xFFFBBF24)
    val Bad = Color(0xFFF87171)
    val Info = Color(0xFF60A5FA)
    val Bedrock = Color(0xFF22D3EE)
    val Java = Color(0xFFF59E0B)
}

val Mono = FontFamily.Monospace

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

@Composable
fun CubeTheme(accentIndex: Int, content: @Composable () -> Unit) {
    val accent = Accents.getOrElse(accentIndex) { Accents[0] }
    val primary by animateColorAsState(accent.primary, tween(700), label = "primary")
    val secondary by animateColorAsState(accent.secondary, tween(700), label = "secondary")
    val scheme = darkColorScheme(
        primary = primary,
        onPrimary = Palette.OnAccent,
        primaryContainer = primary.copy(alpha = 0.18f).compositeOver(Palette.Card),
        onPrimaryContainer = primary,
        secondary = secondary,
        onSecondary = Palette.OnAccent,
        secondaryContainer = secondary.copy(alpha = 0.18f).compositeOver(Palette.Card),
        onSecondaryContainer = secondary,
        tertiary = Palette.Info,
        background = Palette.Bg,
        onBackground = Palette.Text,
        surface = Palette.Card,
        onSurface = Palette.Text,
        surfaceVariant = Palette.CardHi,
        onSurfaceVariant = Palette.TextDim,
        surfaceContainer = Palette.Card,
        surfaceContainerHigh = Palette.CardHi,
        surfaceContainerHighest = Color(0xFF1D2733),
        surfaceContainerLow = Color(0xFF0D131A),
        outline = Palette.Line,
        outlineVariant = Color(0xFF1B2532),
        error = Palette.Bad,
        onError = Color.Black,
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(30.dp),
        ),
        content = content,
    )
}
