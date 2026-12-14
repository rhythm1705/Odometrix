package app.odometrix.core.designsystem

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.odometrix.core.model.ThemeDefinition
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.rememberDynamicColorScheme

val LocalRiviamigoTokens = staticCompositionLocalOf { BuiltInTokens.ClassicDark }

object OdometrixTheme {
    val tokens: RiviamigoTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalRiviamigoTokens.current
}

/**
 * Bundled OFL variable fonts:
 * - Space Grotesk for expressive display, headlines, and section titles
 * - Inter for crisp body copy and UI labels
 * - JetBrains Mono for tabular numeric telemetry and diagnostic codes
 */
@OptIn(ExperimentalTextApi::class)
val RiviamigoDisplayFont: FontFamily = FontFamily(
    Font(
        resId = R.font.space_grotesk_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.space_grotesk_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.space_grotesk_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.space_grotesk_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

@OptIn(ExperimentalTextApi::class)
val RiviamigoBodyFont: FontFamily = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

@OptIn(ExperimentalTextApi::class)
val RiviamigoMonoFont: FontFamily = FontFamily(
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.jetbrains_mono_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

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
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = RiviamigoDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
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
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = RiviamigoBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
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
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Pure non-composable fallback mapper (used in unit tests or non-Compose contexts).
 * Preserves the swapped surface hierarchy where `background` / `surface` renders the canvas
 * (`bgPage`) and `surfaceContainerLow` renders foreground cards (`bgSurface`) so cards stand
 * out clearly in both light and dark modes.
 */
fun RiviamigoTokens.toMaterialColorScheme(): ColorScheme {
    val opaquePrimaryContainer = accent.copy(alpha = if (isDark) 0.22f else 0.16f).compositeOver(bgSurface)
    val opaqueSecondaryContainer = accent.copy(alpha = if (isDark) 0.20f else 0.15f).compositeOver(bgSurface)
    val opaqueTertiaryContainer = statusPositive.copy(alpha = if (isDark) 0.20f else 0.14f).compositeOver(bgSurface)
    val opaqueErrorContainer = statusDanger.copy(alpha = if (isDark) 0.22f else 0.14f).compositeOver(bgSurface)

    return if (isDark) {
        val containerLowest = bgSurface
        val containerLow = bgSurface
        val containerDefault = bgElevated
        val containerHigh = bgElevated
        val containerHighest = lerp(bgPage, textPrimary, 0.08f)

        darkColorScheme(
            primary = accent,
            onPrimary = textOnAccent,
            primaryContainer = opaquePrimaryContainer,
            onPrimaryContainer = accentHover,
            secondary = statusInfo,
            onSecondary = bgSurface,
            secondaryContainer = opaqueSecondaryContainer,
            onSecondaryContainer = accentHover,
            tertiary = statusPositive,
            onTertiary = bgSurface,
            tertiaryContainer = opaqueTertiaryContainer,
            onTertiaryContainer = statusPositive,
            background = bgPage,
            onBackground = textPrimary,
            surface = bgPage,
            onSurface = textPrimary,
            surfaceVariant = containerHigh,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = containerLow,
            surfaceContainer = containerDefault,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            outline = borderStrong.compositeOver(bgSurface),
            outlineVariant = borderDefault.compositeOver(bgSurface),
            error = statusDanger,
            onError = bgSurface,
            errorContainer = opaqueErrorContainer,
            onErrorContainer = statusDanger,
        )
    } else {
        val containerLowest = bgSurface
        val containerLow = bgSurface
        val containerDefault = bgElevated
        val containerHigh = bgElevated
        val containerHighest = lerp(bgPage, textPrimary, 0.06f)

        lightColorScheme(
            primary = accent,
            onPrimary = textOnAccent,
            primaryContainer = opaquePrimaryContainer,
            onPrimaryContainer = accentActive,
            secondary = statusInfo,
            onSecondary = bgSurface,
            secondaryContainer = opaqueSecondaryContainer,
            onSecondaryContainer = accentActive,
            tertiary = statusPositive,
            onTertiary = bgSurface,
            tertiaryContainer = opaqueTertiaryContainer,
            onTertiaryContainer = statusPositive,
            background = bgPage,
            onBackground = textPrimary,
            surface = bgPage,
            onSurface = textPrimary,
            surfaceVariant = containerHigh,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = containerLow,
            surfaceContainer = containerDefault,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            outline = borderStrong.compositeOver(bgSurface),
            outlineVariant = borderDefault.compositeOver(bgSurface),
            error = statusDanger,
            onError = bgSurface,
            errorContainer = opaqueErrorContainer,
            onErrorContainer = statusDanger,
        )
    }
}

/**
 * Generates a unified, cohesive HCT tonal [ColorScheme] via MaterialKolor 6.1.0 for Classic,
 * RAD, and Theme Studio custom themes — or native Android 12+ Dynamic Color when enabled.
 * Secondary and container roles are derived harmoniously from the single brand seed while
 * maintaining distinct canvas (`bgPage`) vs foreground card (`bgSurface`) separation.
 */
@Composable
fun rememberRiviamigoColorScheme(
    tokens: RiviamigoTokens,
    dynamicColorEnabled: Boolean,
): ColorScheme {
    val context = LocalContext.current
    val useDynamic = dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    if (useDynamic) {
        val dynamic = if (tokens.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        return if (tokens.isDark) {
            dynamic.copy(
                background = dynamic.surfaceContainerHigh,
                surface = dynamic.surfaceContainerHigh,
                surfaceContainerLowest = dynamic.background,
                surfaceContainerLow = dynamic.background,
                surfaceContainer = dynamic.surfaceContainerLow,
                surfaceContainerHigh = dynamic.surfaceContainer,
            )
        } else {
            dynamic.copy(
                background = dynamic.surfaceContainer,
                surface = dynamic.surfaceContainer,
                surfaceContainerLowest = dynamic.surfaceContainerLowest,
                surfaceContainerLow = dynamic.surfaceContainerLowest,
                surfaceContainer = dynamic.surfaceContainerLow,
                surfaceContainerHigh = dynamic.surfaceContainerLow,
            )
        }
    }

    val paletteStyle = if (tokens.isRad) PaletteStyle.Vibrant else PaletteStyle.TonalSpot
    val containerLowest = tokens.bgSurface
    val containerLow = tokens.bgSurface
    val containerDefault = tokens.bgElevated
    val containerHigh = tokens.bgElevated
    val containerHighest = if (tokens.isDark) {
        lerp(tokens.bgPage, tokens.textPrimary, 0.08f)
    } else {
        lerp(tokens.bgPage, tokens.textPrimary, 0.06f)
    }

    return rememberDynamicColorScheme(
        seedColor = tokens.accent,
        isDark = tokens.isDark,
        primary = tokens.accent,
        neutral = tokens.bgSurface,
        neutralVariant = tokens.bgElevated,
        error = tokens.statusDanger,
        style = paletteStyle,
        modifyColorScheme = { hct ->
            hct.copy(
                primary = tokens.accent,
                onPrimary = tokens.textOnAccent,
                background = tokens.bgPage,
                onBackground = tokens.textPrimary,
                surface = tokens.bgPage,
                onSurface = tokens.textPrimary,
                surfaceVariant = containerHigh,
                onSurfaceVariant = tokens.textSecondary,
                surfaceContainerLowest = containerLowest,
                surfaceContainerLow = containerLow,
                surfaceContainer = containerDefault,
                surfaceContainerHigh = containerHigh,
                surfaceContainerHighest = containerHighest,
                outline = tokens.borderStrong.compositeOver(tokens.bgSurface),
                outlineVariant = tokens.borderDefault.compositeOver(tokens.bgSurface),
            )
        },
    )
}

@Composable
private fun Color.animateThemeColor(label: String): Color {
    val animated by animateColorAsState(
        targetValue = this,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = label,
    )
    return animated
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme = target.copy(
    primary = target.primary.animateThemeColor("primary"),
    onPrimary = target.onPrimary.animateThemeColor("onPrimary"),
    primaryContainer = target.primaryContainer.animateThemeColor("primaryContainer"),
    onPrimaryContainer = target.onPrimaryContainer.animateThemeColor("onPrimaryContainer"),
    secondary = target.secondary.animateThemeColor("secondary"),
    secondaryContainer = target.secondaryContainer.animateThemeColor("secondaryContainer"),
    onSecondaryContainer = target.onSecondaryContainer.animateThemeColor("onSecondaryContainer"),
    tertiary = target.tertiary.animateThemeColor("tertiary"),
    tertiaryContainer = target.tertiaryContainer.animateThemeColor("tertiaryContainer"),
    background = target.background.animateThemeColor("background"),
    onBackground = target.onBackground.animateThemeColor("onBackground"),
    surface = target.surface.animateThemeColor("surface"),
    onSurface = target.onSurface.animateThemeColor("onSurface"),
    surfaceVariant = target.surfaceVariant.animateThemeColor("surfaceVariant"),
    onSurfaceVariant = target.onSurfaceVariant.animateThemeColor("onSurfaceVariant"),
    surfaceContainerLowest = target.surfaceContainerLowest.animateThemeColor("surfaceContainerLowest"),
    surfaceContainerLow = target.surfaceContainerLow.animateThemeColor("surfaceContainerLow"),
    surfaceContainer = target.surfaceContainer.animateThemeColor("surfaceContainer"),
    surfaceContainerHigh = target.surfaceContainerHigh.animateThemeColor("surfaceContainerHigh"),
    surfaceContainerHighest = target.surfaceContainerHighest.animateThemeColor("surfaceContainerHighest"),
    outline = target.outline.animateThemeColor("outline"),
    outlineVariant = target.outlineVariant.animateThemeColor("outlineVariant"),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OdometrixExpressiveTheme(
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
    val useDynamic = dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val targetColorScheme = rememberRiviamigoColorScheme(
        tokens = baseTokens,
        dynamicColorEnabled = dynamicColorEnabled,
    )
    val colorScheme = animateColorScheme(targetColorScheme)

    val effectiveTokens = if (useDynamic) {
        baseTokens.copy(
            bgPage = colorScheme.background,
            bgSurface = colorScheme.surfaceContainerLow,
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
