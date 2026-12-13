package app.odometrix.core.maps

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.odometrix.core.designsystem.RiviamigoTokens
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.pow

@Immutable
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
)

/**
 * Decodes Google/Mapbox encoded polylines (precision 5 or 6) sent by `/v1/vehicles/live` navigation frames.
 */
object PolylineDecoder {
    fun decode(encoded: String, precision: Int = 5): List<GeoPoint> {
        if (encoded.isEmpty()) return emptyList()
        val factor = 10.0.pow(precision)
        val result = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var shift = 0
            var b: Int
            var dLat = 0
            do {
                if (index >= encoded.length) break
                b = encoded[index++].code - 63
                dLat = dLat or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lat += if (dLat and 1 != 0) (dLat shr 1).inv() else (dLat shr 1)

            shift = 0
            var dLng = 0
            do {
                if (index >= encoded.length) break
                b = encoded[index++].code - 63
                dLng = dLng or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lng += if (dLng and 1 != 0) (dLng shr 1).inv() else (dLng shr 1)

            result.add(GeoPoint(lat / factor, lng / factor))
        }
        return result
    }
}

/**
 * Port of `packages/ui/src/lib/basemapTheme.ts` (`Follow appearance`):
 * Recolors OpenFreeMap vector basemap style JSON layers by layer type & OpenMapTiles `source-layer`
 * so maps match Classic, RAD, and Custom Theme Studio palettes in both light and dark mode.
 */
object BasemapThemeTransformer {

    fun mapGround(tokens: RiviamigoTokens): Color =
        if (tokens.isDark) tokens.bgSurface else lerp(tokens.bgSurface, tokens.bgElevated, 0.5f)

    fun waterTint(tokens: RiviamigoTokens): Color =
        lerp(mapGround(tokens), tokens.statusInfo, if (tokens.isDark) 0.24f else 0.18f)

    fun parkTint(tokens: RiviamigoTokens): Color =
        lerp(mapGround(tokens), tokens.statusPositive, if (tokens.isDark) 0.16f else 0.14f)

    fun roadFill(tokens: RiviamigoTokens): Color =
        lerp(mapGround(tokens), tokens.textPrimary, if (tokens.isDark) 0.16f else 0.12f)

    fun labelColor(tokens: RiviamigoTokens): Color = tokens.textSecondary

    fun toCssHex(color: Color): String =
        "#%02X%02X%02X".format(
            (color.red * 255f).toInt().coerceIn(0, 255),
            (color.green * 255f).toInt().coerceIn(0, 255),
            (color.blue * 255f).toInt().coerceIn(0, 255),
        )

    fun transformOpenFreeMapStyleJson(styleJson: String, tokens: RiviamigoTokens): String {
        val root = runCatching { Json.parseToJsonElement(styleJson).jsonObject }.getOrNull()
            ?: return styleJson
        val layers = root["layers"]?.jsonArray ?: return styleJson
        val groundHex = toCssHex(mapGround(tokens))
        val waterHex = toCssHex(waterTint(tokens))
        val parkHex = toCssHex(parkTint(tokens))
        val roadHex = toCssHex(roadFill(tokens))
        val textHex = toCssHex(labelColor(tokens))

        val transformedLayers = JsonArray(
            layers.map { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (id.startsWith("trip-")) return@map el
                val type = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val sourceLayer = obj["source-layer"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val paint = obj["paint"]?.jsonObject?.toMutableMap() ?: mutableMapOf()
                when {
                    type == "background" -> paint["background-color"] = JsonPrimitive(groundHex)
                    sourceLayer == "water" || sourceLayer == "waterway" -> {
                        if (type == "fill") paint["fill-color"] = JsonPrimitive(waterHex)
                        if (type == "line") paint["line-color"] = JsonPrimitive(waterHex)
                    }
                    sourceLayer in setOf("park", "landuse", "landcover") -> {
                        if (type == "fill") paint["fill-color"] = JsonPrimitive(parkHex)
                    }
                    sourceLayer == "transportation" && type == "line" -> {
                        paint["line-color"] = JsonPrimitive(roadHex)
                    }
                    type == "symbol" -> {
                        paint["text-color"] = JsonPrimitive(textHex)
                        paint["text-halo-color"] = JsonPrimitive(groundHex)
                        paint["text-halo-width"] = JsonPrimitive(1.75)
                    }
                }
                JsonObject(obj.toMutableMap().apply { put("paint", JsonObject(paint)) })
            },
        )
        return JsonObject(root.toMutableMap().apply { put("layers", transformedLayers) }).toString()
    }
}
