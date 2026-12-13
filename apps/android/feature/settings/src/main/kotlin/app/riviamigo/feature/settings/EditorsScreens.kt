package app.riviamigo.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.riviamigo.core.charts.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*

/**
 * Full-Screen Curve-First Chart Editor (`/settings/charts/new`, `/settings/charts/$chartId`):
 * Sticky live chart preview + 4 tabs (`Basics`, `Curves`, `Display`, `Advanced` JSON).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartEditorScreen(
    chartId: String?,
    onSave: (ChartDefinitionV1) -> Unit,
    onBack: () -> Unit,
) {
    val tokens = RiviamigoTheme.tokens
    var tab by remember { mutableIntStateOf(0) }
    var def by remember {
        mutableStateOf(
            ChartDefinitionV1(
                title = if (chartId == null) "Custom Telemetry Chart" else "Edit Chart",
                slug = chartId ?: "custom-chart",
                curves = listOf(
                    ChartCurveDefinition("c1", "Battery SoC", "battery", "battery_level", "line", "y", "series-01", true),
                ),
            ),
        )
    }
    var pickingColorForCurveId by remember { mutableStateOf<String?>(null) }

    val previewSeries = remember(def, tokens) {
        def.curves.mapIndexed { idx, curve ->
            val color = tokens.seriesColor(curve.color)
            ChartSeriesData(
                id = curve.id,
                label = curve.label,
                color = color,
                mark = when (curve.mark) {
                    "bar" -> SeriesMark.BAR
                    "step" -> SeriesMark.STEP
                    "scatter" -> SeriesMark.SCATTER
                    else -> SeriesMark.LINE
                },
                rightAxis = curve.axis == "y2",
                fill = curve.fill,
                samples = (0..18).map { i -> ChartSample(i.toDouble(), 50.0 + kotlin.math.sin(i * 0.4 + idx) * 28.0) },
            )
        }
    }

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = { Text(if (chartId == null) "New Chart" else "Chart Editor") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, contentDescription = "Close") } },
                actions = { Button(onClick = { onSave(def) }) { Text("Save") } },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Sticky live preview
            Surface(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = MaterialTheme.shapes.large,
                color = tokens.bgSurface,
                border = BorderStroke(1.dp, tokens.borderDefault),
            ) {
                Box(Modifier.padding(12.dp)) {
                    RichTimeSeriesChart(
                        series = previewSeries,
                        height = 170.dp,
                        smoothing = SmoothingLevel.fromId(def.display.smoothing),
                        showGrid = def.display.showGrid,
                    )
                }
            }

            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Basics", "Curves", "Display", "Advanced").forEachIndexed { idx, label ->
                    Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(label) })
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> item {
                        OutlinedTextField(value = def.title, onValueChange = { def = def.copy(title = it) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = def.slug, onValueChange = { def = def.copy(slug = it) }, label = { Text("Slug") }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = def.description.orEmpty(), onValueChange = { def = def.copy(description = it) }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    }
                    1 -> {
                        item {
                            FilledTonalButton(onClick = {
                                val nextIdx = def.curves.size + 1
                                def = def.copy(
                                    curves = def.curves + ChartCurveDefinition(
                                        id = "c$nextIdx",
                                        label = "Series $nextIdx",
                                        sourceId = "metrics",
                                        valueKey = "speed_mph",
                                        color = "series-${nextIdx.toString().padStart(2, '0')}",
                                    ),
                                )
                            }) { Text("+ Add Curve") }
                        }
                        items(def.curves.size) { idx ->
                            val c = def.curves[idx]
                            Surface(shape = MaterialTheme.shapes.medium, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(tokens.seriesColor(c.color))
                                                    .border(1.dp, tokens.borderStrong, CircleShape)
                                                    .clickable { pickingColorForCurveId = c.id },
                                            )
                                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                                        }
                                        IconButton(onClick = { def = def.copy(curves = def.curves.filterNot { it.id == c.id }) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove curve")
                                        }
                                    }
                                    OutlinedTextField(
                                        value = c.label,
                                        onValueChange = { nextLabel ->
                                            def = def.copy(curves = def.curves.map { if (it.id == c.id) it.copy(label = nextLabel) else it })
                                        },
                                        label = { Text("Label") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                        listOf("line", "step", "bar", "scatter").forEachIndexed { mIdx, mk ->
                                            SegmentedButton(
                                                selected = c.mark == mk,
                                                onClick = { def = def.copy(curves = def.curves.map { if (it.id == c.id) it.copy(mark = mk) else it }) },
                                                shape = SegmentedButtonDefaults.itemShape(mIdx, 4),
                                            ) { Text(mk.replaceFirstChar { it.uppercase() }) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Show Grid")
                            Switch(checked = def.display.showGrid, onCheckedChange = { def = def.copy(display = def.display.copy(showGrid = it)) })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Show Right Y Axis")
                            Switch(checked = def.display.showRightAxis, onCheckedChange = { def = def.copy(display = def.display.copy(showRightAxis = it)) })
                        }
                    }
                    3 -> item {
                        Text("ChartDefinitionV1 JSON", style = MaterialTheme.typography.labelLarge)
                        Text(def.toString(), style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                    }
                }
            }
        }
    }

    pickingColorForCurveId?.let { cid ->
        OklchColorPickerSheet(
            title = "Curve Color",
            initialHex = "#FD8304",
            onColorSelected = { hex ->
                def = def.copy(curves = def.curves.map { if (it.id == cid) it.copy(color = hex) else it })
            },
            onDismiss = { pickingColorForCurveId = null },
        )
    }
}

/**
 * Full-Screen Theme Studio (`/settings/themes/$themeId`):
 * Live full-app preview banner, 5 sections (`Overview`, `Interface`, `Charts`, `Brand`, `Review`),
 * automated WCAG 4.5:1 contrast validator blocking publish on failures.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    themeId: String,
    onPreviewTheme: (ThemeDefinition?) -> Unit,
    onBack: () -> Unit,
) {
    val tokens = RiviamigoTheme.tokens
    var tab by remember { mutableIntStateOf(0) }
    var previewing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("Custom Studio Theme") }
    var darkAccent by remember { mutableStateOf("#FD8304") }
    var darkSurface by remember { mutableStateOf("#12121A") }
    var darkText by remember { mutableStateOf("#FAFAFA") }
    var pickingTarget by remember { mutableStateOf<String?>(null) }

    val surfaceColor = parseHexColorOrNull(darkSurface) ?: tokens.bgSurface
    val textColor = parseHexColorOrNull(darkText) ?: tokens.textPrimary
    val contrastRatio = WcagContrast.contrastRatio(textColor, surfaceColor)
    val wcagPasses = contrastRatio >= 4.5

    val draftTheme = remember(themeId, name, darkAccent, darkSurface, darkText) {
        ThemeDefinition(
            id = themeId,
            name = name,
            tokens = ThemeModeTokens(
                dark = mapOf("accent" to darkAccent, "bg-surface" to darkSurface, "text-primary" to darkText),
            ),
        )
    }

    DisposableEffect(Unit) {
        onDispose { onPreviewTheme(null) }
    }

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = { Text("Theme Studio") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, contentDescription = "Close") } },
                actions = {
                    FilterChip(
                        selected = previewing,
                        onClick = {
                            previewing = !previewing
                            onPreviewTheme(if (previewing) draftTheme else null)
                        },
                        label = { Text(if (previewing) "Exit Preview" else "Preview App") },
                    )
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Overview", "Interface", "Charts", "Brand", "Review").forEachIndexed { idx, l ->
                    Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(l) })
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> item {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Theme Name") }, modifier = Modifier.fillMaxWidth())
                    }
                    1 -> item {
                        listOf("Accent (Dark)" to darkAccent, "Surface (Dark)" to darkSurface, "Primary Text (Dark)" to darkText).forEach { (label, hex) ->
                            ListItem(
                                headlineContent = { Text(label) },
                                supportingContent = { Text(hex) },
                                trailingContent = {
                                    Box(
                                        Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColorOrNull(hex) ?: tokens.accent)
                                            .border(1.dp, tokens.borderStrong, CircleShape),
                                    )
                                },
                                modifier = Modifier.clickable { pickingTarget = label },
                            )
                        }
                    }
                    2 -> item {
                        Text("16 Ordered Chart Series Slots", style = MaterialTheme.typography.titleMedium)
                        tokens.chartSeries.forEachIndexed { i, col ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("series-${(i + 1).toString().padStart(2, '0')}")
                                Box(Modifier.size(24.dp).clip(CircleShape).background(col))
                            }
                        }
                    }
                    3 -> item {
                        Text("Brand artwork uses validated inherited Riviamigo vector masters (Classic / RAD).", style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                    }
                    4 -> item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = if (wcagPasses) tokens.statusPositive.copy(alpha = 0.14f) else tokens.statusDanger.copy(alpha = 0.14f),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (wcagPasses) "WCAG AA Contrast Passed (${"%.2f".format(contrastRatio)}:1)" else "WCAG AA Contrast Failed (${"%.2f".format(contrastRatio)}:1 < 4.5:1)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (wcagPasses) tokens.statusPositive else tokens.statusDanger,
                                )
                                Text("Publishing is blocked until primary text on surface meets 4.5:1 contrast.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onBack, enabled = wcagPasses, modifier = Modifier.fillMaxWidth()) {
                            Text("Publish & Apply Revision")
                        }
                    }
                }
            }
        }
    }

    pickingTarget?.let { label ->
        OklchColorPickerSheet(
            title = label,
            initialHex = when (label) {
                "Accent (Dark)" -> darkAccent
                "Surface (Dark)" -> darkSurface
                else -> darkText
            },
            onColorSelected = { hex ->
                when (label) {
                    "Accent (Dark)" -> darkAccent = hex
                    "Surface (Dark)" -> darkSurface = hex
                    else -> darkText = hex
                }
            },
            onDismiss = { pickingTarget = null },
        )
    }
}
