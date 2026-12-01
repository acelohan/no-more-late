package com.acelohan.nomorelate.domain

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommuteRulesTest {
    private val settings = CommuteSettings()
    private val vietnam = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test
    fun computesDefaultMilestonesAndTheirBoundaries() {
        val session = startAt("2026-11-25T00:00:00Z")
        val prep = Instant.parse("2026-11-25T00:50:00Z")
        val leave = Instant.parse("2026-11-25T01:05:00Z")
        val target = Instant.parse("2026-11-25T01:30:00Z")

        assertEquals(prep, session.prepAt)
        assertEquals(leave, session.leaveAt)
        assertEquals(target, session.targetAt)
        assertEquals(CommutePhase.BEFORE_PREP, CommuteRules.phase(session, prep.minusMillis(1)))
        assertEquals(CommutePhase.GET_READY, CommuteRules.phase(session, prep))
        assertEquals(CommutePhase.LEAVE, CommuteRules.phase(session, leave))
        assertEquals(CommutePhase.DEADLINE, CommuteRules.phase(session, target))
    }

    @Test
    fun atOrAfterChosenTimeUsesTomorrow() {
        val tomorrow = Instant.parse("2026-11-26T01:30:00Z")
        assertEquals(tomorrow, startAt("2026-11-25T01:30:00Z").targetAt)
        assertEquals(tomorrow, startAt("2026-11-25T01:30:00.001Z").targetAt)
    }

    @Test
    fun milestonesCanFallOnThePreviousLocalDay() {
        val midnightSettings = settings.copy(targetTime = LocalTime.of(0, 15))
        val session = startAt("2026-11-25T16:30:00Z", midnightSettings)
        assertEquals(Instant.parse("2026-11-25T17:15:00Z"), session.targetAt)
        assertEquals(Instant.parse("2026-11-25T16:50:00Z"), session.leaveAt)
        assertEquals(Instant.parse("2026-11-25T16:35:00Z"), session.prepAt)
        assertTrue(session.prepAt!!.atZone(vietnam).toLocalDate().isBefore(session.targetAt.atZone(vietnam).toLocalDate()))
    }

    @Test
    fun zeroPrepOmitsThatAlertAndLateStartResolvesToLeave() {
        val noPrep = settings.copy(prepMinutes = 0)
        val session = startAt("2026-11-25T01:10:00Z", noPrep)
        assertNull(session.prepAt)
        assertEquals(CommutePhase.LEAVE, CommuteRules.phase(session, session.startedAt))
        assertEquals(CommutePhase.BEFORE_PREP, CommuteRules.phase(session, session.leaveAt.minusMillis(1)))
    }

    @Test
    fun arrivalIsOnTimeAtTheDeadlineButLateOneMillisecondLater() {
        val session = startAt("2026-11-25T01:05:00Z")
        val reading = ClockReading(session.targetAt, 1_501_000, 8, vietnam)
        assertTrue(CommuteRules.complete(session, reading).onTime)
        assertFalse(CommuteRules.complete(session, reading.copy(now = reading.now.plusMillis(1))).onTime)
    }

    @Test
    fun comparisonUsesUnroundedHalfMinuteBoundaries() {
        val trip = CompletedTrip("session", Instant.EPOCH, 0, 25, true)
        assertEquals(EstimateComparison.UNDER, trip.copy(actualMillis = 1_469_999).comparison)
        assertEquals(EstimateComparison.CLOSE, trip.copy(actualMillis = 1_470_000).comparison)
        assertEquals(EstimateComparison.CLOSE, trip.copy(actualMillis = 1_530_000).comparison)
        assertEquals(EstimateComparison.OVER, trip.copy(actualMillis = 1_530_001).comparison)
    }

    @Test
    fun durationUsesMonotonicTimeWithinTheSameBootAndWallTimeAfterReboot() {
        val session = startAt("2026-11-25T00:00:00Z")
        val arrived = session.startedAt.plusSeconds(300)
        val reading = ClockReading(arrived, 61_000, 8, ZoneId.of("UTC"))
        assertEquals(60_000L, CommuteRules.complete(session, reading).actualMillis)
        assertEquals(300_000L, CommuteRules.complete(session, reading.copy(bootCount = 9)).actualMillis)
        assertEquals(0L, CommuteRules.complete(
            session,
            reading.copy(now = session.startedAt.minusSeconds(60), bootCount = 9),
        ).actualMillis)
    }

    @Test
    fun historyStatsCountAllTripsIncludingRunsOlderThanTwentyEntries() {
        val latest = listOf(true, true, false, true, false)
        val older = List(23) { true }
        assertEquals(HistoryStats(28, 26, 2, 23), CommuteRules.historyStats(latest + older))
        assertEquals(HistoryStats(0, 0, 0, 0), CommuteRules.historyStats(emptyList()))
        assertEquals(HistoryStats(2, 1, 0, 1), CommuteRules.historyStats(listOf(false, true)))
    }

    @Test
    fun liveCountdownTargetsPrepThenLeaveThenDeadline() {
        val session = startAt("2026-11-25T00:00:00Z")
        assertEquals(
            CommutePhase.GET_READY to Instant.parse("2026-11-25T00:50:00Z"),
            CommuteRules.liveTarget(session, Instant.parse("2026-11-25T00:00:00Z")),
        )
        assertEquals(
            CommutePhase.LEAVE to Instant.parse("2026-11-25T01:05:00Z"),
            CommuteRules.liveTarget(session, Instant.parse("2026-11-25T00:50:00Z")),
        )
        assertEquals(
            CommutePhase.DEADLINE to Instant.parse("2026-11-25T01:30:00Z"),
            CommuteRules.liveTarget(session, Instant.parse("2026-11-25T01:05:00Z")),
        )
        assertNull(CommuteRules.liveTarget(session, Instant.parse("2026-11-25T01:30:00Z")))
    }

    @Test
    fun liveCountdownSkipsPrepWhenPrepIsZero() {
        val session = startAt("2026-11-25T00:00:00Z", settings.copy(prepMinutes = 0))
        assertNull(session.prepAt)
        assertEquals(
            CommutePhase.LEAVE to session.leaveAt,
            CommuteRules.liveTarget(session, session.startedAt),
        )
    }

    private fun startAt(now: String, settings: CommuteSettings = this.settings) = CommuteRules.start(
        id = "session",
        settings = settings,
        reading = ClockReading(Instant.parse(now), 1_000, 8, vietnam),
    )
}
