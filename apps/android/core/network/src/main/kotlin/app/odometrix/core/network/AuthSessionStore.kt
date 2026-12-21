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

    private val aeadLock = Any()
    @Volatile
    private var cachedAead: Aead? = null

    private fun getOrCreateAead(): Aead {
        cachedAead?.let { return it }
        synchronized(aeadLock) {
            cachedAead?.let { return it }
            AeadConfig.register()
            val primitive = try {
                buildAeadPrimitive()
            } catch (_: Exception) {
                resetKeystoreState()
                buildAeadPrimitive()
            }
            cachedAead = primitive
            return primitive
        }
    }

    private fun buildAeadPrimitive(): Aead =
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_PREF_NAME, TINK_PREFS_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://$MASTER_KEY_ALIAS")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)

    private fun resetKeystoreState() {
        runCatching {
            context.getSharedPreferences(TINK_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        runCatching {
            val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(MASTER_KEY_ALIAS)) {
                ks.deleteEntry(MASTER_KEY_ALIAS)
            }
        }
    }

    val activeServerFlow: Flow<ServerProfile?> = state.map { it.activeServer }

    override suspend fun hydrate() {
        val prefs = context.authDataStore.data.first()
        val encoded = prefs[encryptedBlobKey] ?: return
        val result = runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plainBytes = getOrCreateAead().decrypt(cipherBytes, ASSOCIATED_DATA)
            json.decodeFromString<StoredAuthState>(plainBytes.decodeToString())
        }
        result.onSuccess { decoded ->
            _state.value = decoded
        }.onFailure {
            context.authDataStore.edit { p -> p.remove(encryptedBlobKey) }
            _state.value = StoredAuthState()
        }
    }

    override suspend fun update(transform: (StoredAuthState) -> StoredAuthState) {
        val next = transform(_state.value)
        _state.value = next
        val plainBytes = json.encodeToString(next).encodeToByteArray()
        val cipherBytes = getOrCreateAead().encrypt(plainBytes, ASSOCIATED_DATA)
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
        private const val KEYSET_PREF_NAME = "riviamigo_master_keyset"
        private const val TINK_PREFS_NAME = "riviamigo_tink_prefs"
        private const val MASTER_KEY_ALIAS = "riviamigo_auth_master_key"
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
