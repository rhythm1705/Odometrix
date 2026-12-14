package app.odometrix.core.designsystem

import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    @Test
    fun `all four built-in themes satisfy WCAG AA text contrast on canvas, card surface, and elevated containers`() {
        val themes = listOf(
            "ClassicDark" to BuiltInTokens.ClassicDark,
            "ClassicLight" to BuiltInTokens.ClassicLight,
            "RadDark" to BuiltInTokens.RadDark,
            "RadLight" to BuiltInTokens.RadLight,
        )
        for ((name, tokens) in themes) {
            val scheme = tokens.toMaterialColorScheme()
            assertTrue(
                "$name primary text on card surface must pass WCAG AA",
                WcagContrast.passesAA(tokens.textPrimary, tokens.bgSurface),
            )
            assertTrue(
                "$name primary text on page canvas must pass WCAG AA",
                WcagContrast.passesAA(tokens.textPrimary, tokens.bgPage),
            )
            assertTrue(
                "$name primary text on elevated container must pass WCAG AA",
                WcagContrast.passesAA(tokens.textPrimary, tokens.bgElevated),
            )
            assertTrue(
                "$name secondary text on card surface must pass WCAG AA",
                WcagContrast.passesAA(tokens.textSecondary, tokens.bgSurface),
            )
            assertTrue(
                "$name secondary text on page canvas must pass WCAG AA",
                WcagContrast.passesAA(tokens.textSecondary, tokens.bgPage),
            )
            assertTrue(
                "$name Material onSurface on background must pass WCAG AA",
                WcagContrast.passesAA(scheme.onSurface, scheme.background),
            )
            assertTrue(
                "$name Material onSurface on surfaceContainerLow must pass WCAG AA",
                WcagContrast.passesAA(scheme.onSurface, scheme.surfaceContainerLow),
            )
            assertTrue(
                "$name Material onSurfaceVariant on surfaceContainerLow must pass WCAG AA",
                WcagContrast.passesAA(scheme.onSurfaceVariant, scheme.surfaceContainerLow),
            )
        }
    }

    @Test
    fun `screen background canvas and card surface are clearly distinct in both light and dark modes`() {
        val themes = listOf(
            "ClassicDark" to BuiltInTokens.ClassicDark,
            "ClassicLight" to BuiltInTokens.ClassicLight,
            "RadDark" to BuiltInTokens.RadDark,
            "RadLight" to BuiltInTokens.RadLight,
        )
        for ((name, tokens) in themes) {
            val scheme = tokens.toMaterialColorScheme()
            assertNotEquals("$name canvas and card surface must differ", tokens.bgPage, tokens.bgSurface)
            assertNotEquals(
                "$name Material background and surfaceContainerLow must differ",
                scheme.background,
                scheme.surfaceContainerLow,
            )
            val canvasLum = WcagContrast.relativeLuminance(tokens.bgPage)
            val cardLum = WcagContrast.relativeLuminance(tokens.bgSurface)
            if (tokens.isDark) {
                assertTrue(
                    "$name dark canvas ($canvasLum) should be lighter than foreground card ($cardLum)",
                    canvasLum > cardLum,
                )
            } else {
                assertTrue(
                    "$name light card ($cardLum) should be lighter than canvas ($canvasLum)",
                    cardLum > canvasLum,
                )
            }
        }
    }

    @Test
    fun `borders and chart grid lines remain visually distinct against card surfaces`() {
        val themes = listOf(
            "ClassicDark" to BuiltInTokens.ClassicDark,
            "ClassicLight" to BuiltInTokens.ClassicLight,
            "RadDark" to BuiltInTokens.RadDark,
            "RadLight" to BuiltInTokens.RadLight,
        )
        for ((name, tokens) in themes) {
            val scheme = tokens.toMaterialColorScheme()
            val compositedGrid = tokens.chartGrid.compositeOver(tokens.bgSurface)
            assertTrue(
                "$name chartGrid alpha must be positive",
                tokens.chartGrid.alpha > 0.08f,
            )
            assertNotEquals(
                "$name composited chart grid must differ from card surface",
                compositedGrid,
                tokens.bgSurface,
            )
            assertTrue(
                "$name outline must have visible contrast against card surface",
                WcagContrast.contrastRatio(scheme.outline, scheme.surfaceContainerLow) >= 1.25,
            )
        }
    }
}
