package app.odometrix.android.widgets

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * Lightweight, bitmap-free telemetry snapshot persisted for Jetpack Glance Home Screen Widgets
 * and the Quick Settings Tile. Strictly stores primitive values to keep RemoteViews memory tiny
 * on Android 17 (API 37).
 */
data class VehicleWidgetSnapshot(
    val vehicleName: String = "Odometrix",
    val vehicleModel: String = "Rivian",
    val socPct: Int = -1,
    val chargeLimitPct: Int = 80,
    val rangeLabel: String = "Range unavailable",
    val statusLabel: String = "Tap to sync",
    val connectionStatus: String = "Offline",
    val isOnline: Boolean = false,
    val lastSeenLabel: String = "",
    val isCharging: Boolean = false,
    val isLocked: Boolean? = null,
    val powerLabel: String = "",
    val lastTripSummary: String = "No recent trips",
    val lastChargeSummary: String = "No recent charges",
    val updatedAtLabel: String = "",
    val locationLabel: String = "Location unavailable",
    val movementState: String = "Parked",
    val latitude: String = "",
    val longitude: String = "",
    val tireFlLabel: String = "—",
    val tireFrLabel: String = "—",
    val tireRlLabel: String = "—",
    val tireRrLabel: String = "—",
    val tireFlWarning: Boolean = false,
    val tireFrWarning: Boolean = false,
    val tireRlWarning: Boolean = false,
    val tireRrWarning: Boolean = false,
    val tireUnitLabel: String = "PSI",
    val cabinTempLabel: String = "—",
    val climateLabel: String = "Climate off",
    val openClosuresAlert: String = "All Closed",
    val vehicleArtworkPath: String = "",
)

object WidgetPrefKeys {
    val VEHICLE_NAME = stringPreferencesKey("w_vehicle_name")
    val VEHICLE_MODEL = stringPreferencesKey("w_vehicle_model")
    val SOC_PCT = intPreferencesKey("w_soc_pct")
    val CHARGE_LIMIT_PCT = intPreferencesKey("w_charge_limit_pct")
    val RANGE_LABEL = stringPreferencesKey("w_range_label")
    val STATUS_LABEL = stringPreferencesKey("w_status_label")
    val CONNECTION_STATUS = stringPreferencesKey("w_connection_status")
    val IS_ONLINE = booleanPreferencesKey("w_is_online")
    val LAST_SEEN_LABEL = stringPreferencesKey("w_last_seen_label")
    val IS_CHARGING = booleanPreferencesKey("w_is_charging")
    val LOCK_STATE = intPreferencesKey("w_lock_state") // -1 unknown, 0 unlocked, 1 locked
    val POWER_LABEL = stringPreferencesKey("w_power_label")
    val LAST_TRIP_SUMMARY = stringPreferencesKey("w_last_trip_summary")
    val LAST_CHARGE_SUMMARY = stringPreferencesKey("w_last_charge_summary")
    val UPDATED_AT_LABEL = stringPreferencesKey("w_updated_at_label")
    val LOCATION_LABEL = stringPreferencesKey("w_location_label")
    val MOVEMENT_STATE = stringPreferencesKey("w_movement_state")
    val LATITUDE = stringPreferencesKey("w_latitude")
    val LONGITUDE = stringPreferencesKey("w_longitude")
    val TIRE_FL_LABEL = stringPreferencesKey("w_tire_fl_label")
    val TIRE_FR_LABEL = stringPreferencesKey("w_tire_fr_label")
    val TIRE_RL_LABEL = stringPreferencesKey("w_tire_rl_label")
    val TIRE_RR_LABEL = stringPreferencesKey("w_tire_rr_label")
    val TIRE_FL_WARN = booleanPreferencesKey("w_tire_fl_warn")
    val TIRE_FR_WARN = booleanPreferencesKey("w_tire_fr_warn")
    val TIRE_RL_WARN = booleanPreferencesKey("w_tire_rl_warn")
    val TIRE_RR_WARN = booleanPreferencesKey("w_tire_rr_warn")
    val TIRE_UNIT_LABEL = stringPreferencesKey("w_tire_unit_label")
    val CABIN_TEMP_LABEL = stringPreferencesKey("w_cabin_temp_label")
    val CLIMATE_LABEL = stringPreferencesKey("w_climate_label")
    val OPEN_CLOSURES_ALERT = stringPreferencesKey("w_open_closures_alert")
    val VEHICLE_ARTWORK_PATH = stringPreferencesKey("w_vehicle_artwork_path")

