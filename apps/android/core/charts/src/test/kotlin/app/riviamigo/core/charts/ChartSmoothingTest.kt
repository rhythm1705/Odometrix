package app.riviamigo.core.charts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartSmoothingTest {

    @Test
    fun `smoothing pins endpoints, preserves monotonic odometer, and preserves null gaps`() {
        val step = 60_000.0
        val samples = listOf(
            ChartSample(0.0, 1000.0),
            ChartSample(step, 1002.0),
            ChartSample(step * 2, 1005.0),
            ChartSample(step * 3, null),
            ChartSample(step * 4, 1010.0),
            ChartSample(step * 5, 1014.0),
            ChartSample(step * 6, 1020.0),
        )
        val out = ChartSmoothing.smoothSeries(samples, SmoothingLevel.MIN_15)
        assertEquals(1000.0, out.first().y!!, 1e-6)
        assertEquals(1020.0, out.last().y!!, 1e-6)
        assertNull(out[3].y)
        assertTrue(out[1].y!! >= out[0].y!!)
        assertTrue(out[2].y!! >= out[1].y!!)
        assertTrue(out[5].y!! >= out[4].y!!)
        assertTrue(out[6].y!! >= out[5].y!!)
    }

    @Test
    fun `smoothing off returns exact recorded samples`() {
        val samples = listOf(ChartSample(0.0, 10.0), ChartSample(1000.0, 50.0), ChartSample(2000.0, 20.0))
        val out = ChartSmoothing.smoothSeries(samples, SmoothingLevel.OFF)
        assertEquals(samples, out)
    }
}
