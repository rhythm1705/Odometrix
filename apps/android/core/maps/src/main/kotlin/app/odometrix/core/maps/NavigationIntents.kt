package app.odometrix.core.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Launches the Android system app chooser for `geo:` URIs so the user can open any
 * map pin, address, charger, trip origin/destination, or parked location in their
 * preferred navigation app (Google Maps, Waze, OsmAnd, Organic Maps, etc.).
 */
object NavigationIntents {
    fun openLocation(
        context: Context,
        latitude: Double? = null,
        longitude: Double? = null,
        label: String? = null,
        query: String? = null,
    ) {
        val hasCoords = latitude != null && longitude != null &&
            (latitude != 0.0 || longitude != 0.0) &&
            latitude.isFinite() && longitude.isFinite()
        val cleanLabel = label?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("Unknown location", ignoreCase = true) }
            ?.let { app.odometrix.core.model.TelemetryLabelFormatter.compactLocationLabel(it, it) }
        val cleanQuery = query?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("Unknown location", ignoreCase = true) }
            ?.let { app.odometrix.core.model.TelemetryLabelFormatter.compactLocationLabel(it, it) }

        val geoUri = when {
            hasCoords && cleanLabel != null ->
                Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(cleanLabel)})")
            hasCoords ->
                Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
            cleanQuery != null ->
                Uri.parse("geo:0,0?q=${Uri.encode(cleanQuery)}")
            cleanLabel != null ->
                Uri.parse("geo:0,0?q=${Uri.encode(cleanLabel)}")
            else -> return
        }

        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(geoIntent, "Open in navigation app").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

        if (!launched) {
            val webQuery = when {
                hasCoords -> "$latitude,$longitude"
                cleanQuery != null -> Uri.encode(cleanQuery)
                else -> Uri.encode(cleanLabel.orEmpty())
            }
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://maps.google.com/?q=$webQuery"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(webIntent) }.onFailure {
                Toast.makeText(context, "No navigation app found", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
