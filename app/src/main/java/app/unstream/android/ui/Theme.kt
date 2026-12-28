package app.unstream.android.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.unstream.android.R
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette

// Premium palettes. Midnight Gold is the house theme: deep charcoal,
// champagne gold, ivory text, a whisper of purple in tertiary. Every
// scheme is derived from five seed colors so cards, nav, player and
// buttons all move together when the user switches palette.
private data class Seeds(
    val primary: Color, val secondary: Color, val tertiary: Color,
    val background: Color, val surface: Color, val onSurface: Color,
)

private fun darkScheme(s: Seeds): ColorScheme = darkColorScheme(
    primary = s.primary,
    onPrimary = lerp(s.background, Color.Black, 0.35f),
    primaryContainer = lerp(s.surface, s.primary, 0.28f),
    onPrimaryContainer = lerp(s.primary, Color.White, 0.45f),
    secondary = s.secondary,
    onSecondary = lerp(s.background, Color.Black, 0.35f),
    secondaryContainer = lerp(s.surface, s.secondary, 0.20f),
    onSecondaryContainer = lerp(s.onSurface, s.secondary, 0.35f),
    tertiary = s.tertiary,
    onTertiary = lerp(s.background, Color.Black, 0.30f),
    tertiaryContainer = lerp(s.surface, s.tertiary, 0.24f),
    onTertiaryContainer = lerp(s.tertiary, Color.White, 0.45f),
    background = s.background,
    onBackground = s.onSurface,
    surface = s.surface,
    onSurface = s.onSurface,
    surfaceVariant = lerp(s.surface, s.onSurface, 0.10f),
    onSurfaceVariant = lerp(s.onSurface, s.background, 0.28f),
    surfaceDim = lerp(s.background, Color.Black, 0.18f),
    surfaceBright = lerp(s.surface, s.onSurface, 0.12f),
    surfaceContainerLowest = lerp(s.background, Color.Black, 0.35f),
    surfaceContainerLow = lerp(s.surface, s.background, 0.35f),
    surfaceContainer = s.surface,
    surfaceContainerHigh = lerp(s.surface, s.onSurface, 0.07f),
    surfaceContainerHighest = lerp(s.surface, s.onSurface, 0.13f),
    outline = lerp(s.surface, s.primary, 0.45f),
    outlineVariant = lerp(s.surface, s.onSurface, 0.18f),
    error = Color(0xFFFF9A8A),
    onError = Color(0xFF3A0E08),
    errorContainer = Color(0xFF4A1D15),
    onErrorContainer = Color(0xFFFFC4B8),
    inverseSurface = s.onSurface,
    inverseOnSurface = s.surface,
    inversePrimary = lerp(s.primary, Color.Black, 0.35f),
    scrim = Color.Black,
    primaryFixed = lerp(s.primary, Color.White, 0.35f),
    primaryFixedDim = s.primary,
    onPrimaryFixed = lerp(s.background, Color.Black, 0.40f),
    onPrimaryFixedVariant = lerp(s.background, Color.Black, 0.20f),
    secondaryFixed = lerp(s.secondary, Color.White, 0.30f),
    secondaryFixedDim = s.secondary,
    onSecondaryFixed = lerp(s.background, Color.Black, 0.40f),
    onSecondaryFixedVariant = lerp(s.background, Color.Black, 0.20f),
    tertiaryFixed = lerp(s.tertiary, Color.White, 0.30f),
    tertiaryFixedDim = s.tertiary,
    onTertiaryFixed = lerp(s.background, Color.Black, 0.40f),
    onTertiaryFixedVariant = lerp(s.background, Color.Black, 0.20f),
)

