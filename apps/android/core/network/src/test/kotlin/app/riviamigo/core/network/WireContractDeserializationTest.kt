package app.riviamigo.core.network

import app.riviamigo.core.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Kotlinx Serialization DTOs against exact JSON payloads emitted by the Rust API (`apps/api`).
 */
class WireContractDeserializationTest {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Test
    fun decodesChartManagerEntryList() {
        val raw = """
            [
              {
                "effective": {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "ownerId": null,
                  "slug": "soc-history",
                  "name": "State of Charge History",
                  "description": "Battery SoC over time",
                  "isDefault": true,
                  "isLocked": false,
                  "isEnabled": true,
                  "config": {
                    "schemaVersion": 1,
                    "placements": [{"dashboardSlug": "battery"}, {"dashboardSlug": "dashboard"}]
                  },
                  "baselineRevision": 5,
                  "createdAt": "2026-01-01T00:00:00Z",
                  "updatedAt": "2026-01-02T00:00:00Z"
                },
                "systemBase": null,
                "personalOverride": null,
                "origin": "system",
                "permissions": {
                  "read": true, "edit": false, "duplicate": true, "reset": false,
                  "restore": false, "delete": false, "lock": false
                }
              }
            ]
        """.trimIndent()
        val entries = json.decodeFromString<List<ChartManagerEntry>>(raw)
        assertEquals(1, entries.size)
        val record = entries.first().toChartRecord()
        assertEquals("soc-history", record.slug)
        assertEquals(listOf("battery", "dashboard"), record.placements)
        assertTrue(record.isBundled)
        assertTrue(record.enabled)
    }

    @Test
    fun decodesCreateApiKeyResponse() {
        val raw = """
            {
              "key": "rmk_live_secret_token_123",
              "record": {
                "id": "22222222-2222-2222-2222-222222222222",
                "vehicle_id": "33333333-3333-3333-3333-333333333333",
                "name": "Home Assistant",
                "access_level": "read",
                "access_level_state": "supported",
                "created_at": "2026-05-01T10:00:00Z",
                "last_used_at": null,
                "expires_at": "2026-07-30T10:00:00Z",
                "revoked_at": null,
                "expiry_state": "active",
                "rotated_from_id": null
              }
            }
        """.trimIndent()
        val created = json.decodeFromString<CreatedApiKeyResponse>(raw)
        assertEquals("rmk_live_secret_token_123", created.secret)
        assertEquals("Home Assistant", created.record.name)
        assertFalse(created.record.isRevoked)
    }

    @Test
    fun decodesBackupOverviewAndPreflightPlan() {
        val overviewRaw = """
            {
              "settings": {
                "enabled": true,
                "frequency": "daily",
                "run_at": "03:00",
                "timezone": "America/Los_Angeles",
                "retention_count": 14,
                "local_enabled": true,
                "s3_enabled": true,
                "target_type": "s3",
                "endpoint": "https://s3.example.com",
                "region": "us-west-2",
                "bucket": "riviamigo-backups",
                "prefix": "prod/",
                "has_secret_key": true
              },
              "recent_runs": [
                {
                  "id": "44444444-4444-4444-4444-444444444444",
                  "trigger": "manual",
                  "status": "succeeded",
                  "phase": "complete",
                  "progress_percent": 100
                }
              ],
              "artifacts": [
                {
                  "id": "55555555-5555-5555-5555-555555555555",
                  "storage_type": "local",
                  "file_name": "riviamigo-2026-05-01.tar.gz",
                  "storage_path": "/backups/riviamigo-2026-05-01.tar.gz",
                  "size_bytes": 1048576,
                  "checksum_sha256": "abc123",
                  "created_at": "2026-05-01T03:00:00Z"
                }
              ],
              "runtime_readiness": {
                "pg_dump_available": true,
                "run_now_allowed": true,
                "restore_automation_available": true
              }
            }
        """.trimIndent()
        val status = json.decodeFromString<BackupStatusResponse>(overviewRaw)
        assertTrue(status.scheduledEnabled)
        assertEquals("daily", status.schedule)
        assertEquals("03:00", status.runTime)
        assertEquals(14, status.retentionCount)
        assertEquals(1, status.artifacts.size)
        assertEquals("riviamigo-2026-05-01.tar.gz", status.artifacts.first().resolvedFilename)
        assertEquals("local", status.artifacts.first().resolvedLocation)

        val preflightRaw = """
            {
              "plan": {
                "plan_id": "plan-99",
                "package_checksum_sha256": "abc123",
                "package_format": "v2",
                "compatible": true,
                "pending_migrations": [],
                "warnings": ["Timezone differs"],
                "blocking_errors": []
              }
            }
        """.trimIndent()
        val pf = json.decodeFromString<RestorePreflightResponse>(preflightRaw)
        assertTrue(pf.isCompatible)
        assertEquals("plan-99", pf.resolvedPlanId)
        assertEquals("abc123", pf.resolvedChecksum)
        assertEquals(listOf("Timezone differs"), pf.resolvedWarnings)
    }

