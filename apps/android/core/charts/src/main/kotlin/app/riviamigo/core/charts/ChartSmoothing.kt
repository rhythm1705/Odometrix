package app.riviamigo.core.charts

import androidx.compose.runtime.Immutable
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

    /** Fractional x-span window used when chart x-values are indices or minutes instead of epoch ms. */
    val spanFraction: Double
        get() = when (this) {
            OFF, CURVE -> 0.0
            MIN_15 -> 0.04
            HR_1 -> 0.08
            HR_6 -> 0.14
            HR_24 -> 0.20
            DAYS_3 -> 0.28
            DAYS_7 -> 0.36
        }

    companion object {
        fun fromId(id: String?): SmoothingLevel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: MIN_15
    }
}

@Immutable
data class ChartSample(
    val x: Double,
    val y: Double?,
    val label: String? = null,
    val estimated: Boolean = false,
)

/**
 * Process-scoped bounded set of chart keys that have already played their entrance reveal,
 * preventing `LazyColumn` scroll-out/scroll-in from replaying reveal animations or flashing blank.
 */
object RevealedChartCache {
    private const val MAX_ENTRIES = 256
    private val revealed = LinkedHashSet<Int>(MAX_ENTRIES)

    @Synchronized
    fun hasRevealed(keyHash: Int): Boolean = revealed.contains(keyHash)

    @Synchronized
    fun markRevealed(keyHash: Int) {
        if (revealed.size >= MAX_ENTRIES) {
            val iter = revealed.iterator()
            if (iter.hasNext()) {
                iter.next()
                iter.remove()
            }
        }
        revealed.add(keyHash)
    }
}

/**
 * Exact Riviamigo chart smoothing contract:
 * - Time-weighted average of the piecewise-linear interpolation over [x - halfWindow, x + halfWindow]
 * - Adapts automatically between epoch-ms x axes and index/minute x axes so curves are never flattened
 * - Endpoints remain pinned to recorded values
 * - Output stays strictly within recorded extrema and preserves monotonicity & null gaps
 * - Fritsch-Carlson monotone cubic spline joins points without overshoot
 */
object ChartSmoothing {

    /**
     * Finds the nearest sample with a non-null, finite [ChartSample.y] value so scrubbing across
     * sparse telemetry series (e.g., tire pressure, temperatures, charge curves) never reports
     * "No data" when valid readings exist on the chart.
     */
    fun findNearestValidSample(samples: List<ChartSample>, targetX: Double): ChartSample? {
        var best: ChartSample? = null
        var bestDist = Double.POSITIVE_INFINITY
        for (i in samples.indices) {
            val s = samples[i]
            val yv = s.y
            if (!s.x.isFinite() || yv == null || !yv.isFinite()) continue
            val d = abs(s.x - targetX)
            if (d < bestDist) {
                bestDist = d
                best = s
            }
        }
        return best
    }

    fun smoothSeries(
        samples: List<ChartSample>,
        level: SmoothingLevel,
        spanGaps: Boolean = false,
    ): List<ChartSample> {
        val windowMs = level.windowMs ?: return samples
        if (windowMs <= 0L || samples.size <= 2) return samples

        val output = samples.toMutableList()

        fun smoothIndices(indices: List<Int>) {
            val count = indices.size
            if (count < 3) return
            val seg = indices.map { samples[it] }
            val xIncreasing = (1 until seg.size).all { seg[it].x >= seg[it - 1].x }
            val totalSpan = seg.last().x - seg.first().x
            if (!xIncreasing || totalSpan <= 0.0) return
            val isEpochMs = seg.first().x > 1_000_000_000_000.0 && totalSpan > 10_000.0
            val effectiveWindow = if (isEpochMs) {
                windowMs.toDouble()
            } else {
                totalSpan * level.spanFraction
            }
            if (effectiveWindow <= 0.0) return
            val half = effectiveWindow / 2.0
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
                val origIdx = indices[i]
                output[origIdx] = samples[origIdx].copy(y = clamped)
            }
        }

