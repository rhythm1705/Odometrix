package app.riviamigo.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class TimeframeBoundsTest {

    private val anchor: Instant = Instant.parse("2026-12-09T18:30:45Z")

    @Test
    fun `fromPreset computes exact rolling window bounds for each preset`() {
        val cases = listOf(
            "24h" to Duration.ofHours(24),
            "7d" to Duration.ofDays(7),
            "30d" to Duration.ofDays(30),
            "90d" to Duration.ofDays(90),
            "1y" to Duration.ofDays(365),
        )
        for ((preset, expectedDuration) in cases) {
            val bounds = TimeframeBounds.fromPreset(preset, now = anchor)
            assertFalse(bounds.lifetime)
            assertEquals(preset, bounds.preset)
            val from = Instant.parse(bounds.resolvedFromIso!!)
            val to = Instant.parse(bounds.resolvedToIso!!)
            assertEquals("Duration mismatch for preset $preset", expectedDuration, Duration.between(from, to))
        }
    }

    @Test
    fun `fromPreset returns unbounded lifetime window`() {
        val bounds = TimeframeBounds.fromPreset("lifetime", now = anchor)
        assertTrue(bounds.lifetime)
        assertEquals("lifetime", bounds.preset)
        assertNull(bounds.resolvedFromIso)
        assertNull(bounds.resolvedToIso)
    }
}
