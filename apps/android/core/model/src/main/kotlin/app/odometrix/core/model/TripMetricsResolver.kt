package app.odometrix.core.model

import kotlin.math.abs

/**
 * Pure telemetry resolver for drive energy, end battery SOC, and efficiency.
 *
 * Handles missing, zero, or stale `soc_end` values by falling back to the last valid
 * non-zero `battery_level` telemetry sample or deriving end SOC from `soc_start`, consumed
 * energy, and pack capacity.
 */
object TripMetricsResolver {
    fun resolvePackCapacityKwh(
        trip: TripSummary,
        vehicleCapacityKwh: Double? = null,
    ): Double? {
        val rawTripCap = trip.batteryCapacityWh?.takeIf { it.isFinite() && it > 0.0 }?.let {
            if (it > 1_000.0) it / 1_000.0 else it
        }
        return rawTripCap ?: vehicleCapacityKwh?.takeIf { it.isFinite() && it > 0.0 }
    }

    fun resolveEnergyUsedKwh(
        trip: TripSummary,
        batterySamples: List<Double?> = emptyList(),
        vehicleCapacityKwh: Double? = null,
    ): Double? {
        trip.energyUsedKwh?.takeIf { it.isFinite() && it > 0.0 }?.let { return it }
        trip.energyWh?.takeIf { it.isFinite() && it > 0.0 }?.let { return it / 1_000.0 }

        val packKwh = resolvePackCapacityKwh(trip, vehicleCapacityKwh)
        val startSoc = trip.socStart?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val sampleEndSoc = batterySamples.lastOrNull { it != null && it.isFinite() && it > 0.0 && it <= 100.0 }
        val rawEndSoc = trip.socEnd?.takeIf { it.isFinite() && it > 0.0 && it <= 100.0 }
        val bestEndSoc = sampleEndSoc ?: rawEndSoc

        if (packKwh != null && startSoc != null && bestEndSoc != null && startSoc > bestEndSoc) {
            return ((startSoc - bestEndSoc) / 100.0) * packKwh
        }

        val dist = trip.distanceMiles?.takeIf { it.isFinite() && it > 0.0 }
        val eff = trip.resolvedEfficiencyWhMi?.takeIf { it.isFinite() && it in 50.0..2500.0 }
        if (dist != null && eff != null) {
            return (eff * dist) / 1000.0
        }
        return null
    }

    fun resolveEndSoc(
        trip: TripSummary,
        batterySamples: List<Double?> = emptyList(),
        vehicleCapacityKwh: Double? = null,
    ): Double? {
        val startSoc = trip.socStart?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val rawEnd = trip.socEnd?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val lastSampleSoc = batterySamples.lastOrNull { it != null && it.isFinite() && it > 0.0 && it <= 100.0 }
        val packKwh = resolvePackCapacityKwh(trip, vehicleCapacityKwh)
        val energyKwh = resolveEnergyUsedKwh(trip, batterySamples, vehicleCapacityKwh)

        val clearlyStale = rawEnd != null &&
            startSoc != null &&
            abs(rawEnd - startSoc) < 0.05 &&
            ((energyKwh != null && energyKwh >= 0.5) || (trip.distanceMiles ?: 0.0) >= 2.0)

        if (rawEnd != null && rawEnd > 0.0 && !clearlyStale) {
            return rawEnd
        }
        if (lastSampleSoc != null && (startSoc == null || !clearlyStale || lastSampleSoc < startSoc)) {
            return lastSampleSoc
        }
        if (startSoc != null && energyKwh != null && packKwh != null && packKwh > 0.0) {
            val deltaPct = (energyKwh / packKwh) * 100.0
            return (startSoc - deltaPct).coerceIn(0.0, 100.0)
        }
        return rawEnd?.takeIf { it > 0.0 }
    }

    fun resolveEfficiencyWhMi(
        trip: TripSummary,
        batterySamples: List<Double?> = emptyList(),
        vehicleCapacityKwh: Double? = null,
    ): Double? {
        val direct = trip.resolvedEfficiencyWhMi?.takeIf { it.isFinite() && it in 50.0..2500.0 }
        if (direct != null) return direct
        val dist = trip.distanceMiles?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val energyKwh = resolveEnergyUsedKwh(trip, batterySamples, vehicleCapacityKwh) ?: return null
        val whPerMile = (energyKwh * 1000.0) / dist
        return whPerMile.takeIf { it.isFinite() && it in 50.0..2500.0 }
    }
}

