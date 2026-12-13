package app.riviamigo.core.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MapSnapshotProjectionTest {

    @Test
    fun `projection serializes and deserializes with full precision`() {
        val original = MapSnapshotProjection(
            refMercX = -122.4194,
            refMercY = MapSnapshotProjection.mercatorY(37.7749),
            refNormX = 0.5f,
            refNormY = 0.48f,
            normPerMercX = 12.3456789,
            normPerMercY = -712.9876543,
        )

        val encoded = original.serialize()
        val decoded = MapSnapshotProjection.deserialize(encoded)
        assertNotNull(decoded)
        assertEquals(original.refMercX, decoded!!.refMercX, 1e-9)
        assertEquals(original.refMercY, decoded.refMercY, 1e-9)
        assertEquals(original.refNormX, decoded.refNormX, 1e-6f)
        assertEquals(original.refNormY, decoded.refNormY, 1e-6f)
        assertEquals(original.normPerMercX, decoded.normPerMercX, 1e-9)
        assertEquals(original.normPerMercY, decoded.normPerMercY, 1e-9)

        val ptOrig = original.project(37.78, -122.41, 1000f, 600f)
        val ptDec = decoded.project(37.78, -122.41, 1000f, 600f)
        assertEquals(ptOrig.x, ptDec.x, 1e-3f)
        assertEquals(ptOrig.y, ptDec.y, 1e-3f)
    }

    @Test
    fun `deserialize rejects malformed strings`() {
        assertNull(MapSnapshotProjection.deserialize(""))
        assertNull(MapSnapshotProjection.deserialize("1,2,3"))
        assertNull(MapSnapshotProjection.deserialize("1,2,bad,4,5,6"))
    }

    @Test
    fun `MapSnapshotRequest cacheKey absorbs minor GPS and layout jitter`() {
        val base = MapSnapshotRequest(
            styleUrl = "https://tiles.openfreemap.org/styles/dark",
            minLat = 37.77491,
            maxLat = 37.77491,
            minLng = -122.41941,
            maxLng = -122.41941,
            singlePoint = true,
            bottomOverlayExtraPad = true,
            widthDp = 360,
            heightDp = 320,
            pixelRatio = 2.0f,
        )
        val jittered = base.copy(
            minLat = 37.77492,
            maxLat = 37.77492,
            widthDp = 361,
            heightDp = 322,
        )
        val differentStyle = base.copy(
            styleUrl = "https://tiles.openfreemap.org/styles/positron",
        )

        assertEquals(base.cacheKey, jittered.cacheKey)
        assertNotEquals(base.cacheKey, differentStyle.cacheKey)
    }
}
