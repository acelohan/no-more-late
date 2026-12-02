package com.acelohan.nomorelate.platform.alarm

import android.app.NotificationManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.acelohan.nomorelate.data.CommuteRepository
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies the alarm channels actually carry vibration on a real framework. */
@RunWith(AndroidJUnit4::class)
class ReminderHapticsChannelTest {
    private lateinit var context: android.content.Context
    private lateinit var notifications: NotificationManager
    private lateinit var database: CommuteDatabase
    private lateinit var storeScope: CoroutineScope
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        notifications = context.getSystemService(NotificationManager::class.java)
        val id = "haptics-${UUID.randomUUID()}"
        databaseName = "$id.db"
        preferencesFile = File(context.cacheDir, "$id.preferences_pb")
        database = Room.databaseBuilder(context, CommuteDatabase::class.java, databaseName).build()
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val preferences = PreferenceDataStoreFactory.create(scope = storeScope) { preferencesFile }
        val repository = CommuteRepository(
            database,
            CommuteSettingsStore(preferences),
        ) { ClockReading(Instant.now(), 1_000, 4, ZoneId.systemDefault()) }
        // Channel creation (with vibration) happens as a side effect of access checks.
        notifications.deleteNotificationChannel("commute_prep")
        notifications.deleteNotificationChannel("commute_leave")
        notifications.deleteNotificationChannel("commute_deadline")
        AlarmCoordinator(context, repository).access()
    }

    @After
    fun tearDown() {
        runBlocking {
            storeScope.coroutineContext.job.cancelAndJoin()
            database.close()
        }
        context.deleteDatabase(databaseName)
        preferencesFile.delete()
        notifications.deleteNotificationChannel("commute_prep")
        notifications.deleteNotificationChannel("commute_leave")
        notifications.deleteNotificationChannel("commute_deadline")
    }

    @Test
    fun alarmChannelsVibrateWithExpectedPatterns() {
        val prep = notifications.getNotificationChannel("commute_prep")
        val leave = notifications.getNotificationChannel("commute_leave")
        val deadline = notifications.getNotificationChannel("commute_deadline")
        assertNotNull(prep)
        assertNotNull(leave)
        assertNotNull(deadline)
        assertTrue(prep!!.shouldVibrate())
        assertTrue(leave!!.shouldVibrate())
        assertTrue(deadline!!.shouldVibrate())
        assertArrayEquals(ReminderHaptics.PREP_PATTERN, prep.vibrationPattern)
        assertArrayEquals(ReminderHaptics.LEAVE_PATTERN, leave.vibrationPattern)
        assertArrayEquals(ReminderHaptics.DEADLINE_PATTERN, deadline.vibrationPattern)
    }

}
