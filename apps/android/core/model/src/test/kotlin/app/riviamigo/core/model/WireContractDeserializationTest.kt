package app.riviamigo.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireContractDeserializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun `decodes real apps_api vehicles list payload with VehicleImages object and string renewal_state`() {
        val raw = """
            {
              "vehicles": [
                {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "user_id": "22222222-2222-2222-2222-222222222222",
                  "rivian_vehicle_id": "01-12345",
                  "is_demo": false,
                  "vin": "7PDSGABA0PN000001",
                  "model": "R1S",
                  "year": 2024,
                  "trim": "Dual Max",
                  "display_name": "Forest R1S",
                  "membership_role": "owner",
                  "collection_paused": false,
                  "renewal_state": "healthy",
                  "images": {
                    "all": [
                      {
                        "placement": "overhead",
                        "design": "dark",
                        "size": "large",
                        "resolution": "hdpi",
                        "url": "/v1/vehicle-image-cache/11111111/abc"
                      }
                    ],
                    "cache": {
                      "status": "ready",
                      "asset_count": 4,
                      "ready_asset_count": 4
                    },
                    "overhead": {
                      "dark": "/v1/vehicle-image-cache/11111111/overhead-dark",
                      "light": "/v1/vehicle-image-cache/11111111/overhead-light"
                    },
                    "side": {
                      "dark": "/v1/vehicle-image-cache/11111111/side-dark",
                      "light": "/v1/vehicle-image-cache/11111111/side-light"
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<VehiclesListResponse>(raw)
        assertEquals(1, parsed.vehicles.size)
        val v = parsed.vehicles.first()
        assertEquals("Forest R1S", v.effectiveName)
        assertEquals("healthy", v.renewalState)
        assertFalse(v.renewalRecommended)
        assertEquals("/v1/vehicle-image-cache/11111111/overhead-dark", v.images?.overhead?.dark)
    }

    @Test
    fun `decodes real ConnectResponse with requires_otp and RivianVehicleSummary`() {
        val raw = """
            {
              "status": "otp_required",
              "requires_otp": true,
              "challenge_id": "chal-123",
              "vehicle_id": null,
              "vehicles": [
                {"id": "riv-1", "name": "R1T", "vin": "7FC...", "model": "R1T", "model_year": 2025}
              ]
            }
        """.trimIndent()
        val parsed = json.decodeFromString<RivianConnectResponse>(raw)
        assertTrue(parsed.needsOtp)
        assertEquals("chal-123", parsed.challengeId)
        assertEquals("riv-1", parsed.vehicles.first().resolvedRivianId)
        assertEquals(2025, parsed.vehicles.first().resolvedYear)
    }

    @Test
    fun `decodes real VehicleStatus with object field_availability and top-level lat_lng`() {
        val raw = """
            {
              "vehicle_id": "11111111-1111-1111-1111-111111111111",
              "battery_level": 78.5,
              "range_miles": 241.0,
              "power_state": "sleep",
              "charger_state": "Disconnected",
              "speed_mph": 0.0,
              "latitude": 37.3861,
              "longitude": -122.0839,
              "odometer_miles": 14320.5,
              "tire_fl_psi": 48.0,
              "door_front_left_locked": true,
              "closure_frunk_closed": true,
              "alarm_active": false,
              "service_mode": false,
              "charger_derate_active": false,
              "is_online": true,
              "last_updated": "2026-12-08T04:00:00Z",
              "field_availability": {
                "battery_level": {
                  "ever_seen": true,
                  "last_seen_at": "2026-12-08T04:00:00Z",
                  "latest_event_at": "2026-12-08T04:00:00Z",
                  "availability": "current",
                  "reason_code": null
                }
              }
            }
        """.trimIndent()
        val status = json.decodeFromString<VehicleStatus>(raw)
        assertEquals(241.0, status.effectiveRangeMiles!!, 1e-6)
        assertEquals(14320.5, status.effectiveOdometerMiles!!, 1e-6)
        assertEquals(37.3861, status.resolvedLocation?.resolvedLat!!, 1e-6)
        assertEquals("current", status.fieldAvailability["battery_level"]?.availability)
    }

    @Test
    fun `decodes real charging dashboard config with visibility array and nested layout`() {
        val raw = """
            {
              "schemaVersion": 2,
              "controls": { "dateRange": true },
              "widgets": [
                {
                  "id": "w1",
                  "componentType": "custom",
                  "definitionId": "charging.connection",
                  "title": "Charging Connection",
                  "options": {},
                  "visibility": [{ "type": "vehicle-connection", "value": "plugged" }],
                  "layout": { "x": 6, "y": 0, "w": 6, "h": 6 }
                }
              ]
            }
        """.trimIndent()
        val cfg = json.decodeFromString<DashboardConfig>(raw)
        assertEquals(1, cfg.widgets.size)
        assertEquals("plugged", cfg.widgets.first().visibility.first().value)
        assertEquals(6, cfg.widgets.first().layout?.w)
    }

    @Test
    fun `decodes real ChargeSessionDetailResponse envelope with kwh_added, duration_minutes, max_charge_rate_kw and charge_rate_kw curve`() {
        val raw = """
            {
              "session": {
                "id": "sess-1",
                "vehicle_id": "veh-1",
                "started_at": "2026-12-08T01:00:00Z",
                "ended_at": "2026-12-08T01:42:00Z",
                "soc_start": 22.0,
                "soc_end": 80.0,
                "kwh_added": 78.4,
                "duration_minutes": 42.0,
                "max_charge_rate_kw": 212.5,
                "charger_type": "dc",
                "is_home": false,
                "is_public": true,
                "network_vendor": "rivian",
                "location_name": "Rivian Adventure Network",
                "estimated_cost_usd": 31.36,
                "cost_currency": "USD"
              },
              "curve": [
                { "ts": "2026-12-08T01:00:00Z", "soc": 22.0, "charge_rate_kw": 185.0 },
                { "ts": "2026-12-08T01:20:00Z", "soc": 55.0, "charge_rate_kw": 212.5 }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<ChargeSessionDetailResponse>(raw)
        assertEquals("sess-1", parsed.session.id)
        assertEquals(78.4, parsed.session.resolvedEnergyKwh!!, 1e-6)
        assertEquals(2520L, parsed.session.durationSeconds)
        assertEquals(212.5, parsed.session.resolvedPeakPowerKw!!, 1e-6)
        assertEquals("Rivian Adventure Network", parsed.session.displayLocation)
        assertEquals(2, parsed.curve.size)
        assertEquals(22.0, parsed.curve[0].resolvedSoc!!, 1e-6)
        assertEquals(185.0, parsed.curve[0].resolvedPowerKw!!, 1e-6)
    }

    @Test
    fun `decodes real TripDetailResponse with duration_seconds and columnar samples`() {
        val raw = """
            {
              "trip": {
                "id": "trip-1",
                "started_at": "2026-12-08T10:00:00Z",
                "ended_at": "2026-12-08T10:30:00Z",
                "distance_miles": 25.0,
                "duration_seconds": 1800,
                "energy_used_kwh": 10.0,
                "efficiency_wh_mi": 400.0,
                "soc_start": 80.0,
                "soc_end": 72.0
              },
              "samples": {
                "elapsed_s": [0.0, 60.0],
                "lat": [37.3861, 37.3900],
                "lng": [-122.0839, -122.0800],
                "speed_mph": [45.0, 55.0],
                "power_kw": [20.0, 28.0]
              }
            }
        """.trimIndent()

        val parsed = json.decodeFromString<TripDetailResponse>(raw)
        assertEquals(1800L, parsed.trip.durationSeconds)
        assertEquals(50.0, parsed.trip.resolvedAvgSpeedMph!!, 1e-6)
        val track = parsed.toTrackPoints()
        assertEquals(2, track.size)
        assertEquals(55.0, track[1].speedMph!!, 1e-6)
    }

    @Test
    fun `decodes real VehicleHealthResponse with nullable software version, tires, and closures`() {
        val raw = """
            {
              "vehicle_id": "veh-1",
              "current_software_version": "2026.14.0",
              "thermal_events_30d": 0,
              "tires": {
                "tire_fl_psi": 48.0,
                "tire_fr_psi": 48.5,
                "tire_rl_psi": 47.5,
                "tire_rr_psi": 48.0,
                "tire_fl_status": "OK"
              },
              "closures": {
                "closure_frunk_closed": true,
                "closure_liftgate_closed": true,
                "door_front_left_closed": true
              },
              "software_history": [
                { "version": "2026.14.0", "installed_at": "2026-12-01T00:00:00Z" },
                { "version": null, "first_seen_at": "2026-11-01T00:00:00Z" }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString<VehicleHealthResponse>(raw)
        assertEquals("2026.14.0", parsed.currentSoftwareVersion)
        assertEquals(48.0, parsed.tires?.tireFlPsi!!, 1e-6)
        assertEquals(true, parsed.closures?.closureFrunkClosed)
        assertEquals(2, parsed.softwareHistory.size)
        assertEquals(null, parsed.softwareHistory[1].version)
    }

    @Test
    fun `decodes real OwnershipResponse with settings and monthly usage payload`() {
        val raw = """
            {
              "vehicle_id": "veh-1",
              "can_edit": true,
              "settings": {
                "purchase_price_usd": 84500.0,
                "resale_value_usd": 62000.0,
                "insurance_monthly_usd": 195.0,
                "projection_years": 5
              },
              "usage": {
                "odometer_mi": 15240.0,
                "tracked_from": "2026-01-01",
                "tracked_to": "2026-12-01",
                "months": [
                  { "month": "2026-11", "miles": 1120.0, "charged_kwh": 460.0, "charging_cost_usd": 78.2 }
                ]
              }
            }
        """.trimIndent()

        val parsed = json.decodeFromString<OwnershipResponse>(raw)
        assertTrue(parsed.isEffectivelyConfigured)
        assertEquals(84500.0, parsed.resolvedPurchasePrice!!, 1e-6)
        assertEquals(62000.0, parsed.resolvedResaleValue!!, 1e-6)
        assertEquals(15240.0, parsed.resolvedOdometer, 1e-6)
        assertEquals(1, parsed.usage?.months?.size)
    }
}
