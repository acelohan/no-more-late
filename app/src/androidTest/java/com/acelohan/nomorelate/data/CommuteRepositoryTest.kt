package com.acelohan.nomorelate.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
import com.acelohan.nomorelate.domain.CommutePhase
import com.acelohan.nomorelate.domain.HistoryStats
import com.acelohan.nomorelate.domain.TravelMode
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommuteRepositoryTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File
    private lateinit var database: CommuteDatabase
    private lateinit var storeScope: CoroutineScope
    private lateinit var repository: CommuteRepository

    private var reading = ClockReading(
        now = Instant.parse("2026-11-25T00:00:00Z"),
        elapsedMillis = 1_000,
        bootCount = 4,
        zoneId = ZoneId.of("Asia/Ho_Chi_Minh"),
    )

    @Before
    fun openStorage() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "phase2-${UUID.randomUUID()}"
        databaseName = "$id.db"
        preferencesFile = File(context.cacheDir, "$id.preferences_pb")
        reopen()
    }

    @After
    fun closeStorage() {
        runBlocking { close() }
        context.deleteDatabase(databaseName)
        preferencesFile.delete()
    }

    @Test
    fun reopensSettingsAndSessionAndCompletesUsingTheOriginalEstimate() {
        runBlocking {
            repository.updateSettings {
                it.copy(
                    origin = "Home",
                    destination = "Work",
                    travelMode = TravelMode.CAR,
                    prepMinutes = 0,
                    travelEstimateMinutes = 35,
                    targetTime = LocalTime.of(9, 0),
                    isMuted = true,
                )
            }
            val original = repository.start()
            repository.updateSettings { it.copy(travelEstimateMinutes = 50) }

            close()
            reopen()

            assertEquals(original.settings.copy(travelEstimateMinutes = 50), repository.settings.first())
            assertEquals(original, repository.activeSession.first())
            assertEquals(original, repository.start())

            reading = reading.copy(now = original.startedAt.plusSeconds(1_800), elapsedMillis = 1_801_000)
            val first = async { repository.arrive(original.id) }
            val second = async { repository.arrive(original.id) }
            val trip = listOfNotNull(first.await(), second.await()).single()
            assertEquals(35, trip.estimatedMinutes)
            assertEquals(30.0, trip.actualMinutes, 0.0)
            assertTrue(trip.onTime)
            assertNull(repository.activeSession.first())

            close()
            reopen()
            assertNull(repository.activeSession.first())
            assertEquals(listOf(trip), repository.history.first().recent)
        }
    }

    @Test
    fun resetDoesNotSaveAndStaleActionsCannotAffectTheNextSession() {
        runBlocking {
            val old = repository.start()
            assertTrue(repository.reset(old.id))
            val current = repository.start()
            assertFalse(repository.reset(old.id))
            assertNull(repository.arrive(old.id))
            assertEquals(current, repository.activeSession.first())
            assertTrue(repository.history.first().recent.isEmpty())
        }
    }

    @Test
    fun claimsEachPhaseOnceAndKeepsSilencedDeadlineAcrossDatabaseReopen() {
        runBlocking {
            val session = repository.start()
            assertEquals(ReminderState(session.id, null, false), repository.activeReminderState.first())
            assertFalse(repository.claimReminder(session.id, CommutePhase.BEFORE_PREP))

            val competingClaims = List(2) { async { repository.claimReminder(session.id, CommutePhase.GET_READY) } }
            assertEquals(1, competingClaims.count { it.await() })
            assertTrue(repository.claimReminder(session.id, CommutePhase.LEAVE))
            assertFalse(repository.claimReminder(session.id, CommutePhase.GET_READY))
            assertTrue(repository.silenceDeadline(session.id))
            assertFalse(repository.claimReminder(session.id, CommutePhase.DEADLINE))

            close()
            reopen()

            assertEquals(session, repository.currentSession())
            assertEquals(ReminderState(session.id, CommutePhase.LEAVE, true), repository.reminderState(session.id))
            assertFalse(repository.claimReminder(session.id, CommutePhase.DEADLINE))
            assertTrue(repository.reset(session.id))
            val replacement = repository.start()
            assertFalse(repository.silenceDeadline(session.id))
            assertFalse(repository.claimReminder(session.id, CommutePhase.DEADLINE))
            assertNull(repository.reminderState(session.id))
            assertEquals(ReminderState(replacement.id, null, false), repository.activeReminderState.first())
            assertTrue(repository.claimReminder(replacement.id, CommutePhase.DEADLINE))
            assertFalse(repository.claimReminder(replacement.id, CommutePhase.DEADLINE))
        }
    }

    @Test
    fun migratesExistingVersionOneSessionAndHistoryWithFreshReminderState() {
        runBlocking {
            close()
            val oldFile = context.getDatabasePath(databaseName)
            check(oldFile.parentFile?.let { it.mkdirs() || it.isDirectory } == true)
            SQLiteDatabase.openOrCreateDatabase(oldFile, null).use { v1 ->
                v1.execSQL(
                    """
                    CREATE TABLE active_session (
                        sessionId TEXT NOT NULL, startedAt TEXT NOT NULL, startedElapsedMillis INTEGER NOT NULL,
                        bootCount INTEGER, zoneId TEXT NOT NULL, targetAt TEXT NOT NULL, leaveAt TEXT NOT NULL,
                        prepAt TEXT, slot INTEGER NOT NULL PRIMARY KEY, settings_origin TEXT NOT NULL,
                        settings_destination TEXT NOT NULL, settings_travelMode TEXT NOT NULL,
                        settings_prepMinutes INTEGER NOT NULL, settings_travelEstimateMinutes INTEGER NOT NULL,
                        settings_targetTime TEXT NOT NULL, settings_isMuted INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                v1.execSQL(
                    """
                    CREATE TABLE completed_trips (
                        sessionId TEXT NOT NULL, arrivedAt TEXT NOT NULL, actualMillis INTEGER NOT NULL,
                        estimatedMinutes INTEGER NOT NULL, onTime INTEGER NOT NULL,
                        sequence INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
                    )
                    """.trimIndent(),
                )
                v1.execSQL("CREATE UNIQUE INDEX index_completed_trips_sessionId ON completed_trips (sessionId)")
                v1.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
                v1.execSQL("INSERT INTO room_master_table VALUES (42, '7e024123c259b6cfe561975f91f03d4f')")
                v1.execSQL(
                    """
                    INSERT INTO active_session VALUES (
                        'old-session', '2026-11-25T00:00:00Z', 1000, 4, 'Asia/Ho_Chi_Minh',
                        '2026-11-25T01:30:00Z', '2026-11-25T01:05:00Z', '2026-11-25T00:50:00Z',
                        1, 'Home', 'Work', 'MOTORCYCLE', 15, 25, '08:30', 0
                    )
                    """.trimIndent(),
                )
                v1.execSQL(
                    "INSERT INTO completed_trips VALUES ('old-trip', '2026-11-24T01:30:00Z', 10000, 25, 1, 1)",
                )
                v1.version = 1
            }
            reopen()

            val session = requireNotNull(repository.currentSession())
            assertEquals("old-session", session.id)
            assertEquals("Home", session.settings.origin)
            assertEquals("old-trip", repository.history.first().recent.single().sessionId)
            assertEquals(ReminderState(session.id, null, false), repository.reminderState(session.id))
            assertTrue(repository.claimReminder(session.id, CommutePhase.LEAVE))
        }
    }

    @Test
    fun keepsAllTripsButOnlyShowsTwentyAndClearingUpdatesObservers() {
        runBlocking {
            val sessionIds = buildList {
                repeat(23) {
                    val session = repository.start()
                    val trip = requireNotNull(repository.arrive(session.id))
                    add(trip.sessionId)
                }
            }
            val history = repository.history.first()
            assertEquals(HistoryStats(23, 23, 23, 23), history.stats)
            assertEquals(sessionIds.asReversed().take(20), history.recent.map { it.sessionId })

            val initialSeen = kotlinx.coroutines.CompletableDeferred<Unit>()
            val cleared = async {
                withTimeout(5_000) {
                    repository.history.first {
                        if (it.stats.total == 23) initialSeen.complete(Unit)
                        it.stats.total == 0
                    }
                }
            }
            withTimeout(5_000) { initialSeen.await() }
            repository.clearHistory()
            assertEquals(CommuteHistory(emptyList(), HistoryStats(0, 0, 0, 0)), cleared.await())
        }
    }

    private fun reopen() {
        database = Room.databaseBuilder(context, CommuteDatabase::class.java, databaseName).build()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val preferences = PreferenceDataStoreFactory.create(scope = storeScope) { preferencesFile }
        repository = CommuteRepository(database, CommuteSettingsStore(preferences)) { reading }
    }

    private suspend fun close() {
        database.close()
        storeScope.coroutineContext.job.cancelAndJoin()
    }
}
