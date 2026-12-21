package app.odometrix.core.network

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.odometrix.core.model.ServerProfile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SavedAccountSession(
    val id: String,
    val serverId: String,
    val userId: String,
    val email: String,
    val role: String = "user",
    val accessToken: String? = null,
    val accessTokenExpiresAtMs: Long = 0L,
    val refreshToken: String? = null,
    val cookieRefreshToken: String? = null,
    val defaultVehicleId: String? = null,
    val lastUsedEpochMs: Long = 0L,
)

@Serializable
data class StoredAuthState(
    val activeServerId: String? = null,
    val servers: List<ServerProfile> = emptyList(),
    val accessToken: String? = null,
    val accessTokenExpiresAtMs: Long = 0L,
    val refreshToken: String? = null,
    val cookieRefreshToken: String? = null,
    val userId: String? = null,
    val defaultVehicleId: String? = null,
    val explicitLogout: Boolean = false,
    val activeAccountId: String? = null,
    val accounts: List<SavedAccountSession> = emptyList(),
) {
    val activeServer: ServerProfile?
        get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()
}

interface AuthSessionStore {
    val state: StateFlow<StoredAuthState>
    suspend fun hydrate()
    suspend fun update(transform: (StoredAuthState) -> StoredAuthState)
    suspend fun clearSession(explicitLogout: Boolean = true)
}

private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "riviamigo_secure_auth",
)

class TinkAuthSessionStore(
    private val context: Context,
    private val json: Json,
) : AuthSessionStore {

    private val encryptedBlobKey = stringPreferencesKey("auth_state_aead_v1")
    private val _state = MutableStateFlow(StoredAuthState())
    override val state: StateFlow<StoredAuthState> = _state.asStateFlow()

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, "riviamigo_master_keyset", "riviamigo_tink_prefs")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://riviamigo_auth_master_key")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    val activeServerFlow: Flow<ServerProfile?> = state.map { it.activeServer }

    override suspend fun hydrate() {
        val prefs = context.authDataStore.data.first()
        val encoded = prefs[encryptedBlobKey] ?: return
        runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plainBytes = aead.decrypt(cipherBytes, ASSOCIATED_DATA)
            val decoded = json.decodeFromString<StoredAuthState>(plainBytes.decodeToString())
            _state.value = decoded
        }
    }

    override suspend fun update(transform: (StoredAuthState) -> StoredAuthState) {
        val next = transform(_state.value)
        _state.value = next
        val plainBytes = json.encodeToString(next).encodeToByteArray()
        val cipherBytes = aead.encrypt(plainBytes, ASSOCIATED_DATA)
        val encoded = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        context.authDataStore.edit { prefs ->
            prefs[encryptedBlobKey] = encoded
        }
    }

    override suspend fun clearSession(explicitLogout: Boolean) {
        update {
            it.copy(
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                explicitLogout = explicitLogout,
            )
        }
    }

    companion object {
        private val ASSOCIATED_DATA = "riviamigo-auth-state-v1".encodeToByteArray()
    }
}

class InMemoryAuthSessionStore(
    initial: StoredAuthState = StoredAuthState(),
) : AuthSessionStore {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<StoredAuthState> = _state.asStateFlow()
    override suspend fun hydrate() = Unit
    override suspend fun update(transform: (StoredAuthState) -> StoredAuthState) {
        _state.value = transform(_state.value)
    }
    override suspend fun clearSession(explicitLogout: Boolean) {
        update {
            it.copy(
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                explicitLogout = explicitLogout,
            )
        }
    }
}
