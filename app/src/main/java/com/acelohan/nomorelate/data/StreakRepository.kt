package com.acelohan.nomorelate.data

import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.local.StreakDayRow
import com.acelohan.nomorelate.data.local.StreakFreezeRow
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.CommuteClock
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.StreakDay
import com.acelohan.nomorelate.domain.StreakDayStatus
import com.acelohan.nomorelate.domain.StreakState
import com.acelohan.nomorelate.domain.StreakRules
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class StreakRepository(
    private val database: CommuteDatabase,
    private val settingsStore: CommuteSettingsStore,
    private val clock: CommuteClock,
) {
    private val dao = database.streakDao()
    private val freezeDao = database.streakFreezeDao()

    fun observeStreak(): Flow<StreakState?> =
        combine(
            dao.observeAll(),
            freezeDao.observe(),
            settingsStore.settings,
        ) { rows, freeze, settings ->
            val reading = clock.read()
            val today = reading.now.atZone(reading.zoneId).toLocalDate()
            val days = rows.map { it.toDomain() }.filter { it.date <= today }
            val freezeCount = freeze?.freezeCount ?: 0
            StreakRules.state(days, today, freezeCount)
        }.distinctUntilChanged()

    suspend fun recordCheckIn(
        arrivedAt: ZonedDateTime,
        settings: CommuteSettings,
        zone: ZoneId,
    ) {
        val date = arrivedAt.toLocalDate()
        val deadline = StreakRules.deadlineFor(date, settings.targetTime, zone)
        val nextStatus = StreakRules.statusFor(date, deadline, arrivedAt)
        val existing = dao.byDate(date.toString())
        val selectedStatus = when {
            existing == null -> nextStatus
            isBetter(nextStatus, existing.status) -> nextStatus
            else -> existing.status
        }
        if (existing == null || selectedStatus != existing.status) {
            dao.insert(
                StreakDayRow(
                    date = date.toString(),
                    status = selectedStatus,
                    checkInAt = arrivedAt.toString(),
                    deadlineAt = deadline.toString(),
                    zoneId = zone.id,
                ),
            )
        }
        awardFreezeIfNeeded(date)
    }

    suspend fun useFreeze(date: LocalDate): Boolean {
        val freeze = freezeDao.byId(FREEZE_SLOT) ?: return false
        if (freeze.freezeCount <= 0) return false
        val reading = clock.read()
        val zone = reading.zoneId
        val today = reading.now.atZone(zone).toLocalDate()
        if (date.isAfter(today)) return false
        val existing = dao.byDate(date.toString())
        if (existing != null && existing.status != StreakDayStatus.MISSED) return false
        val settings = settingsStore.settings.first()
        val deadline = StreakRules.deadlineFor(date, settings.targetTime, zone)
        dao.insert(
            StreakDayRow(
                date = date.toString(),
                status = StreakDayStatus.FROZEN,
                checkInAt = existing?.checkInAt,
                deadlineAt = deadline.toString(),
                zoneId = zone.id,
            ),
        )
        freezeDao.insert(freeze.copy(freezeCount = freeze.freezeCount - 1))
        return true
    }

    suspend fun getHistory(from: LocalDate, to: LocalDate): List<StreakDay> {
        return dao.all()
            .map { it.toDomain() }
            .filter { it.date >= from && it.date <= to }
            .sortedBy { it.date }
    }

    private suspend fun awardFreezeIfNeeded(date: LocalDate) {
        val freeze = freezeDao.byId(FREEZE_SLOT)
        val currentWeekStart = StreakRules.weekStart(date)
        val previousWeekStart = currentWeekStart.minusDays(7)
        if (freeze?.lastAwardDate != null) {
            val lastAward = LocalDate.parse(freeze.lastAwardDate)
            if (lastAward == date) return
            if (!lastAward.isBefore(previousWeekStart)) return
        }
        val previousWeekEnd = previousWeekStart.plusDays(6)
        val previousWeek = dao.all().map { it.toDomain() }
            .filter { it.date >= previousWeekStart && it.date <= previousWeekEnd }
        val goodDays = previousWeek.count { it.status != StreakDayStatus.MISSED && it.status != StreakDayStatus.UPCOMING }
        if (goodDays >= 5) {
            freezeDao.insert(
                StreakFreezeRow(
                    id = FREEZE_SLOT,
                    freezeCount = (freeze?.freezeCount ?: 0) + 1,
                    lastAwardDate = date.toString(),
                ),
            )
        }
    }

    private fun isBetter(next: StreakDayStatus, existing: StreakDayStatus): Boolean {
        val ranks = mapOf(
            StreakDayStatus.PERFECT to 0,
            StreakDayStatus.GRACE to 1,
            StreakDayStatus.FROZEN to 2,
            StreakDayStatus.MISSED to 3,
            StreakDayStatus.UPCOMING to 4,
        )
        return ranks[next]!! < ranks[existing]!!
    }

    private companion object {
        const val FREEZE_SLOT = 1
    }
}
