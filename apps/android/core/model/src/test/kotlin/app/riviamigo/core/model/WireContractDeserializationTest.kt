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
}
