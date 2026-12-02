package com.masroofi.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.masroofi.app.R

// ---- palette: deep emerald + ivory + restrained gold
object Palette {
    val Emerald900 = Color(0xFF0B3D2E)
    val Emerald800 = Color(0xFF0F5A43)
    val Emerald700 = Color(0xFF14704F)
    val Emerald100 = Color(0xFFD7EBE1)
    val Emerald50 = Color(0xFFEAF4EE)
    val Gold = Color(0xFFC9A24B)
    val GoldSoft = Color(0xFFF1E3BC)
    val Ivory = Color(0xFFFBF8F1)
    val IvoryDark = Color(0xFFF2EDE0)
    val Ink = Color(0xFF16231D)
    val Muted = Color(0xFF6B7A72)
    val Income = Color(0xFF14704F)
    val Expense = Color(0xFFC0392B)
    val Warn = Color(0xFFD98E04)
    val NightBg = Color(0xFF0C1411)
    val NightSurface = Color(0xFF14211B)
    val NightSurface2 = Color(0xFF1B2D25)
}

private val LightColors = lightColorScheme(
    primary = Palette.Emerald900, onPrimary = Color.White, primaryContainer = Palette.Emerald100, onPrimaryContainer = Palette.Emerald900,
    secondary = Palette.Gold, onSecondary = Color(0xFF2B2108), secondaryContainer = Palette.GoldSoft, onSecondaryContainer = Color(0xFF3D2F08),
    tertiary = Palette.Emerald700, background = Palette.Ivory, onBackground = Palette.Ink,
    surface = Color.White, onSurface = Palette.Ink, surfaceVariant = Palette.IvoryDark, onSurfaceVariant = Palette.Muted,
    outline = Color(0xFFD6D0C0), outlineVariant = Color(0xFFE6E1D2), error = Palette.Expense,
    surfaceContainer = Color.White, surfaceContainerLow = Palette.Ivory, surfaceContainerHigh = Palette.IvoryDark
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD1A8), onPrimary = Color(0xFF05281C), primaryContainer = Palette.Emerald800, onPrimaryContainer = Palette.Emerald100,
    secondary = Palette.Gold, onSecondary = Color(0xFF2B2108), secondaryContainer = Color(0xFF4A3A10), onSecondaryContainer = Palette.GoldSoft,
    tertiary = Color(0xFF9BE0BE), background = Palette.NightBg, onBackground = Color(0xFFE6EFE9),
    surface = Palette.NightSurface, onSurface = Color(0xFFE6EFE9), surfaceVariant = Palette.NightSurface2, onSurfaceVariant = Color(0xFF9DB0A6),
    outline = Color(0xFF34473E), outlineVariant = Color(0xFF263830), error = Color(0xFFFF8A7A),
    surfaceContainer = Palette.NightSurface, surfaceContainerLow = Palette.NightBg, surfaceContainerHigh = Palette.NightSurface2
)

/** Dubai (user-supplied) for headings and figures, Tajawal (OFL) for body text. */
val DubaiFamily = FontFamily(Font(R.font.dubai_bold, FontWeight.Bold), Font(R.font.dubai_bold, FontWeight.SemiBold), Font(R.font.dubai_bold, FontWeight.Medium), Font(R.font.dubai_bold, FontWeight.Normal))
val TajawalFamily = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal), Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold), Font(R.font.tajawal_bold, FontWeight.SemiBold)
)

private fun body(size: Int, weight: FontWeight = FontWeight.Normal, lh: Int = size + 8) =
    TextStyle(fontFamily = TajawalFamily, fontWeight = weight, fontSize = size.sp, lineHeight = lh.sp)
private fun head(size: Int, lh: Int = size + 8) = TextStyle(fontFamily = DubaiFamily, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = lh.sp)

val MasroofiTypography = Typography(
    displayLarge = head(40), displayMedium = head(34), displaySmall = head(30),
    headlineLarge = head(28), headlineMedium = head(24), headlineSmall = head(21),
    titleLarge = head(19), titleMedium = head(16), titleSmall = head(14),
    bodyLarge = body(16, lh = 24), bodyMedium = body(14, lh = 21), bodySmall = body(12, lh = 18),
    labelLarge = body(14, FontWeight.Medium), labelMedium = body(12, FontWeight.Medium), labelSmall = body(11, FontWeight.Medium)
)

val MasroofiShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

@Composable
fun MasroofiTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val colors = if (dark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val w = (view.context as Activity).window
            WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = !dark
            WindowCompat.getInsetsController(w, view).isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalIsDark provides dark) {
        MaterialTheme(colorScheme = colors, typography = MasroofiTypography, shapes = MasroofiShapes, content = content)
    }
}

val LocalIsDark = staticCompositionLocalOf { false }
