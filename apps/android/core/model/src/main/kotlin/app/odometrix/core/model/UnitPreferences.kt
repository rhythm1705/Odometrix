package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

@Serializable
data class UnitPreferences(
    val mode: String = "imperial",
    @SerialName("distance_unit") val distanceUnit: String = "miles",
    @SerialName("speed_unit") val speedUnit: String = "mph",
    @SerialName("temperature_unit") val temperatureUnit: String = "fahrenheit",
    @SerialName("pressure_unit") val pressureUnit: String = "psi",
    @SerialName("altitude_unit") val altitudeUnit: String = "feet",
    @SerialName("place_radius_unit") val placeRadiusUnit: String = "feet",
    @SerialName("efficiency_display") val efficiencyDisplay: String = "distance_per_energy",
) {
    companion object {
        val Imperial = UnitPreferences(
            mode = "imperial",
            distanceUnit = "miles",
            speedUnit = "mph",
            temperatureUnit = "fahrenheit",
            pressureUnit = "psi",
            altitudeUnit = "feet",
            placeRadiusUnit = "feet",
            efficiencyDisplay = "distance_per_energy",
        )

        val Metric = UnitPreferences(
            mode = "metric",
            distanceUnit = "kilometers",
            speedUnit = "kmh",
            temperatureUnit = "celsius",
            pressureUnit = "kpa",
            altitudeUnit = "meters",
            placeRadiusUnit = "meters",
            efficiencyDisplay = "energy_per_distance",
        )
    }
}

enum class UnitQuantity {
    DISTANCE,
    SPEED,
    EFFICIENCY,
    TEMPERATURE,
    PRESSURE,
    ALTITUDE,
}

data class DisplayUnit(
    val unit: String?,
    val quantity: UnitQuantity?,
    val convert: (Double) -> Double,
)

data class SpeedParts(
    val value: String,
    val unit: String,
)

object UnitConverter {
    const val MILES_TO_KM = 1.609344
    const val MPH_TO_KMH = 1.609344
    const val PSI_TO_KPA = 6.894757293168361
    const val METERS_TO_FEET = 3.280839895013123
    const val KG_TO_LBS = 2.2046226218487757

    private sealed class Canonical(val quantity: UnitQuantity, val metric: Boolean) {
        class Distance(metric: Boolean) : Canonical(UnitQuantity.DISTANCE, metric)
        class Speed(metric: Boolean) : Canonical(UnitQuantity.SPEED, metric)
        class Efficiency(metric: Boolean, val energyPerDistance: Boolean) :
            Canonical(UnitQuantity.EFFICIENCY, metric)
        class Temperature(metric: Boolean) : Canonical(UnitQuantity.TEMPERATURE, metric)
        class Pressure(metric: Boolean) : Canonical(UnitQuantity.PRESSURE, metric)
        class Altitude(metric: Boolean) : Canonical(UnitQuantity.ALTITUDE, metric)
    }

    private fun canonicalUnit(raw: String): Canonical? =
        when (raw.trim().lowercase().replace(Regex("\\s+"), "")) {
            "mi", "mile", "miles" -> Canonical.Distance(metric = false)
            "km", "kilometers", "kilometres" -> Canonical.Distance(metric = true)
            "mph", "mi/h" -> Canonical.Speed(metric = false)
            "km/h", "kmh", "kph" -> Canonical.Speed(metric = true)
            "wh/mi" -> Canonical.Efficiency(metric = false, energyPerDistance = true)
            "wh/km" -> Canonical.Efficiency(metric = true, energyPerDistance = true)
            "mi/kwh" -> Canonical.Efficiency(metric = false, energyPerDistance = false)
            "km/kwh" -> Canonical.Efficiency(metric = true, energyPerDistance = false)
            "f", "°f", "fahrenheit" -> Canonical.Temperature(metric = false)
            "c", "°c", "celsius" -> Canonical.Temperature(metric = true)
            "psi" -> Canonical.Pressure(metric = false)
            "kpa" -> Canonical.Pressure(metric = true)
            "ft", "feet" -> Canonical.Altitude(metric = false)
            "m", "meters", "metres" -> Canonical.Altitude(metric = true)
            else -> null
        }