    fun fromPreferences(prefs: Preferences): VehicleWidgetSnapshot = VehicleWidgetSnapshot(
        vehicleName = prefs[VEHICLE_NAME] ?: "Odometrix",
        vehicleModel = prefs[VEHICLE_MODEL] ?: "Rivian",
        socPct = prefs[SOC_PCT] ?: -1,
        chargeLimitPct = prefs[CHARGE_LIMIT_PCT] ?: 80,
        rangeLabel = prefs[RANGE_LABEL] ?: "Range unavailable",
        statusLabel = prefs[STATUS_LABEL] ?: "Tap to sync",
        connectionStatus = prefs[CONNECTION_STATUS] ?: "Offline",
        isOnline = prefs[IS_ONLINE] ?: false,
        lastSeenLabel = prefs[LAST_SEEN_LABEL] ?: "",
        isCharging = prefs[IS_CHARGING] ?: false,
        isLocked = when (prefs[LOCK_STATE] ?: -1) {
            1 -> true
            0 -> false
            else -> null
        },
        powerLabel = prefs[POWER_LABEL] ?: "",
        lastTripSummary = prefs[LAST_TRIP_SUMMARY] ?: "No recent trips",
        lastChargeSummary = prefs[LAST_CHARGE_SUMMARY] ?: "No recent charges",
        updatedAtLabel = prefs[UPDATED_AT_LABEL] ?: "",
        locationLabel = prefs[LOCATION_LABEL] ?: "Location unavailable",
        movementState = prefs[MOVEMENT_STATE] ?: "Parked",
        latitude = prefs[LATITUDE] ?: "",
        longitude = prefs[LONGITUDE] ?: "",
        tireFlLabel = prefs[TIRE_FL_LABEL] ?: "—",
        tireFrLabel = prefs[TIRE_FR_LABEL] ?: "—",
        tireRlLabel = prefs[TIRE_RL_LABEL] ?: "—",
        tireRrLabel = prefs[TIRE_RR_LABEL] ?: "—",
        tireFlWarning = prefs[TIRE_FL_WARN] ?: false,
        tireFrWarning = prefs[TIRE_FR_WARN] ?: false,
        tireRlWarning = prefs[TIRE_RL_WARN] ?: false,
        tireRrWarning = prefs[TIRE_RR_WARN] ?: false,
        tireUnitLabel = prefs[TIRE_UNIT_LABEL] ?: "PSI",
        cabinTempLabel = prefs[CABIN_TEMP_LABEL] ?: "—",
        climateLabel = prefs[CLIMATE_LABEL] ?: "Climate off",
        openClosuresAlert = prefs[OPEN_CLOSURES_ALERT] ?: "All Closed",
        vehicleArtworkPath = prefs[VEHICLE_ARTWORK_PATH] ?: "",
    )
}

