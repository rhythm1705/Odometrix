package app.odometrix.core.model

import java.util.Locale

/**
 * Normalizes raw Rivian / Riviamigo backend enum values, snake_case identifiers,
 * and technical status strings into clean, human-readable UI copy with no underscores.
 */
object TelemetryLabelFormatter {
    private val exactMappings = mapOf(
        "go" to "Driving",
        "ready" to "Awake",
        "sleep" to "Asleep",
        "standby" to "Standby",
        "charging" to "Charging",
        "offline" to "Offline",
        "all_purpose" to "All-Purpose",
        "allpurpose" to "All-Purpose",
        "everyday" to "All-Purpose",
        "sport" to "Sport",
        "conserve" to "Conserve",
        "snow" to "Snow",
        "towing" to "Towing",
        "off_road_auto" to "Off-Road Auto",
        "off_road_all_terrain" to "Off-Road All-Terrain",
        "off_road_drift" to "Rally",
        "off_road_sand" to "Soft Sand",
        "off_road_rock_crawl" to "Rock Crawl",
        "dc_fast" to "DC Fast",
        "dcfc" to "DC Fast",
        "ac_level_2" to "AC Level 2",
        "ac_level_1" to "AC Level 1",
        "level_2" to "Level 2",
        "level_1" to "Level 1",
        "chrgr_sts_connected_charging" to "Charging",
        "chrgr_sts_connected_no_chrg" to "Plugged In",
        "chrgr_sts_not_connected" to "Unplugged",
        "chrgr_sts_connected_charging_complete" to "Charge Complete",
        "chrgr_sts_connected_chrg_cmplt" to "Charge Complete",
        "charging_ready" to "Ready to Charge",
        "charging_active" to "Charging",
        "charging_connecting" to "Connecting",
        "charging_complete" to "Complete",
        "charging_stopped" to "Stopped",
        "not_charging" to "Not Charging",
        "renewal_soon" to "Renewal Soon",
        "renewal_due" to "Renewal Due",
        "reauth_required" to "Re-auth Required",
        "healthy" to "Healthy",
        "ok" to "Healthy",
        "nominal" to "Nominal",
        "degraded" to "Degraded",
        "stale" to "Stale",
        "error" to "Error",
        "never_seen" to "Unavailable",
        "front_left" to "Front Left",
        "front_right" to "Front Right",
        "rear_left" to "Rear Left",
        "rear_right" to "Rear Right",
        "rear_window" to "Rear Window",
        "charge_port" to "Charge Port",
        "defrost_defog" to "Defrost & Defog",
        "cabin_precon" to "Preconditioning",
        "battery_precon" to "Battery Preconditioning",
        "scheduled_precon" to "Scheduled Preconditioning",
    )

    private val acronymTokens = setOf(
        "ac", "dc", "ev", "hv", "ota", "soc", "gps", "psi", "kpa", "mph", "kph",
        "kmh", "kw", "kwh", "wh", "vin", "lan", "vpn", "api", "tls", "ca", "r1s", "r1t", "r2", "r2s", "12v",
    )

    private val tokenOverrides = mapOf(
        "kwh" to "kWh",
        "kw" to "kW",
        "wh" to "Wh",
        "soc" to "SoC",
        "kpa" to "kPa",
        "fl" to "Front Left",
        "fr" to "Front Right",
        "rl" to "Rear Left",
        "rr" to "Rear Right",
        "precon" to "Preconditioning",
        "chrg" to "Charging",
        "chrgr" to "Charger",
        "sts" to "Status",
        "cmplt" to "Complete",
        "reauth" to "Re-auth",
        "12v" to "12V",
    )

    fun humanize(raw: String?, fallback: String = "Unavailable"): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return fallback

        val normalized = trimmed.lowercase(Locale.US)
        exactMappings[normalized]?.let { return it }

