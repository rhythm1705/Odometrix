package app.odometrix.core.data

import app.odometrix.core.model.AppEnvironmentConfig
import app.odometrix.core.model.ServerProfile
import app.odometrix.core.network.InMemoryAuthSessionStore
import app.odometrix.core.network.SavedAccountSession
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

    @Test
    fun `default server change clears saved accounts tied to default server only`() = runTest {
        val defaultAcct = SavedAccountSession(
            id = "${OdometrixSessionRepository.DEFAULT_SERVER_ID}:u1",
            serverId = OdometrixSessionRepository.DEFAULT_SERVER_ID,
            userId = "u1",
            email = "rhythm.goel.17@gmail.com",
            role = "super_user",
            accessToken = "stale-token",
            lastUsedEpochMs = 200L,
        )
        val otherAcct = SavedAccountSession(
            id = "custom-server:u2",
            serverId = "custom-server",
            userId = "u2",
            email = "demo@odometrix.local",
            role = "user",
            accessToken = "other-token",
            lastUsedEpochMs = 100L,
        )
        val existing = StoredAuthState(
            activeServerId = OdometrixSessionRepository.DEFAULT_SERVER_ID,
            servers = listOf(
                ServerProfile(
                    id = OdometrixSessionRepository.DEFAULT_SERVER_ID,
                    baseUrl = "https://odometrix-staging.up.railway.app",
                    label = "Odometrix (Staging)",
                ),
            ),
            activeAccountId = defaultAcct.id,
            accounts = listOf(defaultAcct, otherAcct),
            accessToken = "stale-token",
            userId = "u1",
        )
        val updated = OdometrixSessionRepository.reconcileDefaultServerState(existing, stagingConfig)
        assertNull(updated.activeAccountId)
        assertEquals(listOf(otherAcct), updated.accounts)
    }

    @Test
    fun `toAccountSummaries filters to active server sorted by last used`() {
        val s1 = ServerProfile(id = "srv-a", baseUrl = "https://a.example")
        val aOld = SavedAccountSession(id = "srv-a:1", serverId = "srv-a", userId = "1", email = "old@example.com", lastUsedEpochMs = 10L)
        val aNew = SavedAccountSession(id = "srv-a:2", serverId = "srv-a", userId = "2", email = "new@example.com", lastUsedEpochMs = 50L)
        val aOther = SavedAccountSession(id = "srv-b:3", serverId = "srv-b", userId = "3", email = "other@example.com", lastUsedEpochMs = 99L)
        val stored = StoredAuthState(activeServerId = "srv-a", servers = listOf(s1), accounts = listOf(aOld, aNew, aOther))

        val summaries = OdometrixSessionRepository.toAccountSummaries(stored)
        assertEquals(listOf("new@example.com", "old@example.com"), summaries.map { it.email })
    }
}