object WidgetSnapshotStore {
    private const val PREFS_NAME = "riviamigo_widget_snapshot"

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun save(context: Context, snapshot: VehicleWidgetSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("vehicleName", snapshot.vehicleName)
            .putString("vehicleModel", snapshot.vehicleModel)
            .putInt("socPct", snapshot.socPct)
            .putInt("chargeLimitPct", snapshot.chargeLimitPct)
            .putString("rangeLabel", snapshot.rangeLabel)
            .putString("statusLabel", snapshot.statusLabel)
            .putString("connectionStatus", snapshot.connectionStatus)
            .putBoolean("isOnline", snapshot.isOnline)
            .putString("lastSeenLabel", snapshot.lastSeenLabel)
            .putBoolean("isCharging", snapshot.isCharging)
            .putInt("lockState", when (snapshot.isLocked) { true -> 1; false -> 0; null -> -1 })
            .putString("powerLabel", snapshot.powerLabel)
            .putString("lastTripSummary", snapshot.lastTripSummary)
            .putString("lastChargeSummary", snapshot.lastChargeSummary)
            .putString("updatedAtLabel", snapshot.updatedAtLabel)
            .putString("locationLabel", snapshot.locationLabel)
            .putString("movementState", snapshot.movementState)
            .putString("latitude", snapshot.latitude)
            .putString("longitude", snapshot.longitude)
            .putString("tireFlLabel", snapshot.tireFlLabel)
            .putString("tireFrLabel", snapshot.tireFrLabel)
            .putString("tireRlLabel", snapshot.tireRlLabel)
            .putString("tireRrLabel", snapshot.tireRrLabel)
            .putBoolean("tireFlWarning", snapshot.tireFlWarning)
            .putBoolean("tireFrWarning", snapshot.tireFrWarning)
            .putBoolean("tireRlWarning", snapshot.tireRlWarning)
            .putBoolean("tireRrWarning", snapshot.tireRrWarning)
            .putString("tireUnitLabel", snapshot.tireUnitLabel)
            .putString("cabinTempLabel", snapshot.cabinTempLabel)
            .putString("climateLabel", snapshot.climateLabel)
            .putString("openClosuresAlert", snapshot.openClosuresAlert)
            .putString("vehicleArtworkPath", snapshot.vehicleArtworkPath)
            .apply()
    }

    fun read(context: Context): VehicleWidgetSnapshot {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lockRaw = sp.getInt("lockState", -1)
        return VehicleWidgetSnapshot(
            vehicleName = sp.getString("vehicleName", "Odometrix") ?: "Odometrix",
            vehicleModel = sp.getString("vehicleModel", "Rivian") ?: "Rivian",
            socPct = sp.getInt("socPct", -1),
            chargeLimitPct = sp.getInt("chargeLimitPct", 80),
            rangeLabel = sp.getString("rangeLabel", "Range unavailable") ?: "Range unavailable",
            statusLabel = sp.getString("statusLabel", "Tap to sync") ?: "Tap to sync",
            connectionStatus = sp.getString("connectionStatus", "Offline") ?: "Offline",
            isOnline = sp.getBoolean("isOnline", false),
            lastSeenLabel = sp.getString("lastSeenLabel", "") ?: "",
            isCharging = sp.getBoolean("isCharging", false),
            isLocked = when (lockRaw) {
                1 -> true
                0 -> false
                else -> null
            },
            powerLabel = sp.getString("powerLabel", "") ?: "",
            lastTripSummary = sp.getString("lastTripSummary", "No recent trips") ?: "No recent trips",
            lastChargeSummary = sp.getString("lastChargeSummary", "No recent charges") ?: "No recent charges",
            updatedAtLabel = sp.getString("updatedAtLabel", "") ?: "",
            locationLabel = sp.getString("locationLabel", "Location unavailable") ?: "Location unavailable",
            movementState = sp.getString("movementState", "Parked") ?: "Parked",
            latitude = sp.getString("latitude", "") ?: "",
            longitude = sp.getString("longitude", "") ?: "",
            tireFlLabel = sp.getString("tireFlLabel", "—") ?: "—",
            tireFrLabel = sp.getString("tireFrLabel", "—") ?: "—",
            tireRlLabel = sp.getString("tireRlLabel", "—") ?: "—",
            tireRrLabel = sp.getString("tireRrLabel", "—") ?: "—",
            tireFlWarning = sp.getBoolean("tireFlWarning", false),
            tireFrWarning = sp.getBoolean("tireFrWarning", false),
            tireRlWarning = sp.getBoolean("tireRlWarning", false),
            tireRrWarning = sp.getBoolean("tireRrWarning", false),
            tireUnitLabel = sp.getString("tireUnitLabel", "PSI") ?: "PSI",
            cabinTempLabel = sp.getString("cabinTempLabel", "—") ?: "—",
            climateLabel = sp.getString("climateLabel", "Climate off") ?: "Climate off",
            openClosuresAlert = sp.getString("openClosuresAlert", "All Closed") ?: "All Closed",
            vehicleArtworkPath = sp.getString("vehicleArtworkPath", "") ?: "",
        )
    }
}
