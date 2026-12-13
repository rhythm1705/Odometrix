package app.riviamigo.core.designsystem

import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    @Test
    fun `all four built-in Riviamigo themes satisfy WCAG AA text contrast on page and surface`() {
        val themes = listOf(
            "ClassicDark" to BuiltInTokens.ClassicDark,
            "ClassicLight" to BuiltInTokens.ClassicLight,
            "RadDark" to BuiltInTokens.RadDark,
            "RadLight" to BuiltInTokens.RadLight,
        )
        for ((name, tokens) in themes) {
            assertTrue(
                "$name primary text on surface must pass WCAG AA",
                WcagContrast.passesAA(tokens.textPrimary, tokens.bgSurface),
            )
            assertTrue(
                "$name primary text on page must pass WCAG AA",
                WcagContrast.passesAA(tokens.textPrimary, tokens.bgPage),
            )
            assertTrue(
                "$name secondary text on surface must pass WCAG AA",
                WcagContrast.passesAA(tokens.textSecondary, tokens.bgSurface),
            )
        }
    }
}
