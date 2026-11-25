package com.acelohan.nomorelate.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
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
