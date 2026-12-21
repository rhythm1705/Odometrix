package app.odometrix.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripGrouperTest {

    private fun drive(
        id: String,
        vehicleId: String? = "veh-1",
        startedAt: String?,
        endedAt: String? = null,
        durationSeconds: Long? = null,
        distanceMi: Double? = null,
        energyKwh: Double? = null,
        effWhMi: Double? = null,
        socStart: Double? = null,
        socEnd: Double? = null,
        startPlace: String? = null,
        endPlace: String? = null,
        tags: List<TripTag> = emptyList(),
    ) = TripSummary(
        id = id,
        vehicleId = vehicleId,
        startedAt = startedAt,
        endedAt = endedAt,
        durationSecondsLegacy = durationSeconds,
        distanceMi = distanceMi,
        energyUsedKwh = energyKwh,
        efficiencyWhMi = effWhMi,
        socStart = socStart,
        socEnd = socEnd,
        startPlace = startPlace,
        endPlace = endPlace,
        tags = tags,
    )

    @Test
    fun `returns empty list for empty input`() {
        assertTrue(TripGrouper.group(emptyList()).isEmpty())
    }

    @Test
    fun `keeps single isolated drive as 1-leg trip preserving id and metrics`() {
        val d = drive(
            id = "d1",
            startedAt = "2026-04-01T08:00:00Z",
            endedAt = "2026-04-01T08:30:00Z",
            durationSeconds = 1800,
            distanceMi = 20.0,
            energyKwh = 8.0,
            socStart = 80.0,
            socEnd = 74.0,
            startPlace = "Home",
            endPlace = "Office",
        )

        val groups = TripGrouper.group(listOf(d))
        assertEquals(1, groups.size)
        val g = groups.first()
        assertEquals("d1", g.tripId)
        assertEquals(1, g.legCount)
        assertFalse(g.isMultiLeg)
        assertEquals("Home → Office", g.routeTitle)
        assertEquals(20.0, g.totalDistanceMiles!!, 1e-6)
        assertEquals(1800L, g.totalDurationSeconds)
        assertEquals(8.0, g.totalEnergyUsedKwh!!, 1e-6)
        assertEquals(400.0, g.averageEfficiencyWhMi!!, 1e-6)
        assertTrue(g.stopDurationsSeconds.isEmpty())
    }

    @Test
    fun `groups consecutive drives within threshold and aggregates route, distance, duration, energy, stops, and tags`() {
        val tagRoadTrip = TripTag(id = "t1", name = "Road Trip")
        val tagFamily = TripTag(id = "t2", name = "Family")

        // Provided out-of-order (newest-first, like API responses) to prove deterministic chronological sorting
        val leg2 = drive(
            id = "leg-2",
            startedAt = "2026-04-01T11:30:00Z", // 90 min after leg1 ended (within 180m default)
            endedAt = "2026-04-01T13:00:00Z",
            durationSeconds = 5400,
            distanceMi = 90.0,
            energyKwh = 36.0,
            socStart = 68.0,
            socEnd = 42.0,
            startPlace = "Rancho Charger",
            endPlace = "Tahoe Cabin",
            tags = listOf(tagRoadTrip, tagFamily),
        )
        val leg1 = drive(
            id = "leg-1",
            startedAt = "2026-04-01T09:00:00Z",
            endedAt = "2026-04-01T10:00:00Z",
            durationSeconds = 3600,
            distanceMi = 60.0,
            energyKwh = 24.0,
            socStart = 85.0,
            socEnd = 68.0,
            startPlace = "Home",
            endPlace = "Rancho Charger",
            tags = listOf(tagRoadTrip),
        )

        val groups = TripGrouper.group(listOf(leg2, leg1), maxGapMinutes = 180)
        assertEquals(1, groups.size)
        val g = groups.first()
        assertEquals(2, g.legCount)
        assertTrue(g.isMultiLeg)
        assertEquals(1, g.stopCount)
        assertEquals("Home → Tahoe Cabin", g.routeTitle)
        assertEquals("2026-04-01T09:00:00Z", g.startTime)
        assertEquals("2026-04-01T13:00:00Z", g.endTime)
        assertEquals(150.0, g.totalDistanceMiles!!, 1e-6)
        assertEquals(9000L, g.totalDurationSeconds)
        assertEquals(60.0, g.totalEnergyUsedKwh!!, 1e-6)
        assertEquals(400.0, g.averageEfficiencyWhMi!!, 1e-6)
        assertEquals(85.0, g.socStart!!, 1e-6)
        assertEquals(42.0, g.socEnd!!, 1e-6)
        assertEquals(listOf(5400L), g.stopDurationsSeconds)
        assertEquals(listOf("leg-1", "leg-2"), g.drives.map { it.id })
        assertEquals(2, g.tags.size)
    }

    @Test
    fun `splits consecutive drives when idle gap exceeds threshold and honors exact boundary`() {
        val d1 = drive(
            id = "d1",
            startedAt = "2026-04-01T08:00:00Z",
            endedAt = "2026-04-01T09:00:00Z",
            distanceMi = 10.0,
        )
        // Exactly 180 minutes after d1 ended -> merged
        val d2 = drive(
            id = "d2",
            startedAt = "2026-04-01T12:00:00Z",
            endedAt = "2026-04-01T12:30:00Z",
            distanceMi = 15.0,
        )
        // 181 minutes after d2 ended -> separate trip
        val d3 = drive(
            id = "d3",
            startedAt = "2026-04-01T15:31:00Z",
            endedAt = "2026-04-01T16:00:00Z",
            distanceMi = 12.0,
        )

        val groups = TripGrouper.group(listOf(d1, d2, d3), maxGapMinutes = 180)
        assertEquals(2, groups.size)
        // Returned newest-first
        assertEquals("d3", groups[0].tripId)
        assertEquals(1, groups[0].legCount)
        assertEquals(2, groups[1].legCount)
        assertEquals(listOf(10_800L), groups[1].stopDurationsSeconds)
    }

    @Test
    fun `never merges drives from different vehicles even with overlapping or small gaps`() {
        val v1Drive = drive(
            id = "v1-d1",
            vehicleId = "veh-1",
            startedAt = "2026-04-01T08:00:00Z",
            endedAt = "2026-04-01T08:30:00Z",
            distanceMi = 10.0,
        )
        val v2Drive = drive(
            id = "v2-d1",
            vehicleId = "veh-2",
            startedAt = "2026-04-01T08:40:00Z",
            endedAt = "2026-04-01T09:00:00Z",
            distanceMi = 12.0,
        )

        val groups = TripGrouper.group(listOf(v1Drive, v2Drive), maxGapMinutes = 180)
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.legCount == 1 })
    }

    @Test
    fun `falls back to startedAt plus durationSeconds when endedAt is missing`() {
        val d1 = drive(
            id = "d1",
            startedAt = "2026-04-01T10:00:00Z",
            endedAt = null,
            durationSeconds = 1800, // ends at 10:30Z
            distanceMi = 20.0,
            effWhMi = 380.0,
        )
        val d2 = drive(
            id = "d2",
            startedAt = "2026-04-01T11:00:00Z", // 30m after 10:30Z
            endedAt = "2026-04-01T11:20:00Z",
            durationSeconds = 1200,
            distanceMi = 10.0,
            effWhMi = 440.0,
        )

        val groups = TripGrouper.group(listOf(d1, d2), maxGapMinutes = 60)
        assertEquals(1, groups.size)
        val g = groups.first()
        assertEquals(2, g.legCount)
        assertEquals(listOf(1800L), g.stopDurationsSeconds)
        // Distance-weighted fallback efficiency when energyUsedKwh is missing: (380*20 + 440*10) / 30 = 400.0
        assertEquals(400.0, g.averageEfficiencyWhMi!!, 1e-6)
        assertNull(g.totalEnergyUsedKwh)
    }

    @Test
    fun `buildTimeline attaches mid-trip charging to multi-leg trip and interleaves between-trip charges`() {
        val d1 = drive(
            id = "d1",
            startedAt = "2026-04-01T09:00:00Z",
            endedAt = "2026-04-01T10:00:00Z",
            distanceMi = 50.0,
        )
        val d2 = drive(
            id = "d2",
            startedAt = "2026-04-01T10:45:00Z",
            endedAt = "2026-04-01T11:30:00Z",
            distanceMi = 40.0,
        )
        val d3 = drive(
            id = "d3",
            startedAt = "2026-04-02T08:00:00Z",
            endedAt = "2026-04-02T08:30:00Z",
            distanceMi = 15.0,
        )
        val midCharge = ChargeSessionSummary(
            id = "c-mid",
            startedAt = "2026-04-01T10:05:00Z",
            endedAt = "2026-04-01T10:40:00Z",
            kwhAdded = 32.0,
            chargerType = "DC",
        )
        val homeCharge = ChargeSessionSummary(
            id = "c-home",
            startedAt = "2026-04-01T21:00:00Z",
            endedAt = "2026-04-02T02:00:00Z",
            kwhAdded = 45.0,
            chargerType = "AC",
        )

        val timeline = TripGrouper.buildTimeline(
            drives = listOf(d1, d2, d3),
            chargeSessions = listOf(midCharge, homeCharge),
            maxGapMinutes = 120,
        )

        assertEquals(3, timeline.size)
        assertTrue(timeline[0] is TripsTimelineItem.TripItem) // d3 (Apr 2 08:00)
        assertTrue(timeline[1] is TripsTimelineItem.ChargeStopItem) // c-home (Apr 1 21:00)
        assertTrue(timeline[2] is TripsTimelineItem.TripItem) // d1+d2 (Apr 1 09:00)
        val multiLeg = (timeline[2] as TripsTimelineItem.TripItem).group
        assertEquals(1, multiLeg.midTripCharges[0]?.size)
        assertEquals("c-mid", multiLeg.midTripCharges[0]?.first()?.id)
    }

    @Test
    fun `groupUntilHome merges away-from-home drives even after long parked stop and splits at home`() {
        val home = SavedPlace(
            id = "home-1",
            name = "Seattle Home",
            latitude = 47.6101,
            longitude = -122.3344,
            radiusMeters = 200.0,
            isHome = true,
            placeType = "home",
        )
        // Drive 1: Home -> Hotel (ends away)
        val d1 = drive(
            id = "d1",
            startedAt = "2026-04-01T09:00:00Z",
            endedAt = "2026-04-01T11:00:00Z",
            distanceMi = 60.0,
            startPlace = "Seattle Home",
            endPlace = "Hotel",
        )
        // Drive 2: Hotel -> Ski Lodge 24 hours later (still away from home -> MUST merge with d1)
        val d2 = drive(
            id = "d2",
            startedAt = "2026-04-02T11:00:00Z",
            endedAt = "2026-04-02T12:00:00Z",
            distanceMi = 15.0,
            startPlace = "Hotel",
            endPlace = "Ski Lodge",
        )
        // Drive 3: Ski Lodge -> Home (completes the trip at Home -> MUST merge with d1+d2)
        val d3 = drive(
            id = "d3",
            startedAt = "2026-04-02T17:00:00Z",
            endedAt = "2026-04-02T19:00:00Z",
            distanceMi = 75.0,
            startPlace = "Ski Lodge",
            endPlace = "Seattle Home",
        )
        // Drive 4: Home -> Grocery 10 min later (<= 1 hr at Home -> MUST stay in the same trip)
        val d4 = drive(
            id = "d4",
            startedAt = "2026-04-02T19:10:00Z",
            endedAt = "2026-04-02T19:25:00Z",
            distanceMi = 3.0,
            startPlace = "Seattle Home",
            endPlace = "Grocery",
        )
        // Drive 5: Home -> Work 61 min after returning home (> 1 hr at Home -> MUST start a NEW trip)
        val d5 = drive(
            id = "d5",
            startedAt = "2026-04-02T20:26:00Z",
            endedAt = "2026-04-02T20:45:00Z",
            distanceMi = 8.0,
            startPlace = "Seattle Home",
            endPlace = "Work",
        )

        val groups = TripGrouper.group(
            drives = listOf(d1, d2, d3, d4, d5),
            homePlaces = listOf(home),
            groupUntilHome = true,
        )
        assertEquals(2, groups.size)
        // Newest-first
        assertEquals(1, groups[0].legCount)
        assertEquals("d5", groups[0].tripId)
        assertEquals(4, groups[1].legCount)
        assertEquals(listOf("d1", "d2", "d3", "d4"), groups[1].drives.map { it.id })
    }

    @Test
    fun `groupUntilHome preserves historical Home splits after moving and respects 7-day cap`() {
        // User moved to a brand new home address
        val newHome = SavedPlace(
            id = "home-new",
            name = "New House",
            latitude = 47.7000,
            longitude = -122.2000,
            radiusMeters = 200.0,
            isHome = true,
            placeType = "home",
        )
        // Old drive still labeled "Home" from before moving
        val oldReturn = drive(
            id = "old-1",
            startedAt = "2026-03-01T10:00:00Z",
            endedAt = "2026-03-01T10:30:00Z",
            distanceMi = 10.0,
            startPlace = "Office",
            endPlace = "Home",
        )
        // 65 min later at Home (> 1 hr -> MUST split)
        val oldDepart = drive(
            id = "old-2",
            startedAt = "2026-03-01T11:35:00Z",
            endedAt = "2026-03-01T11:55:00Z",
            distanceMi = 5.0,
            startPlace = "Home",
            endPlace = "Old Cafe",
        )
        // 10 days later (exceeds 7-day safety cap even without a Home label)
        val afterCap = drive(
            id = "cap-3",
            startedAt = "2026-03-11T12:00:00Z",
            endedAt = "2026-03-11T12:30:00Z",
            distanceMi = 8.0,
            startPlace = "Old Cafe",
            endPlace = "New House",
        )

        val groups = TripGrouper.group(
            drives = listOf(oldReturn, oldDepart, afterCap),
            homePlaces = listOf(newHome),
            groupUntilHome = true,
        )
        assertEquals(3, groups.size)
        assertTrue(groups.all { it.legCount == 1 })
    }
}
