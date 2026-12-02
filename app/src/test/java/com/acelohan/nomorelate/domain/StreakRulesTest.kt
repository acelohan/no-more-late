package com.acelohan.nomorelate.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class StreakRulesTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val deadline = ZonedDateTime.of(2026, 12, 1, 8, 30, 0, 0, zone)

    @Test
    fun perfectDayIsBeforeOrAtTheDeadline() {
        assertEquals(
            StreakDayStatus.PERFECT,
            StreakRules.statusFor(deadline.toLocalDate(), deadline, deadline),
        )
        assertEquals(
            StreakDayStatus.PERFECT,
            StreakRules.statusFor(deadline.toLocalDate(), deadline, deadline.minusMinutes(1)),
        )
    }

    @Test
    fun graceDayIsWithinThirtyMinutes() {
        assertEquals(
            StreakDayStatus.GRACE,
            StreakRules.statusFor(deadline.toLocalDate(), deadline, deadline.plusMinutes(30)),
        )
        assertEquals(
            StreakDayStatus.GRACE,
            StreakRules.statusFor(deadline.toLocalDate(), deadline, deadline.plusSeconds(30 * 60)),
        )
    }

    @Test
    fun missedDayIsAfterGrace() {
        assertEquals(
            StreakDayStatus.MISSED,
            StreakRules.statusFor(deadline.toLocalDate(), deadline, deadline.plusSeconds(30 * 60 + 1)),
        )
    }

    @Test
    fun tierIsBasedOnCurrentStreak() {
        assertEquals(StreakTier.SPARK, StreakRules.tierFor(0))
        assertEquals(StreakTier.FLAME, StreakRules.tierFor(3))
        assertEquals(StreakTier.BONFIRE, StreakRules.tierFor(7))
        assertEquals(StreakTier.INFERNO, StreakRules.tierFor(14))
    }

    @Test
    fun stateCountsOnlyConsecutiveGoodDays() {
        val today = LocalDate.of(2026, 12, 1)
        val days = listOf(
            StreakDay(today.minusDays(2), StreakDayStatus.PERFECT),
            StreakDay(today.minusDays(1), StreakDayStatus.GRACE),
            StreakDay(today, StreakDayStatus.MISSED),
        )
        val state = StreakRules.state(days, today, 0)
        assertEquals(0, state.currentStreak)
        assertEquals(2, state.bestStreak)
        assertEquals(StreakTier.SPARK, state.tier)
    }

    @Test
    fun freezeKeepsStreakAlive() {
        val today = LocalDate.of(2026, 12, 1)
        val days = listOf(
            StreakDay(today.minusDays(2), StreakDayStatus.PERFECT),
            StreakDay(today.minusDays(1), StreakDayStatus.FROZEN),
            StreakDay(today, StreakDayStatus.PERFECT),
        )
        val state = StreakRules.state(days, today, 0)
        assertEquals(3, state.currentStreak)
        assertEquals(3, state.bestStreak)
        assertEquals(StreakTier.FLAME, state.tier)
    }
}
