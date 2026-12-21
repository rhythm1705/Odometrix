package app.odometrix.core.data

import app.odometrix.core.model.AppEnvironmentConfig
import app.odometrix.core.model.ServerProfile
import app.odometrix.core.network.InMemoryAuthSessionStore
import app.odometrix.core.network.StoredAuthState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SessionEnvironmentBootstrapTest {

    private val stagingConfig = AppEnvironmentConfig(
        environment = "staging",
        defaultServerUrl = "https://pi5.tailfb40bd.ts.net:8443",
        defaultServerLabel = "Odometrix (Staging)",
    )

    private val productionConfig = AppEnvironmentConfig(
        environment = "production",
        defaultServerUrl = "https://odometrix-production.up.railway.app",
        defaultServerLabel = "Odometrix",
    )

    @Test
    fun `fresh store seeds active server from staging config`() = runTest {
        val store = InMemoryAuthSessionStore(StoredAuthState())
        store.update { OdometrixSessionRepository.reconcileDefaultServerState(it, stagingConfig, nowEpochMs = 100L) }

        val state = store.state.value
        assertEquals(OdometrixSessionRepository.DEFAULT_SERVER_ID, state.activeServerId)
        assertEquals("https://pi5.tailfb40bd.ts.net:8443", state.activeServer?.baseUrl)
        assertEquals("Odometrix (Staging)", state.activeServer?.label)
    }

    @Test
    fun `existing staging default pointing to railway reconciles to tailscale and clears tokens`() = runTest {
        val existing = StoredAuthState(
            activeServerId = OdometrixSessionRepository.DEFAULT_SERVER_ID,
            servers = listOf(
                ServerProfile(
                    id = OdometrixSessionRepository.DEFAULT_SERVER_ID,
                    baseUrl = "https://odometrix-staging.up.railway.app",
                    label = "Odometrix (Staging)",
                    lastUsedEpochMs = 50L,
                ),
            ),
            accessToken = "old-railway-jwt",
            accessTokenExpiresAtMs = 999999L,
            refreshToken = "old-railway-refresh",
            userId = "user-123",
        )
        val store = InMemoryAuthSessionStore(existing)
        store.update { OdometrixSessionRepository.reconcileDefaultServerState(it, stagingConfig) }

        val state = store.state.value
        assertEquals("https://pi5.tailfb40bd.ts.net:8443", state.activeServer?.baseUrl)
        assertNull(state.accessToken)
        assertNull(state.refreshToken)
        assertNull(state.userId)
    }

    @Test
    fun `fresh store seeds active server from production config`() = runTest {
        val store = InMemoryAuthSessionStore(StoredAuthState())
        store.update { OdometrixSessionRepository.reconcileDefaultServerState(it, productionConfig, nowEpochMs = 100L) }

        val state = store.state.value
        assertEquals(OdometrixSessionRepository.DEFAULT_SERVER_ID, state.activeServerId)
        assertEquals("https://odometrix-production.up.railway.app", state.activeServer?.baseUrl)
        assertEquals("Odometrix", state.activeServer?.label)
    }

    @Test
    fun `existing default server pointing to staging reconciles to production and clears tokens`() = runTest {
        val existing = StoredAuthState(
            activeServerId = OdometrixSessionRepository.DEFAULT_SERVER_ID,
            servers = listOf(
                ServerProfile(
                    id = OdometrixSessionRepository.DEFAULT_SERVER_ID,
                    baseUrl = "https://odometrix-staging.up.railway.app",
                    label = "Odometrix",
                    lastUsedEpochMs = 50L,
                ),
            ),
            accessToken = "staging-jwt",
            accessTokenExpiresAtMs = 999999L,
            refreshToken = "staging-refresh",
            cookieRefreshToken = "staging-cookie",
            userId = "user-123",
            explicitLogout = true,
        )
        val store = InMemoryAuthSessionStore(existing)
        store.update { OdometrixSessionRepository.reconcileDefaultServerState(it, productionConfig) }

        val state = store.state.value
        assertEquals("https://odometrix-production.up.railway.app", state.activeServer?.baseUrl)
        assertEquals("Odometrix", state.activeServer?.label)
        assertNull(state.accessToken)
        assertEquals(0L, state.accessTokenExpiresAtMs)
        assertNull(state.refreshToken)
        assertNull(state.cookieRefreshToken)
        assertNull(state.userId)
        assertFalse(state.explicitLogout)
    }

    @Test
    fun `existing custom server profile is left untouched`() = runTest {
        val custom = ServerProfile(
            id = "custom-lan",
            baseUrl = "https://pi5.local",
            label = "Home Pi",
            lastUsedEpochMs = 50L,
        )
        val existing = StoredAuthState(
            activeServerId = "custom-lan",
            servers = listOf(custom),
            accessToken = "lan-jwt",
            userId = "user-lan",
        )
        val store = InMemoryAuthSessionStore(existing)
        store.update { OdometrixSessionRepository.reconcileDefaultServerState(it, productionConfig) }

        val state = store.state.value
        assertEquals("custom-lan", state.activeServerId)
        assertEquals("https://pi5.local", state.activeServer?.baseUrl)
        assertEquals("lan-jwt", state.accessToken)
        assertEquals("user-lan", state.userId)
    }
}
