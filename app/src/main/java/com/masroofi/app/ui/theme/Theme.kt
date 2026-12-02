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
    /** Set by [MasroofiTheme]; semantic colours are brighter on the dark background so they stay readable. */
    @Volatile var dark: Boolean = false
    val Income get() = if (dark) Color(0xFF6FE3A6) else Color(0xFF14704F)
    val Expense get() = if (dark) Color(0xFFFF8A7D) else Color(0xFFB3261E)
    val Warn get() = if (dark) Color(0xFFFFB84D) else Color(0xFFB36B00)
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
    val Muted = Color(0xFF3A4A41)
    val InkStrong = Color(0xFF0A120E)
    val InkSoft = Color(0xFF34443B)
    val NightInk = Color(0xFFF7FBF8)
    val NightInkSoft = Color(0xFFCADBD1)
    val NightBg = Color(0xFF0C1411)
    val NightSurface = Color(0xFF14211B)
    val NightSurface2 = Color(0xFF1B2D25)
}

// High-contrast "ink" text: near-black on ivory (light) and near-white on deep green-black (dark).
private val LightColors = lightColorScheme(
    primary = Palette.Emerald900, onPrimary = Color.White, primaryContainer = Palette.Emerald100, onPrimaryContainer = Color(0xFF062A1F),
    secondary = Color(0xFF8A6A1C), onSecondary = Color.White, secondaryContainer = Palette.GoldSoft, onSecondaryContainer = Color(0xFF2B2108),
    tertiary = Palette.Emerald700, background = Palette.Ivory, onBackground = Palette.InkStrong,
    surface = Color.White, onSurface = Palette.InkStrong, surfaceVariant = Palette.IvoryDark, onSurfaceVariant = Palette.InkSoft,
    outline = Color(0xFF8A9690), outlineVariant = Color(0xFFD5D0C2), error = Color(0xFFB3261E),
    surfaceContainer = Color.White, surfaceContainerLow = Palette.Ivory, surfaceContainerHigh = Palette.IvoryDark
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FE3B8), onPrimary = Color(0xFF042016), primaryContainer = Palette.Emerald800, onPrimaryContainer = Color(0xFFE3F6EC),
    secondary = Color(0xFFE5C26A), onSecondary = Color(0xFF2B2108), secondaryContainer = Color(0xFF4A3A10), onSecondaryContainer = Palette.GoldSoft,
    tertiary = Color(0xFFA8EBC8), background = Palette.NightBg, onBackground = Palette.NightInk,
    surface = Palette.NightSurface, onSurface = Palette.NightInk, surfaceVariant = Palette.NightSurface2, onSurfaceVariant = Palette.NightInkSoft,
    outline = Color(0xFF6F8379), outlineVariant = Color(0xFF2E4238), error = Color(0xFFFF9C8F),
    surfaceContainer = Palette.NightSurface, surfaceContainerLow = Palette.NightBg, surfaceContainerHigh = Palette.NightSurface2
)

/** Dubai (user-supplied) for headings and figures, Tajawal (OFL) for body text. */
val DubaiFamily = FontFamily(Font(R.font.dubai_bold, FontWeight.Bold), Font(R.font.dubai_bold, FontWeight.SemiBold), Font(R.font.dubai_bold, FontWeight.Medium), Font(R.font.dubai_bold, FontWeight.Normal))
val TajawalFamily = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal), Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold), Font(R.font.tajawal_bold, FontWeight.SemiBold)
)

private fun body(size: Int, weight: FontWeight = FontWeight.Medium, lh: Int = size + 9) =
    TextStyle(fontFamily = TajawalFamily, fontWeight = weight, fontSize = size.sp, lineHeight = lh.sp)
private fun head(size: Int, lh: Int = size + 9) = TextStyle(fontFamily = DubaiFamily, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = lh.sp)

/** Body text is Tajawal Medium/Bold (never Light/Regular) so everything reads dark and crisp; headings are Dubai Bold. */
val MasroofiTypography = Typography(
    displayLarge = head(42), displayMedium = head(36), displaySmall = head(32),
    headlineLarge = head(30), headlineMedium = head(26), headlineSmall = head(23),
    titleLarge = head(21), titleMedium = head(18), titleSmall = head(16),
    bodyLarge = body(17, FontWeight.Bold, lh = 26), bodyMedium = body(15, lh = 23), bodySmall = body(13, lh = 19),
    labelLarge = body(15, FontWeight.Bold), labelMedium = body(13, FontWeight.Bold), labelSmall = body(12, FontWeight.Bold)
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
    Palette.dark = dark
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
