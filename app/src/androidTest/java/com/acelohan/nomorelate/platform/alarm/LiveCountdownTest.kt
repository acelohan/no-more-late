package com.acelohan.nomorelate.platform.alarm

import android.app.NotificationManager
import android.content.Context
import android.service.notification.StatusBarNotification
import android.os.SystemClock
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acelohan.nomorelate.R
import com.acelohan.nomorelate.data.CommuteRepository
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveCountdownTest {
    private lateinit var context: Context
    private lateinit var notifications: NotificationManager
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File
    private lateinit var database: CommuteDatabase
    private lateinit var storeScope: CoroutineScope
    private lateinit var repository: CommuteRepository
    private lateinit var alarms: AlarmCoordinator

    private val zone = ZoneId.systemDefault()
    private var fakeNow = Instant.now().truncatedTo(ChronoUnit.MINUTES)

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            android.Manifest.permission.POST_NOTIFICATIONS,
        )
        notifications = context.getSystemService(NotificationManager::class.java)
        val id = "live-${UUID.randomUUID()}"
        databaseName = "$id.db"
        preferencesFile = File(context.cacheDir, "$id.preferences_pb")
        database = Room.databaseBuilder(context, CommuteDatabase::class.java, databaseName).build()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val preferences = PreferenceDataStoreFactory.create(scope = storeScope) { preferencesFile }
        repository = CommuteRepository(database, CommuteSettingsStore(preferences)) {
            ClockReading(fakeNow, 1_000, 4, zone)
        }
        alarms = AlarmCoordinator(context, repository) { fakeNow }
        // Runtime grant propagation can lag: wait until posting is actually allowed.
        val enabledBy = SystemClock.uptimeMillis() + 2_000
        while (!alarms.access().notifications && SystemClock.uptimeMillis() < enabledBy) {
            Thread.sleep(50)
        }
        notifications.cancel(AlarmCoordinator.LIVE_COUNTDOWN)
    }

    @After
    fun tearDown() {
        notifications.cancel(AlarmCoordinator.LIVE_COUNTDOWN)
        runBlocking {
            storeScope.coroutineContext.job.cancelAndJoin()
            database.close()
        }
        context.deleteDatabase(databaseName)
        preferencesFile.delete()
    }

    @Test
    fun liveCountdownIsOngoingAndCountsToPrep() = runBlocking {
        val session = startFutureCommute()
        val posted = awaitLive(present = true)
        assertNotNull(posted)
        posted!!
        assertTrue(posted.isOngoing)
        assertEquals(session.prepAt!!.toEpochMilli(), posted.notification.`when`)
        val titles = posted.notification.actions!!.map { it.title.toString() }
        assertEquals(
            listOf(context.getString(R.string.p3_arrive), context.getString(R.string.p3_reset)),
            titles,
        )
    }

    @Test
    fun arriveActionFromNotificationSavesTripAndClearsLive() = runBlocking {
        val session = startFutureCommute()
        val posted = awaitLive(present = true)
        assertNotNull(posted)
        alarms.arriveNow(session.id)
        assertNull(awaitLive(present = false))
        assertNull(repository.currentSession())
        assertEquals(1, repository.history.first { it.recent.isNotEmpty() }.recent.size)
    }

    @Test
    fun resetActionFromNotificationClearsLiveWithoutSaving() = runBlocking {
        val session = startFutureCommute()
        assertNotNull(awaitLive(present = true))
        alarms.resetNow(session.id)
        assertNull(awaitLive(present = false))
        assertNull(repository.currentSession())
        assertTrue(repository.history.first().recent.isEmpty())
    }

    @Test
    fun liveCountdownAdvancesAndHandsOverAtDeadline() = runBlocking {
        val session = startFutureCommute()
        assertEquals(session.prepAt!!.toEpochMilli(), awaitWhen(session.prepAt!!.toEpochMilli()))
        fakeNow = session.prepAt!!
        alarms.reconcile()
        val advanced = awaitLive(present = true)
        assertNotNull(advanced)
        assertEquals(session.leaveAt.toEpochMilli(), awaitWhen(session.leaveAt.toEpochMilli()))
        fakeNow = session.targetAt
        alarms.reconcile()
        assertNull(awaitLive(present = false))
    }

    private suspend fun startFutureCommute() = repository
        .also {
            val target = fakeNow.atZone(zone).toLocalTime().plusMinutes(65).truncatedTo(ChronoUnit.MINUTES)
            it.updateSettings { settings ->
                settings.copy(
                    prepMinutes = 15,
                    travelEstimateMinutes = 25,
                    targetTime = target,
                    isMuted = false,
                )
            }
        }
        .start()
        .also { alarms.reconcile() }

    private fun activeLive() = notifications.activeNotifications.firstOrNull {
        it.packageName == context.packageName && it.id == AlarmCoordinator.LIVE_COUNTDOWN
    }

    /** Notification posting/cancel is asynchronous: poll instead of asserting a single snapshot. */
    private suspend fun awaitWhen(whenMillis: Long, timeoutMs: Long = 2_000): Long? {
        val end = SystemClock.uptimeMillis() + timeoutMs
        var current = activeLive()?.notification?.`when`
        while (current != whenMillis && SystemClock.uptimeMillis() < end) {
            kotlinx.coroutines.delay(50)
            current = activeLive()?.notification?.`when`
        }
        return current
    }
    private suspend fun awaitLive(present: Boolean, timeoutMs: Long = 2_000): StatusBarNotification? {
        val end = SystemClock.uptimeMillis() + timeoutMs
        var current = activeLive()
        while ((current != null) != present && SystemClock.uptimeMillis() < end) {
            kotlinx.coroutines.delay(50)
            current = activeLive()
        }
        return current
    }
}
