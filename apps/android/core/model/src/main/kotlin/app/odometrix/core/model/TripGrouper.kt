package app.odometrix.core.model

/**
 * Aggregated multi-leg (or single-leg) trip grouping consecutive drives for the same vehicle
 * when the parked/idle stop between legs falls within a configurable gap threshold.
 */
data class TripGroup(
    val tripId: String,
    val vehicleId: String?,
    val routeTitle: String,
    val startLabel: String,
    val endLabel: String,
    val startTime: String?,
    val endTime: String?,
    val totalDistanceMiles: Double?,
    val totalDurationSeconds: Long?,
    val totalEnergyUsedKwh: Double?,
    val averageEfficiencyWhMi: Double?,
    val socStart: Double?,
    val socEnd: Double?,
    val legCount: Int,
    val stopDurationsSeconds: List<Long?> = emptyList(),
    val drives: List<TripSummary>,
    val tags: List<TripTag> = emptyList(),
) {
    val isMultiLeg: Boolean get() = legCount > 1
    val stopCount: Int get() = (legCount - 1).coerceAtLeast(0)
    val totalStopSeconds: Long get() = stopDurationsSeconds.filterNotNull().filter { it > 0L }.sum()
}

/**
 * Deterministic grouper that merges consecutive [TripSummary] drives for the same `vehicleId`
 * into [TripGroup] records when the idle gap between consecutive drives is within `maxGapMinutes`.
 */
object TripGrouper {
    const val DEFAULT_GAP_MINUTES = 180
    val PRESET_GAP_MINUTES = listOf(60, 120, 180, 360)

    fun group(
        drives: List<TripSummary>,
        maxGapMinutes: Int = DEFAULT_GAP_MINUTES,
    ): List<TripGroup> {
        if (drives.isEmpty()) return emptyList()
        val maxGapSeconds = maxGapMinutes.coerceAtLeast(0).toLong() * 60L

        val byVehicle = drives.groupBy { it.vehicleId }
        val builtGroups = mutableListOf<Pair<Long?, TripGroup>>()

        for ((vehicleId, vehicleDrives) in byVehicle) {
            val ordered = vehicleDrives
                .map { drive ->
                    val startMs = UnitConverter.parseIsoEpochMillis(drive.startedAt)
                    val endMs = resolveEndEpochMillis(drive, startMs)
                    TimedDrive(drive = drive, startMs = startMs, endMs = endMs)
                }
                .sortedWith(
                    compareBy<TimedDrive>(
                        { it.startMs ?: Long.MAX_VALUE },
                        { it.drive.id },
                    ),
                )

            val currentLegs = mutableListOf<TimedDrive>()
            val currentStops = mutableListOf<Long?>()

            fun flushCurrent() {
                if (currentLegs.isEmpty()) return
                val group = buildGroup(vehicleId, currentLegs.toList(), currentStops.toList())
                builtGroups.add(currentLegs.first().startMs to group)
                currentLegs.clear()
                currentStops.clear()
            }

            for (item in ordered) {
                val prev = currentLegs.lastOrNull()
                if (prev == null) {
                    currentLegs.add(item)
                    continue
                }

                val prevEndMs = prev.endMs
                val nextStartMs = item.startMs
                val gapSeconds = if (prevEndMs != null && nextStartMs != null) {
                    (nextStartMs - prevEndMs) / 1000L
                } else {
                    null
                }

                if (gapSeconds != null && gapSeconds in 0L..maxGapSeconds) {
                    currentLegs.add(item)
                    currentStops.add(gapSeconds)
                } else {
                    flushCurrent()
                    currentLegs.add(item)
                }
            }
            flushCurrent()
        }

        // Present newest trips first with deterministic tie-breaker on tripId
        return builtGroups
            .sortedWith(
                compareByDescending<Pair<Long?, TripGroup>> { it.first ?: Long.MIN_VALUE }
                    .thenBy { it.second.tripId },
            )
            .map { it.second }
    }

