package app.odometrix.wear.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class WearVehicleSnapshot(
    val vehicleId: String,
    val name: String,
    val model: String? = null,
    val batteryLevel: Double? = null,
    val rangeMiles: Double? = null,
    val powerState: String? = null,
    val chargerState: String? = null,
    val updatedAtMs: Long = 0L,
)

private val Context.wearSnapshotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "odometrix_wear_snapshot",
)

@Singleton
class WearSnapshotStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val snapshotKey = stringPreferencesKey("latest_snapshot_json")

    suspend fun save(snapshot: WearVehicleSnapshot) {
        context.wearSnapshotDataStore.edit { prefs ->
            prefs[snapshotKey] = json.encodeToString(snapshot)
        }
    }

    suspend fun load(): WearVehicleSnapshot? {
        val raw = context.wearSnapshotDataStore.data.first()[snapshotKey] ?: return null
        return runCatching { json.decodeFromString<WearVehicleSnapshot>(raw) }.getOrNull()
    }
}
