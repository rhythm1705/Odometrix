package app.odometrix.wear

import app.odometrix.core.model.ServerProfile
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleActionDescriptor
import app.odometrix.core.model.VehicleCommandExecution
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.model.VehiclesListResponse
import app.odometrix.core.model.WearRpcResponse
import app.odometrix.core.model.WearRpcSnapshotPayload
import app.odometrix.core.network.InMemoryAuthSessionStore
import app.odometrix.core.network.OdometrixApiClient
import app.odometrix.core.network.StoredAuthState
import app.odometrix.wear.sync.WearSessionSyncClient
import app.odometrix.wear.sync.WearSnapshotStore
import app.odometrix.wear.ui.WearViewModel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WearViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsR2StatusViaPhoneProxyRpc() = runTest {
        val sessionStore = InMemoryAuthSessionStore()
        val api = mockk<OdometrixApiClient>(relaxed = true)
        val syncClient = mockk<WearSessionSyncClient>(relaxed = true)
        val snapshotStore = mockk<WearSnapshotStore>(relaxed = true)

        val vehicle = VehicleSummary(id = "v-1", displayName = "My R2", model = "R2", isDefault = true)
        val caps = VehicleActionCapabilities(
            vehicleId = "v-1",
            provider = "rivian",
            model = "R2",
            transport = "parallax",
            phoneKeyPaired = false,
            actions = listOf(
                VehicleActionDescriptor("precondition_now", "Precondition now", "climate", "cloud", supported = true, available = true),
                VehicleActionDescriptor("lock", "Lock", "security", "signed", supported = true, available = false, unavailableReason = "Pair key"),
                VehicleActionDescriptor("vent_windows", "Vent windows", "closures", "signed", supported = false, available = false),
            ),
        )
        val payload = WearRpcSnapshotPayload(
            vehicles = listOf(vehicle),
            selectedVehicle = vehicle,
            status = VehicleStatus(batteryLevel = 82.0, rangeMiles = 245.0),
            capabilities = caps,
        )
        coEvery { syncClient.requestSyncFromPhone() } returns Result.success(Unit)
        coEvery { syncClient.sendRpc(any()) } returns Result.success(
            WearRpcResponse(ok = true, payloadJson = json.encodeToString(payload)),
        )

        val vm = WearViewModel(sessionStore, api, syncClient, snapshotStore)
        advanceUntilIdle()
        vm.requestPhoneSync()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isSignedIn)
        assertEquals("My R2", vm.uiState.value.selectedVehicle?.effectiveName)
        assertEquals(82.0, vm.uiState.value.status?.batteryLevel)
        val ordered = vm.uiState.value.orderedActions
        assertEquals(2, ordered.size)
        assertEquals("precondition_now", ordered.first().action)
        assertEquals("lock", ordered.last().action)
    }

    @Test
    fun fallsBackToDirectHttpWhenNoPhoneConnected() = runTest {
        val sessionStore = InMemoryAuthSessionStore(
            StoredAuthState(
                activeServerId = "srv-1",
                servers = listOf(ServerProfile("srv-1", "Odometrix", "https://example.com")),
                accessToken = "token-123",
            ),
        )
        val api = mockk<OdometrixApiClient>()
        val syncClient = mockk<WearSessionSyncClient>(relaxed = true)
        val snapshotStore = mockk<WearSnapshotStore>(relaxed = true)

        coEvery { syncClient.sendRpc(any()) } returns Result.failure(IllegalStateException("No connected phone found"))
        val vehicle = VehicleSummary(id = "v-1", displayName = "My R2", model = "R2", isDefault = true)
        val action = VehicleActionDescriptor("precondition_now", "Precondition now", "climate", "cloud", supported = true, available = true)
        coEvery { api.listVehicles() } returns VehiclesListResponse(listOf(vehicle))
        coEvery { api.getVehicleStatus("v-1") } returns VehicleStatus(batteryLevel = 82.0)
        coEvery { api.getVehicleActions("v-1") } returns VehicleActionCapabilities(
            vehicleId = "v-1",
            provider = "rivian",
            model = "R2",
            transport = "parallax",
            phoneKeyPaired = false,
            actions = listOf(action),
        )
        coEvery { api.executeVehicleAction("v-1", any()) } returns VehicleCommandExecution(
            id = "exec-1",
            vehicleId = "v-1",
            userId = "u-1",
            action = "precondition_now",
            transport = "cloud",
            status = "succeeded",
            createdAt = "2026-12-20T00:00:00Z",
        )

        val vm = WearViewModel(sessionStore, api, syncClient, snapshotStore)
        advanceUntilIdle()

        vm.executeAction(action)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.feedbackIsError)
        assertEquals("Precondition now sent", vm.uiState.value.feedbackMessage)
    }
}
