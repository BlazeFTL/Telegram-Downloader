@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.blazeftl.tgdownloader.ui

import com.blazeftl.tgdownloader.Prefs
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

class Opt(private val key: String) {
    private val s by lazy { mutableIntStateOf(Prefs.int(key, 0)) }
    var v: Int
        get() = s.intValue
        set(x) { s.intValue = x; Prefs.put(key, x) }
}

val themeOpt = Opt("theme")
val navStyle = Opt("nav_style")
val navLabels = Opt("nav_labels")
val navSize = Opt("nav_size")
val navColor = Opt("nav_color")
val navWidth = Opt("nav_width")

class Pal(val name: String, p: Long, s: Long = p, t: Long = p) {
    val p = Color(p); val s = Color(s); val t = Color(t)
}

val Palettes = listOf(
    Pal("Violet", 0xFF6A1BFF),
    Pal("Blue", 0xFF0061FF),
    Pal("Cyan", 0xFF007A99),
    Pal("Teal", 0xFF00897B),
    Pal("Green", 0xFF108A20),
    Pal("Lime", 0xFF567D00),
    Pal("Amber", 0xFFA86500),
    Pal("Orange", 0xFFE65100),
    Pal("Red", 0xFFE3101C),
    Pal("Pink", 0xFFE6007E),
    Pal("Magenta", 0xFFAE00D1),
    Pal("Black", 0xFF1F1F24),
    Pal("Neon", 0xFF6A1BFF, 0xFFE6007E, 0xFF00897B),
    Pal("Sunset", 0xFFE65100, 0xFFE6007E, 0xFF6A1BFF),
    Pal("Ocean", 0xFF0061FF, 0xFF00897B, 0xFFAE00D1),
    Pal("Jungle", 0xFF108A20, 0xFFE65100, 0xFF0061FF),
    Pal("Candy", 0xFFE6007E, 0xFF0061FF, 0xFFA86500),
    Pal("Fire", 0xFFE3101C, 0xFFA86500, 0xFF6A1BFF),
)

val Ink = Color(0xFF1C1B21)
val Muted = Color(0xFF47454F)
val Danger = Color(0xFFB3261E)
val DangerSoft = Color(0xFFFBE4E2)

private fun tint(c: Color, w: Float) = lerp(c, Color.White, w)
private fun shade(c: Color) = lerp(c, Color.Black, 0.5f)

private val scheme by derivedStateOf {
    val x = Palettes.getOrElse(themeOpt.v) { Palettes[0] }
    val card = tint(x.p, 0.87f)
    lightColorScheme(
        primary = x.p, onPrimary = Color.White,
        primaryContainer = tint(x.p, 0.68f), onPrimaryContainer = shade(x.p),
        secondary = x.s, onSecondary = Color.White,
        secondaryContainer = tint(x.s, 0.7f), onSecondaryContainer = shade(x.s),
        tertiary = x.t, onTertiary = Color.White,
        tertiaryContainer = tint(x.t, 0.7f), onTertiaryContainer = shade(x.t),
        background = tint(x.p, 0.945f), onBackground = Ink,
        surface = tint(x.p, 0.945f), onSurface = Ink,
        surfaceVariant = tint(x.p, 0.8f), onSurfaceVariant = Muted,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = tint(x.p, 0.8f), surfaceContainerHighest = tint(x.p, 0.76f),
        outline = lerp(x.p, Color.Gray, 0.7f), outlineVariant = tint(x.p, 0.75f),
        error = Danger, errorContainer = DangerSoft,
    )
}

val Primary get() = scheme.primary
val Bg get() = scheme.background
val CardBg get() = scheme.surfaceContainer
val Lavender get() = scheme.primaryContainer
val TrackBg get() = scheme.surfaceVariant

@Composable
fun TgTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}
