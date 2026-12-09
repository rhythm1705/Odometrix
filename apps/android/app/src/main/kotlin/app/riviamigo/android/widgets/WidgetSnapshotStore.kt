package app.riviamigo.android.widgets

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
    val vehicleName: String = "Riviamigo",
    val socPct: Int = -1,
    val chargeLimitPct: Int = 80,
    val rangeLabel: String = "Range unavailable",
    val statusLabel: String = "Tap to sync",
    val isCharging: Boolean = false,
    val isLocked: Boolean? = null,
    val powerLabel: String = "",
    val lastTripSummary: String = "No recent trips",
    val lastChargeSummary: String = "No recent charges",
    val updatedAtLabel: String = "",
)

object WidgetPrefKeys {
    val VEHICLE_NAME = stringPreferencesKey("w_vehicle_name")
    val SOC_PCT = intPreferencesKey("w_soc_pct")
    val CHARGE_LIMIT_PCT = intPreferencesKey("w_charge_limit_pct")
    val RANGE_LABEL = stringPreferencesKey("w_range_label")
    val STATUS_LABEL = stringPreferencesKey("w_status_label")
    val IS_CHARGING = booleanPreferencesKey("w_is_charging")
    val LOCK_STATE = intPreferencesKey("w_lock_state") // -1 unknown, 0 unlocked, 1 locked
    val POWER_LABEL = stringPreferencesKey("w_power_label")
    val LAST_TRIP_SUMMARY = stringPreferencesKey("w_last_trip_summary")
    val LAST_CHARGE_SUMMARY = stringPreferencesKey("w_last_charge_summary")
    val UPDATED_AT_LABEL = stringPreferencesKey("w_updated_at_label")

    fun fromPreferences(prefs: Preferences): VehicleWidgetSnapshot = VehicleWidgetSnapshot(
        vehicleName = prefs[VEHICLE_NAME] ?: "Riviamigo",
        socPct = prefs[SOC_PCT] ?: -1,
        chargeLimitPct = prefs[CHARGE_LIMIT_PCT] ?: 80,
        rangeLabel = prefs[RANGE_LABEL] ?: "Range unavailable",
        statusLabel = prefs[STATUS_LABEL] ?: "Tap to sync",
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
    )
}

object WidgetSnapshotStore {
    private const val PREFS_NAME = "riviamigo_widget_snapshot"

    fun save(context: Context, snapshot: VehicleWidgetSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("vehicleName", snapshot.vehicleName)
            .putInt("socPct", snapshot.socPct)
            .putInt("chargeLimitPct", snapshot.chargeLimitPct)
            .putString("rangeLabel", snapshot.rangeLabel)
            .putString("statusLabel", snapshot.statusLabel)
            .putBoolean("isCharging", snapshot.isCharging)
            .putInt("lockState", when (snapshot.isLocked) { true -> 1; false -> 0; null -> -1 })
            .putString("powerLabel", snapshot.powerLabel)
            .putString("lastTripSummary", snapshot.lastTripSummary)
            .putString("lastChargeSummary", snapshot.lastChargeSummary)
            .putString("updatedAtLabel", snapshot.updatedAtLabel)
            .apply()
    }

    fun read(context: Context): VehicleWidgetSnapshot {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lockRaw = sp.getInt("lockState", -1)
        return VehicleWidgetSnapshot(
            vehicleName = sp.getString("vehicleName", "Riviamigo") ?: "Riviamigo",
            socPct = sp.getInt("socPct", -1),
            chargeLimitPct = sp.getInt("chargeLimitPct", 80),
            rangeLabel = sp.getString("rangeLabel", "Range unavailable") ?: "Range unavailable",
            statusLabel = sp.getString("statusLabel", "Tap to sync") ?: "Tap to sync",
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
        )
    }
}
