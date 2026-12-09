package app.riviamigo.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class DashboardRecord(
    val id: String,
    @SerialName("owner_id") val ownerId: String? = null,
    val slug: String,
    val name: String,
    val description: String? = null,
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("is_locked") val isLocked: Boolean = false,
    val config: DashboardConfig = DashboardConfig(),
)

@Serializable
data class DashboardConfig(
    val schemaVersion: Int = 2,
    val version: Int = 2,
    val controls: DashboardControls = DashboardControls(),
    val widgets: List<DashboardWidgetConfig> = emptyList(),
)

@Serializable
data class DashboardControls(
    val dateRange: Boolean = true,
)

@Serializable
data class WidgetLayout(
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 4,
    val h: Int = 2,
)

@Serializable
data class WidgetVisibilityRule(
    val type: String = "always", // always | vehicle-connection
    val value: String? = null, // plugged | unplugged
)

@Serializable
data class DashboardWidgetConfig(
    val id: String,
    val componentType: String, // custom | sensor | chart | battery | charging | table
    val definitionId: String,
    val title: String? = null,
    val icon: String? = null,
    val layout: WidgetLayout? = null,
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 4,
    val h: Int = 2,
    val fixedSize: Boolean = false,
    val managed: Boolean = false,
    val managedKey: String? = null,
    val visibility: List<WidgetVisibilityRule> = emptyList(),
    val options: JsonObject? = null,
)

@Serializable
data class ChartApiRecord(
    val id: String,
    val ownerId: String? = null,
    val slug: String,
    val name: String,
    val description: String? = null,
    val isDefault: Boolean = false,
    val isLocked: Boolean = false,
    val isEnabled: Boolean = true,
    val config: JsonElement? = null,
    val baselineRevision: Int? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
) {
    fun toChartRecord(origin: String = if (ownerId == null) "system" else "personal", hasSystemBase: Boolean = isDefault): ChartRecord {
        val placementsList = runCatching {
            config?.jsonObject?.get("placements")?.jsonArray?.mapNotNull { el ->
                el.jsonObject["dashboardSlug"]?.jsonPrimitive?.contentOrNull
                    ?: el.jsonPrimitive.contentOrNull
            }
        }.getOrNull().orEmpty()
        return ChartRecord(
            id = id,
            slug = slug,
            name = name,
            description = description,
            enabled = isEnabled,
            isBundled = hasSystemBase || isDefault,
            isLocked = isLocked,
            isCustomized = origin == "override",
            ownerId = ownerId,
            placements = placementsList,
            config = config,
        )
    }
}

@Serializable
data class ChartPermissions(
    val read: Boolean = true,
    val edit: Boolean = false,
    val duplicate: Boolean = true,
    val reset: Boolean = false,
    val restore: Boolean = false,
    val delete: Boolean = false,
    val lock: Boolean = false,
)

@Serializable
data class ChartManagerEntry(
    val effective: ChartApiRecord,
    val systemBase: ChartApiRecord? = null,
    val personalOverride: ChartApiRecord? = null,
    val origin: String = "system",
    val permissions: ChartPermissions = ChartPermissions(),
) {
    fun toChartRecord(): ChartRecord = effective.toChartRecord(
        origin = origin,
        hasSystemBase = systemBase != null || effective.isDefault,
    )
}

@Serializable
data class ChartRecord(
    val id: String,
    val slug: String,
    val name: String,
    val description: String? = null,
    val enabled: Boolean = true,
    @SerialName("is_bundled") val isBundled: Boolean = false,
    @SerialName("is_locked") val isLocked: Boolean = false,
    @SerialName("is_customized") val isCustomized: Boolean = false,
    @SerialName("owner_id") val ownerId: String? = null,
    val placements: List<String> = emptyList(),
    val definition: ChartDefinitionV1? = null,
    val config: JsonElement? = null,
)

@Serializable
data class ChartDefinitionV1(
    val schemaVersion: Int = 1,
    val title: String = "",
    val slug: String = "",
    val description: String? = null,
    val timeframeOverride: String? = null,
    val curves: List<ChartCurveDefinition> = emptyList(),
    val display: ChartDisplayConfig = ChartDisplayConfig(),
)

@Serializable
data class ChartCurveDefinition(
    val id: String,
    val label: String,
    val sourceId: String,
    val valueKey: String,
    val mark: String = "line", // line | step | bar | scatter | histogram
    val axis: String = "y", // y | y2
    val color: String = "series-01",
    val fill: Boolean = false,
    val showInLegend: Boolean = true,
    val inheritVehicle: Boolean = true,
    val inheritTimeframe: Boolean = true,
    val inheritTripTags: Boolean = true,
)

