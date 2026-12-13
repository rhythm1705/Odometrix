package app.riviamigo.core.charts

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class SmoothingLevel(val id: String, val label: String, val windowMs: Long?) {
    OFF("off", "Off", null),
    CURVE("curve", "Curve", 0L),
    MIN_15("15m", "15 min", 15L * 60L * 1000L),
    HR_1("1h", "1 hr", 60L * 60L * 1000L),
    HR_6("6h", "6 hr", 6L * 60L * 60L * 1000L),
    HR_24("24h", "24 hr", 24L * 60L * 60L * 1000L),
    DAYS_3("3d", "3 days", 3L * 24L * 60L * 60L * 1000L),
    DAYS_7("7d", "7 days", 7L * 24L * 60L * 60L * 1000L);

    companion object {
        fun fromId(id: String?): SmoothingLevel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MIN_15
    }
}

data class ChartSample(
    val x: Double,
    val y: Double?,
    val label: String? = null,
    val estimated: Boolean = false,
)

/**
 * Exact Riviamigo chart smoothing contract:
 * - Time-weighted average of the piecewise-linear interpolation over [x - halfWindow, x + halfWindow]
 * - Endpoints remain pinned to recorded values
 * - Output stays strictly within recorded extrema and preserves monotonicity & null gaps
 * - Fritsch-Carlson monotone cubic spline joins points without overshoot
 */
object ChartSmoothing {

    fun smoothSeries(
        samples: List<ChartSample>,
        level: SmoothingLevel,
    ): List<ChartSample> {
        val window = level.windowMs ?: return samples
        if (window <= 0L || samples.size <= 2) return samples

        // Split into contiguous non-null segments so null gaps are never bridged
        val output = samples.toMutableList()
        var segStart = 0
        while (segStart < samples.size) {
            while (segStart < samples.size && samples[segStart].y == null) segStart++
            if (segStart >= samples.size) break
            var segEnd = segStart
            while (segEnd < samples.size && samples[segEnd].y != null) segEnd++

            val count = segEnd - segStart
            if (count >= 3) {
                val seg = samples.subList(segStart, segEnd)
                val half = window.toDouble() / 2.0
                val isMonotonicUp = (1 until seg.size).all { seg[it].y!! >= seg[it - 1].y!! }
                var prevY = seg.first().y!!

                // Pin first and last recorded points
                for (i in 1 until count - 1) {
                    val cx = seg[i].x
                    val a = max(seg.first().x, cx - half)
                    val b = min(seg.last().x, cx + half)
                    val smoothed = if (b <= a) {
                        seg[i].y!!
                    } else {
                        integratePiecewiseLinear(seg, a, b) / (b - a)
                    }
                    val clamped = if (isMonotonicUp) {
                        smoothed.coerceIn(prevY, seg.last().y!!)
                    } else {
                        smoothed
                    }
                    prevY = clamped
                    output[segStart + i] = seg[i].copy(y = clamped)
                }
            }
            segStart = segEnd
        }
        return output
    }

    private fun integratePiecewiseLinear(seg: List<ChartSample>, a: Double, b: Double): Double {
        var area = 0.0
        for (i in 0 until seg.size - 1) {
            val x0 = seg[i].x
            val x1 = seg[i + 1].x
            if (x1 <= a) continue
            if (x0 >= b) break
            val y0 = seg[i].y!!
            val y1 = seg[i + 1].y!!
            val lo = max(x0, a)
            val hi = min(x1, b)
            if (hi > lo && x1 > x0) {
                val yLo = y0 + (y1 - y0) * ((lo - x0) / (x1 - x0))
                val yHi = y0 + (y1 - y0) * ((hi - x0) / (x1 - x0))
                area += 0.5 * (yLo + yHi) * (hi - lo)
            }
        }
        return area
    }

    /**
     * Fritsch-Carlson monotone cubic Hermite path: never overshoots local extrema.
     */
    fun buildMonotoneCubicPath(points: List<Offset>): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points.first().x, points.first().y)
        if (points.size == 1) return path
        if (points.size == 2) {
            path.lineTo(points[1].x, points[1].y)
            return path
        }

        val n = points.size
        val dx = FloatArray(n - 1)
        val slope = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            dx[i] = (points[i + 1].x - points[i].x).coerceAtLeast(1e-4f)
            slope[i] = (points[i + 1].y - points[i].y) / dx[i]
        }

        val m = FloatArray(n)
        m[0] = slope[0]
        m[n - 1] = slope[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (slope[i - 1] * slope[i] <= 0f) {
                0f
            } else {
                (slope[i - 1] + slope[i]) / 2f
            }
        }

        for (i in 0 until n - 1) {
            if (abs(slope[i]) < 1e-6f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val alpha = m[i] / slope[i]
                val beta = m[i + 1] / slope[i]
                val hypot = kotlin.math.hypot(alpha.toDouble(), beta.toDouble()).toFloat()
                if (hypot > 3f) {
                    val scale = 3f / hypot
                    m[i] = scale * alpha * slope[i]
                    m[i + 1] = scale * beta * slope[i]
                }
            }
        }

        for (i in 0 until n - 1) {
            val h = dx[i]
            val p0 = points[i]
            val p1 = points[i + 1]
            val c1x = p0.x + h / 3f
            val c1y = p0.y + m[i] * h / 3f
            val c2x = p1.x - h / 3f
            val c2y = p1.y - m[i + 1] * h / 3f
            path.cubicTo(c1x, c1y, c2x, c2y, p1.x, p1.y)
        }
        return path
    }
}