    @Test
    fun decodesExternalConnectionsAndMaintenanceJobs() {
        val extRaw = """
            {
              "can_manage": true,
              "connections": [
                {
                  "id": "basemap",
                  "name": "Map basemap",
                  "purpose": "Street context",
                  "data_shared": ["Requested map areas", "Server IP"],
                  "enabled": true,
                  "mode": "remote",
                  "request_count_today": 42,
                  "observed_health": "healthy",
                  "cache": { "entries": 12, "bytes": 4096, "persistent": true, "purgeable": true }
                }
              ]
            }
        """.trimIndent()
        val ext = json.decodeFromString<ExternalConnectionsResponse>(extRaw)
        assertTrue(ext.canManage)
        assertEquals(42L, ext.connections.first().requestCount)
        assertEquals(4096L, ext.connections.first().cacheBytes)

        val jobsRaw = """
            [
              {
                "kind": "recompute_charging_costs",
                "title": "Recalculate charging costs",
                "description": "Reprices sessions",
                "automatic": false,
                "schedule": null,
                "can_run": true,
                "status": null,
                "summary": null,
                "error": null
              }
            ]
        """.trimIndent()
        val jobs = json.decodeFromString<List<MaintenanceJobRecord>>(jobsRaw)
        assertEquals("idle", jobs.first().resolvedStatus)
        assertTrue(jobs.first().canRun)
    }

    @Test
    fun decodesAuthAdminAndUsersAndParkedEnergy() {
        val authRaw = """
            {
              "oidc_enabled": {"value": true, "source": "db", "locked": false},
              "password_login_enabled": {"value": true, "source": "default", "locked": false},
              "issuer_url": {"value": "https://sso.example.com", "source": "db", "locked": false},
              "public_base_url": {"value": "https://riviamigo.example.com", "source": "env", "locked": true},
              "client_id": {"value": "riviamigo", "source": "db", "locked": false},
              "client_secret": {"configured": true, "source": "db"},
              "button_label": {"value": "Sign in with Authelia", "source": "db", "locked": false},
              "scopes": {"value": "openid email profile", "source": "default", "locked": false},
              "token_auth_method": {"value": "auto", "source": "default", "locked": false},
              "auto_signup": {"value": false, "source": "default", "locked": false},
              "auto_link_verified_email": {"value": true, "source": "db", "locked": false},
              "oidc_auto_login": {"value": false, "source": "default", "locked": false},
              "allowed_email_domains": {"value": ["example.com"], "source": "db", "locked": false},
              "required_claim_name": {"value": null, "source": "default", "locked": false},
              "required_claim_value": {"value": null, "source": "default", "locked": false},
              "callback_url": "https://riviamigo.example.com/v1/auth/oidc/callback"
            }
        """.trimIndent()
        val authSettings = json.decodeFromString<AuthenticationAdminResponse>(authRaw).toSettings()
        assertTrue(authSettings.oidcEnabled)
        assertEquals("https://sso.example.com", authSettings.issuerUrl)
        assertTrue(authSettings.clientSecretConfigured)

        val usersRaw = """{"users":[{"id":"u1","email":"owner@example.com","role":"super_user","is_disabled":false,"vehicle_count":2}]}"""
        val users = json.decodeFromString<AdminUsersListResponse>(usersRaw).users
        assertEquals(1, users.size)
        assertEquals(2, users.first().vehicleCount)

        val parkedRaw = """
            {
              "vehicle_id": "v1",
              "source": "rivian_reported",
              "samples": [
                {"window": "since_parked", "source_at": "2026-05-01T12:00:00Z", "received_at": "2026-05-01T12:05:00Z", "duration_minutes": 180, "total_kwh": 0.9, "vehicle_systems_kwh": 0.6, "climate_kwh": 0.2, "gear_guard_kwh": 0.1, "outlets_kwh": 0.0, "total_range_impact_km": 3.2},
                {"window": "8h", "source_at": "2026-05-01T12:00:00Z", "received_at": "2026-05-01T12:05:00Z", "duration_minutes": 480, "total_kwh": 1.6, "vehicle_systems_kwh": 1.1, "climate_kwh": 0.3, "gear_guard_kwh": 0.2, "outlets_kwh": 0.0, "total_range_impact_km": 5.5},
                {"window": "24h", "source_at": "2026-05-01T12:00:00Z", "received_at": "2026-05-01T12:05:00Z", "duration_minutes": 1440, "total_kwh": 3.4, "vehicle_systems_kwh": 2.2, "climate_kwh": 0.7, "gear_guard_kwh": 0.5, "outlets_kwh": 0.0, "total_range_impact_km": 11.8}
              ]
            }
        """.trimIndent()
        val parked = json.decodeFromString<ParkedEnergyResponse>(parkedRaw)
        assertEquals(listOf("since_parked", "8h", "24h"), parked.samples.map { it.window })
    }

