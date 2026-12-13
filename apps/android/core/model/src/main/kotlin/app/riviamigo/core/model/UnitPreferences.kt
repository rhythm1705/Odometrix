package app.riviamigo.core.model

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

    fun formatDistance(
        miles: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 1,
    ): String {
        if (miles == null || !miles.isFinite()) return "—"
        val metric = prefs.distanceUnit == "kilometers"
        val value = if (metric) miles * MILES_TO_KM else miles
        val unit = if (metric) "km" else "mi"
        return "${"%.${decimals}f".format(value)} $unit"
    }

    fun formatSpeedParts(
        mph: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
    ): SpeedParts {
        val metric = prefs.speedUnit == "kmh"
        val unit = if (metric) "km/h" else "mph"
        if (mph == null || !mph.isFinite()) return SpeedParts("—", unit)
        val converted = if (metric) mph * MPH_TO_KMH else mph
        return SpeedParts("${round(converted).toInt()}", unit)
    }

    fun formatTemperature(
        celsius: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 0,
    ): String {
        if (celsius == null || !celsius.isFinite()) return "—"
        val metric = prefs.temperatureUnit == "celsius"
        val value = if (metric) celsius else celsius * 9.0 / 5.0 + 32.0
        val unit = if (metric) "°C" else "°F"
        return "${"%.${decimals}f".format(value)}$unit"
    }

    fun formatPressure(
        psi: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        decimals: Int = 1,
    ): String {
        if (psi == null || !psi.isFinite()) return "—"
        val metric = prefs.pressureUnit == "kpa"
        val value = if (metric) psi * PSI_TO_KPA else psi
        val unit = if (metric) "kPa" else "psi"
        return "${"%.${decimals}f".format(value)} $unit"
    }

    fun formatEfficiencyFromWhPerMi(
        whPerMi: Double?,
        prefs: UnitPreferences = UnitPreferences.Imperial,
        overrideMode: String? = null,
    ): String {
        if (whPerMi == null || !whPerMi.isFinite() || whPerMi <= 0.0) return "—"
        val metric = prefs.distanceUnit == "kilometers"
        val mode = overrideMode ?: prefs.efficiencyDisplay
        return when (mode) {
            "kwh_per_100km" -> {
                val kwhPer100Km = (whPerMi / MILES_TO_KM) / 10.0
                "${"%.1f".format(kwhPer100Km)} kWh/100km"
            }
            "energy_per_distance" -> {
                val value = if (metric) whPerMi / MILES_TO_KM else whPerMi
                val unit = if (metric) "Wh/km" else "Wh/mi"
                "${round(value).toInt()} $unit"
            }
            else -> {
                val miPerKwh = 1000.0 / whPerMi
                val value = if (metric) miPerKwh * MILES_TO_KM else miPerKwh
                val unit = if (metric) "km/kWh" else "mi/kWh"
                "${"%.2f".format(value)} $unit"
            }
        }
    }

    fun formatEnergy(kwh: Double?, decimals: Int = 1): String {
        if (kwh == null || !kwh.isFinite()) return "—"
        return "${"%.${decimals}f".format(kwh)} kWh"
    }

    fun formatPower(kw: Double?, decimals: Int = 1): String {
        if (kw == null || !kw.isFinite()) return "—"
        return "${"%.${decimals}f".format(kw)} kW"
    }

    fun formatCurrency(usd: Double?): String {
        if (usd == null || !usd.isFinite()) return "—"
        val prefix = if (usd < 0) "-$" else "$"
        return "$prefix${"%.2f".format(abs(usd))}"
    }

    fun formatDurationSeconds(seconds: Long?): String {
        if (seconds == null || seconds < 0) return "—"
        val totalMin = seconds / 60
        val hours = totalMin / 60
        val mins = totalMin % 60
        return when {
            hours > 0 -> "${hours}h ${mins}m"
            totalMin > 0 -> "${mins}m"
            else -> "${seconds}s"
        }
    }
}
