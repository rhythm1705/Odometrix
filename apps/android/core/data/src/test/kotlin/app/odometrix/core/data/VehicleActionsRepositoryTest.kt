package app.odometrix.core.data

import app.odometrix.core.model.RivianPhoneKeyStatus
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleActionDescriptor
import app.odometrix.core.model.VehicleCommandExecution
import app.odometrix.core.network.OdometrixApiClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleActionsRepositoryTest {

    @Test
    fun cachesCapabilitiesPerVehicle() = runTest {
        val api = mockk<OdometrixApiClient>()
        val caps = VehicleActionCapabilities(
            vehicleId = "v-r2",
            provider = "rivian",
            model = "R2",
            transport = "parallax",
            phoneKeyPaired = false,
            actions = listOf(
                VehicleActionDescriptor(
                    action = "precondition_now",
                    label = "Precondition now",
                    category = "climate",
                    tier = "cloud",
                    supported = true,
                    available = true,
                ),
            ),
        )
        coEvery { api.getVehicleActions("v-r2") } returns caps

        val repo = VehicleActionsRepository(api)
        val result = repo.getCapabilities("v-r2")

        assertTrue(result.isSuccess)
        assertEquals(caps, repo.capabilitiesByVehicle.value["v-r2"])
    }

    @Test
    fun executesActionAndRefreshesCapabilitiesOnPhoneKeyChange() = runTest {
        val api = mockk<OdometrixApiClient>()
        val exec = VehicleCommandExecution(
            id = "exec-1",
            vehicleId = "v-r2",
            userId = "u-1",
            action = "precondition_now",
            transport = "cloud",
            status = "succeeded",
            createdAt = "2026-12-20T00:00:00Z",
        )
        val enrolled = RivianPhoneKeyStatus(
            vehicleId = "v-r2",
            enrolled = true,
            paired = false,
            enrollmentState = "pending_ble",
        )
        coEvery { api.executeVehicleAction("v-r2", any()) } returns exec
        coEvery { api.enrollRivianPhoneKey("v-r2", any()) } returns enrolled
        coEvery { api.getVehicleActions("v-r2") } returns VehicleActionCapabilities(
            vehicleId = "v-r2",
            provider = "rivian",
            model = "R2",
            transport = "parallax",
            phoneKeyPaired = false,
        )

        val repo = VehicleActionsRepository(api)
        assertEquals("succeeded", repo.executeAction("v-r2", "precondition_now").getOrThrow().status)
        assertTrue(repo.enrollPhoneKey("v-r2").getOrThrow().enrolled)
        coVerify(exactly = 1) { api.getVehicleActions("v-r2") }
    }
}
