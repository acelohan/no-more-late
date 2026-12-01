package com.acelohan.nomorelate.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class TravelMode { MOTORCYCLE, CAR }

data class CommuteSettings(
    val origin: String = "",
    val destination: String = "",
    val travelMode: TravelMode = TravelMode.MOTORCYCLE,
    val prepMinutes: Int = 15,
    val travelEstimateMinutes: Int = 25,
    val targetTime: LocalTime = LocalTime.of(8, 30),
    val isMuted: Boolean = false,
) {
    init {
        require(prepMinutes in 0..180)
        require(travelEstimateMinutes in 1..300)
        require(targetTime.second == 0 && targetTime.nano == 0)
    }
}

data class ClockReading(
    val now: Instant,
    val elapsedMillis: Long,
    val bootCount: Int?,
    val zoneId: ZoneId,
)

fun interface CommuteClock {
    fun read(): ClockReading
}

data class CommuteSession(
    val id: String,
    val startedAt: Instant,
    val startedElapsedMillis: Long,
    val bootCount: Int?,
    val zoneId: ZoneId,
    val targetAt: Instant,
    val leaveAt: Instant,
    val prepAt: Instant?,
    val settings: CommuteSettings,
)

data class CompletedTrip(
    val sessionId: String,
    val arrivedAt: Instant,
    val actualMillis: Long,
    val estimatedMinutes: Int,
    val onTime: Boolean,
) {
    val actualMinutes: Double get() = actualMillis / 60_000.0
    val differenceMinutes: Double get() = differenceMillis / 60_000.0
    private val differenceMillis: Long get() = estimatedMinutes * 60_000L - actualMillis

    val comparison: EstimateComparison get() = when {
        differenceMillis > 30_000 -> EstimateComparison.UNDER
        differenceMillis < -30_000 -> EstimateComparison.OVER
        else -> EstimateComparison.CLOSE
    }
}

enum class EstimateComparison { UNDER, CLOSE, OVER }

enum class CommutePhase { BEFORE_PREP, GET_READY, LEAVE, DEADLINE }

data class HistoryStats(
    val total: Int,
    val onTime: Int,
    val currentStreak: Int,
    val bestStreak: Int,
)

object CommuteRules {
    fun start(id: String, settings: CommuteSettings, reading: ClockReading): CommuteSession {
        val date = reading.now.atZone(reading.zoneId).toLocalDate()
        var target = ZonedDateTime.of(date, settings.targetTime, reading.zoneId).toInstant()
        if (!target.isAfter(reading.now)) {
            target = ZonedDateTime.of(date.plusDays(1), settings.targetTime, reading.zoneId).toInstant()
        }
        val leave = target.minus(Duration.ofMinutes(settings.travelEstimateMinutes.toLong()))
        return CommuteSession(
            id = id,
            startedAt = reading.now,
            startedElapsedMillis = reading.elapsedMillis,
            bootCount = reading.bootCount,
            zoneId = reading.zoneId,
            targetAt = target,
            leaveAt = leave,
            prepAt = settings.prepMinutes.takeIf { it > 0 }
                ?.let { leave.minus(Duration.ofMinutes(it.toLong())) },
            settings = settings,
        )
    }

    fun phase(session: CommuteSession, now: Instant): CommutePhase = when {
        !now.isBefore(session.targetAt) -> CommutePhase.DEADLINE
        !now.isBefore(session.leaveAt) -> CommutePhase.LEAVE
        session.prepAt?.let { !now.isBefore(it) } == true -> CommutePhase.GET_READY
        else -> CommutePhase.BEFORE_PREP
    }

    /**
     * The milestone the live countdown notification counts toward, or null once the
     * deadline is reached (the deadline alarm flow takes over from there).
     */
    fun liveTarget(session: CommuteSession, now: Instant): Pair<CommutePhase, Instant>? =
        when (phase(session, now)) {
            CommutePhase.BEFORE_PREP -> if (session.prepAt != null) {
                CommutePhase.GET_READY to session.prepAt
            } else {
                CommutePhase.LEAVE to session.leaveAt
            }
            CommutePhase.GET_READY -> CommutePhase.LEAVE to session.leaveAt
            CommutePhase.LEAVE -> CommutePhase.DEADLINE to session.targetAt
            CommutePhase.DEADLINE -> null
        }

    fun complete(session: CommuteSession, reading: ClockReading): CompletedTrip {
        val sameBoot = session.bootCount != null && session.bootCount == reading.bootCount &&
            reading.elapsedMillis >= session.startedElapsedMillis
        val elapsed = if (sameBoot) {
            reading.elapsedMillis - session.startedElapsedMillis
        } else {
            Duration.between(session.startedAt, reading.now).toMillis().coerceAtLeast(0)
        }
        return CompletedTrip(
            sessionId = session.id,
            arrivedAt = reading.now,
            actualMillis = elapsed,
            estimatedMinutes = session.settings.travelEstimateMinutes,
            onTime = !reading.now.isAfter(session.targetAt),
        )
    }

    fun historyStats(onTimeNewestFirst: Iterable<Boolean>): HistoryStats {
        var total = 0
        var onTime = 0
        var current = 0
        var run = 0
        var best = 0
        for (trip in onTimeNewestFirst) {
            total++
            if (trip) {
                onTime++
                run++
                if (current == total - 1) current++
                best = maxOf(best, run)
            } else {
                run = 0
            }
        }
        return HistoryStats(total = total, onTime = onTime, currentStreak = current, bestStreak = best)
    }
}
