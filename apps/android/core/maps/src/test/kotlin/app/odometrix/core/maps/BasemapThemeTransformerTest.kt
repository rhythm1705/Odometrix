package app.odometrix.core.maps

import app.odometrix.core.designsystem.BuiltInTokens
import app.odometrix.core.designsystem.WcagContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BasemapThemeTransformerTest {

    @Test
    fun `follow appearance map labels satisfy WCAG AA contrast against map ground in all 4 built-in themes`() {
        val themes = listOf(
            "ClassicDark" to BuiltInTokens.ClassicDark,
            "ClassicLight" to BuiltInTokens.ClassicLight,
            "RadDark" to BuiltInTokens.RadDark,
            "RadLight" to BuiltInTokens.RadLight,
        )
        for ((name, tokens) in themes) {
            val ground = BasemapThemeTransformer.mapGround(tokens)
            val label = BasemapThemeTransformer.labelColor(tokens)
            assertTrue(
                "$name basemap label contrast on ground must pass WCAG AA",
                WcagContrast.passesAA(label, ground),
            )
        }
    }

    @Test
    fun `polyline decoder decodes standard precision-5 polyline accurately`() {
        // Known Google polyline test vector: (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        val decoded = PolylineDecoder.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, decoded.size)
        assertEquals(38.5, decoded[0].latitude, 1e-4)
        assertEquals(-120.2, decoded[0].longitude, 1e-4)
        assertEquals(40.7, decoded[1].latitude, 1e-4)
        assertEquals(-120.95, decoded[1].longitude, 1e-4)
        assertEquals(43.252, decoded[2].latitude, 1e-4)
        assertEquals(-126.453, decoded[2].longitude, 1e-4)
    }

    @Test
    fun `style transformer preserves trip overlay layers while theming OpenFreeMap layers`() {
        val sample = """{"layers":[{"id":"bg","type":"background","paint":{"background-color":"#000000"}},{"id":"trip-route-0","type":"line","paint":{"line-color":"#123456"}}]}"""
        val expectedGround = BasemapThemeTransformer.toCssHex(BasemapThemeTransformer.mapGround(BuiltInTokens.RadDark))
        val out = BasemapThemeTransformer.transformOpenFreeMapStyleJson(sample, BuiltInTokens.RadDark)
        assertTrue("Expected transformed background to contain $expectedGround, got $out", out.contains(expectedGround))
        assertTrue(out.contains("#123456"))
    }
}