        if (spanGaps) {
            // Smooth across null gaps as one continuous run (matching web filterTimeSeriesValues spanGaps),
            // ending a run only if x goes backwards.
            val run = ArrayList<Int>(samples.size)
            for (i in samples.indices) {
                val s = samples[i]
                if (!s.x.isFinite() || s.y == null || !s.y.isFinite()) continue
                if (run.isNotEmpty() && s.x < samples[run.last()].x) {
                    smoothIndices(run)
                    run.clear()
                }
                run.add(i)
            }
            if (run.size >= 3) smoothIndices(run)
        } else {
            // Split into contiguous non-null segments so explicit gaps are never bridged
            var segStart = 0
            while (segStart < samples.size) {
                while (segStart < samples.size && (!samples[segStart].x.isFinite() || samples[segStart].y == null || !samples[segStart].y!!.isFinite())) segStart++
                if (segStart >= samples.size) break
                var segEnd = segStart
                while (segEnd < samples.size && samples[segEnd].x.isFinite() && samples[segEnd].y != null && samples[segEnd].y!!.isFinite()) segEnd++
                if (segEnd - segStart >= 3) {
                    smoothIndices((segStart until segEnd).toList())
                }
                segStart = segEnd
            }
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

    /**
     * Computes Fritsch-Carlson monotone cubic tangents in data space `(xs, ys)`.
     * Because Fritsch-Carlson tangents are affine-invariant, evaluating this Hermite cubic at any `x`
     * matches [buildMonotoneCubicPath]'s pixel Bezier height to sub-pixel precision.
     */
    internal fun computeMonotoneTangents(xs: DoubleArray, ys: DoubleArray): DoubleArray {
        val n = xs.size
        val m = DoubleArray(n)
        if (n < 2) return m
        val slope = DoubleArray(n - 1)
        for (i in 0 until n - 1) {
            val dx = xs[i + 1] - xs[i]
            slope[i] = if (dx > 1e-9) (ys[i + 1] - ys[i]) / dx else 0.0
        }
        m[0] = slope[0]
        m[n - 1] = slope[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (slope[i - 1] * slope[i] <= 0.0) {
                0.0
            } else {
                (slope[i - 1] + slope[i]) / 2.0
            }
        }
        for (i in 0 until n - 1) {
            if (abs(slope[i]) < 1e-9) {
                m[i] = 0.0
                m[i + 1] = 0.0
            } else {
                val alpha = m[i] / slope[i]
                val beta = m[i + 1] / slope[i]
                val hypot = kotlin.math.hypot(alpha, beta)
                if (hypot > 3.0) {
                    val scale = 3.0 / hypot
                    m[i] = scale * alpha * slope[i]
                    m[i + 1] = scale * beta * slope[i]
                }
            }
        }
        return m
    }
}

/**
 * Result of evaluating a series at a scrubbed cursor X coordinate.
 */
data class EvaluatedSample(
    val x: Double,
    val y: Double,
    val label: String? = null,
    val isInterpolated: Boolean = false,
)

/**
 * Precomputed O(log N) evaluator for continuous touch scrubbing along a series' rendered geometry.
 *
 * - Never extrapolates beyond a series' first/last recorded reading.
 * - For [SeriesMark.LINE], evaluates the exact rendered curve (Fritsch-Carlson monotone cubic or linear)
 *   between bracketing recorded readings so the scrub dot rides directly on the line at the crosshair X.
 * - For [SeriesMark.STEP], carries forward the most recent recorded reading along the horizontal step.
 * - For [SeriesMark.BAR] / [SeriesMark.SCATTER], snaps cleanly to the nearest recorded bar or point.
 */
class SeriesCurveEvaluator(
    private val samples: List<ChartSample>,
    private val mark: SeriesMark,
    connectGaps: Boolean,
    monotoneCubic: Boolean,
) {
    private class Segment(
        val xs: DoubleArray,
        val ys: DoubleArray,
        val labels: Array<String?>,
        val tangents: DoubleArray?,
    )

    private val segments: List<Segment>

    init {
        val built = mutableListOf<Segment>()
        if (mark == SeriesMark.LINE || mark == SeriesMark.STEP) {
            val run = mutableListOf<ChartSample>()
            fun flush() {
                if (run.isEmpty()) return
                val n = run.size
                val xs = DoubleArray(n) { run[it].x }
                val ys = DoubleArray(n) { run[it].y!! }
                val labels = Array(n) { run[it].label }
                val tangents = if (mark == SeriesMark.LINE && monotoneCubic && n >= 3) {
                    ChartSmoothing.computeMonotoneTangents(xs, ys)
                } else null
                built.add(Segment(xs, ys, labels, tangents))
                run.clear()
            }

            for (i in samples.indices) {
                val s = samples[i]
                val valid = s.x.isFinite() && s.y != null && s.y.isFinite()
                if (!valid) {
                    if (!connectGaps) flush()
                    continue
                }
                if (run.isNotEmpty() && s.x < run.last().x) {
                    flush()
                }
                run.add(s)
            }
            flush()
        }
        segments = built
    }

    fun evaluate(targetX: Double, allowSinglePointSnap: Boolean = false): EvaluatedSample? {
        if (!targetX.isFinite()) return null
        if (mark == SeriesMark.BAR || mark == SeriesMark.SCATTER) {
            val nearest = ChartSmoothing.findNearestValidSample(samples, targetX) ?: return null
            return EvaluatedSample(
                x = nearest.x,
                y = nearest.y!!,
                label = nearest.label,
                isInterpolated = false,
            )
        }
        if (segments.isEmpty()) return null

        // Single-point chart fallback (only when the entire chart spans a single X coordinate)
        if (allowSinglePointSnap && segments.size == 1 && segments[0].xs.size == 1) {
            val seg = segments[0]
            return EvaluatedSample(
                x = seg.xs[0],
                y = seg.ys[0],
                label = seg.labels[0],
                isInterpolated = false
            )
        }

        // Find the continuous segment covering targetX (strictly NO extrapolation outside [first, last])
        for (sIdx in segments.indices) {
            val seg = segments[sIdx]
            val xs = seg.xs
            val n = xs.size
            val firstX = xs[0]
            val lastX = xs[n - 1]
            val eps = max(1e-9, abs(lastX - firstX) * 1e-7)
            if (targetX < firstX - eps || targetX > lastX + eps) continue

            if (n == 1) {
                return EvaluatedSample(
                    x = firstX,
                    y = seg.ys[0],
                    label = seg.labels[0],
                    isInterpolated = false
                )
            }

            val clampedX = targetX.coerceIn(firstX, lastX)
            // Binary search for largest index i with xs[i] <= clampedX
            var lo = 0
            var hi = n - 2
            while (lo < hi) {
                val mid = (lo + hi + 1) ushr 1
                if (xs[mid] <= clampedX) lo = mid else hi = mid - 1
            }
            val i = lo
            val x0 = xs[i]
            val x1 = xs[i + 1]
            val y0 = seg.ys[i]
            val y1 = seg.ys[i + 1]
            val dx = x1 - x0

            if (dx <= 1e-9 || abs(clampedX - x0) <= eps) {
                return EvaluatedSample(
                    x = clampedX,
                    y = y0,
                    label = seg.labels[i],
                    isInterpolated = false
                )
            }
            if (abs(clampedX - x1) <= eps) {
                return EvaluatedSample(
                    x = clampedX,
                    y = y1,
                    label = seg.labels[i + 1],
                    isInterpolated = false
                )
            }

            if (mark == SeriesMark.STEP) {
                return EvaluatedSample(
                    x = clampedX,
                    y = y0,
                    label = seg.labels[i],
                    isInterpolated = true
                )
            }

            val t = ((clampedX - x0) / dx).coerceIn(0.0, 1.0)
            val yVal = if (seg.tangents != null) {
                val t2 = t * t
                val t3 = t2 * t
                val h00 = 2.0 * t3 - 3.0 * t2 + 1.0
                val h10 = t3 - 2.0 * t2 + t
                val h01 = -2.0 * t3 + 3.0 * t2
                val h11 = t3 - t2
                val rawY =
                    h00 * y0 + h10 * dx * seg.tangents[i] + h01 * y1 + h11 * dx * seg.tangents[i + 1]
                // Clamp strictly to segment extrema to guarantee zero floating-point overshoot
                rawY.coerceIn(min(y0, y1), max(y0, y1))
            } else {
                y0 + (y1 - y0) * t
            }
            val nearestLabel = if (t < 0.5) seg.labels[i] else seg.labels[i + 1]
            return EvaluatedSample(
                x = clampedX,
                y = yVal,
                label = nearestLabel,
                isInterpolated = true,
            )
        }
        return null
    }
}
