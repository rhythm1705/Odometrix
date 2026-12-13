package app.odometrix.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OdometrixModelsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `capability matrix defaults adapt across ev car, ice motorcycle, and ebike`() {
        val evCar = VehicleCapabilityMatrix.defaultFor(
            VehicleType.CAR,
            Powertrain.EV,
            ConnectionMode.CLOUD,
        )
        assertTrue(evCar.hasHvBattery)
        assertFalse(evCar.hasFuelTank)
        assertTrue(evCar.hasCharging)
        assertTrue(evCar.hasPhantomDrain)
        assertTrue(evCar.hasTpms)
        assertTrue(evCar.hasClosures)
        assertTrue(evCar.supportsLiveStream)

        val iceMoto = VehicleCapabilityMatrix.defaultFor(
            VehicleType.MOTORCYCLE,
            Powertrain.ICE,
            ConnectionMode.CLIENT_PUSH,
        )
        assertFalse(iceMoto.hasHvBattery)
        assertTrue(iceMoto.hasFuelTank)
        assertFalse(iceMoto.hasCharging)
        assertFalse(iceMoto.hasPhantomDrain)
        assertTrue(iceMoto.hasTpms)
        assertFalse(iceMoto.hasClosures)
        assertFalse(iceMoto.supportsLiveStream)

        val ebike = VehicleCapabilityMatrix.defaultFor(
            VehicleType.EBIKE,
            Powertrain.EV,
            ConnectionMode.CLIENT_PUSH,
        )
        assertTrue(ebike.hasHvBattery)
        assertFalse(ebike.hasFuelTank)
        assertTrue(ebike.hasCharging)
        assertFalse(ebike.hasTpms)
        assertFalse(ebike.hasClosures)
    }

    @Test
    fun `ui policy hides ev-only cards for ice motorcycles`() {
        val motoCaps = VehicleCapabilityMatrix.defaultFor(
            VehicleType.MOTORCYCLE,
            Powertrain.ICE,
            ConnectionMode.CLIENT_PUSH,
        )
        val policy = VehicleCapabilityUiPolicy.from(motoCaps, Powertrain.ICE)
        assertFalse(policy.showHvBatteryCard)
        assertTrue(policy.showFuelTankCard)
        assertTrue(policy.showRefuelAction)
        assertFalse(policy.showPhantomDrainCard)
        assertFalse(policy.showClosuresCard)
        assertEquals("Fuel", policy.primaryEnergyLabel)
        assertEquals("Refuel", policy.energyTabLabel)
    }

    @Test
    fun `create energy session enforces peak greater than or equal to avg`() {
        val valid = CreateEnergySessionRequest(
            sessionKind = "charge",
            startedAt = "2026-12-13T18:00:00Z",
            peakKw = 150.0,
            avgKw = 110.0,
        )
        assertTrue(valid.validate().isSuccess)

        val invalid = valid.copy(peakKw = 45.0, avgKw = 80.0)
        assertTrue(invalid.validate().isFailure)
    }

    @Test
    fun `canonical telemetry frame round-trips with snake_case wire format`() {
        val frame = CanonicalTelemetryFrame(
            vehicleId = "11111111-1111-1111-1111-111111111111",
            recordedAt = "2026-12-13T18:00:00Z",
            sourceProvider = ProviderKind.BLE_OBD2,
            primaryEnergyPct = 74.5,
            speedMps = 25.0,
        )
        val encoded = json.encodeToString(frame)
        assertTrue(encoded.contains("\"source_provider\":\"ble_obd2\""))
        val decoded = json.decodeFromString<CanonicalTelemetryFrame>(encoded)
        assertEquals(frame, decoded)
    }
}
