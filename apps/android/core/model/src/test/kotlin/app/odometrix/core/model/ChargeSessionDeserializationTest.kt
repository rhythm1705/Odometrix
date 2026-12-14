package app.odometrix.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeSessionDeserializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun `decodes LiveChargeSessionResponse when provenance is a structured JSON object`() {
        val raw = """
            {
              "live_power_kw": 11.4,
              "live_total_charged_kwh": 24.8,
              "live_time_remaining_min": 95.0,
              "live_time_elapsed_seconds": 7800,
              "live_charge_rate_kph": 38.624256,
              "live_soc_pct": 68.0,
              "live_current_price": 3.72,
              "live_current_currency": "USD",
              "live_charger_state": "charging",
              "provenance": {
                "power_kw": { "source": "parallax", "observed_at": "2026-04-01T12:00:00Z" }
              }
            }
        """.trimIndent()

        val parsed = json.decodeFromString<LiveChargeSessionResponse>(raw)
        assertEquals(11.4, parsed.resolvedPowerKw!!, 1e-6)
        assertEquals(24.8, parsed.resolvedEnergyKwh!!, 1e-6)
        assertEquals(95.0, parsed.resolvedTimeRemainingMin!!, 1e-6)
        assertEquals(7800L, parsed.resolvedTimeElapsedSeconds)
        assertEquals(24.0, parsed.resolvedChargeRateMph!!, 1e-3)
        assertEquals(68.0, parsed.resolvedSocPct!!, 1e-6)
        assertEquals(3.72, parsed.resolvedCurrentPrice!!, 1e-6)
        assertEquals("charging", parsed.resolvedChargerState)
    }

    @Test
    fun `decodes in-progress ChargeSessionSummary with live fallback fields and derived average power`() {
        val raw = """
            {
              "id": "sess-live-1",
              "vehicle_id": "veh-1",
              "started_at": "2026-04-01T10:00:00Z",
              "ended_at": null,
              "soc_start": 30.0,
              "live_soc_pct": 54.0,
              "live_total_charged_kwh": 30.0,
              "live_power_kw": 148.5,
              "live_time_elapsed_seconds": 1800,
              "live_range_added_km": 112.65408,
              "live_current_price": 12.50,
              "rivian_charger_type": "dc_fast",
              "network_vendor": "Rivian Adventure Network"
            }
        """.trimIndent()

        val s = json.decodeFromString<ChargeSessionSummary>(raw)
        assertTrue(s.isLive)
        assertEquals(54.0, s.resolvedSocEnd!!, 1e-6)
        assertEquals(24.0, s.resolvedSocDelta!!, 1e-6)
        assertEquals(30.0, s.resolvedEnergyKwh!!, 1e-6)
        assertEquals(1800L, s.durationSeconds)
        assertEquals(60.0, s.resolvedAveragePowerKw!!, 1e-6)
        assertEquals(148.5, s.resolvedPeakPowerKw!!, 1e-6)
        assertEquals(70.0, s.rangeAddedMiles!!, 1e-3)
        assertEquals(12.50, s.resolvedCostUsd!!, 1e-6)
        assertEquals("dc_fast", s.resolvedChargerType)
    }

    @Test
    fun `derives duration from started_at and ended_at and reads estimated_cost_usd for completed sessions`() {
        val raw = """
            {
              "id": "sess-hist-1",
              "started_at": "2026-04-01T08:00:00Z",
              "ended_at": "2026-04-01T09:30:00Z",
              "soc_start": 40.0,
              "soc_end": 70.0,
              "total_energy_kwh": 36.0,
              "estimated_cost_usd": 5.40,
              "range_added_mi": 82.0,
              "charger_type": "ac"
            }
        """.trimIndent()

        val s = json.decodeFromString<ChargeSessionSummary>(raw)
        assertEquals(5400L, s.durationSeconds)
        assertEquals(36.0, s.resolvedEnergyKwh!!, 1e-6)
        assertEquals(24.0, s.resolvedAveragePowerKw!!, 1e-6)
        assertEquals(24.0, s.resolvedPeakPowerKw!!, 1e-6)
        assertEquals(5.40, s.resolvedCostUsd!!, 1e-6)
        assertEquals(82.0, s.rangeAddedMiles!!, 1e-6)
    }

    @Test
    fun `handles genuinely empty fields safely without crashing or fabricating values`() {
        val raw = """{ "id": "sess-empty" }"""
        val s = json.decodeFromString<ChargeSessionSummary>(raw)
        assertNull(s.resolvedEnergyKwh)
        assertNull(s.resolvedCostUsd)
        assertNull(s.resolvedAveragePowerKw)
        assertNull(s.resolvedPeakPowerKw)
        assertNull(s.durationSeconds)
        assertNull(s.resolvedSocDelta)
        assertEquals("—", UnitConverter.formatEnergy(s.resolvedEnergyKwh, fallback = "—"))
        assertEquals("—", UnitConverter.formatCurrency(s.resolvedCostUsd, fallback = "—"))
    }
}
