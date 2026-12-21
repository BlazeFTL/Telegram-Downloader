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

class Pal(val name: String, p: Long, s: Long = p, t: Long = p) {
    val p = Color(p); val s = Color(s); val t = Color(t)
}

val Palettes = listOf(
    Pal("Violet", 0xFF5E35B1), Pal("Indigo", 0xFF4C4FCF), Pal("Blue", 0xFF0B61A4), Pal("Teal", 0xFF006A6A),
    Pal("Green", 0xFF2E6C30), Pal("Amber", 0xFF855300), Pal("Orange", 0xFFA23F00), Pal("Red", 0xFFB3261E),
    Pal("Pink", 0xFFA8306A), Pal("Mono", 0xFF46464F),
    Pal("Orion", 0xFF4C4FCF, 0xFF7B2D8E, 0xFF466800), Pal("Ocean", 0xFF00639A, 0xFF006A6A, 0xFFB02F4A),
    Pal("Forest", 0xFF2E6C30, 0xFF6B5E10, 0xFF9A4600), Pal("Sunset", 0xFFA23F00, 0xFFA8306A, 0xFF6B4EA2),
    Pal("Rose", 0xFFA8306A, 0xFF8C4A50, 0xFF006B5B), Pal("Aurora", 0xFF006A6A, 0xFF5E35B1, 0xFF2E6C30),
    Pal("Candy", 0xFF9C27B0, 0xFF0B61A4, 0xFFC2185B), Pal("Ember", 0xFFB3261E, 0xFF855300, 0xFFA23F00),
)

val Ink = Color(0xFF1C1B21)
val Muted = Color(0xFF47454F)
val Danger = Color(0xFFB3261E)
val DangerSoft = Color(0xFFFBE4E2)

private fun tint(c: Color, w: Float) = lerp(c, Color.White, w)
private fun shade(c: Color) = lerp(c, Color.Black, 0.5f)

private val scheme by derivedStateOf {
    val x = Palettes.getOrElse(themeOpt.v) { Palettes[0] }
    val card = tint(x.p, 0.925f)
    lightColorScheme(
        primary = x.p, onPrimary = Color.White,
        primaryContainer = tint(x.p, 0.86f), onPrimaryContainer = shade(x.p),
        secondary = x.s, onSecondary = Color.White,
        secondaryContainer = tint(x.s, 0.82f), onSecondaryContainer = shade(x.s),
        tertiary = x.t, onTertiary = Color.White,
        tertiaryContainer = tint(x.t, 0.84f), onTertiaryContainer = shade(x.t),
        background = tint(x.p, 0.975f), onBackground = Ink,
        surface = tint(x.p, 0.975f), onSurface = Ink,
        surfaceVariant = tint(x.p, 0.9f), onSurfaceVariant = Muted,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = tint(x.p, 0.9f), surfaceContainerHighest = tint(x.p, 0.87f),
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
