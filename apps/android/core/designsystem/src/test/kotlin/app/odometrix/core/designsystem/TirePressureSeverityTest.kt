package app.odometrix.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class TirePressureSeverityTest {

    @Test
    fun `42 psi tire balanced with 43 psi peers is normal even if TPMS reports borderline warning`() {
        val peerAvg = (42.0 + 43.0 + 43.0 + 43.0) / 4.0
        assertEquals(
            TirePressureSeverity.NORMAL,
            classifyTirePressureSeverity(psi = 42.0, status = "low", peerAveragePsi = peerAvg),
        )
        assertEquals(
            TirePressureSeverity.NORMAL,
            classifyTirePressureSeverity(psi = 42.0, status = "warning", peerAveragePsi = peerAvg),
        )
        assertEquals(
            TirePressureSeverity.NORMAL,
            classifyTirePressureSeverity(psi = 42.0, status = "OK", peerAveragePsi = peerAvg),
        )
    }

    @Test
    fun `pressure below 40 psi or diverging over 2 psi from peers triggers warning`() {
        assertEquals(
            TirePressureSeverity.WARNING,
            classifyTirePressureSeverity(psi = 39.5, status = "OK", peerAveragePsi = 40.0),
        )
        assertEquals(
            TirePressureSeverity.WARNING,
            classifyTirePressureSeverity(psi = 42.0, status = "OK", peerAveragePsi = 45.0),
        )
        assertEquals(
            TirePressureSeverity.WARNING,
            classifyTirePressureSeverity(psi = 55.0, status = "OK", peerAveragePsi = 54.5),
        )
    }

    @Test
    fun `critical or flat status or pressure below 36 psi triggers danger`() {
        assertEquals(
            TirePressureSeverity.DANGER,
            classifyTirePressureSeverity(psi = 35.4, status = "OK", peerAveragePsi = 36.0),
        )
        assertEquals(
            TirePressureSeverity.DANGER,
            classifyTirePressureSeverity(psi = 42.0, status = "critical", peerAveragePsi = 42.0),
        )
        assertEquals(
            TirePressureSeverity.DANGER,
            classifyTirePressureSeverity(psi = 42.0, status = "flat", peerAveragePsi = 42.0),
        )
    }

    @Test
    fun `null psi falls back to status string`() {
        assertEquals(
            TirePressureSeverity.DANGER,
            classifyTirePressureSeverity(psi = null, status = "low"),
        )
        assertEquals(
            TirePressureSeverity.WARNING,
            classifyTirePressureSeverity(psi = null, status = "high"),
        )
        assertEquals(
            TirePressureSeverity.UNKNOWN,
            classifyTirePressureSeverity(psi = null, status = "OK"),
        )
    }
}