    private data class TimedDrive(
        val drive: TripSummary,
        val startMs: Long?,
        val endMs: Long?,
    )

    private fun resolveEndEpochMillis(drive: TripSummary, startMs: Long?): Long? {
        UnitConverter.parseIsoEpochMillis(drive.endedAt)?.let { return it }
        val durationSec = drive.durationSeconds?.takeIf { it > 0L } ?: return startMs
        return startMs?.plus(durationSec * 1000L)
    }

    private fun buildGroup(
        vehicleId: String?,
        legs: List<TimedDrive>,
        stopDurationsSeconds: List<Long?>,
    ): TripGroup {
        val drives = legs.map { it.drive }
        val first = drives.first()
        val last = drives.last()

        val startLabel = first.compactStartLabel
        val endLabel = last.compactEndLabel
        val routeTitle = "$startLabel → $endLabel"

        val distances = drives.mapNotNull { it.distanceMiles?.takeIf { d -> d.isFinite() && d >= 0.0 } }
        val totalDistance = if (distances.isNotEmpty()) distances.sum() else null

        val durations = drives.mapNotNull { it.durationSeconds?.takeIf { d -> d >= 0L } }
        val totalDuration = if (durations.isNotEmpty()) durations.sum() else null

        val energies = drives.mapNotNull { it.energyUsedKwh?.takeIf { e -> e.isFinite() && e >= 0.0 } }
        val totalEnergy = if (energies.isNotEmpty()) energies.sum() else null

        val averageEfficiencyWhMi = computeWeightedEfficiencyWhMi(
            drives = drives,
            totalDistanceMiles = totalDistance,
            totalEnergyUsedKwh = totalEnergy,
        )

        val tripId = if (drives.size == 1) {
            first.id
        } else {
            "group:${first.id}:${last.id}:${drives.size}"
        }

        val uniqueTags = drives.flatMap { it.tags }.distinctBy { it.id }

        return TripGroup(
            tripId = tripId,
            vehicleId = vehicleId,
            routeTitle = routeTitle,
            startLabel = startLabel,
            endLabel = endLabel,
            startTime = first.startedAt,
            endTime = last.endedAt ?: last.startedAt,
            totalDistanceMiles = totalDistance,
            totalDurationSeconds = totalDuration,
            totalEnergyUsedKwh = totalEnergy,
            averageEfficiencyWhMi = averageEfficiencyWhMi,
            socStart = first.socStart,
            socEnd = last.socEnd,
            legCount = drives.size,
            stopDurationsSeconds = stopDurationsSeconds,
            drives = drives,
            tags = uniqueTags,
        )
    }

    private fun computeWeightedEfficiencyWhMi(
        drives: List<TripSummary>,
        totalDistanceMiles: Double?,
        totalEnergyUsedKwh: Double?,
    ): Double? {
        if (totalDistanceMiles != null && totalDistanceMiles > 0.0 && totalEnergyUsedKwh != null && totalEnergyUsedKwh > 0.0) {
            val whMi = (totalEnergyUsedKwh * 1000.0) / totalDistanceMiles
            if (whMi.isFinite() && whMi > 0.0) return whMi
        }
        var weightedSum = 0.0
        var weightDist = 0.0
        drives.forEach { d ->
            val eff = d.resolvedEfficiencyWhMi?.takeIf { it.isFinite() && it > 0.0 } ?: return@forEach
            val dist = d.distanceMiles?.takeIf { it.isFinite() && it > 0.0 } ?: return@forEach
            weightedSum += eff * dist
            weightDist += dist
        }
        if (weightDist > 0.0) return weightedSum / weightDist

        val rawEffs = drives.mapNotNull { it.resolvedEfficiencyWhMi?.takeIf { e -> e.isFinite() && e > 0.0 } }
        return rawEffs.takeIf { it.isNotEmpty() }?.average()
    }
}