private fun lightScheme(s: Seeds): ColorScheme = lightColorScheme(
    primary = s.primary,
    onPrimary = Color.White,
    primaryContainer = lerp(s.surface, s.primary, 0.22f),
    onPrimaryContainer = lerp(s.primary, Color.Black, 0.45f),
    secondary = s.secondary,
    onSecondary = Color.White,
    secondaryContainer = lerp(s.surface, s.secondary, 0.14f),
    onSecondaryContainer = lerp(s.onSurface, s.secondary, 0.30f),
    tertiary = s.tertiary,
    onTertiary = Color.White,
    tertiaryContainer = lerp(s.surface, s.tertiary, 0.18f),
    onTertiaryContainer = lerp(s.tertiary, Color.Black, 0.40f),
    background = s.background,
    onBackground = s.onSurface,
    surface = s.surface,
    onSurface = s.onSurface,
    surfaceVariant = lerp(s.surface, s.onSurface, 0.06f),
    onSurfaceVariant = lerp(s.onSurface, s.background, 0.30f),
    surfaceDim = lerp(s.background, s.onSurface, 0.08f),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = lerp(s.surface, s.background, 0.45f),
    surfaceContainer = s.surface,
    surfaceContainerHigh = lerp(s.surface, s.onSurface, 0.05f),
    surfaceContainerHighest = lerp(s.surface, s.onSurface, 0.10f),
    outline = lerp(s.surface, s.primary, 0.40f),
    outlineVariant = lerp(s.surface, s.onSurface, 0.16f),
    error = Color(0xFFD5443A),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDB),
    onErrorContainer = Color(0xFF7A1A14),
    inverseSurface = s.onSurface,
    inverseOnSurface = s.background,
    inversePrimary = lerp(s.primary, Color.White, 0.35f),
    scrim = lerp(s.onSurface, Color.White, 0.35f),
    primaryFixed = lerp(s.primary, Color.White, 0.60f),
    primaryFixedDim = lerp(s.primary, Color.White, 0.35f),
    onPrimaryFixed = lerp(s.primary, Color.Black, 0.65f),
    onPrimaryFixedVariant = lerp(s.primary, Color.Black, 0.45f),
    secondaryFixed = lerp(s.secondary, Color.White, 0.60f),
    secondaryFixedDim = lerp(s.secondary, Color.White, 0.35f),
    onSecondaryFixed = lerp(s.secondary, Color.Black, 0.65f),
    onSecondaryFixedVariant = lerp(s.secondary, Color.Black, 0.45f),
    tertiaryFixed = lerp(s.tertiary, Color.White, 0.60f),
    tertiaryFixedDim = lerp(s.tertiary, Color.White, 0.35f),
    onTertiaryFixed = lerp(s.tertiary, Color.Black, 0.65f),
    onTertiaryFixedVariant = lerp(s.tertiary, Color.Black, 0.45f),
)

private fun paletteSeeds(palette: ThemePalette, dark: Boolean): Seeds = when (palette) {
    ThemePalette.MIDNIGHT_GOLD -> if (dark) Seeds(
        primary = Color(0xFFD4AF6A), secondary = Color(0xFFE8D5A8),
        tertiary = Color(0xFFA78BFA), background = Color(0xFF0B0B10),
        surface = Color(0xFF16161F), onSurface = Color(0xFFF5EFE3),
    ) else Seeds(
        primary = Color(0xFF8A6D2F), secondary = Color(0xFFA8894A),
        tertiary = Color(0xFF6D4AC8), background = Color(0xFFF7F1E5),
        surface = Color(0xFFFFFAF0), onSurface = Color(0xFF211A10),
    )
    ThemePalette.ROYAL_PURPLE -> if (dark) Seeds(
        primary = Color(0xFFB79CFF), secondary = Color(0xFFD6C6FF),
        tertiary = Color(0xFFE8C87A), background = Color(0xFF120B1E),
        surface = Color(0xFF1E1533), onSurface = Color(0xFFF1EAFB),
    ) else Seeds(
        primary = Color(0xFF5B3FA8), secondary = Color(0xFF7A5CC4),
        tertiary = Color(0xFF8A6D2F), background = Color(0xFFF4EFFA),
        surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1E1433),
    )
    ThemePalette.OCEAN_SAPPHIRE -> if (dark) Seeds(
        primary = Color(0xFF6FB7FF), secondary = Color(0xFF9ED8FF),
        tertiary = Color(0xFFD4AF6A), background = Color(0xFF071426),
        surface = Color(0xFF0D2138), onSurface = Color(0xFFEAF3FC),
    ) else Seeds(
        primary = Color(0xFF1F5FD6), secondary = Color(0xFF2F6FE8),
        tertiary = Color(0xFF8A6D2F), background = Color(0xFFF0F5FB),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF111A2C),
    )
    ThemePalette.ROSE_QUARTZ -> if (dark) Seeds(
        primary = Color(0xFFF2A7C3), secondary = Color(0xFFF8CBD8),
        tertiary = Color(0xFFE8C87A), background = Color(0xFF1A0F16),
        surface = Color(0xFF2A1824), onSurface = Color(0xFFF9EEF3),
    ) else Seeds(
        primary = Color(0xFFA84A6B), secondary = Color(0xFFC46A88),
        tertiary = Color(0xFF8A6D2F), background = Color(0xFFFBF2F5),
        surface = Color(0xFFFFFBFC), onSurface = Color(0xFF2A1420),
    )
    ThemePalette.EMERALD -> if (dark) Seeds(
        primary = Color(0xFFB8E356), secondary = Color(0xFFC9E88A),
        tertiary = Color(0xFFB9C4A8), background = Color(0xFF0E120B),
        surface = Color(0xFF161C11), onSurface = Color(0xFFF0F3E8),
    ) else Seeds(
        primary = Color(0xFF3E6B04), secondary = Color(0xFF5E930C),
        tertiary = Color(0xFF626B57), background = Color(0xFFF4F6EC),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF141810),
    )
    // Light Ivory is light by name, in both modes.
    ThemePalette.LIGHT_IVORY -> Seeds(
        primary = Color(0xFF9A7B2D), secondary = Color(0xFF6D4AC8),
        tertiary = Color(0xFFB76E79), background = Color(0xFFF8F3EA),
        surface = Color(0xFFFFFEF8), onSurface = Color(0xFF241C10),
    )
}

