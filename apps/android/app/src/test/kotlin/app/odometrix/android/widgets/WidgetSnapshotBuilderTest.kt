package app.odometrix.android.widgets

import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSnapshotBuilderTest {

    @Test
    fun `buildSnapshot populates vehicle model, connection status, tires, and closures`() {
        val vehicle = VehicleSummary(
            id = "v1",
            name = "TrailBlazer",
            model = "R1S",
            targetTirePressurePsi = 48.0,
        )
        val status = VehicleStatus(
            vehicleId = "v1",
            isOnline = true,
            batteryLevel = 78.0,
            batteryLimit = 85.0,
            rangeMiles = 240.0,
            doorsLocked = true,
            cabinTempC = 21.0,
            tireFlPsi = 48.0,
            tireFrPsi = 47.5,
            tireRlPsi = 38.0, // low warning (< 43.0)
            tireRrPsi = 48.0,
            closureFrunkClosed = false,
            latitude = 37.4,
            longitude = -122.1,
        )

        val snap = WidgetSyncWorker.buildSnapshot(
            vehicle = vehicle,
            status = status,
            units = UnitPreferences(mode = "imperial"),
        )

        assertEquals("TrailBlazer", snap.vehicleName)
        assertEquals("R1S", snap.vehicleModel)
        assertEquals("Online", snap.connectionStatus)
        assertTrue(snap.isOnline)
        assertEquals(78, snap.socPct)
        assertFalse(snap.tireFlWarning)
        assertTrue(snap.tireRlWarning)
        assertEquals("PSI", snap.tireUnitLabel)
        assertTrue(snap.openClosuresAlert.contains("Frunk"))
    }
}

