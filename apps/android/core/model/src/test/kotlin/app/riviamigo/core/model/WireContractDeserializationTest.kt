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

    @Test
    fun `decodes R2 Parallax closures, windows, climate fields and mergeDelta preserves them`() {
        val raw = """
            {
              "vehicle_id": "veh-r2",
              "battery_level": 64.0,
              "range_miles": 198.0,
              "gear": "D",
              "speed_mph": 42.0,
              "doors_locked": true,
              "closure_frunk_closed": true,
              "closure_liftgate_closed": false,
              "closure_charge_port_closed": true,
              "window_fl_closed": true,
              "window_fr_closed": true,
              "window_rl_closed": true,
              "window_rr_closed": true,
              "window_rear_closed": false,
              "cabin_precon_status": "active",
              "cabin_precon_type": "preconditioning",
              "pet_mode_temp_ok": true,
              "pet_mode_active": true,
              "seat_fl_heat": 3,
              "steering_wheel_heat": 1,
              "defrost_active": "front"
            }
        """.trimIndent()

        val initial = json.decodeFromString<VehicleStatus>(raw)
        assertTrue(initial.isDriving)
        assertEquals(false, initial.allWindowsClosed)
        assertEquals(listOf("Rear"), initial.openWindowLabels)
        assertTrue(initial.isPreconditioningActive)
        assertEquals(true, initial.isPetModeActive)
        assertEquals(true, initial.isDefrostActive)
        assertTrue(initial.anySeatClimateActive)

        val delta = VehicleStatus(
            batteryLevel = 62.5,
            windowRearClosed = true,
            closureLiftgateClosed = true,
            gear = "P",
            speedMph = 0.0,
        )
        val merged = initial.mergeDelta(delta)
        assertEquals(62.5, merged.batteryLevel!!, 1e-6)
        assertEquals(true, merged.allWindowsClosed)
        assertTrue(merged.openWindowLabels.isEmpty())
        assertEquals("preconditioning", merged.cabinPreconType)
        assertFalse(merged.isDriving)
    }

    @Test
    fun `humanizes telemetry strings without leaving underscores`() {
        val cases = mapOf(
            "all_purpose" to "All-Purpose",
            "dc_fast" to "DC Fast",
            "off_road_all_terrain" to "Off-Road All-Terrain",
            "chrgr_sts_connected_charging" to "Charging",
            "saved_place" to "Saved Place",
            "RIVIAMIGO_SETUP_TOKEN" to "Riviamigo Setup Token",
            "rear_window_open" to "Rear Window Open",
        )
        cases.forEach { (raw, expected) ->
            val formatted = TelemetryLabelFormatter.humanize(raw)
            assertEquals("Mismatch for $raw", expected, formatted)
            assertFalse("Formatted label '$formatted' must not contain underscores", '_' in formatted)
        }
        assertEquals("Drive", TelemetryLabelFormatter.formatGearLabel("D"))
        assertEquals("Park", TelemetryLabelFormatter.formatGearLabel("park"))
        assertEquals("D", TelemetryLabelFormatter.formatGearShort("drive"))
    }

    @Test
    fun `computes ChargeSessionSummary resolvedAveragePowerKw when avg field absent`() {
        val raw = """
            {
              "id": "sess-avg",
              "started_at": "2026-12-08T01:00:00Z",
              "kwh_added": 60.0,
              "duration_minutes": 30.0,
              "max_charge_rate_kw": 200.0
            }
        """.trimIndent()
        val summary = json.decodeFromString<ChargeSessionSummary>(raw)
        assertEquals(120.0, summary.resolvedAveragePowerKw!!, 1e-3)
    }

    @Test
    fun `condenses full addresses for cards while preserving saved names`() {
        assertEquals("Home", TelemetryLabelFormatter.compactLocationLabel("Home"))
        assertEquals(
            "Target, Mountain View",
            TelemetryLabelFormatter.compactLocationLabel("Target, 555 Showers Dr, Mountain View, CA 94040, USA"),
        )
        assertEquals(
            "Amphitheatre Pkwy, Mountain View",
            TelemetryLabelFormatter.compactLocationLabel("1600 Amphitheatre Pkwy, Mountain View, CA 94043, United States"),
        )
        assertEquals(
            "Mountain View, CA",
            TelemetryLabelFormatter.compactLocationLabel("Mountain View, CA 94043, USA"),
        )
        assertEquals(
            "Location unavailable",
            TelemetryLabelFormatter.compactLocationLabel("   "),
        )
    }

    @Test
    fun `decodes TripSummary coordinates and compact labels`() {
        val raw = """
            {
              "id": "trip-coords",
              "started_at": "2026-12-08T10:00:00Z",
              "start_address": "1600 Amphitheatre Pkwy, Mountain View, CA 94043, United States",
              "end_address": "Target, 555 Showers Dr, Mountain View, CA 94040, USA",
              "start_lat": 37.4220,
              "start_lng": -122.0841,
              "end_lat": 37.4021,
              "end_lng": -122.1095
            }
        """.trimIndent()
        val trip = json.decodeFromString<TripSummary>(raw)
        assertEquals(37.4220, trip.startLat!!, 1e-6)
        assertEquals(-122.0841, trip.startLng!!, 1e-6)
        assertEquals(37.4021, trip.endLat!!, 1e-6)
        assertEquals(-122.1095, trip.endLng!!, 1e-6)
        assertEquals("Amphitheatre Pkwy, Mountain View", trip.compactStartLabel)
        assertEquals("Target, Mountain View", trip.compactEndLabel)
        assertEquals(
            "1600 Amphitheatre Pkwy, Mountain View, CA 94043, United States",
            trip.startLabel,
        )
    }

    @Test
    fun `decodes ChargeSessionSummary source coordinates, cost overrides, and compact location`() {
        val raw = """
            {
              "id": "sess-loc",
              "started_at": "2026-12-08T01:00:00Z",
              "location_name": "Rivian Adventure Network, 2400 El Camino Real, Mountain View, CA 94040, USA",
              "source_location_lat": 37.4012,
              "source_location_lng": -122.1120,
              "estimated_cost_usd": 24.50,
              "rivian_paid_total": 26.75,
              "cost_override_usd": 25.00
            }
        """.trimIndent()
        val session = json.decodeFromString<ChargeSessionSummary>(raw)
        assertEquals(37.4012, session.resolvedLat!!, 1e-6)
        assertEquals(-122.1120, session.resolvedLng!!, 1e-6)
        assertEquals(25.00, session.resolvedCostUsd!!, 1e-6)
        assertEquals("Rivian Adventure Network, Mountain View", session.compactLocation)
        assertEquals(
            "Rivian Adventure Network, 2400 El Camino Real, Mountain View, CA 94040, USA",
            session.displayLocation,
        )
    }

    @Test
    fun `decodes phantom drain and battery mileage TimeSeriesPoint payloads`() {
        val drainRaw = """
            {
              "day": "2026-12-07",
              "total_soc_lost": 2.4,
              "avg_drain_rate": 0.12,
              "hours_parked": 20.0
            }
        """.trimIndent()
        val drainPoint = json.decodeFromString<TimeSeriesPoint>(drainRaw)
        assertEquals("2026-12-07", drainPoint.resolvedTimestamp)
        assertEquals(2.4, drainPoint.resolvedValue!!, 1e-6)
        assertEquals(0.12, drainPoint.avgDrainRate!!, 1e-6)
        assertEquals(20.0, drainPoint.hoursParked!!, 1e-6)

        val mileageRaw = """
            {
              "ts": "2026-12-08T00:00:00Z",
              "odometer_mi": 15240.0,
              "usable_kwh": 131.5,
              "projected_max_range_mi": 328.0,
              "capacity_pct": 97.4,
              "range_mi": 240.0
            }
        """.trimIndent()
        val mileagePoint = json.decodeFromString<TimeSeriesPoint>(mileageRaw)
        assertEquals("2026-12-08T00:00:00Z", mileagePoint.resolvedTimestamp)
        assertEquals(131.5, mileagePoint.usableKwh!!, 1e-6)
        assertEquals(328.0, mileagePoint.projectedMaxRangeMi!!, 1e-6)
        assertEquals(97.4, mileagePoint.capacityPct!!, 1e-6)
    }

    @Test
    fun `decodes ChargingSummaryResponse weekly rows and ChargingChartSeriesResponse daily rows`() {
        val summaryRaw = """
            {
              "total_sessions": 4,
              "total_kwh_added": 182.5,
              "weekly": [
                { "week_start": "2026-12-01", "kwh": 95.0, "cost_usd": 18.2, "sessions": 2 }
              ]
            }
        """.trimIndent()
        val summary = json.decodeFromString<ChargingSummaryResponse>(summaryRaw)
        assertEquals(1, summary.weekly.size)
        assertEquals("2026-12-01", summary.weekly[0].weekStart)
        assertEquals(95.0, summary.weekly[0].resolvedEnergyKwh, 1e-6)
        assertEquals(2, summary.weekly[0].sessions)

        val seriesRaw = """
            {
              "daily": [
                { "day_local": "2026-12-07", "day_start": "2026-12-07T00:00:00Z", "total_energy_kwh": 42.3, "session_count": 1 }
              ]
            }
        """.trimIndent()
        val series = json.decodeFromString<ChargingChartSeriesResponse>(seriesRaw)
        assertEquals(1, series.daily.size)
        assertEquals("2026-12-07", series.daily[0].dayLocal)
        assertEquals(42.3, series.daily[0].totalEnergyKwh, 1e-6)
    }

    @Test
    fun `returns accessible No data fallback without stray units for missing metrics`() {
        assertEquals(UnitConverter.NO_DATA, UnitConverter.formatDistance(null))
        assertEquals(UnitConverter.NO_DATA, UnitConverter.formatSpeed(null))
        assertEquals(UnitConverter.NO_DATA, UnitConverter.formatTemperature(null))
        assertEquals(UnitConverter.NO_DATA, UnitConverter.formatPressure(null))
        val nullSpeed = UnitConverter.formatSpeedParts(null)
        assertEquals(UnitConverter.NO_DATA, nullSpeed.value)
        assertEquals("", nullSpeed.unit)
        assertEquals("65 mph", UnitConverter.formatSpeed(65.0))
    }

    @Test
    fun `guarantees ChargeSessionSummary peak power is never lower than average power`() {
        val invertedRaw = """
            {
              "id": "cs-1",
              "started_at": "2026-12-08T01:00:00Z",
              "ended_at": "2026-12-08T02:00:00Z",
              "duration_minutes": 60.0,
              "energy_added_kwh": 11.4,
              "max_charge_rate_kw": 7.9
            }
        """.trimIndent()
        val inverted = json.decodeFromString<ChargeSessionSummary>(invertedRaw)
        assertEquals(11.4, inverted.resolvedAveragePowerKw!!, 1e-6)
        assertEquals(11.4, inverted.resolvedPeakPowerKw!!, 1e-6)

        val normalRaw = """
            {
              "id": "cs-2",
              "started_at": "2026-12-08T01:00:00Z",
              "ended_at": "2026-12-08T01:30:00Z",
              "duration_minutes": 30.0,
              "energy_added_kwh": 60.0,
              "max_charge_rate_kw": 212.5
            }
        """.trimIndent()
        val normal = json.decodeFromString<ChargeSessionSummary>(normalRaw)
        assertEquals(120.0, normal.resolvedAveragePowerKw!!, 1e-6)
        assertEquals(212.5, normal.resolvedPeakPowerKw!!, 1e-6)
    }

    @Test
    fun `maps VehicleStatus preconditioning status to clean human-readable labels`() {
        val userSelected = json.decodeFromString<VehicleStatus>(
            """{ "cabin_precon_status": "on", "cabin_precon_type": "USER_SELECTED" }""",
        )
        assertEquals("Climate: Manual", userSelected.resolvedPreconditioningLabel)

        val scheduled = json.decodeFromString<VehicleStatus>(
            """{ "cabin_precon_status": "SCHEDULED" }""",
        )
        assertEquals("Scheduled Climate", scheduled.resolvedPreconditioningLabel)

        val off = json.decodeFromString<VehicleStatus>(
            """{ "cabin_precon_status": "off", "cabin_precon_type": "USER_SELECTED" }""",
        )
        assertEquals(null, off.resolvedPreconditioningLabel)

        val activeOnly = json.decodeFromString<VehicleStatus>(
            """{ "cabin_precon_status": "active" }""",
        )
        assertEquals("Preconditioning", activeOnly.resolvedPreconditioningLabel)
    }
}
