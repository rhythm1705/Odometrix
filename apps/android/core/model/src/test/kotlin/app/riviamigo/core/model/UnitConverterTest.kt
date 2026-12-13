package app.riviamigo.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitConverterTest {

    @Test
    fun `imperial and metric distance conversion round trips accurately`() {
        val metric = UnitPreferences.Metric
        val km = UnitConverter.convertForDisplay(100.0, "mi", metric)!!
        assertEquals(160.9344, km, 1e-4)
        val backToMiles = UnitConverter.convertFromDisplay(km, "mi", metric)
        assertEquals(100.0, backToMiles, 1e-4)
    }

    @Test
    fun `temperature conversion handles fahrenheit and celsius`() {
        val imperial = UnitPreferences.Imperial
        assertEquals("68°F", UnitConverter.formatTemperature(20.0, imperial))
        assertEquals("20°C", UnitConverter.formatTemperature(20.0, UnitPreferences.Metric))
        val backC = UnitConverter.convertFromDisplay(68.0, "°C", imperial)
        assertEquals(20.0, backC, 1e-4)
    }

    @Test
    fun `efficiency formatting supports mi per kWh, Wh per mi, Wh per km, and kWh per 100km`() {
        assertEquals("2.50 mi/kWh", UnitConverter.formatEfficiencyFromWhPerMi(400.0, UnitPreferences.Imperial))
        assertEquals("400 Wh/mi", UnitConverter.formatEfficiencyFromWhPerMi(400.0, UnitPreferences.Imperial, "energy_per_distance"))
        assertEquals("249 Wh/km", UnitConverter.formatEfficiencyFromWhPerMi(400.0, UnitPreferences.Metric, "energy_per_distance"))
        assertEquals("24.9 kWh/100km", UnitConverter.formatEfficiencyFromWhPerMi(400.0, UnitPreferences.Metric, "kwh_per_100km"))
    }

    @Test
    fun `pressure and vehicle gate capabilities resolve properly`() {
        val kpa = UnitConverter.convertForDisplay(48.0, "psi", UnitPreferences.Metric)!!
        assertEquals(330.948, kpa, 0.01)
        assertEquals(VehicleGateCapability.TAILGATE, VehicleCapabilities.resolveGateCapability("R1T"))
        assertEquals(VehicleGateCapability.LIFTGATE, VehicleCapabilities.resolveGateCapability("R1S"))
        assertEquals(VehicleGateCapability.LIFTGATE, VehicleCapabilities.resolveGateCapability("R2"))
        assertNull(VehicleCapabilities.resolveGateCapability("UnknownEV"))
    }

    @Test
    fun `vehicle status delta merge preserves existing fields`() {
        val base = VehicleStatus(vehicleId = "v1", batteryLevel = 72.0, odometer = 12345.0, gear = "P")
        val merged = base.mergeDelta(VehicleStatus(batteryLevel = 73.5, chargePowerKw = 11.2))
        assertEquals("v1", merged.vehicleId)
        assertEquals(73.5, merged.batteryLevel!!, 1e-6)
        assertEquals(12345.0, merged.odometer!!, 1e-6)
        assertEquals("P", merged.gear)
        assertEquals(11.2, merged.chargePowerKw!!, 1e-6)
    }
}
