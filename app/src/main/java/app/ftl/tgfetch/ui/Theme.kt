package app.ftl.tgfetch.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg1 = Color(0xFFD5E6E9)
val Bg2 = Color(0xFFF5F8F6)
val Ink = Color(0xFF14231D)
val Muted = Color(0xFF64766E)
val Green = Color(0xFF1E4D3B)
val GreenDark = Color(0xFF133628)
val Lime = Color(0xFFCBEB6E)
val LimeSoft = Color(0xFFE8F4C4)
val Line = Color(0xFFE2E9E5)
val Danger = Color(0xFFD9503F)
val DangerSoft = Color(0xFFFBE4DF)
val Amber = Color(0xFFF6E7B8)
val Tint = Color(0xFFF0F5F2)

private val scheme = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = LimeSoft,
    onPrimaryContainer = Green,
    secondary = Lime,
    onSecondary = Ink,
    background = Bg2,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Tint,
    onSurfaceVariant = Muted,
    outline = Line,
    error = Danger,
)

@Composable
fun TgTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
