package com.acelohan.nomorelate.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class StreakDayStatus {
    PERFECT,
    GRACE,
    FROZEN,
    MISSED,
    UPCOMING,
}

enum class StreakTier {
    SPARK,
    FLAME,
    BONFIRE,
    INFERNO,
}

data class StreakDay(
    val date: LocalDate,
    val status: StreakDayStatus,
    val checkInAt: ZonedDateTime? = null,
    val deadlineAt: ZonedDateTime? = null,
)

data class StreakState(
    val currentStreak: Int,
    val bestStreak: Int,
    val tier: StreakTier,
    val freezeCount: Int,
    val today: StreakDay,
    val week: List<StreakDay>,
    val lastMilestone: Int? = null,
)

object StreakRules {
    val graceWindow: Duration = Duration.ofMinutes(30)

    val milestones: List<Int> = listOf(3, 7, 14, 30)

    fun tierFor(streak: Int): StreakTier = when {
        streak >= 14 -> StreakTier.INFERNO
        streak >= 7 -> StreakTier.BONFIRE
        streak >= 3 -> StreakTier.FLAME
        else -> StreakTier.SPARK
    }

    fun milestoneFor(streak: Int): Int? = milestones.lastOrNull { it <= streak }

    fun statusFor(
        date: LocalDate,
        deadline: ZonedDateTime,
        checkInAt: ZonedDateTime?,
    ): StreakDayStatus {
        if (checkInAt == null) {
            return if (date.isAfter(deadline.toLocalDate())) {
                StreakDayStatus.UPCOMING
            } else {
                StreakDayStatus.MISSED
            }
        }

        return when {
            !checkInAt.isAfter(deadline) -> StreakDayStatus.PERFECT
            Duration.between(deadline, checkInAt) <= graceWindow -> StreakDayStatus.GRACE
            else -> StreakDayStatus.MISSED
        }
    }

    fun deadlineFor(date: LocalDate, targetTime: LocalTime, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.of(date, targetTime, zone)

    fun freezeEnabledFor(date: LocalDate, days: Iterable<StreakDay>): Boolean {
        val weekStart = date.with(java.time.DayOfWeek.MONDAY)
        val weekEnd = weekStart.plusDays(6)
        val week = days.filter { it.date >= weekStart && it.date <= weekEnd }
        return week.count { it.status != StreakDayStatus.MISSED && it.status != StreakDayStatus.UPCOMING } >= 5
    }

    fun state(
        days: Iterable<StreakDay>,
        today: LocalDate,
        freezeCount: Int,
    ): StreakState {
        val sorted = days.sortedBy { it.date }.filter { it.date <= today }
        var best = 0
        var run = 0
        for (day in sorted) {
            if (day.status == StreakDayStatus.MISSED || day.status == StreakDayStatus.UPCOMING) {
                run = 0
            } else {
                run++
                best = maxOf(best, run)
            }
        }

        val last = sorted.lastOrNull()
        var current = 0
        var index = sorted.lastIndex
        while (index >= 0 && sorted[index].status != StreakDayStatus.MISSED && sorted[index].status != StreakDayStatus.UPCOMING) {
            current++
            index--
        }

        val todayDay = sorted.lastOrNull { it.date == today }
            ?: StreakDay(
                date = today,
                status = if (last?.date?.isAfter(today) == true) StreakDayStatus.UPCOMING else StreakDayStatus.MISSED,
            )
        val weekStart = today.with(java.time.DayOfWeek.MONDAY)
        val week = (0..6).map { offset ->
            val date = weekStart.plusDays(offset.toLong())
            sorted.lastOrNull { it.date == date }
                ?: if (date.isAfter(today)) {
                    StreakDay(date, StreakDayStatus.UPCOMING)
                } else {
                    StreakDay(date, StreakDayStatus.MISSED)
                }
        }

        return StreakState(
            currentStreak = current,
            bestStreak = best,
            tier = tierFor(current),
            freezeCount = freezeCount,
            today = todayDay,
            week = week,
            lastMilestone = milestoneFor(current),
        )
    }

    fun weekStart(date: LocalDate): LocalDate = date.with(java.time.DayOfWeek.MONDAY)
}


