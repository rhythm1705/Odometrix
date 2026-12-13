package app.riviamigo.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "riviamigo_app_prefs",
)

data class LocalAppPreferences(
    val dynamicColorEnabled: Boolean = false,
    val showDashboardEditButton: Boolean = true,
    val selectedTimeframePreset: String = "30d",
    val efficiencyDisplayOverride: String? = null,
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val DYNAMIC_COLOR = booleanPreferencesKey("android_dynamic_color")
        val SHOW_DASHBOARD_EDIT = booleanPreferencesKey("show_dashboard_edit_button")
        val TIMEFRAME_PRESET = stringPreferencesKey("timeframe_preset")
        val EFFICIENCY_OVERRIDE = stringPreferencesKey("efficiency_display_override")
    }

    val preferences: Flow<LocalAppPreferences> = context.appPrefsDataStore.data.map { prefs ->
        LocalAppPreferences(
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
            showDashboardEditButton = prefs[Keys.SHOW_DASHBOARD_EDIT] ?: true,
            selectedTimeframePreset = prefs[Keys.TIMEFRAME_PRESET] ?: "30d",
            efficiencyDisplayOverride = prefs[Keys.EFFICIENCY_OVERRIDE],
        )
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.appPrefsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setShowDashboardEditButton(show: Boolean) {
        context.appPrefsDataStore.edit { it[Keys.SHOW_DASHBOARD_EDIT] = show }
    }

    suspend fun setTimeframePreset(preset: String) {
        context.appPrefsDataStore.edit { it[Keys.TIMEFRAME_PRESET] = preset }
    }

    suspend fun setEfficiencyDisplayOverride(mode: String?) {
        context.appPrefsDataStore.edit {
            if (mode == null) it.remove(Keys.EFFICIENCY_OVERRIDE) else it[Keys.EFFICIENCY_OVERRIDE] = mode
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