@Serializable
data class ChartDisplayConfig(
    val xLabel: String? = null,
    val yLabel: String? = null,
    val y2Label: String? = null,
    val showRightAxis: Boolean = false,
    val yMin: Double? = null,
    val yMax: Double? = null,
    val y2Min: Double? = null,
    val y2Max: Double? = null,
    val legend: String = "auto", // auto | show | hide
    val smoothing: String = "15m", // off | curve | 15m | 1h | 6h | 24h | 3d | 7d
    val showGrid: Boolean = true,
    val showTooltip: Boolean = true,
    val showReadings: Boolean = true,
)

@Serializable
data class ThemeColorPair(
    val light: String,
    val dark: String,
)

@Serializable
data class ThemeDefinition(
    val schemaVersion: Int = 1,
    val id: String,
    val legacyPalette: String = "classic",
    val name: String,
    val description: String? = null,
    val status: String = "published",
    val activeRevision: Int? = null,
    val tokens: ThemeModeTokens = ThemeModeTokens(),
    val series: Map<String, ThemeColorPair> = emptyMap(),
)

@Serializable
data class ThemeModeTokens(
    val light: Map<String, String> = emptyMap(),
    val dark: Map<String, String> = emptyMap(),
)

@Serializable
data class ThemeSelectionV2(
    val kind: String = "builtin", // builtin | custom
    val id: String = "classic",
    val revision: Int? = null,
)

@Serializable
data class ThemePreferenceV2(
    val schemaVersion: Int = 2,
    val mode: String = "dark", // dark | light | system
    val selection: ThemeSelectionV2 = ThemeSelectionV2(),
)

@Serializable
data class ThemeCatalogResponse(
    val builtins: List<ThemeDefinition> = emptyList(),
    val custom: List<ThemeDefinition> = emptyList(),
)

@Serializable
data class ThemeRevisionRecord(
    val revision: Int,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val override: JsonElement? = null,
)

@Serializable
data class BasemapStyleDescriptor(
    val id: String,
    val label: String = "",
    val kind: String = "style",
    @SerialName("light_url") val lightUrl: String = "",
    @SerialName("dark_url") val darkUrl: String = "",
    @SerialName("perspective_3d") val perspective3d: Boolean = false,
)

@Serializable
data class BasemapAttributionLink(
    val label: String = "",
    val url: String? = null,
)

@Serializable
data class BasemapConfigResponse(
    val enabled: Boolean = true,
    @SerialName("provider_preference") val providerPreference: String = "auto",
    @SerialName("resolved_provider") val resolvedProvider: String = "openfreemap",
    val revision: String? = null,
    val styles: List<BasemapStyleDescriptor> = emptyList(),
    val attributions: List<BasemapAttributionLink> = emptyList(),
)

data class SensorDefinition(
    val id: String,
    val label: String,
    val source: String, // metric | batteryHealth | chargingSummary | efficiencySummary | vehicleStatus
    val field: String,
    val unit: String? = null,
    val icon: String = "gauge",
    val seriesSlot: String = "series-01",
    val sparkline: String = "none", // none | line | area | bar | daily_delta
)

object BundledCatalogs {
    val bundledChartSlugs: List<Pair<String, String>> = listOf(
        "soc-history" to "State of Charge History",
        "charge-level" to "Charge Level vs Limit",
        "battery-degradation" to "Battery Degradation Trend",
        "battery-capacity-mileage" to "Usable Capacity vs Mileage",
        "projected-range-mileage" to "Projected 100% Range vs Mileage",
        "phantom-drain" to "Phantom Drain",
        "charging-sessions-energy" to "Daily Charge Sessions & Energy",
        "charging-weekly-energy" to "Weekly Charging Energy",
        "charging-curve-analysis" to "Charging Curve Analysis",
        "efficiency-trend" to "Driving Efficiency Trend",
        "efficiency-temperature" to "Efficiency vs Temperature",
        "efficiency-mode" to "Efficiency by Drive Mode",
        "efficiency-tags" to "Efficiency by Trip Tag",
        "tire-pressure-trips" to "Tire Pressure Across Trips",
    )