        val cleaned = normalized
            .removePrefix("chrgr_sts_")
            .removePrefix("closure_")
            .removePrefix("tire_pressure_")
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isEmpty()) return fallback
        exactMappings[cleaned.replace(' ', '_')]?.let { return it }

        return cleaned.split(' ').joinToString(" ") { word ->
            tokenOverrides[word]
                ?: if (word in acronymTokens) {
                    word.uppercase(Locale.US)
                } else {
                    word.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }
                }
        }
    }

    private val countrySuffixes = setOf(
        "usa",
        "u.s.a.",
        "us",
        "u.s.",
        "united states",
        "united states of america",
        "canada",
        "mexico",
        "united kingdom",
        "uk",
    )

    private val houseNumberPrefix = Regex("^\\d+[A-Za-z]?(?:-\\d+[A-Za-z]?)?\\s+")
    private val bareNumberOnly = Regex("^\\d+(?:-\\d+)?$")
    private val postalCodeOnly = Regex("^(?:\\d{5}(?:-\\d{4})?|[A-Za-z]\\d[A-Za-z]\\s?\\d[A-Za-z]\\d)$")
    private val stateWithPostal = Regex("^[A-Za-z]{2,}(?:\\s+[A-Za-z]+)*\\s+(?:\\d{5}(?:-\\d{4})?|[A-Za-z]\\d[A-Za-z]\\s?\\d[A-Za-z]\\d)$")
    private val twoLetterRegion = Regex("^[A-Z]{2}$")
    private val routeTokenPair = Regex("(?i)\\b(?:US|U\\.S\\.|SR|WA|State\\s+Route|I-?\\d+[A-Za-z]?)\\s+\\d+[A-Za-z]?\\b")
    private val highwayWord = Regex("(?i)\\b(?:Highway|Hwy\\.?|Freeway|Fwy\\.?)\\b")
    private val leadingUsWord = Regex("(?i)^(?:US|U\\.S\\.)\\s+")

    private fun stripHighwayNoise(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val withoutRoutes = trimmed
            .replace(routeTokenPair, " ")
            .replace(leadingUsWord, "")
            .replace(highwayWord, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return withoutRoutes.ifEmpty { trimmed }
    }

    /**
     * Condenses full street/postal addresses for scannable list cards while keeping
     * full addresses available for detail screens:
     * - `"Home"` -> `"Home"`
     * - `"Target, 555 Showers Dr, Mountain View, CA 94040, USA"` -> `"Target, Mountain View"`
     * - `"1600 Amphitheatre Pkwy, Mountain View, CA 94043, United States"` -> `"Amphitheatre Pkwy, Mountain View"`
     * - `"Mountain View, CA 94043, USA"` -> `"Mountain View, CA"`
     * - `"US Stevens Pass US 2 Highway"` -> `"Stevens Pass"`
     * - `"2, Stevens Pass Highway, King County, Washington, 98288, United States"` -> `"Stevens Pass"`
     */
    fun compactLocationLabel(raw: String?, fallback: String = "Location unavailable"): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return fallback

        // Already a short saved name or bullet-joined label without commas
        if (',' !in trimmed) {
            return stripHighwayNoise(trimmed)
        }

        val parts = trimmed.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        if (parts.isEmpty()) return fallback

        // Strip trailing country names
        while (parts.size > 1 && parts.last().lowercase(Locale.US) in countrySuffixes) {
            parts.removeAt(parts.lastIndex)
        }

        // Strip trailing standalone postal codes
        while (parts.size > 1 && postalCodeOnly.matches(parts.last())) {
            parts.removeAt(parts.lastIndex)
        }

        // Strip trailing "CA 94043" / "Texas 78701" style state + zip
        if (parts.size > 1 && stateWithPostal.matches(parts.last())) {
            val stateOnly = parts.last().substringBefore(' ').trim()
            parts.removeAt(parts.lastIndex)
            // If only a city remains (e.g., "Mountain View, CA 94043"), keep the 2-letter state for clarity
            if (parts.size == 1 && twoLetterRegion.matches(stateOnly)) {
                return "${stripHighwayNoise(parts[0])}, $stateOnly"
            }
        }

        // Strip trailing full state name when preceded by a county (e.g. "King County, Washington")
        if (parts.size >= 3 && parts[parts.lastIndex - 1].endsWith(" County", ignoreCase = true)) {
            parts.removeAt(parts.lastIndex)
        }

        // Strip trailing standalone 2-letter state when we already have street/POI + city
        if (parts.size >= 3 && twoLetterRegion.matches(parts.last())) {
            parts.removeAt(parts.lastIndex)
        }

        // Strip county segments if present (e.g., "Santa Clara County", "King County")
        while (parts.size >= 2 && parts.last().endsWith(" County", ignoreCase = true)) {
            parts.removeAt(parts.lastIndex)
        }

        // Drop leading bare route/house number segments (e.g., "2, Stevens Pass Highway")
        while (parts.size >= 2 && bareNumberOnly.matches(parts.first())) {
            parts.removeAt(0)
        }

        return when {
            parts.size >= 3 -> {
                // e.g. [POI, Street, City] -> "POI, City"
                val first = stripHighwayNoise(parts.first().replace(houseNumberPrefix, "").trim().ifEmpty { parts.first() })
                val city = stripHighwayNoise(parts.last())
                if (first.equals(city, ignoreCase = true)) city else "$first, $city"
            }
            parts.size == 2 -> {
                val first = stripHighwayNoise(parts[0].replace(houseNumberPrefix, "").trim().ifEmpty { parts[0] })
                val second = stripHighwayNoise(parts[1])
                if (first.equals(second, ignoreCase = true)) second else "$first, $second"
            }
            else -> stripHighwayNoise(parts.first().replace(houseNumberPrefix, "").trim().ifEmpty { parts.first() })
        }
    }

    fun formatVehicleSubtitle(
        year: Int?,
        model: String?,
        trim: String?,
        fallback: String = "",
    ): String {
        val cleanModel = model?.trim().orEmpty()
        val cleanTrim = trim?.trim().orEmpty()
        val modelAndTrim = when {
            cleanModel.isNotEmpty() && cleanTrim.isNotEmpty() &&
                cleanTrim.startsWith(cleanModel, ignoreCase = true) -> cleanTrim
            cleanModel.isNotEmpty() && cleanTrim.isNotEmpty() -> "$cleanModel · $cleanTrim"
            cleanTrim.isNotEmpty() -> cleanTrim
            else -> cleanModel
        }
        return listOfNotNull(
            year?.toString(),
            modelAndTrim.takeIf { it.isNotEmpty() },
        ).joinToString(" · ").ifBlank { fallback }
    }

    fun formatGearLabel(rawGear: String?): String {
        val normalized = rawGear?.trim()?.uppercase(Locale.US).orEmpty()
        return when {
            normalized == "P" || normalized.startsWith("PARK") -> "Park"
            normalized == "D" || normalized.startsWith("DRIVE") -> "Drive"
            normalized == "R" || normalized.startsWith("REV") -> "Reverse"
            normalized == "N" || normalized.startsWith("NEUT") -> "Neutral"
            normalized.isEmpty() -> "Park"
            else -> humanize(rawGear, "Park")
        }
    }

    fun formatGearShort(rawGear: String?): String {
        val normalized = rawGear?.trim()?.uppercase(Locale.US).orEmpty()
        return when {
            normalized == "P" || normalized.startsWith("PARK") -> "P"
            normalized == "D" || normalized.startsWith("DRIVE") -> "D"
            normalized == "R" || normalized.startsWith("REV") -> "R"
            normalized == "N" || normalized.startsWith("NEUT") -> "N"
            else -> normalized.take(1).ifEmpty { "P" }
        }
    }
}

fun String?.humanizeTelemetry(fallback: String = "Unavailable"): String =
    TelemetryLabelFormatter.humanize(this, fallback)
