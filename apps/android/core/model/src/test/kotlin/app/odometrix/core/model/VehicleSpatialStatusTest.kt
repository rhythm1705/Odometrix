package app.odometrix.core.model

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleSpatialStatusTest {

    @Test
    fun `null or sleeping vehicle produces explicit UNKNOWN states without fake closed values`() {
        val vehicle = VehicleSummary(id = "veh-1", name = "Forest R1S", model = "R1S")
        val status = VehicleStatus(
            vehicleId = "veh-1",
            isOnline = false,
            powerState = "sleep",
            telemetryStale = true,
        )

        val spatial = VehicleSpatialStatus.from(vehicle, status, UnitPreferences())

        assertTrue(spatial.isTelemetryStale)
        assertTrue(spatial.isSleeping)
        assertEquals(SpatialLockState.UNKNOWN, spatial.overallLockState)
        assertTrue(spatial.tires.all { it.severity == SpatialTireSeverity.UNKNOWN && it.formattedValue == "—" })
        assertTrue(spatial.closures.all { it.openState == SpatialOpenState.UNKNOWN && it.lockState == SpatialLockState.UNKNOWN })
        assertTrue(spatial.windows.all { it.openState == SpatialOpenState.UNKNOWN })
        assertFalse(spatial.hasAnyAlert)
    }

    @Test
    fun `maps open doors, tailgate vs liftgate label, windows, charge port, and low tire alert`() {
        val r1t = VehicleSummary(
            id = "veh-r1t",
            name = "Camp Truck",
            model = "R1T",
            targetTirePressurePsi = 48.0,
        )
        val status = VehicleStatus(
            vehicleId = "veh-r1t",
            isOnline = true,
            powerState = "ready",
            telemetryStale = false,
            lastUpdated = "2026-04-01T14:22:00Z",
            tireFlPsi = 48.0,
            tireFrPsi = 41.5, // low relative to 48 target
            tireRlPsi = 48.2,
            tireRrPsi = 47.9,
            doorFrontLeftClosed = false,
            doorFrontLeftLocked = false,
            doorFrontRightClosed = true,
            doorFrontRightLocked = true,
            doorRearLeftClosed = true,
            doorRearLeftLocked = true,
            doorRearRightClosed = true,
            doorRearRightLocked = true,
            closureFrunkClosed = true,
            closureFrunkLocked = true,
            closureTailgateClosed = false,
            closureTailgateLocked = false,
            chargePortOpen = JsonPrimitive(true),
            windowFlClosed = false,
            windowFrClosed = true,
            windowRlClosed = true,
            windowRrClosed = true,
        )

        val spatial = VehicleSpatialStatus.from(r1t, status, UnitPreferences(pressureUnit = "psi"))

        assertFalse(spatial.isTelemetryStale)
        assertEquals(SpatialLockState.UNLOCKED, spatial.overallLockState)
        assertEquals(1, spatial.tireAlertCount)
        assertEquals(SpatialTireSeverity.LOW, spatial.tires.first { it.slot == TireSlot.FRONT_RIGHT }.severity)
        assertEquals(3, spatial.openClosureCount) // FL door, tailgate, charge port
        assertEquals(1, spatial.openWindowCount)
        assertTrue(spatial.hasAnyAlert)

        val trunk = spatial.closures.first { it.slot == ClosureSlot.TRUNK }
        assertEquals("Tailgate", trunk.label)
        assertEquals(SpatialOpenState.OPEN, trunk.openState)
        assertEquals(SpatialLockState.UNLOCKED, trunk.lockState)

        val chargePort = spatial.closures.first { it.slot == ClosureSlot.CHARGE_PORT }
        assertEquals(SpatialOpenState.OPEN, chargePort.openState)
        assertEquals(SpatialLockState.UNKNOWN, chargePort.lockState)
    }

    @Test
    fun `stale telemetry marks normal tire pressures as STALE while preserving metric unit formatting`() {
        val r2 = VehicleSummary(id = "veh-r2", name = "Daily R2", model = "R2S")
        val status = VehicleStatus(
            vehicleId = "veh-r2",
            isOnline = false,
            telemetryStale = true,
            tireFlPsi = 45.0,
            tireFrPsi = 45.0,
            tireRlPsi = 45.0,
            tireRrPsi = 45.0,
            doorFrontLeftLocked = true,
            doorFrontRightLocked = true,
            doorRearLeftLocked = true,
            doorRearRightLocked = true,
            windowRearClosed = true,
        )

        val metricUnits = UnitPreferences(mode = "metric", pressureUnit = "kpa")
        val spatial = VehicleSpatialStatus.from(r2, status, metricUnits)

        assertEquals(SpatialLockState.LOCKED, spatial.overallLockState)
        assertTrue(spatial.tires.all { it.severity == SpatialTireSeverity.STALE })
        assertTrue(spatial.tires.first().formattedValue.contains("kPa"))
        assertTrue(spatial.windows.any { it.slot == WindowSlot.REAR_GLASS && it.openState == SpatialOpenState.CLOSED })
    }
}
