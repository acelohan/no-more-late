package com.acelohan.nomorelate.data

import androidx.room.withTransaction
import com.acelohan.nomorelate.data.local.ActiveSessionRow
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.local.toRow
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.CommuteClock
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.CommuteRules
import com.acelohan.nomorelate.domain.CommuteSession
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.CompletedTrip
import com.acelohan.nomorelate.domain.HistoryStats
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class CommuteHistory(val recent: List<CompletedTrip>, val stats: HistoryStats)

data class ReminderState(
    val sessionId: String,
    val lastPhase: CommutePhase?,
    val deadlineSilenced: Boolean,
)

class CommuteRepository(
    private val database: CommuteDatabase,
    private val settingsStore: CommuteSettingsStore,
    private val clock: CommuteClock,
) {
    private val dao = database.commuteDao()
    val streak = StreakRepository(database, settingsStore, clock)
    val streakState = streak.observeStreak()

    val settings = settingsStore.settings
    val activeSession = dao.observeActive().map { it?.toDomain() }.distinctUntilChanged()
    val activeReminderState = dao.observeActive().map { it?.reminderState() }.distinctUntilChanged()
    val history = database.invalidationTracker.createFlow("completed_trips")
        .map {
            database.withTransaction {
                CommuteHistory(
                    recent = dao.recentTrips().map { it.toDomain() },
                    stats = CommuteRules.historyStats(dao.onTimeNewestFirst()),
                )
            }
        }
        .distinctUntilChanged()

    suspend fun updateSettings(transform: (CommuteSettings) -> CommuteSettings) =
        settingsStore.update(transform)

    /** Keeps the existing session if Start is requested again. */
    suspend fun start(): CommuteSession {
        val reading = clock.read()
        val snapshot = settings.first()
        return database.withTransaction {
            dao.active()?.toDomain() ?: CommuteRules.start(UUID.randomUUID().toString(), snapshot, reading)
                .also { dao.insertActive(it.toRow()) }
        }
    }

    /** A stale action cannot close a different session. */
    suspend fun arrive(sessionId: String): CompletedTrip? {
        val reading = clock.read()
        return database.withTransaction {
            val session = dao.active()?.toDomain()?.takeIf { it.id == sessionId }
                ?: return@withTransaction null
            CommuteRules.complete(session, reading).also {
                dao.insertTrip(it.toRow())
                streak.recordCheckIn(it.arrivedAt.atZone(session.zoneId), session.settings, session.zoneId)
                dao.deleteActive(sessionId)
            }
        }
    }

    suspend fun reset(sessionId: String): Boolean = dao.deleteActive(sessionId) != 0

    suspend fun currentSession(): CommuteSession? = dao.active()?.toDomain()

    suspend fun reminderState(sessionId: String): ReminderState? =
        dao.active()?.takeIf { it.sessionId == sessionId }?.reminderState()

    /** Foreground and background delivery compete for one claim for each phase. */
    suspend fun claimReminder(sessionId: String, phase: CommutePhase): Boolean {
        val rank = phase.reminderRank
        if (rank == 0) return false
        return dao.claimReminder(sessionId, rank, phase == CommutePhase.DEADLINE) != 0
    }

    suspend fun silenceDeadline(sessionId: String): Boolean = dao.silenceDeadline(sessionId) != 0

    suspend fun clearHistory() = database.withTransaction {
        dao.clearHistory()
        database.streakDao().clear()
        database.streakFreezeDao().clearAll()
    }
}

// Persisted values must remain stable even if CommutePhase is reordered.
private val CommutePhase.reminderRank: Int get() = when (this) {
    CommutePhase.BEFORE_PREP -> 0
    CommutePhase.GET_READY -> 1
    CommutePhase.LEAVE -> 2
    CommutePhase.DEADLINE -> 3
}

private fun ActiveSessionRow.reminderState(): ReminderState = ReminderState(
    sessionId = sessionId,
    lastPhase = CommutePhase.entries.firstOrNull { lastReminderRank > 0 && it.reminderRank == lastReminderRank },
    deadlineSilenced = deadlineSilenced,
)




