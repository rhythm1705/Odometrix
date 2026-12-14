package app.odometrix.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.odometrix.core.model.TripGrouper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "riviamigo_app_prefs",
)

data class LocalAppPreferences(
    val dynamicColorEnabled: Boolean = false,
    val selectedTimeframePreset: String = "30d",
    val efficiencyDisplayOverride: String? = null,
    val savedThemeMode: String? = null,
    val tripGroupGapMinutes: Int = TripGrouper.DEFAULT_GAP_MINUTES,
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val DYNAMIC_COLOR = booleanPreferencesKey("android_dynamic_color")
        val TIMEFRAME_PRESET = stringPreferencesKey("timeframe_preset")
        val EFFICIENCY_OVERRIDE = stringPreferencesKey("efficiency_display_override")
        val SAVED_THEME_MODE = stringPreferencesKey("saved_theme_mode")
        val TRIP_GROUP_GAP_MINUTES = intPreferencesKey("trip_group_gap_minutes")
    }

    val preferences: Flow<LocalAppPreferences> = context.appPrefsDataStore.data.map { prefs ->
        LocalAppPreferences(
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
            selectedTimeframePreset = prefs[Keys.TIMEFRAME_PRESET] ?: "30d",
            efficiencyDisplayOverride = prefs[Keys.EFFICIENCY_OVERRIDE],
            savedThemeMode = prefs[Keys.SAVED_THEME_MODE],
            tripGroupGapMinutes = (prefs[Keys.TRIP_GROUP_GAP_MINUTES] ?: TripGrouper.DEFAULT_GAP_MINUTES).coerceAtLeast(15),
        )
    }

    suspend fun readSnapshot(): LocalAppPreferences = preferences.first()

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.appPrefsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setTimeframePreset(preset: String) {
        context.appPrefsDataStore.edit { it[Keys.TIMEFRAME_PRESET] = preset }
    }

    suspend fun setEfficiencyDisplayOverride(mode: String?) {
        context.appPrefsDataStore.edit {
            if (mode == null) it.remove(Keys.EFFICIENCY_OVERRIDE) else it[Keys.EFFICIENCY_OVERRIDE] = mode
        }
    }

    suspend fun setSavedThemeMode(mode: String?) {
        context.appPrefsDataStore.edit {
            if (mode == null) it.remove(Keys.SAVED_THEME_MODE) else it[Keys.SAVED_THEME_MODE] = mode
        }
    }

    suspend fun setTripGroupGapMinutes(minutes: Int) {
        context.appPrefsDataStore.edit {
            it[Keys.TRIP_GROUP_GAP_MINUTES] = minutes.coerceAtLeast(15)
        }
    }

    suspend fun shouldEmitFeedHealthAlert(vehicleId: String, reason: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = longPreferencesKey("feed_alert_${vehicleId}_${reason}")
        val last = context.appPrefsDataStore.data.first()[key] ?: 0L
        if (nowMs - last < 15L * 60L * 1000L) return false
        context.appPrefsDataStore.edit { it[key] = nowMs }
        return true
    }
}
