package app.riviamigo.core.charts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.RiviamigoTheme
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisGuidelineComponent
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Native Material 3 Expressive line chart powered by Vico 3.4.0 (`compose-m3`),
 * featuring smooth built-in entrance and diff animations, Catmull-Rom interpolation,
 * and subtle vertical gradient fills.
 */
@Composable
fun VicoTimeSeriesLineChart(
    series: ImmutableList<ChartSeriesData>,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    smooth: Boolean = true,
    showGrid: Boolean = true,
    yBounds: AxisManualBounds = AxisManualBounds(),
    xLabelFormatter: (Double) -> String = { "%.0f".format(it) },
) {
    val tokens = RiviamigoTheme.tokens
    val validSeries = remember(series) {
        series.mapNotNull { s ->
            val clean = s.samples.filter { it.x.isFinite() && it.y != null && it.y.isFinite() }
            if (clean.size < 2) null else s to clean
        }
    }
    if (validSeries.isEmpty()) return

    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(validSeries) {
        modelProducer.runTransaction {
            lineModel {
                validSeries.forEach { (_, pts) ->
                    val deduped = pts.distinctBy { it.x }.sortedBy { it.x }
                    if (deduped.size >= 2) {
                        series(
                            x = deduped.map { it.x },
                            y = deduped.map { it.y!! },
                        )
                    }
                }
            }
        }
    }

    val vicoTheme = rememberM3VicoTheme(
        lineCartesianLayerColors = validSeries.map { it.first.color },
        columnCartesianLayerColors = validSeries.map { it.first.color },
        lineColor = tokens.chartGrid,
        textColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val rangeProvider = remember(yBounds) {
        if (yBounds.min != null || yBounds.max != null) {
            CartesianLayerRangeProvider.fixed(minY = yBounds.min, maxY = yBounds.max)
        } else {
            CartesianLayerRangeProvider.auto()
        }
    }

    val bottomFormatter = remember(xLabelFormatter) {
        CartesianValueFormatter { _, value, _ -> xLabelFormatter(value) }
    }

    ProvideVicoTheme(vicoTheme) {
        val lines = validSeries.map { (s, _) ->
            val areaBrush = if (s.fill || validSeries.size == 1) {
                LineCartesianLayer.AreaFill.single(
                    fill = Fill(
                        Brush.verticalGradient(
                            colors = listOf(s.color.copy(alpha = 0.24f), Color.Transparent),
                        ),
                    ),
                )
            } else {
                null
            }
            LineCartesianLayer.rememberLine(
                fill = LineCartesianLayer.LineFill.single(Fill(s.color)),
                stroke = LineCartesianLayer.LineStroke.Continuous(thickness = s.strokeWidthDp.dp),
                areaFill = areaBrush,
                interpolator = if (smooth) {
                    LineCartesianLayer.Interpolator.catmullRom(0.5f)
                } else {
                    LineCartesianLayer.Interpolator.Sharp
                },
            )
        }

        val lineLayer = rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(lines),
            rangeProvider = rangeProvider,
        )

        val gridLine = if (showGrid) {
            rememberAxisGuidelineComponent(
                fill = Fill(tokens.chartGrid),
            )
        } else {
            null
        }

        val chart = rememberCartesianChart(
            lineLayer,
            startAxis = VerticalAxis.rememberStart(
                guideline = gridLine,
            ),
            bottomAxis = HorizontalAxis.rememberBottom(
                valueFormatter = bottomFormatter,
                guideline = null,
            ),
        )

        CartesianChartHost(
            chart = chart,
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = modifier
                .fillMaxWidth()
                .height(height),
        )
    }
}

/**
 * Native Material 3 Expressive column/bar chart powered by Vico 3.4.0 (`compose-m3`),
 * with rounded-top bars and smooth animated data updates.
 */
@Composable
fun VicoColumnBarChart(
    values: ImmutableList<Double>,
    labels: ImmutableList<String>,
    barColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
) {
    if (values.isEmpty()) return
    val tokens = RiviamigoTheme.tokens
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(values) {
        modelProducer.runTransaction {
            columnModel {
                series(values)
            }
        }
    }

    val vicoTheme = rememberM3VicoTheme(
        columnCartesianLayerColors = listOf(barColor),
        lineCartesianLayerColors = listOf(barColor),
        lineColor = tokens.chartGrid,
        textColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val bottomFormatter = remember(labels) {
        CartesianValueFormatter { _, value, _ ->
            labels.getOrNull(value.toInt()) ?: value.toInt().toString()
        }
    }

    ProvideVicoTheme(vicoTheme) {
        val columnComponent = rememberLineComponent(
            fill = Fill(barColor.copy(alpha = 0.88f)),
            thickness = 14.dp,
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
        )
        val columnLayer = rememberColumnCartesianLayer(
            columnProvider = ColumnCartesianLayer.ColumnProvider.series(columnComponent),
        )
        val chart = rememberCartesianChart(
            columnLayer,
            startAxis = VerticalAxis.rememberStart(),
            bottomAxis = HorizontalAxis.rememberBottom(
                valueFormatter = bottomFormatter,
                guideline = null,
            ),
        )
        CartesianChartHost(
            chart = chart,
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = modifier
                .fillMaxWidth()
                .height(height),
        )
    }
}

/**
 * Convenience overload accepting standard [List] and converting to [ImmutableList] for stability.
 */
@Composable
fun VicoColumnBarChart(
    values: List<Double>,
    labels: List<String>,
    barColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
) {
    val immutableValues = remember(values) { values.toImmutableList() }
    val immutableLabels = remember(labels) { labels.toImmutableList() }
    VicoColumnBarChart(
        values = immutableValues,
        labels = immutableLabels,
        barColor = barColor,
        modifier = modifier,
        height = height,
    )
}
