package app.odometrix.core.data

import app.odometrix.core.model.CanonicalTelemetryFrame
import app.odometrix.core.model.ProviderKind

/**
 * Pure Kotlin ELM327 / OBD-II Mode 01 parser for BLE dongles (cars & Euro-5 6-pin motorcycles)
 * producing canonical SI-metric [CanonicalTelemetryFrame]s.
 */
object Obd2FrameParser {
    private val HEX_TOKEN_REGEX = Regex("[0-9A-Fa-f]{2}")

    fun parsePayloadBytes(rawResponse: String, expectedPidByte: Int): List<Int>? {
        val tokens = HEX_TOKEN_REGEX.findAll(rawResponse)
            .map { it.value.toInt(16) }
            .toList()
        for (i in 0 until tokens.size - 1) {
            if (tokens[i] == 0x41 && tokens[i + 1] == expectedPidByte) {
                return tokens.subList(i + 2, tokens.size)
            }
        }
        return null
    }

    fun parseSpeedMps(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x0D) ?: return null
        val kmh = bytes.firstOrNull()?.toDouble() ?: return null
        return kmh / 3.6
    }

    fun parseFuelLevelPct(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x2F) ?: return null
        val a = bytes.firstOrNull()?.toDouble() ?: return null
        return (100.0 * a) / 255.0
    }

    fun parseControlModuleVoltage(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x42) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] * 256) + bytes[1]) / 1000.0
    }

    fun parseAmbientTempC(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x46) ?: return null
        val a = bytes.firstOrNull() ?: return null
        return a - 40.0
    }

    fun parseOdometerKm(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0xA6) ?: return null
        if (bytes.size < 4) return null
        val rawTenths = (bytes[0].toLong() shl 24) or
            (bytes[1].toLong() shl 16) or
            (bytes[2].toLong() shl 8) or
            bytes[3].toLong()
        return rawTenths / 10.0
    }

    fun parseEngineRpm(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x0C) ?: return null
        if (bytes.size < 2) return null
        return ((bytes[0] * 256) + bytes[1]) / 4.0
    }

    fun parseCoolantTempC(rawResponse: String): Double? {
        val bytes = parsePayloadBytes(rawResponse, 0x05) ?: return null
        val a = bytes.firstOrNull() ?: return null
        return a - 40.0
    }

    fun buildFrame(
        vehicleId: String,
        recordedAt: String,
        pidResponses: Map<String, String>,
        provider: ProviderKind = ProviderKind.BLE_OBD2,
    ): CanonicalTelemetryFrame {
        val normalized = pidResponses.entries.associate { (k, v) ->
            k.trim().uppercase() to v
        }
        val extra = buildMap {
            normalized["010C"]?.let(::parseEngineRpm)?.let { put("engine_rpm", it.toString()) }
            normalized["0105"]?.let(::parseCoolantTempC)?.let { put("coolant_temp_c", it.toString()) }
        }
        return CanonicalTelemetryFrame(
            vehicleId = vehicleId,
            recordedAt = recordedAt,
            sourceProvider = provider,
            primaryEnergyPct = normalized["012F"]?.let(::parseFuelLevelPct),
            odometerKm = normalized["01A6"]?.let(::parseOdometerKm),
            speedMps = normalized["010D"]?.let(::parseSpeedMps),
            ambientTempC = normalized["0146"]?.let(::parseAmbientTempC),
            battery12vV = normalized["0142"]?.let(::parseControlModuleVoltage),
            rawExtra = extra,
        )
    }
}
