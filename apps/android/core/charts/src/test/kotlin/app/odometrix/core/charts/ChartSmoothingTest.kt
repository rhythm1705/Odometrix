package app.odometrix.core.charts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartSmoothingTest {

    @Test
    fun `findNearestValidSample skips null and non-finite readings`() {
        val samples = listOf(
            ChartSample(x = 0.0, y = 42.0, label = "8:00 AM"),
            ChartSample(x = 1.0, y = null, label = "8:01 AM"),
            ChartSample(x = 2.0, y = Double.NaN, label = "8:02 AM"),
            ChartSample(x = 3.0, y = Double.POSITIVE_INFINITY, label = "8:03 AM"),
            ChartSample(x = 4.0, y = 44.5, label = "8:04 AM"),
        )

        val nearNull = ChartSmoothing.findNearestValidSample(samples, targetX = 1.2)
        assertNotNull(nearNull)
        assertEquals(0.0, nearNull!!.x, 1e-6)
        assertEquals(42.0, nearNull.y!!, 1e-6)

        val nearInf = ChartSmoothing.findNearestValidSample(samples, targetX = 3.1)
        assertNotNull(nearInf)
        assertEquals(4.0, nearInf!!.x, 1e-6)
        assertEquals(44.5, nearInf.y!!, 1e-6)
    }

    @Test
    fun `findNearestValidSample returns null only when all values are invalid`() {
        val empty = listOf(
            ChartSample(x = 0.0, y = null),
            ChartSample(x = 1.0, y = Double.NaN),
        )
        assertNull(ChartSmoothing.findNearestValidSample(empty, targetX = 0.5))
    }

    @Test
    fun `smoothSeries preserves curve detail on index-based x axis instead of flattening`() {
        // Index-based x axis (0..20) like trip speed/power charts where x is NOT epoch ms
        val samples = (0..20).map { i ->
            val peak = if (i in 8..12) 100.0 else 20.0
            ChartSample(x = i.toDouble(), y = peak)
        }

        val smoothed = ChartSmoothing.smoothSeries(samples, SmoothingLevel.MIN_15)
        assertEquals(samples.size, smoothed.size)
        // Endpoints stay pinned
        assertEquals(20.0, smoothed.first().y!!, 1e-6)
        assertEquals(20.0, smoothed.last().y!!, 1e-6)
        // Center peak remains prominent (would have collapsed toward average if 900,000ms window were applied!)
        assertTrue("Expected center peak > 80, got ${smoothed[10].y}", smoothed[10].y!! > 80.0)
    }

    @Test
    fun `smoothSeries preserves null gaps and handles non-monotonic x safely`() {
        val withGap = listOf(
            ChartSample(0.0, 10.0),
            ChartSample(1.0, 20.0),
            ChartSample(2.0, null),
            ChartSample(3.0, 40.0),
            ChartSample(4.0, 50.0),
        )
        val out = ChartSmoothing.smoothSeries(withGap, SmoothingLevel.MIN_15)
        assertNull(out[2].y)

        val unsorted = listOf(
            ChartSample(10.0, 1.0),
            ChartSample(5.0, 2.0),
            ChartSample(20.0, 3.0),
        )
        val unsortedOut = ChartSmoothing.smoothSeries(unsorted, SmoothingLevel.HR_1)
        assertEquals(unsorted.map { it.y }, unsortedOut.map { it.y })
    }

    @Test
    fun `RevealedChartCache remembers revealed keys`() {
        val key = "test-chart-key-991823".hashCode()
        assertFalse(RevealedChartCache.hasRevealed(key))
        RevealedChartCache.markRevealed(key)
        assertTrue(RevealedChartCache.hasRevealed(key))
    }

    @Test
    fun `smoothSeries with spanGaps smooths across null ticks without removing nulls`() {
        val sparse = listOf(
            ChartSample(0.0, 10.0),
            ChartSample(1.0, null),
            ChartSample(2.0, 90.0),
            ChartSample(3.0, null),
            ChartSample(4.0, 10.0),
        )
        val out = ChartSmoothing.smoothSeries(sparse, SmoothingLevel.HR_6, spanGaps = true)
        assertNull(out[1].y)
        assertNull(out[3].y)
        assertEquals(10.0, out[0].y!!, 1e-6)
        assertEquals(10.0, out[4].y!!, 1e-6)
        assertTrue(
            "Expected bridged middle spike to be smoothed below 90, got ${out[2].y}",
            out[2].y!! < 90.0
        )
        assertTrue("Expected smoothed middle point > 10, got ${out[2].y}", out[2].y!! > 10.0)
    }

    @Test
    fun `SeriesCurveEvaluator bridges null gaps continuously and never extrapolates`() {
        val sparse = listOf(
            ChartSample(0.0, null, label = "0s"),
            ChartSample(10.0, 20.0, label = "10s"),
            ChartSample(20.0, null, label = "20s"),
            ChartSample(30.0, 60.0, label = "30s"),
            ChartSample(40.0, 80.0, label = "40s"),
            ChartSample(50.0, null, label = "50s"),
        )

        val linearEval =
            SeriesCurveEvaluator(sparse, SeriesMark.LINE, connectGaps = true, monotoneCubic = false)
        // Strictly NO extrapolation outside [10.0, 40.0]
        assertNull(linearEval.evaluate(0.0))
        assertNull(linearEval.evaluate(9.5))
        assertNull(linearEval.evaluate(40.5))
        assertNull(linearEval.evaluate(50.0))

        // Midpoint inside null gap at x=20 interpolates smoothly between (10,20) and (30,60) -> 40.0
        val mid = linearEval.evaluate(20.0)
        assertNotNull(mid)
        assertEquals(20.0, mid!!.x, 1e-6)
        assertEquals(40.0, mid.y, 1e-6)
        assertTrue(mid.isInterpolated)

        // Monotone cubic evaluator stays bounded inside [20, 60] at x=20 and pins endpoints
        val cubicEval =
            SeriesCurveEvaluator(sparse, SeriesMark.LINE, connectGaps = true, monotoneCubic = true)
        val cubicMid = cubicEval.evaluate(20.0)
        assertNotNull(cubicMid)
        assertTrue(cubicMid!!.y in 20.0..60.0)
        assertEquals(20.0, cubicEval.evaluate(10.0)!!.y, 1e-6)
        assertEquals(80.0, cubicEval.evaluate(40.0)!!.y, 1e-6)

        // With connectGaps = false, null gap at x=20 returns null
        val gappedEval = SeriesCurveEvaluator(
            sparse,
            SeriesMark.LINE,
            connectGaps = false,
            monotoneCubic = false
        )
        assertNull(gappedEval.evaluate(20.0))
        assertNotNull(gappedEval.evaluate(35.0))
        assertEquals(70.0, gappedEval.evaluate(35.0)!!.y, 1e-6)

        // Step series carries forward previous reading inside valid span
        val stepEval =
            SeriesCurveEvaluator(sparse, SeriesMark.STEP, connectGaps = true, monotoneCubic = false)
        assertEquals(20.0, stepEval.evaluate(25.0)!!.y, 1e-6)
        assertNull(stepEval.evaluate(5.0))
    }
}
