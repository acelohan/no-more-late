package com.acelohan.nomorelate.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.StreakDayStatus
import com.acelohan.nomorelate.domain.StreakTier
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StreakRepositoryTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File
    private lateinit var database: CommuteDatabase
    private lateinit var storeScope: CoroutineScope
    private lateinit var repository: CommuteRepository

    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val targetTime = LocalTime.of(8, 30)
    private var reading = ClockReading(
        now = ZonedDateTime.of(2026, 11, 30, 8, 0, 0, 0, zone).toInstant(),
        elapsedMillis = 1_000L,
        bootCount = 1,
        zoneId = zone,
    )

    @Before
    fun openStorage() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "streak-${UUID.randomUUID()}"
        databaseName = "$id.db"
        preferencesFile = File(context.cacheDir, "$id.preferences_pb")
        database = CommuteDatabase.open(context, databaseName)
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val preferences = PreferenceDataStoreFactory.create(scope = storeScope) { preferencesFile }
        repository = CommuteRepository(database, CommuteSettingsStore(preferences)) { reading }
    }

    @After
    fun closeStorage() {
        runBlocking {
            database.close()
            storeScope.coroutineContext.job.cancelAndJoin()
        }
        context.deleteDatabase(databaseName)
        preferencesFile.delete()
    }

    @Test
    fun recordsBestStatusForTheDayAndKeepsItAcrossLaterMissedCheckIn() {
        runBlocking {
            val settings = CommuteSettings(targetTime = targetTime)
            val monday = LocalDate.of(2026, 11, 30)
            reading = reading.copy(now = ZonedDateTime.of(monday, targetTime, zone).toInstant())

            repository.streak.recordCheckIn(ZonedDateTime.of(monday, LocalTime.of(8, 25), zone), settings, zone)
            repository.streak.recordCheckIn(ZonedDateTime.of(monday, LocalTime.of(9, 15), zone), settings, zone)

            val history = repository.streak.getHistory(monday, monday)
            assertEquals(1, history.size)
            assertEquals(StreakDayStatus.PERFECT, history.single().status)

            val state = requireNotNull(repository.streakState.first())
            assertEquals(1, state.currentStreak)
            assertEquals(StreakDayStatus.PERFECT, state.today.status)
        }
    }

    @Test
    fun awardsWeeklyFreezeAndAppliesItToMissedDayAndClearsWithHistory() {
        runBlocking {
            val settings = CommuteSettings(targetTime = targetTime)
            val mondayPrevWeek = LocalDate.of(2026, 11, 23)
            for (offset in 0L..4L) {
                val day = mondayPrevWeek.plusDays(offset)
                repository.streak.recordCheckIn(
                    ZonedDateTime.of(day, LocalTime.of(8, 20), zone),
                    settings,
                    zone,
                )
            }

            val nextMonday = LocalDate.of(2026, 11, 30)
            // First check-in of the next week is missed, which triggers freeze award for last week's 5 good days.
            reading = reading.copy(now = ZonedDateTime.of(nextMonday, LocalTime.of(10, 0), zone).toInstant())
            repository.streak.recordCheckIn(ZonedDateTime.of(nextMonday, LocalTime.of(10, 0), zone), settings, zone)

            val beforeFreeze = requireNotNull(repository.streakState.first())
            assertEquals(1, beforeFreeze.freezeCount)
            assertEquals(StreakDayStatus.MISSED, beforeFreeze.today.status)
            assertEquals(0, beforeFreeze.currentStreak)

            // Applying freeze to a future day fails; applying to today's missed day succeeds.
            assertFalse(repository.streak.useFreeze(nextMonday.plusDays(1)))
            assertTrue(repository.streak.useFreeze(nextMonday))

            val afterFreeze = requireNotNull(repository.streakState.first())
            assertEquals(0, afterFreeze.freezeCount)
            assertEquals(StreakDayStatus.FROZEN, afterFreeze.today.status)
            assertEquals(6, afterFreeze.currentStreak)
            assertEquals(StreakTier.FLAME, afterFreeze.tier)

            // Cannot spend freeze twice on the same day or without freezes remaining.
            assertFalse(repository.streak.useFreeze(nextMonday))

            // Clearing history resets streak days and freeze count.
            repository.clearHistory()
            val cleared = requireNotNull(repository.streakState.first())
            assertEquals(0, cleared.currentStreak)
            assertEquals(0, cleared.bestStreak)
            assertEquals(0, cleared.freezeCount)
            assertTrue(repository.streak.getHistory(mondayPrevWeek, nextMonday).isEmpty())
        }
    }
}
