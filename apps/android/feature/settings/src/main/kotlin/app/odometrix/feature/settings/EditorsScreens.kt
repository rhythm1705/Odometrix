package app.odometrix.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.odometrix.core.charts.ChartSample
import app.odometrix.core.charts.ChartSeriesData
import app.odometrix.core.charts.RichTimeSeriesChart
import app.odometrix.core.charts.SeriesMark
import app.odometrix.core.charts.SmoothingLevel
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.OklchColorPickerSheet
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.WcagContrast
import app.odometrix.core.designsystem.parseHexColorOrNull
import app.odometrix.core.model.ChartCurveDefinition
import app.odometrix.core.model.ChartDefinitionV1
import app.odometrix.core.model.ThemeDefinition
import app.odometrix.core.model.ThemeModeTokens
import kotlinx.coroutines.launch

/**
 * Full-Screen Curve-First Chart Editor (`/settings/charts/new`, `/settings/charts/$chartId`):
 * Sticky live chart preview + 4 tabs (`Basics`, `Curves`, `Display`, `Advanced` JSON) with IME-safe scrolling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartEditorScreen(
    chartId: String?,
    onSave: (ChartDefinitionV1) -> Unit,
    onBack: () -> Unit,
) {
    val tokens = OdometrixTheme.tokens
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 4 })
    val scope = rememberCoroutineScope()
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
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(if (chartId == null) "New Chart" else "Chart Editor") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, contentDescription = "Close") } },
                actions = {
                    Button(
                        onClick = { onSave(def) },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            ExpressiveCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Box(Modifier.padding(12.dp)) {
                    RichTimeSeriesChart(
                        series = previewSeries,
                        height = 160.dp,
                        smoothing = SmoothingLevel.fromId(def.display.smoothing),
                        showGrid = def.display.showGrid,
                    )
                }
            }

            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                listOf("Basics", "Curves", "Display", "Advanced").forEachIndexed { idx, label ->
                    Tab(
                        selected = pagerState.currentPage == idx,
                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                        text = { Text(label) },
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                    0 -> item {
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(
                                    value = def.title,
                                    onValueChange = { def = def.copy(title = it) },
                                    label = { Text("Title") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.medium,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = def.slug,
                                    onValueChange = { def = def.copy(slug = it) },
                                    label = { Text("Slug") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.medium,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = def.description.orEmpty(),
                                    onValueChange = { def = def.copy(description = it) },
                                    label = { Text("Description") },
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    1 -> {
                        item {
                            FilledTonalButton(
                                onClick = {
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
                                },
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Curve")
                            }
                        }
                        items(
                            items = def.curves,
                            key = { it.id },
                            contentType = { "chart-curve-editor" },
                        ) { c ->
                            ExpressiveCard {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(tokens.seriesColor(c.color))
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    )
                                                    .clickable { pickingColorForCurveId = c.id },
                                            )
                                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                                        }
                                        IconButton(onClick = { def = def.copy(curves = def.curves.filterNot { it.id == c.id }) }) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = "Remove curve"
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = c.label,
                                        onValueChange = { nextLabel ->
                                            def = def.copy(curves = def.curves.map { if (it.id == c.id) it.copy(label = nextLabel) else it })
                                        },
                                        label = { Text("Label") },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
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
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Show Grid")
                                    Switch(checked = def.display.showGrid, onCheckedChange = { def = def.copy(display = def.display.copy(showGrid = it)) })
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Show Right Y Axis")
                                    Switch(checked = def.display.showRightAxis, onCheckedChange = { def = def.copy(display = def.display.copy(showRightAxis = it)) })
                                }
                            }
                        }
                    }
                    3 -> item {
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("ChartDefinitionV1 JSON", style = MaterialTheme.typography.titleSmall)
                                Text(def.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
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
 * Full-Screen Theme Studio (`/settings/themes/$themeId`) with native M3 Expressive chrome and IME safety.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    themeId: String,
    onPreviewTheme: (ThemeDefinition?) -> Unit,
    onBack: () -> Unit,
) {
    val tokens = OdometrixTheme.tokens
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 5 })
    val scope = rememberCoroutineScope()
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
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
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
                        label = { Text(if (previewing) "Exit Preview" else "Preview") },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                listOf("Overview", "Interface", "Charts", "Brand", "Review").forEachIndexed { idx, l ->
                    Tab(
                        selected = pagerState.currentPage == idx,
                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                        text = { Text(l, maxLines = 1) },
                    )
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                    0 -> item {
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp)) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    label = { Text("Theme Name") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    1 -> item {
                        ExpressiveCard {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                listOf("Accent (Dark)" to darkAccent, "Surface (Dark)" to darkSurface, "Primary Text (Dark)" to darkText).forEachIndexed { idx, (label, hex) ->
                                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = { Text(label) },
                                        supportingContent = { Text(hex) },
                                        trailingContent = {
                                            Box(
                                                Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        parseHexColorOrNull(hex) ?: tokens.accent
                                                    )
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outline,
                                                        CircleShape
                                                    ),
                                            )
                                        },
                                        modifier = Modifier.clickable { pickingTarget = label },
                                    )
                                }
                            }
                        }
                    }
                    2 -> item {
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("16 Ordered Chart Series Slots", style = MaterialTheme.typography.titleMedium)
                                tokens.chartSeries.forEachIndexed { i, col ->
                                    Row(Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("series-${(i + 1).toString().padStart(2, '0')}", style = MaterialTheme.typography.bodyMedium)
                                        Box(Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(col))
                                    }
                                }
                            }
                        }
                    }
                    3 -> item {
                        ExpressiveCard {
                            Text(
                                text = "Brand artwork uses validated inherited Riviamigo vector masters (Classic / RAD).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    4 -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = if (wcagPasses) tokens.statusPositive.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (wcagPasses) "WCAG AA Contrast Passed (${"%.2f".format(contrastRatio)}:1)" else "WCAG AA Contrast Failed (${"%.2f".format(contrastRatio)}:1 < 4.5:1)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (wcagPasses) tokens.statusPositive else MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text("Publishing is blocked until primary text on surface meets 4.5:1 contrast.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Button(
                                onClick = onBack,
                                enabled = wcagPasses,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Text("Publish & Apply Revision")
                            }
                        }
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
