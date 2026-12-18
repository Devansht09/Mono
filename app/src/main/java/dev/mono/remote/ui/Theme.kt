package dev.mono.remote.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) { Dark("Dark"), Oled("OLED Black") }

@Immutable
data class MonoPalette(
    val mode: ThemeMode,
    val bg: Color,
    val surface: Color,
    val elevated: Color,
    val separator: Color,
    val secondary: Color,
    val tertiary: Color,
    val glassTint: Color,
    val glassFallback: Color,
    /** Extra shade for dense glass (menus, panels): text stays readable over bright artwork. */
    val glassThick: Color,
    val glassHighlight: Color,
    /** How strongly album colours show through on the now-playing screen. */
    val artGlow: Float,
)

val Accent = Color(0xFFFA2D55)

fun paletteFor(mode: ThemeMode): MonoPalette = when (mode) {
    ThemeMode.Dark -> MonoPalette(
        mode = mode,
        bg = Color(0xFF0C0C0E),
        surface = Color(0xFF1C1C1E),
        elevated = Color(0xFF2C2C2E),
        separator = Color(0x2EFFFFFF),
        secondary = Color(0xFF8E8E93),
        tertiary = Color(0xFF48484A),
        glassTint = Color(0x4D1E1E22),
        glassFallback = Color(0xF2242428),
        glassThick = Color(0x52000000),
        glassHighlight = Color(0x24FFFFFF),
        artGlow = 1f,
    )
    ThemeMode.Oled -> MonoPalette(
        mode = mode,
        bg = Color.Black,
        surface = Color.Black,
        elevated = Color(0xFF121214),
        separator = Color(0x26FFFFFF),
        secondary = Color(0xFF8E8E93),
        tertiary = Color(0xFF3A3A3C),
        glassTint = Color(0x8C000000),
        glassFallback = Color(0xF7000000),
        glassThick = Color(0x40000000),
        glassHighlight = Color(0x1FFFFFFF),
        artGlow = 0.45f,
    )
}

val LocalPalette = staticCompositionLocalOf { paletteFor(ThemeMode.Dark) }

/** Type scale modelled on a large-title music app. */
object Type {
    val LargeTitle = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, lineHeight = 41.sp)
    val Title2 = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, lineHeight = 28.sp)
    val Title3 = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, lineHeight = 25.sp)
    val Headline = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, lineHeight = 22.sp)
    val Body = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.2).sp, lineHeight = 22.sp)
    val Subhead = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.1).sp, lineHeight = 20.sp)
    val Footnote = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
    val Caption = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 13.sp)
}

/**
 * Motion: critically-damped or lightly-bouncy springs everywhere, never linear tweens for movement.
 * Springs keep velocity when interrupted, which is what makes motion feel continuous.
 */
object Motion {
    /** Default for movement: settles in ~350ms, no overshoot. */
    fun <T> smooth(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 420f)
    /** Slight overshoot for playful elements (tab bubble, play button, artwork). */
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.72f, stiffness = 380f)
    /** Quick response for press feedback. */
    fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.65f, stiffness = 1200f)
    /** Large surfaces (sheets, player expand). */
    fun <T> sheet(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 320f)
}

@Composable
fun MonoTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val p = paletteFor(mode)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = p.bg,
            surface = p.bg,
            surfaceContainerLow = p.surface,
            onBackground = Color.White,
            onSurface = Color.White,
        ),
    ) {
        CompositionLocalProvider(
            LocalPalette provides p,
            LocalContentColor provides Color.White,
            content = content,
        )
    }
}