    private fun wantsMetric(quantity: UnitQuantity, prefs: UnitPreferences): Boolean =
        when (quantity) {
            UnitQuantity.DISTANCE, UnitQuantity.EFFICIENCY -> prefs.distanceUnit == "kilometers"
            UnitQuantity.SPEED -> prefs.speedUnit == "kmh"
            UnitQuantity.TEMPERATURE -> prefs.temperatureUnit == "celsius"
            UnitQuantity.PRESSURE -> prefs.pressureUnit == "kpa"
            UnitQuantity.ALTITUDE -> prefs.altitudeUnit == "meters"
        }

    fun resolveDisplayUnit(
        storedUnit: String?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): DisplayUnit {
        if (storedUnit.isNullOrBlank()) {
            return DisplayUnit(unit = storedUnit, quantity = null, convert = { it })
        }
        val canonical = canonicalUnit(storedUnit)
            ?: return DisplayUnit(unit = storedUnit, quantity = null, convert = { it })
        val toMetric = wantsMetric(canonical.quantity, prefs)
        val unitLabel = when (canonical) {
            is Canonical.Distance -> if (toMetric) "km" else "mi"
            is Canonical.Speed -> if (toMetric) "km/h" else "mph"
            is Canonical.Efficiency -> if (canonical.energyPerDistance) {
                if (toMetric) "Wh/km" else "Wh/mi"
            } else {
                if (toMetric) "km/kWh" else "mi/kWh"
            }
            is Canonical.Temperature -> if (toMetric) "°C" else "°F"
            is Canonical.Pressure -> if (toMetric) "kPa" else "psi"
            is Canonical.Altitude -> if (toMetric) "m" else "ft"
        }
        val fn: (Double) -> Double = if (canonical.metric == toMetric) {
            { it }
        } else {
            when (canonical) {
                is Canonical.Distance -> if (toMetric) { v -> v * MILES_TO_KM } else { v -> v / MILES_TO_KM }
                is Canonical.Speed -> if (toMetric) { v -> v * MPH_TO_KMH } else { v -> v / MPH_TO_KMH }
                is Canonical.Efficiency -> if (canonical.energyPerDistance) {
                    if (toMetric) { v -> v / MILES_TO_KM } else { v -> v * MILES_TO_KM }
                } else {
                    if (toMetric) { v -> v * MILES_TO_KM } else { v -> v / MILES_TO_KM }
                }
                is Canonical.Temperature -> if (toMetric) { v -> (v - 32.0) * 5.0 / 9.0 } else { v -> v * 9.0 / 5.0 + 32.0 }
                is Canonical.Pressure -> if (toMetric) { v -> v * PSI_TO_KPA } else { v -> v / PSI_TO_KPA }
                is Canonical.Altitude -> if (toMetric) { v -> v / METERS_TO_FEET } else { v -> v * METERS_TO_FEET }
            }
        }
        return DisplayUnit(unit = unitLabel, quantity = canonical.quantity, convert = fn)
    }

    fun convertForDisplay(
        value: Double?,
        storedUnit: String?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): Double? {
        if (value == null || !value.isFinite()) return null
        return resolveDisplayUnit(storedUnit, prefs).convert(value)
    }

    fun convertFromDisplay(
        value: Double,
        storedUnit: String,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): Double {
        val display = resolveDisplayUnit(storedUnit, prefs)
        if (display.quantity == null) return value
        val offset = display.convert(0.0)
        val scale = display.convert(1.0) - offset
        return (value - offset) / scale
    }

