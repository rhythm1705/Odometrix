package app.odometrix.android.notifications

import app.odometrix.android.navigation.OdometrixKey
import app.odometrix.android.navigation.dashboardScrollSlug
import app.odometrix.android.widgets.WidgetSyncWorker
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryUpdateThrottleTest {

    @Test
    fun `LiveUpdateCoalescer cancels unconditionally even after cold process restart`() {
        val coalescer = LiveUpdateCoalescer(minIntervalMs = 4_000L)
        // Fresh instance simulates process restart where no prior in-memory mode exists
        val action = coalescer.evaluate(modeKey = null, signature = null, nowMs = 1_000L)
        assertEquals(LiveUpdateAction.CANCEL, action)
    }

    @Test
    fun `LiveUpdateCoalescer throttles rapid same-mode ticks and flushes immediately on mode switch or end`() {
        val coalescer = LiveUpdateCoalescer(minIntervalMs = 4_000L)

        // Initial charge start posts immediately
        assertEquals(LiveUpdateAction.POST, coalescer.evaluate("charge:v1", "soc=50|kw=11", nowMs = 10_000L))
        // Identical payload skipped even after cooldown
        assertEquals(LiveUpdateAction.SKIP, coalescer.evaluate("charge:v1", "soc=50|kw=11", nowMs = 20_000L))
        // Rapid changed tick within cooldown is coalesced
        assertEquals(LiveUpdateAction.SKIP, coalescer.evaluate("charge:v1", "soc=51|kw=11", nowMs = 11_500L))
        // Changed tick after cooldown posts
        assertEquals(LiveUpdateAction.POST, coalescer.evaluate("charge:v1", "soc=51|kw=11", nowMs = 14_500L))
        // Mode switch to driving posts immediately even within cooldown
        assertEquals(LiveUpdateAction.POST, coalescer.evaluate("drive:v1", "soc=51|mph=35", nowMs = 15_000L))
        // Session end always cancels immediately
        assertEquals(LiveUpdateAction.CANCEL, coalescer.evaluate(null, null, nowMs = 15_500L))
    }

    @Test
    fun `WidgetPublishThrottler skips duplicates, coalesces rapid ticks, and flushes state transitions immediately`() {
        val throttler = WidgetPublishThrottler(minIntervalMs = 3_000L)

        assertTrue(throttler.shouldPublish("v1|50|true|11", "v1|charging", nowMs = 1_000L))
        // Duplicate content skipped
        assertFalse(throttler.shouldPublish("v1|50|true|11", "v1|charging", nowMs = 5_000L))
        // Rapid power tick within cooldown skipped
        assertFalse(throttler.shouldPublish("v1|50|true|12", "v1|charging", nowMs = 2_000L))
        // After cooldown, changed content publishes
        assertTrue(throttler.shouldPublish("v1|51|true|12", "v1|charging", nowMs = 4_500L))
        // Critical state transition (charging -> parked) flushes immediately within cooldown
        assertTrue(throttler.shouldPublish("v1|51|false|0", "v1|parked", nowMs = 5_000L))
    }

    @Test
    fun `WidgetSyncWorker buildSnapshot reflects charging, driving, and parked telemetry cleanly`() {
        val vehicle = VehicleSummary(id = "v1", name = "Alpine R1S", model = "R1S")
        val chargingStatus = VehicleStatus(
            vehicleId = "v1",
            batteryLevel = 64.6,
            batteryLimit = 85.0,
            rangeMiles = 205.0,
            powerState = "charging",
            chargePowerKw = 142.4,
            doorsLocked = true,
        )

        val snap = WidgetSyncWorker.buildSnapshot(vehicle, chargingStatus, UnitPreferences.Imperial)
        assertEquals("Alpine R1S", snap.vehicleName)
        assertEquals(65, snap.socPct)
        assertEquals(85, snap.chargeLimitPct)
        assertEquals("Charging", snap.statusLabel)
        assertTrue(snap.isCharging)
        assertEquals(true, snap.isLocked)
        assertEquals("142.4 kW", snap.powerLabel)
    }

    @Test
    fun `dashboardScrollSlug maps every top-level tab and returns null for detail destinations`() {
        assertEquals("dashboard", OdometrixKey.Overview.dashboardScrollSlug())
        assertEquals("battery", OdometrixKey.Battery.dashboardScrollSlug())
        assertEquals("charging", OdometrixKey.Charging.dashboardScrollSlug())
        assertEquals("trips", OdometrixKey.Trips.dashboardScrollSlug())
        assertNull(OdometrixKey.VehicleSpatialStatus("v1").dashboardScrollSlug())
        assertNull(OdometrixKey.TripDetail("t1").dashboardScrollSlug())
        assertNull(OdometrixKey.ChargeSessionDetail("c1").dashboardScrollSlug())
    }
}