/** Swatch colors for the Settings picker, same seeds as the scheme. */
fun paletteSwatches(palette: ThemePalette): List<Color> {
    val s = paletteSeeds(palette, dark = palette != ThemePalette.LIGHT_IVORY)
    return listOf(s.background, s.primary, s.secondary, s.tertiary)
}

// letterSpacing is zero on every style: Persian must never be letter spaced,
// and zero reads fine for Latin at these sizes too.
private val vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_regular, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_extrabold, FontWeight.ExtraBold),
)

private fun appTypography(): Typography {
    val f = vazirmatn
    fun style(size: Int, weight: FontWeight, line: Int) = TextStyle(
        fontFamily = f, fontWeight = weight, fontSize = size.sp,
        lineHeight = line.sp, letterSpacing = 0.sp,
    )
    fun emphasized(size: Int, weight: FontWeight, line: Int) = TextStyle(
        fontFamily = f, fontWeight = weight, fontSize = size.sp,
        lineHeight = line.sp, letterSpacing = 0.sp,
    )
    return Typography(
        displayLarge = style(42, FontWeight.ExtraBold, 52),
        displayMedium = style(38, FontWeight.ExtraBold, 47),
        displaySmall = style(34, FontWeight.ExtraBold, 43),
        headlineLarge = style(31, FontWeight.ExtraBold, 40),
        headlineMedium = style(25, FontWeight.Bold, 34),
        headlineSmall = style(21, FontWeight.Bold, 29),
        titleLarge = style(19, FontWeight.Bold, 27),
        titleMedium = style(16, FontWeight.SemiBold, 24),
        titleSmall = style(15, FontWeight.SemiBold, 22),
        bodyLarge = style(16, FontWeight.Normal, 26),
        bodyMedium = style(14, FontWeight.Normal, 22),
        bodySmall = style(13, FontWeight.Normal, 19),
        labelLarge = style(14, FontWeight.SemiBold, 20),
        labelMedium = style(12, FontWeight.SemiBold, 17),
        labelSmall = style(12, FontWeight.SemiBold, 16),
        // Expressive emphasized styles: same metrics, heavier voice, so
        // layouts never shift when a screen opts into them.
        displayLargeEmphasized = emphasized(42, FontWeight.ExtraBold, 52),
        displayMediumEmphasized = emphasized(38, FontWeight.ExtraBold, 47),
        displaySmallEmphasized = emphasized(34, FontWeight.ExtraBold, 43),
        headlineLargeEmphasized = emphasized(31, FontWeight.ExtraBold, 40),
        headlineMediumEmphasized = emphasized(25, FontWeight.ExtraBold, 34),
        headlineSmallEmphasized = emphasized(21, FontWeight.ExtraBold, 29),
        titleLargeEmphasized = emphasized(19, FontWeight.ExtraBold, 27),
        titleMediumEmphasized = emphasized(16, FontWeight.Bold, 24),
        titleSmallEmphasized = emphasized(15, FontWeight.Bold, 22),
        bodyLargeEmphasized = emphasized(16, FontWeight.Medium, 26),
        bodyMediumEmphasized = emphasized(14, FontWeight.Medium, 22),
        bodySmallEmphasized = emphasized(13, FontWeight.Medium, 19),
        labelLargeEmphasized = emphasized(14, FontWeight.Bold, 20),
        labelMediumEmphasized = emphasized(12, FontWeight.Bold, 17),
        labelSmallEmphasized = emphasized(12, FontWeight.Bold, 16),
    )
}

// Material 3 Expressive shape scale, soft enough for large cards and
// compact enough for chips and buttons.
private val appShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UnstreamTheme(mode: ThemeMode, palette: ThemePalette, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = palette != ThemePalette.LIGHT_IVORY && when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val scheme = remember(dark, palette) {
        val seeds = paletteSeeds(palette, dark)
        if (dark) darkScheme(seeds) else lightScheme(seeds)
    }
    val typography = remember { appTypography() }
    val reducedMotion = rememberReducedMotion()
    // System bar icons follow the resolved theme, not the system theme,
    // so a forced light or dark choice stays readable.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = if (reducedMotion) MotionScheme.standard()
        else MotionScheme.expressive(),
        shapes = appShapes,
        typography = typography,
        content = content,
    )
}
