package com.lalocf.cubehost.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** Colores de cada modo. */
data class Tones(
    val dark: Boolean,
    val bg: Color,
    val card: Color,
    val cardHi: Color,
    val line: Color,
    val text: Color,
    val textDim: Color,
    val edge: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val info: Color,
    val bedrock: Color,
    val java: Color,
)

val DarkTones = Tones(
    dark = true,
    bg = Color(0xFF070B10), card = Color(0xFF111821), cardHi = Color(0xFF17202B), line = Color(0xFF243040),
    text = Color(0xFFE7EEF5), textDim = Color(0xFF8D9AA8), edge = Color.White,
    ok = Color(0xFF34D399), warn = Color(0xFFFBBF24), bad = Color(0xFFF87171), info = Color(0xFF60A5FA),
    bedrock = Color(0xFF22D3EE), java = Color(0xFFF59E0B),
)

val LightTones = Tones(
    dark = false,
    bg = Color(0xFFF2F5F8), card = Color(0xFFFFFFFF), cardHi = Color(0xFFF7F9FB), line = Color(0xFFD5DDE6),
    text = Color(0xFF0F1720), textDim = Color(0xFF5B6876), edge = Color(0xFF0F1720),
    ok = Color(0xFF059669), warn = Color(0xFFD97706), bad = Color(0xFFDC2626), info = Color(0xFF2563EB),
    bedrock = Color(0xFF0891B2), java = Color(0xFFD97706),
)

/**
 * Paleta de la app. Cambia sola entre claro y oscuro: cada color se lee del tema activo,
 * así las pantallas se vuelven a dibujar cuando el usuario cambia el tema.
 */
object Palette {
    var tones by mutableStateOf(DarkTones)
        internal set

    val Bg get() = tones.bg
    val Card get() = tones.card
    val CardHi get() = tones.cardHi
    val Line get() = tones.line
    val Text get() = tones.text
    val TextDim get() = tones.textDim
    /** Color de los bordes finos (blanco en oscuro, casi negro en claro); úsalo con poca opacidad. */
    val Edge get() = tones.edge
    val OnAccent get() = if (tones.dark) Color(0xFF06120E) else Color.White
    val Ok get() = tones.ok
    val Warn get() = tones.warn
    val Bad get() = tones.bad
    val Info get() = tones.info
    val Bedrock get() = tones.bedrock
    val Java get() = tones.java
    val isDark get() = tones.dark

    /** Fondo de la consola y del editor. */
    val Terminal get() = if (tones.dark) Color(0xF00A0E13) else Color(0xFFFFFFFF)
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

/** Devuelve true si se debe usar el modo oscuro según el ajuste (0 sistema, 1 oscuro, 2 claro). */
@Composable
fun useDark(themeMode: Int): Boolean = when (themeMode) {
    1 -> true
    2 -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun CubeTheme(accentIndex: Int, themeMode: Int = 0, content: @Composable () -> Unit) {
    val dark = useDark(themeMode)
    val target = if (dark) DarkTones else LightTones
    // Transición suave entre claro y oscuro
    val bg by animateColorAsState(target.bg, tween(500), label = "bg")
    val card by animateColorAsState(target.card, tween(500), label = "card")
    val cardHi by animateColorAsState(target.cardHi, tween(500), label = "cardHi")
    val text by animateColorAsState(target.text, tween(500), label = "text")
    val textDim by animateColorAsState(target.textDim, tween(500), label = "textDim")
    val line by animateColorAsState(target.line, tween(500), label = "line")
    Palette.tones = target.copy(bg = bg, card = card, cardHi = cardHi, text = text, textDim = textDim, line = line)

    val accent = Accents.getOrElse(accentIndex) { Accents[0] }
    // En modo claro los acentos se oscurecen un poco para que se lean bien sobre blanco
    val p0 = if (dark) accent.primary else accent.primary.copy(alpha = 1f).let { Color(it.red * 0.72f, it.green * 0.72f, it.blue * 0.72f) }
    val s0 = if (dark) accent.secondary else accent.secondary.let { Color(it.red * 0.72f, it.green * 0.72f, it.blue * 0.72f) }
    val primary by animateColorAsState(p0, tween(700), label = "primary")
    val secondary by animateColorAsState(s0, tween(700), label = "secondary")

    val scheme = if (dark) {
        darkColorScheme(
            primary = primary, onPrimary = Palette.OnAccent,
            primaryContainer = primary.copy(alpha = 0.18f).compositeOver(card), onPrimaryContainer = primary,
            secondary = secondary, onSecondary = Palette.OnAccent,
            secondaryContainer = secondary.copy(alpha = 0.18f).compositeOver(card), onSecondaryContainer = secondary,
            tertiary = target.info, background = bg, onBackground = text, surface = card, onSurface = text,
            surfaceVariant = cardHi, onSurfaceVariant = textDim, surfaceContainer = card, surfaceContainerHigh = cardHi,
            surfaceContainerHighest = Color(0xFF1D2733), surfaceContainerLow = Color(0xFF0D131A),
            outline = line, outlineVariant = Color(0xFF1B2532), error = target.bad, onError = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = primary, onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.14f).compositeOver(card), onPrimaryContainer = primary,
            secondary = secondary, onSecondary = Color.White,
            secondaryContainer = secondary.copy(alpha = 0.14f).compositeOver(card), onSecondaryContainer = secondary,
            tertiary = target.info, background = bg, onBackground = text, surface = card, onSurface = text,
            surfaceVariant = cardHi, onSurfaceVariant = textDim, surfaceContainer = card, surfaceContainerHigh = cardHi,
            surfaceContainerHighest = Color(0xFFE9EEF3), surfaceContainerLow = Color(0xFFF7F9FB),
            outline = line, outlineVariant = Color(0xFFE3E8EE), error = target.bad, onError = Color.White,
        )
    }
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
    ) {
        // Sin esto, los textos sin color propio salen negros aunque el tema sea oscuro
        CompositionLocalProvider(LocalContentColor provides text, content = content)
    }
}