    fun displayLimit(
        storedValue: Double,
        storedUnit: String,
        isMin: Boolean,
        decimals: Int = 0,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): Double {
        val scale = 10.0.pow(decimals)
        val raw = resolveDisplayUnit(storedUnit, prefs).convert(storedValue) * scale
        val nudged = round(raw * 1e6) / 1e6
        return (if (isMin) ceil(nudged) else floor(nudged)) / scale
    }

    const val NO_DATA = "No data"

    fun formatDistance(
        miles: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 1,
        fallback: String = NO_DATA,
    ): String {
        if (miles == null || !miles.isFinite()) return fallback
        val metric = prefs.distanceUnit == "kilometers"
        val value = if (metric) miles * MILES_TO_KM else miles
        val unit = if (metric) "km" else "mi"
        return "${"%.${decimals}f".format(value)} $unit"
    }

    fun formatSpeed(
        mph: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        fallback: String = NO_DATA,
    ): String {
        if (mph == null || !mph.isFinite()) return fallback
        val metric = prefs.speedUnit == "kmh"
        val unit = if (metric) "km/h" else "mph"
        val converted = if (metric) mph * MPH_TO_KMH else mph
        return "${round(converted).toInt()} $unit"
    }

    fun formatSpeedParts(
        mph: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): SpeedParts {
        val metric = prefs.speedUnit == "kmh"
        val unit = if (metric) "km/h" else "mph"
        if (mph == null || !mph.isFinite()) return SpeedParts(NO_DATA, "")
        val converted = if (metric) mph * MPH_TO_KMH else mph
        return SpeedParts("${round(converted).toInt()}", unit)
    }

    fun formatTemperature(
        celsius: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 0,
        fallback: String = NO_DATA,
    ): String {
        if (celsius == null || !celsius.isFinite()) return fallback
        val metric = prefs.temperatureUnit == "celsius"
        val value = if (metric) celsius else celsius * 9.0 / 5.0 + 32.0
        val unit = if (metric) "°C" else "°F"
        return "${"%.${decimals}f".format(value)}$unit"
    }

    fun formatPressure(
        psi: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 1,
        fallback: String = NO_DATA,
    ): String {
        if (psi == null || !psi.isFinite()) return fallback
        val metric = prefs.pressureUnit == "kpa"
        val value = if (metric) psi * PSI_TO_KPA else psi
        val unit = if (metric) "kPa" else "psi"
        return "${"%.${decimals}f".format(value)} $unit"
    }

    fun efficiencyUnitLabel(
        prefs: UnitPreferences = UnitPreferences.Imperial,
        overrideMode: String? = null,
    ): String {
        val metric = prefs.distanceUnit == "kilometers"
        return when (overrideMode ?: prefs.efficiencyDisplay) {
            "kwh_per_100km" -> "kWh/100km"
            "energy_per_distance" -> if (metric) "Wh/km" else "Wh/mi"
            else -> if (metric) "km/kWh" else "mi/kWh"
        }
    }

    fun convertEfficiencyFromWhPerMi(
        whPerMi: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        overrideMode: String? = null,
    ): Double? {
        if (whPerMi == null || !whPerMi.isFinite() || whPerMi <= 0.0) return null
        val metric = prefs.distanceUnit == "kilometers"
        return when (overrideMode ?: prefs.efficiencyDisplay) {
            "kwh_per_100km" -> (whPerMi / MILES_TO_KM) / 10.0
            "energy_per_distance" -> if (metric) whPerMi / MILES_TO_KM else whPerMi
            else -> {
                val miPerKwh = 1000.0 / whPerMi
                if (metric) miPerKwh * MILES_TO_KM else miPerKwh
            }
        }
    }

