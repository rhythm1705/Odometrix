package app.odometrix.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TripMetricsResolverTest {

    @Test
    fun `resolveEndSoc falls back to battery samples when socEnd is zero or null`() {
        val trip = TripSummary(
            id = "t1",
            distanceMiles = 20.0,
            socStart = 80.0,
            socEnd = 0.0,
            energyUsedKwh = 10.0,
        )
        val endSoc = TripMetricsResolver.resolveEndSoc(
            trip = trip,
            batterySamples = listOf(80.0, 76.0, 72.5, null, 0.0),
            vehicleCapacityKwh = 135.0,
        )
        assertNotNull(endSoc)
        assertEquals(72.5, endSoc!!, 0.01)
    }

    @Test
    fun `resolveEndSoc derives from energy and pack capacity when socEnd is stale`() {
        val trip = TripSummary(
            id = "t2",
            distanceMiles = 30.0,
            socStart = 80.0,
            socEnd = 80.0, // stale unchanged value
            energyWh = 13_500.0,
            batteryCapacityWh = 135_000.0,
        )
        val endSoc = TripMetricsResolver.resolveEndSoc(trip = trip)
        assertNotNull(endSoc)
        assertEquals(70.0, endSoc!!, 0.01)
    }

    @Test
    fun `resolveEfficiencyWhMi derives efficiency from energy and distance when missing`() {
        val trip = TripSummary(
            id = "t3",
            distanceMiles = 25.0,
            socStart = 80.0,
            socEnd = 70.0,
        )
        val eff = TripMetricsResolver.resolveEfficiencyWhMi(
            trip = trip,
            vehicleCapacityKwh = 135.0,
        )
        assertNotNull(eff)
        // 10% of 135 kWh = 13.5 kWh = 13500 Wh / 25 mi = 540 Wh/mi
        assertEquals(540.0, eff!!, 0.5)
    }
}

