@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.ftl.tgfetch.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Primary = Color(0xFF5E35B1)
val Bg = Color(0xFFF6F5F9)
val CardBg = Color(0xFFFFFFFF)
val Lavender = Color(0xFFEEE8FA)
val Ink = Color(0xFF1C1B21)
val Muted = Color(0xFF47454F)
val TrackBg = Color(0xFFF0EFF7)
val Danger = Color(0xFFB3261E)
val DangerSoft = Color(0xFFFBE4E2)

private val scheme = lightColorScheme(
    primary = Primary,
    onPrimary = Color.White,
    primaryContainer = Lavender,
    onPrimaryContainer = Color(0xFF23104F),
    secondary = Color(0xFF625B71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6DEF8),
    onSecondaryContainer = Color(0xFF3E2386),
    background = Bg,
    onBackground = Ink,
    surface = Bg,
    onSurface = Ink,
    surfaceVariant = TrackBg,
    onSurfaceVariant = Muted,
    surfaceContainerLowest = CardBg,
    surfaceContainerLow = CardBg,
    surfaceContainer = Color(0xFFEFEDF5),
    surfaceContainerHigh = Color(0xFFECEAF2),
    surfaceContainerHighest = Color(0xFFE8E6EF),
    outline = Color(0xFF6F6A83),
    outlineVariant = Color(0xFFCBC7D6),
    error = Danger,
    errorContainer = DangerSoft,
)

@Composable
fun TgTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}