    val sensorDefinitions: List<SensorDefinition> = listOf(
        SensorDefinition("total_miles", "Distance Driven", "efficiencySummary", "total_miles", "mi", "route", "series-03", "area"),
        SensorDefinition("trip_miles", "Trip Distance", "efficiencySummary", "total_miles", "mi", "route", "series-03", "bar"),
        SensorDefinition("total_trips", "Trips", "efficiencySummary", "total_trips", null, "navigation", "series-02", "bar"),
        SensorDefinition("energy_charged", "Energy Charged", "chargingSummary", "total_energy_kwh", "kWh", "zap", "series-01", "bar"),
        SensorDefinition("avg_efficiency", "Avg Efficiency", "efficiencySummary", "avg_efficiency_wh_mi", "Wh/mi", "gauge", "series-04", "line"),
        SensorDefinition("avg_gross_efficiency", "Gross Efficiency", "efficiencySummary", "avg_gross_efficiency_wh_mi", "Wh/mi", "activity", "series-05", "line"),
        SensorDefinition("avg_outside_temp_c", "Avg Outside Temp", "efficiencySummary", "avg_outside_temp_c", "°C", "thermometer", "series-06", "line"),
        SensorDefinition("avg_trip_duration", "Avg Trip Duration", "metric", "avg_trip_duration", "min", "clock", "series-07", "none"),
        SensorDefinition("battery_health_pct", "Battery Health", "batteryHealth", "health_pct", "%", "battery-charging", "series-05", "line"),
        SensorDefinition("estimated_degradation_pct", "Est. Degradation", "batteryHealth", "estimated_degradation_pct", "%", "trending-down", "series-06", "line"),
        SensorDefinition("usable_capacity", "Usable Capacity", "batteryHealth", "usable_capacity_kwh", "kWh", "battery", "series-07", "line"),
        SensorDefinition("max_range", "Max Est. Range", "batteryHealth", "max_range_miles", "mi", "compass", "series-03", "line"),
        SensorDefinition("charge_count", "Charge Sessions", "batteryHealth", "charge_count", null, "plug", "series-02", "bar"),
        SensorDefinition("charging_cycles_health", "Est. Cycles", "batteryHealth", "charging_cycles", null, "refresh-cw", "series-08", "none"),
        SensorDefinition("battery_energy_added", "Lifetime Energy", "batteryHealth", "energy_added_kwh", "kWh", "zap", "series-01", "none"),
        SensorDefinition("battery_charge_efficiency", "Charge Efficiency", "batteryHealth", "charge_efficiency_pct", "%", "percent", "series-09", "none"),
        SensorDefinition("charging_total_cost", "Charging Cost", "chargingSummary", "total_cost_usd", "USD", "dollar-sign", "series-10", "bar"),
        SensorDefinition("charging_home_share", "Home Share", "chargingSummary", "home_share_pct", "%", "home", "series-11", "none"),
        SensorDefinition("charging_dc_share", "DC Fast Share", "chargingSummary", "dc_share_pct", "%", "zap", "series-12", "none"),
        SensorDefinition("charging_efficiency_summary", "Charge Efficiency", "chargingSummary", "charge_efficiency_pct", "%", "percent", "series-04", "none"),
        SensorDefinition("charging_max_limit", "Max Charge Limit", "chargingSummary", "max_charge_limit_pct", "%", "sliders", "series-13", "none"),
        SensorDefinition("charging_max_rate", "Peak Charge Rate", "chargingSummary", "max_charge_rate_kw", "kW", "bolt", "series-14", "none"),
        SensorDefinition("charging_avg_session", "Avg Session", "chargingSummary", "avg_session_kwh", "kWh", "bar-chart", "series-15", "none"),
    )

