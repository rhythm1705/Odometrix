package app.riviamigo.core.data

import app.riviamigo.core.model.CanonicalTelemetryFrame
import app.riviamigo.core.model.ProviderKind
import app.riviamigo.core.model.TelemetryBatchResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Obd2AndClientPushTest {
    @Test
    fun `parses elm327 mode 01 hex responses into canonical SI frame`() {
        val frame = Obd2FrameParser.buildFrame(
            vehicleId = "22222222-2222-2222-2222-222222222222",
            recordedAt = "2026-12-13T18:05:00Z",
            pidResponses = mapOf(
                "010D" to "41 0D 5A",          // 90 km/h -> 25.0 m/s
                "012F" to "41 2F 80",          // 128/255 * 100 ~= 50.196%
                "0142" to "41 42 35 20",       // (0x35*256 + 0x20)/1000 = 13.600 V
                "0146" to "41 46 3C",          // 60 - 40 = 20.0 C
                "01A6" to "41 A6 00 01 86 A0", // 100000 / 10 = 10000.0 km
                "010C" to "41 0C 1A F8",       // (0x1A*256 + 0xF8)/4 = 1726.0 RPM
                "0105" to "41 05 78",          // 120 - 40 = 80.0 C
            ),
            provider = ProviderKind.BLE_OBD2,
        )

        assertEquals(25.0, frame.speedMps!!, 1e-4)
        assertEquals(50.196, frame.primaryEnergyPct!!, 1e-2)
        assertEquals(13.6, frame.battery12vV!!, 1e-4)
        assertEquals(20.0, frame.ambientTempC!!, 1e-4)
        assertEquals(10_000.0, frame.odometerKm!!, 1e-4)
        assertEquals("1726.0", frame.rawExtra["engine_rpm"])
        assertEquals("80.0", frame.rawExtra["coolant_temp_c"])
    }

    @Test
    fun `client push sync engine batches uploads and retains frames on failure`() = runTest {
        var shouldFail = true
        val uploadedBatches = mutableListOf<Int>()
        val engine = ClientPushSyncEngine(maxBufferedFrames = 5) { vehicleId, frames ->
            if (shouldFail) {
                throw IllegalStateException("offline")
            }
            uploadedBatches += frames.size
            TelemetryBatchResponse(
                vehicleId = vehicleId,
                acceptedFrames = frames.size,
                persistedFrames = frames.size,
                latestRecordedAt = frames.last().recordedAt,
            )
        }

        repeat(4) { idx ->
            engine.enqueue(
                CanonicalTelemetryFrame(
                    vehicleId = "veh-1",
                    recordedAt = "2026-12-13T18:0$idx:00Z",
                ),
            )
        }
        assertEquals(4, engine.pendingCount())

        val failed = runCatching { engine.flush("veh-1", batchSize = 2) }
        assertTrue(failed.isFailure)
        assertEquals(4, engine.pendingCount())

        shouldFail = false
        val result = engine.flush("veh-1", batchSize = 2)
        assertEquals(listOf(2, 2), uploadedBatches)
        assertEquals(4, result.uploadedFrames)
        assertEquals(4, result.persistedFrames)
        assertEquals(0, result.remainingFrames)
        assertEquals("2026-12-13T18:03:00Z", result.latestRecordedAt)
    }
}