    fun formatEfficiencyFromWhPerMi(
        whPerMi: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        overrideMode: String? = null,
        fallback: String = NO_DATA,
    ): String {
        val converted = convertEfficiencyFromWhPerMi(whPerMi, prefs, overrideMode) ?: return fallback
        val unit = efficiencyUnitLabel(prefs, overrideMode)
        return when (overrideMode ?: prefs.efficiencyDisplay) {
            "kwh_per_100km" -> "${"%.1f".format(converted)} $unit"
            "energy_per_distance" -> "${round(converted).toInt()} $unit"
            else -> "${"%.2f".format(converted)} $unit"
        }
    }

    fun formatEnergy(kwh: Double?, decimals: Int = 1, fallback: String = NO_DATA): String {
        if (kwh == null || !kwh.isFinite()) return fallback
        return "${"%.${decimals}f".format(kwh)} kWh"
    }

    fun formatPower(kw: Double?, decimals: Int = 1, fallback: String = NO_DATA): String {
        if (kw == null || !kw.isFinite()) return fallback
        return "${"%.${decimals}f".format(kw)} kW"
    }

    fun formatCurrency(usd: Double?, fallback: String = NO_DATA): String {
        if (usd == null || !usd.isFinite()) return fallback
        val prefix = if (usd < 0) "-$" else "$"
        return "$prefix${"%.2f".format(abs(usd))}"
    }

    fun formatDurationSeconds(seconds: Long?, fallback: String = NO_DATA): String {
        if (seconds == null || seconds < 0) return fallback
        val totalMin = seconds / 60
        val hours = totalMin / 60
        val mins = totalMin % 60
        return when {
            hours > 0 -> "${hours}h ${mins}m"
            totalMin > 0 -> "${mins}m"
            else -> "${seconds}s"
        }
    }

    /**
     * Converts raw ISO-8601 timestamps (e.g. `2026-12-04T04:28:12Z`) into human-readable
     * local dates like `Dec 4 · 4:28 AM`.
     */
    fun formatHumanDateTime(iso: String?, fallback: String = NO_DATA): String {
        if (iso.isNullOrBlank()) return fallback
        val zoned = parseIsoToLocalZoned(iso) ?: return iso.take(16).replace("T", " ")
        val formatter = java.time.format.DateTimeFormatter.ofPattern("MMM d · h:mm a", java.util.Locale.getDefault())
        return formatter.format(zoned)
    }

    /**
     * Converts raw ISO-8601 timestamps into concise human dates like `Dec 4` (or `Dec 4, 2025` if a different year).
     */
    fun formatHumanDate(iso: String?, includeYear: Boolean = false, fallback: String = NO_DATA): String {
        if (iso.isNullOrBlank()) return fallback
        val zoned = parseIsoToLocalZoned(iso) ?: return iso.take(10)
        val sameYear = zoned.year == java.time.LocalDate.now().year
        val pattern = if (includeYear || !sameYear) "MMM d, yyyy" else "MMM d"
        return java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()).format(zoned)
    }

    /**
     * Converts raw ISO-8601 timestamps into local clock times like `2:14 PM`.
     */
    fun formatHumanTime(iso: String?, fallback: String = NO_DATA): String {
        if (iso.isNullOrBlank()) return fallback
        val zoned = parseIsoToLocalZoned(iso) ?: return fallback
        return java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.getDefault())
            .format(zoned)
    }

    fun parseIsoEpochMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return parseIsoToLocalZoned(iso)?.toInstant()?.toEpochMilli()
    }

    private fun parseIsoToLocalZoned(iso: String): java.time.ZonedDateTime? {
        val trimmed = iso.trim()
        val zone = java.time.ZoneId.systemDefault()
        return runCatching {
            java.time.Instant.parse(trimmed).atZone(zone)
        }.recoverCatching {
            java.time.OffsetDateTime.parse(trimmed).atZoneSameInstant(zone)
        }.recoverCatching {
            java.time.LocalDateTime.parse(trimmed.replace(" ", "T")).atZone(zone)
        }.recoverCatching {
            java.time.LocalDate.parse(trimmed.take(10)).atStartOfDay(zone)
        }.getOrNull()
    }
}
