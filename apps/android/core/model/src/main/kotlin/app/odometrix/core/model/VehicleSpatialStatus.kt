package app.odometrix.core.model

import kotlin.math.abs

/**
 * Normalized `(xFraction, yFraction)` anchor in `[0f, 1f]` relative to the spatial vehicle canvas.
 */
data class SpatialAnchor(
    val xFraction: Float,
    val yFraction: Float,
)

/** Explicit tri-state representation for physical openings so sleeping/stale vehicles never fake a state. */
enum class SpatialOpenState {
    OPEN,
    CLOSED,
    UNKNOWN,
}

/** Explicit tri-state representation for physical locks. */
enum class SpatialLockState {
    LOCKED,
    UNLOCKED,
    UNKNOWN,
}

/** Severity classification for a tire pressure sensor reading. */
enum class SpatialTireSeverity {
    NORMAL,
    LOW,
    HIGH,
    STALE,
    UNKNOWN,
}

enum class SpatialStatusFilter(val label: String) {
    ALL("All"),
    TIRES("Tires"),
    DOORS_AND_GATES("Doors & Gates"),
    WINDOWS("Windows"),
}

enum class TireSlot(
    val label: String,
    val shortLabel: String,
    val anchor: SpatialAnchor,
) {
    FRONT_LEFT("Front Left", "FL", SpatialAnchor(0.15f, 0.25f)),
    FRONT_RIGHT("Front Right", "FR", SpatialAnchor(0.85f, 0.25f)),
    REAR_LEFT("Rear Left", "RL", SpatialAnchor(0.15f, 0.74f)),
    REAR_RIGHT("Rear Right", "RR", SpatialAnchor(0.85f, 0.74f)),
}

enum class ClosureSlot(
    val defaultLabel: String,
    val anchor: SpatialAnchor,
) {
    FRUNK("Frunk", SpatialAnchor(0.50f, 0.07f)),
    CHARGE_PORT("Charge Port", SpatialAnchor(0.15f, 0.14f)),
    FRONT_LEFT_DOOR("Front Left Door", SpatialAnchor(0.15f, 0.39f)),
    FRONT_RIGHT_DOOR("Front Right Door", SpatialAnchor(0.85f, 0.39f)),
    REAR_LEFT_DOOR("Rear Left Door", SpatialAnchor(0.15f, 0.59f)),
    REAR_RIGHT_DOOR("Rear Right Door", SpatialAnchor(0.85f, 0.59f)),
    TRUNK("Liftgate", SpatialAnchor(0.50f, 0.93f)),
}

enum class WindowSlot(
    val label: String,
    val shortLabel: String,
    val anchor: SpatialAnchor,
) {
    FRONT_LEFT("Front Left Window", "FL", SpatialAnchor(0.15f, 0.46f)),
    FRONT_RIGHT("Front Right Window", "FR", SpatialAnchor(0.85f, 0.46f)),
    REAR_LEFT("Rear Left Window", "RL", SpatialAnchor(0.15f, 0.65f)),
    REAR_RIGHT("Rear Right Window", "RR", SpatialAnchor(0.85f, 0.65f)),
    REAR_GLASS("Rear Window", "Rear", SpatialAnchor(0.50f, 0.84f)),
}

data class TireSpatialReading(
    val slot: TireSlot,
    val psi: Double?,
    val formattedValue: String,
    val rawStatus: String?,
    val severity: SpatialTireSeverity,
) {
    val isAlert: Boolean get() = severity == SpatialTireSeverity.LOW || severity == SpatialTireSeverity.HIGH
}

data class ClosureSpatialReading(
    val slot: ClosureSlot,
    val label: String,
    val openState: SpatialOpenState,
    val lockState: SpatialLockState,
) {
    val isAlert: Boolean
        get() = openState == SpatialOpenState.OPEN || lockState == SpatialLockState.UNLOCKED

    val summaryText: String
        get() = buildList {
            when (openState) {
                SpatialOpenState.OPEN -> add("Open")
                SpatialOpenState.CLOSED -> add("Closed")
                SpatialOpenState.UNKNOWN -> Unit
            }
            when (lockState) {
                SpatialLockState.LOCKED -> add("Locked")
                SpatialLockState.UNLOCKED -> add("Unlocked")
                SpatialLockState.UNKNOWN -> Unit
            }
        }.joinToString(" · ").ifEmpty { "Unknown" }
}