    fun defaultDashboardForSlug(slug: String): DashboardRecord = when (slug) {
        "dashboard" -> DashboardRecord(
            id = "default-dashboard",
            slug = "dashboard",
            name = "Overview",
            isDefault = true,
            config = DashboardConfig(
                widgets = listOf(
                    DashboardWidgetConfig("overview-vehicle", "custom", "overview.vehicle", "Vehicle Overview", x = 0, y = 0, w = 12, h = 4, fixedSize = true),
                    DashboardWidgetConfig("kpi-miles", "sensor", "total_miles", "Distance Driven", x = 0, y = 4, w = 3, h = 2),
                    DashboardWidgetConfig("kpi-trips", "sensor", "total_trips", "Trips", x = 3, y = 4, w = 3, h = 2),
                    DashboardWidgetConfig("kpi-energy", "sensor", "energy_charged", "Energy Charged", x = 6, y = 4, w = 3, h = 2),
                    DashboardWidgetConfig("kpi-eff", "sensor", "avg_efficiency", "Avg Efficiency", x = 9, y = 4, w = 3, h = 2),
                    DashboardWidgetConfig("overview-chart", "chart", "projected-range-mileage", "Telemetry Chart", x = 0, y = 6, w = 12, h = 5, managed = true, managedKey = "overview:main"),
                ),
            ),
        )
        "battery" -> DashboardRecord(
            id = "default-battery",
            slug = "battery",
            name = "Battery",
            isDefault = true,
            config = DashboardConfig(
                widgets = listOf(
                    DashboardWidgetConfig("b-health", "sensor", "battery_health_pct", "Battery Health", x = 0, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("b-deg", "sensor", "estimated_degradation_pct", "Est. Degradation", x = 3, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("b-cap", "sensor", "usable_capacity", "Usable Capacity", x = 6, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("b-range", "sensor", "max_range", "Max Est. Range", x = 9, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("b-charges", "sensor", "charge_count", "Charge Sessions", x = 0, y = 2, w = 3, h = 2),
                    DashboardWidgetConfig("b-cycles", "sensor", "charging_cycles_health", "Est. Cycles", x = 3, y = 2, w = 3, h = 2),
                    DashboardWidgetConfig("b-added", "sensor", "battery_energy_added", "Lifetime Energy", x = 6, y = 2, w = 3, h = 2),
                    DashboardWidgetConfig("b-eff", "sensor", "battery_charge_efficiency", "Charge Efficiency", x = 9, y = 2, w = 3, h = 2),
                    DashboardWidgetConfig("b-chart", "chart", "battery-capacity-mileage", "Battery Analytics", x = 0, y = 4, w = 12, h = 5, managed = true, managedKey = "battery:main"),
                ),
            ),
        )
        "charging" -> DashboardRecord(
            id = "default-charging",
            slug = "charging",
            name = "Charging",
            isDefault = true,
            config = DashboardConfig(
                widgets = listOf(
                    DashboardWidgetConfig("c-conn", "custom", "charging.connection", "Active Connection", x = 0, y = 0, w = 12, h = 3, visibility = listOf(WidgetVisibilityRule("vehicle-connection", "plugged"))),
                    DashboardWidgetConfig("c-energy", "sensor", "energy_charged", "Energy Charged", x = 0, y = 3, w = 4, h = 2),
                    DashboardWidgetConfig("c-cost", "sensor", "charging_total_cost", "Charging Cost", x = 4, y = 3, w = 4, h = 2),
                    DashboardWidgetConfig("c-home", "sensor", "charging_home_share", "Home Share", x = 8, y = 3, w = 4, h = 2),
                    DashboardWidgetConfig("c-rate", "sensor", "charging_max_rate", "Peak Rate", x = 0, y = 5, w = 4, h = 2, visibility = listOf(WidgetVisibilityRule("vehicle-connection", "unplugged"))),
                    DashboardWidgetConfig("c-avg", "sensor", "charging_avg_session", "Avg Session", x = 4, y = 5, w = 4, h = 2, visibility = listOf(WidgetVisibilityRule("vehicle-connection", "unplugged"))),
                    DashboardWidgetConfig("c-dc", "sensor", "charging_dc_share", "DC Fast Share", x = 8, y = 5, w = 4, h = 2, visibility = listOf(WidgetVisibilityRule("vehicle-connection", "unplugged"))),
                    DashboardWidgetConfig("c-chart", "chart", "charging-sessions-energy", "Charging Analytics", x = 0, y = 7, w = 12, h = 5, managed = true, managedKey = "charging:main"),
                    DashboardWidgetConfig("c-table", "table", "charging.sessions.table", "Charge Sessions", x = 0, y = 12, w = 12, h = 6),
                ),
            ),
        )
        "trips" -> DashboardRecord(
            id = "default-trips",
            slug = "trips",
            name = "Trips",
            isDefault = true,
            config = DashboardConfig(
                widgets = listOf(
                    DashboardWidgetConfig("t-miles", "sensor", "trip_miles", "Distance", x = 0, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("t-count", "sensor", "total_trips", "Trips", x = 3, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("t-eff", "sensor", "avg_efficiency", "Avg Efficiency", x = 6, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("t-dur", "sensor", "avg_trip_duration", "Avg Duration", x = 9, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("t-map", "custom", "trips.map", "Trip Map", x = 0, y = 2, w = 12, h = 5),
                    DashboardWidgetConfig("t-table", "table", "trips.table", "Trips", x = 0, y = 7, w = 12, h = 6),
                ),
            ),
        )
        "efficiency" -> DashboardRecord(
            id = "default-efficiency",
            slug = "efficiency",
            name = "Efficiency",
            isDefault = true,
            config = DashboardConfig(
                widgets = listOf(
                    DashboardWidgetConfig("e-eff", "sensor", "avg_efficiency", "Avg Efficiency", x = 0, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("e-miles", "sensor", "trip_miles", "Distance", x = 3, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("e-gross", "sensor", "avg_gross_efficiency", "Gross Efficiency", x = 6, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("e-temp", "sensor", "avg_outside_temp_c", "Avg Temp", x = 9, y = 0, w = 3, h = 2),
                    DashboardWidgetConfig("e-chart", "chart", "efficiency-trend", "Efficiency Analytics", x = 0, y = 2, w = 12, h = 5, managed = true, managedKey = "efficiency:main"),
                ),
            ),
        )
        else -> DashboardRecord(id = "custom-$slug", slug = slug, name = slug.replaceFirstChar { it.uppercase() })
    }
}