    @Test
    fun decodesEfficiencyWireContractsAndConvertsUnits() {
        val summaryRaw = """
            {
              "avg_wh_per_mi": 438.5,
              "total_miles": 1240.2,
              "efficiency_miles": 1190.0,
              "coverage_percent": 95.9,
              "p10_wh_per_mi": 370.0,
              "p90_wh_per_mi": 512.0
            }
        """.trimIndent()
        val summary = json.decodeFromString<EfficiencySummaryResponse>(summaryRaw)
        assertEquals(438.5, summary.avgEfficiencyWhMi!!, 0.001)
        assertEquals(370.0, summary.resolvedP10WhMi!!, 0.001)
        assertEquals(512.0, summary.resolvedP90WhMi!!, 0.001)
        assertEquals("2.28 mi/kWh", UnitConverter.formatEfficiencyFromWhPerMi(summary.avgEfficiencyWhMi, UnitPreferences()))
        assertEquals(
            "438 Wh/mi",
            UnitConverter.formatEfficiencyFromWhPerMi(summary.avgEfficiencyWhMi, UnitPreferences(efficiencyDisplay = "energy_per_distance")),
        )

        val byModeRaw = """
            [
              {"drive_mode": "all_purpose", "trip_count": 42, "total_miles": 910.4, "avg_wh_per_mi": 445.0},
              {"drive_mode": "conserve", "trip_count": 8, "total_miles": 329.8, "avg_wh_per_mi": 390.0}
            ]
        """.trimIndent()
        val modes = json.decodeFromString<List<EfficiencyByModePoint>>(byModeRaw)
        assertEquals(2, modes.size)
        assertEquals(445.0, modes[0].resolvedEfficiencyWhMi!!, 0.001)
        assertEquals(42, modes[0].tripCount)

        val trendRaw = """
            [
              {"ts": "2026-05-01T14:00:00Z", "trip_efficiency_wh_mi": 420.0, "rolling_24h_wh_mi": 432.0}
            ]
        """.trimIndent()
        val trend = json.decodeFromString<List<TimeSeriesPoint>>(trendRaw)
        assertEquals(420.0, trend.first().tripEfficiencyWhMi!!, 0.001)
        assertEquals(432.0, trend.first().resolvedValue!!, 0.001)
        assertEquals("2026-05-01T14:00:00Z", trend.first().resolvedTimestamp)

        val vsTempRaw = """
            [
              {"temp_c_low": 10.0, "temp_c_high": 15.0, "avg_efficiency_wh_mi": 462.5, "trip_count": 12, "total_miles": 210.0, "avg_speed_mph": 41.2}
            ]
        """.trimIndent()
        val vsTemp = json.decodeFromString<List<TimeSeriesPoint>>(vsTempRaw)
        assertEquals(462.5, vsTemp.first().resolvedValue!!, 0.001)
        assertEquals(10.0, vsTemp.first().tempCLow!!, 0.001)
        assertEquals(15.0, vsTemp.first().tempCHigh!!, 0.001)
    }
}