data class WindowSpatialReading(
    val slot: WindowSlot,
    val openState: SpatialOpenState,
) {
    val isAlert: Boolean get() = openState == SpatialOpenState.OPEN

    val summaryText: String
        get() = when (openState) {
            SpatialOpenState.OPEN -> "Open"
            SpatialOpenState.CLOSED -> "Closed"
            SpatialOpenState.UNKNOWN -> "Unknown"
        }
}

/**
 * Spatial domain model mapping live [VehicleStatus] telemetry into normalized physical slots
 * around the vehicle with strict tri-state (`OPEN`/`CLOSED`/`LOCKED`/`UNLOCKED`/`UNKNOWN`) handling.
 */
data class VehicleSpatialStatus(
    val vehicleId: String,
    val vehicleName: String,
    val vehicleModel: String?,
    val lastUpdatedIso: String?,
    val isTelemetryStale: Boolean,
    val isSleeping: Boolean,
    val powerState: String?,
    val overallLockState: SpatialLockState,
    val tires: List<TireSpatialReading>,
    val closures: List<ClosureSpatialReading>,
    val windows: List<WindowSpatialReading>,
) {
    val openClosureCount: Int get() = closures.count { it.openState == SpatialOpenState.OPEN }
    val unlockedClosureCount: Int get() = closures.count { it.lockState == SpatialLockState.UNLOCKED }
    val openWindowCount: Int get() = windows.count { it.openState == SpatialOpenState.OPEN }
    val tireAlertCount: Int get() = tires.count { it.isAlert }
    val hasAnyAlert: Boolean
        get() = openClosureCount > 0 || unlockedClosureCount > 0 || openWindowCount > 0 || tireAlertCount > 0

    val overallClosureSummary: String
        get() {
            if (closures.all { it.openState == SpatialOpenState.UNKNOWN } &&
                windows.all { it.openState == SpatialOpenState.UNKNOWN }
            ) {
                return if (isSleeping) "Vehicle asleep · Status unavailable" else "Closure status unavailable"
            }
            val alerts = buildList {
                if (openClosureCount > 0) {
                    add("$openClosureCount ${if (openClosureCount == 1) "door/gate" else "doors/gates"} open")
                }
                if (openWindowCount > 0) {
                    add("$openWindowCount ${if (openWindowCount == 1) "window" else "windows"} open")
                }
                if (tireAlertCount > 0) {
                    add("$tireAlertCount tire ${if (tireAlertCount == 1) "alert" else "alerts"}")
                }
            }
            if (alerts.isNotEmpty()) return alerts.joinToString(" · ")
            return when (overallLockState) {
                SpatialLockState.LOCKED -> "All secured & locked"
                SpatialLockState.UNLOCKED -> "All closed · Unlocked"
                SpatialLockState.UNKNOWN -> "All reported closures shut"
            }
        }

    companion object {
        private const val LOW_PSI_ABSOLUTE_THRESHOLD = 36.0
        private const val HIGH_PSI_ABSOLUTE_THRESHOLD = 58.0
        private const val TARGET_LOW_DELTA_PSI = 4.0
        private const val TARGET_HIGH_DELTA_PSI = 6.0

        fun from(
            vehicle: VehicleSummary?,
            status: VehicleStatus?,
            units: UnitPreferences = UnitPreferences(),
        ): VehicleSpatialStatus {
            val gateCap = VehicleCapabilities.resolveGateCapability(vehicle?.model)
            val trunkLabel = if (gateCap == VehicleGateCapability.TAILGATE) "Tailgate" else "Liftgate"
            val powerNorm = status?.powerState?.trim()?.lowercase()
            val isSleeping = powerNorm in setOf("sleep", "standby")
            val isStale = status == null || status.telemetryStale == true || status.isOnline == false

            val validTires = listOfNotNull(
                status?.tireFlPsi?.takeIf { it.isFinite() && it > 0.0 },
                status?.tireFrPsi?.takeIf { it.isFinite() && it > 0.0 },
                status?.tireRlPsi?.takeIf { it.isFinite() && it > 0.0 },
                status?.tireRrPsi?.takeIf { it.isFinite() && it > 0.0 },
            )
            val peerAvgPsi = if (validTires.size >= 2) validTires.average() else null
            val targetPsi = vehicle?.targetTirePressurePsi?.takeIf { it.isFinite() && it > 0.0 }

            val tires = listOf(
                buildTire(TireSlot.FRONT_LEFT, status?.tireFlPsi, status?.tireFlStatus, targetPsi, peerAvgPsi, isStale, units),
                buildTire(TireSlot.FRONT_RIGHT, status?.tireFrPsi, status?.tireFrStatus, targetPsi, peerAvgPsi, isStale, units),
                buildTire(TireSlot.REAR_LEFT, status?.tireRlPsi, status?.tireRlStatus, targetPsi, peerAvgPsi, isStale, units),
                buildTire(TireSlot.REAR_RIGHT, status?.tireRrPsi, status?.tireRrStatus, targetPsi, peerAvgPsi, isStale, units),
            )

            val trunkClosed = if (gateCap == VehicleGateCapability.TAILGATE) {
                status?.closureTailgateClosed ?: status?.closureLiftgateClosed
            } else {
                status?.closureLiftgateClosed ?: status?.closureTailgateClosed
            }
            val trunkLocked = if (gateCap == VehicleGateCapability.TAILGATE) {
                status?.closureTailgateLocked ?: status?.closureLiftgateLocked
            } else {
                status?.closureLiftgateLocked ?: status?.closureTailgateLocked
            }

            val closures = listOf(
                ClosureSpatialReading(
                    slot = ClosureSlot.FRUNK,
                    label = ClosureSlot.FRUNK.defaultLabel,
                    openState = closedBoolToOpenState(status?.closureFrunkClosed),
                    lockState = lockedBoolToLockState(status?.closureFrunkLocked),
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.CHARGE_PORT,
                    label = ClosureSlot.CHARGE_PORT.defaultLabel,
                    openState = openBoolToOpenState(status?.isChargePortOpen),
                    lockState = SpatialLockState.UNKNOWN,
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.FRONT_LEFT_DOOR,
                    label = ClosureSlot.FRONT_LEFT_DOOR.defaultLabel,
                    openState = closedBoolToOpenState(status?.doorFrontLeftClosed),
                    lockState = lockedBoolToLockState(status?.doorFrontLeftLocked),
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.FRONT_RIGHT_DOOR,
                    label = ClosureSlot.FRONT_RIGHT_DOOR.defaultLabel,
                    openState = closedBoolToOpenState(status?.doorFrontRightClosed),
                    lockState = lockedBoolToLockState(status?.doorFrontRightLocked),
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.REAR_LEFT_DOOR,
                    label = ClosureSlot.REAR_LEFT_DOOR.defaultLabel,
                    openState = closedBoolToOpenState(status?.doorRearLeftClosed),
                    lockState = lockedBoolToLockState(status?.doorRearLeftLocked),
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.REAR_RIGHT_DOOR,
                    label = ClosureSlot.REAR_RIGHT_DOOR.defaultLabel,
                    openState = closedBoolToOpenState(status?.doorRearRightClosed),
                    lockState = lockedBoolToLockState(status?.doorRearRightLocked),
                ),
                ClosureSpatialReading(
                    slot = ClosureSlot.TRUNK,
                    label = trunkLabel,
                    openState = closedBoolToOpenState(trunkClosed),
                    lockState = lockedBoolToLockState(trunkLocked),
                ),
            )

            val windows = buildList {
                add(WindowSpatialReading(WindowSlot.FRONT_LEFT, closedBoolToOpenState(status?.windowFlClosed)))
                add(WindowSpatialReading(WindowSlot.FRONT_RIGHT, closedBoolToOpenState(status?.windowFrClosed)))
                add(WindowSpatialReading(WindowSlot.REAR_LEFT, closedBoolToOpenState(status?.windowRlClosed)))
                add(WindowSpatialReading(WindowSlot.REAR_RIGHT, closedBoolToOpenState(status?.windowRrClosed)))
                val supportsRearGlass = status?.windowRearClosed != null ||
                    vehicle?.model?.uppercase()?.contains("R2") == true
                if (supportsRearGlass) {
                    add(WindowSpatialReading(WindowSlot.REAR_GLASS, closedBoolToOpenState(status?.windowRearClosed)))
                }
            }

            val doorLocks = listOf(
                status?.doorFrontLeftLocked,
                status?.doorFrontRightLocked,
                status?.doorRearLeftLocked,
                status?.doorRearRightLocked,
            )
            val knownDoorLocks = doorLocks.filterNotNull()
            val overallLockState = when {
                knownDoorLocks.any { !it } || status?.doorsLocked == false -> SpatialLockState.UNLOCKED
                knownDoorLocks.size == 4 && knownDoorLocks.all { it } -> SpatialLockState.LOCKED
                knownDoorLocks.isEmpty() && status?.doorsLocked == true -> SpatialLockState.LOCKED
                else -> SpatialLockState.UNKNOWN
            }

            return VehicleSpatialStatus(
                vehicleId = vehicle?.id ?: status?.vehicleId.orEmpty(),
                vehicleName = vehicle?.effectiveName ?: "Vehicle",
                vehicleModel = vehicle?.model,
                lastUpdatedIso = status?.effectiveTimestamp,
                isTelemetryStale = isStale,
                isSleeping = isSleeping,
                powerState = status?.powerState,
                overallLockState = overallLockState,
                tires = tires,
                closures = closures,
                windows = windows,
            )
        }

        private fun closedBoolToOpenState(closed: Boolean?): SpatialOpenState = when (closed) {
            true -> SpatialOpenState.CLOSED
            false -> SpatialOpenState.OPEN
            null -> SpatialOpenState.UNKNOWN
        }

        private fun openBoolToOpenState(open: Boolean?): SpatialOpenState = when (open) {
            true -> SpatialOpenState.OPEN
            false -> SpatialOpenState.CLOSED
            null -> SpatialOpenState.UNKNOWN
        }

        private fun lockedBoolToLockState(locked: Boolean?): SpatialLockState = when (locked) {
            true -> SpatialLockState.LOCKED
            false -> SpatialLockState.UNLOCKED
            null -> SpatialLockState.UNKNOWN
        }

        private fun buildTire(
            slot: TireSlot,
            psi: Double?,
            rawStatus: String?,
            targetPsi: Double?,
            peerAvgPsi: Double?,
            isStale: Boolean,
            units: UnitPreferences,
        ): TireSpatialReading {
            val cleanPsi = psi?.takeIf { it.isFinite() && it > 0.0 }
            val normalizedStatus = rawStatus?.trim()?.lowercase().orEmpty()
            val severity = when {
                cleanPsi == null -> SpatialTireSeverity.UNKNOWN
                "low" in normalizedStatus || "flat" in normalizedStatus -> SpatialTireSeverity.LOW
                "high" in normalizedStatus -> SpatialTireSeverity.HIGH
                targetPsi != null && cleanPsi < targetPsi - TARGET_LOW_DELTA_PSI -> SpatialTireSeverity.LOW
                targetPsi != null && cleanPsi > targetPsi + TARGET_HIGH_DELTA_PSI -> SpatialTireSeverity.HIGH
                peerAvgPsi != null && abs(cleanPsi - peerAvgPsi) >= TARGET_LOW_DELTA_PSI && cleanPsi < peerAvgPsi -> SpatialTireSeverity.LOW
                peerAvgPsi != null && cleanPsi - peerAvgPsi >= TARGET_HIGH_DELTA_PSI -> SpatialTireSeverity.HIGH
                cleanPsi < LOW_PSI_ABSOLUTE_THRESHOLD -> SpatialTireSeverity.LOW
                cleanPsi > HIGH_PSI_ABSOLUTE_THRESHOLD -> SpatialTireSeverity.HIGH
                isStale -> SpatialTireSeverity.STALE
                else -> SpatialTireSeverity.NORMAL
            }
            val decimals = if (severity == SpatialTireSeverity.LOW || severity == SpatialTireSeverity.HIGH) 1 else 0
            val formatted = UnitConverter.formatPressure(cleanPsi, units, decimals = decimals, fallback = "—")
            return TireSpatialReading(
                slot = slot,
                psi = cleanPsi,
                formattedValue = formatted,
                rawStatus = rawStatus,
                severity = severity,
            )
        }
    }
}
