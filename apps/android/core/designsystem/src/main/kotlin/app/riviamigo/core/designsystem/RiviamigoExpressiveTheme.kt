package app.riviamigo.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.riviamigo.core.model.ThemeDefinition

val LocalRiviamigoTokens = staticCompositionLocalOf { BuiltInTokens.ClassicDark }

object RiviamigoTheme {
    val tokens: RiviamigoTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRiviamigoTokens.current
}

/**
 * Expressive typography following Riviamigo branding:
 * Display/Headlines (Space Grotesk-inspired geometric sans), Body (Inter), Mono (JetBrains Mono),
 * with tabular numerals (`tnum`) enabled on numeric readouts.
 */
val RiviamigoDisplayFont = FontFamily.SansSerif
val RiviamigoBodyFont = FontFamily.SansSerif
val RiviamigoMonoFont = FontFamily.Monospace

val RiviamigoTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    displayMedium = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.25).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodySmall = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = RiviamigoMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

val RiviamigoExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

fun RiviamigoTokens.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = textOnAccent,
        primaryContainer = accentMuted,
        onPrimaryContainer = accentHover,
        secondary = statusInfo,
        onSecondary = bgPage,
        secondaryContainer = bgElevated,
        onSecondaryContainer = textPrimary,
        tertiary = statusPositive,
        onTertiary = bgPage,
        tertiaryContainer = bgElevated,
        onTertiaryContainer = statusPositive,
        background = bgPage,
        onBackground = textPrimary,
        surface = bgSurface,
        onSurface = textPrimary,
        surfaceVariant = bgElevated,
        onSurfaceVariant = textSecondary,
        surfaceContainerLowest = bgPage,
        surfaceContainerLow = bgSurface,
        surfaceContainer = bgSurface,
        surfaceContainerHigh = bgElevated,
        surfaceContainerHighest = bgElevated,
        outline = borderStrong,
        outlineVariant = borderDefault,
        error = statusDanger,
        onError = bgPage,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = textOnAccent,
        primaryContainer = accentMuted,
        onPrimaryContainer = accentActive,
        secondary = statusInfo,
        onSecondary = bgSurface,
        secondaryContainer = bgElevated,
        onSecondaryContainer = textPrimary,
        tertiary = statusPositive,
        onTertiary = bgSurface,
        tertiaryContainer = bgElevated,
        onTertiaryContainer = statusPositive,
        background = bgPage,
        onBackground = textPrimary,
        surface = bgSurface,
        onSurface = textPrimary,
        surfaceVariant = bgElevated,
        onSurfaceVariant = textSecondary,
        surfaceContainerLowest = bgSurface,
        surfaceContainerLow = bgPage,
        surfaceContainer = bgSurface,
        surfaceContainerHigh = bgElevated,
        surfaceContainerHighest = bgElevated,
        outline = borderStrong,
        outlineVariant = borderDefault,
        error = statusDanger,
        onError = bgSurface,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RiviamigoExpressiveTheme(
    themeMode: String = "dark",
    activeTheme: ThemeDefinition? = null,
    dynamicColorEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode.lowercase()) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val baseTokens = BuiltInTokens.resolve(activeTheme, isDark)
    val context = LocalContext.current
    val useDynamic = dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = if (useDynamic) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        baseTokens.toMaterialColorScheme()
    }

    val effectiveTokens = if (useDynamic) {
        baseTokens.copy(
            bgPage = colorScheme.background,
            bgSurface = colorScheme.surface,
            bgElevated = colorScheme.surfaceContainerHigh,
            textPrimary = colorScheme.onSurface,
            textSecondary = colorScheme.onSurfaceVariant,
            accent = colorScheme.primary,
            textOnAccent = colorScheme.onPrimary,
            accentMuted = colorScheme.primaryContainer,
            borderDefault = colorScheme.outlineVariant,
            borderStrong = colorScheme.outline,
        )
    } else {
        baseTokens
    }

    CompositionLocalProvider(LocalRiviamigoTokens provides effectiveTokens) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = RiviamigoExpressiveShapes,
            typography = RiviamigoTypography,
            content = content,
        )
    }
}
