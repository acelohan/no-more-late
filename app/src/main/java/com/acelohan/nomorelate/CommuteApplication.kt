package com.acelohan.nomorelate

import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.acelohan.nomorelate.data.CommuteRepository
import com.acelohan.nomorelate.data.local.CommuteDatabase
import com.acelohan.nomorelate.data.local.MIGRATION_2_3
import com.acelohan.nomorelate.data.settings.CommuteSettingsStore
import com.acelohan.nomorelate.domain.ClockReading
import com.acelohan.nomorelate.platform.alarm.AlarmCoordinator
import java.time.Instant
import java.time.ZoneId

class CommuteApplication : Application() {
    private val commutePreferences by preferencesDataStore(name = "commute_settings")
    val alarms by lazy { AlarmCoordinator(this, commuteRepository) }

    val commuteRepository by lazy {
        val database = Room.databaseBuilder(this, CommuteDatabase::class.java, "commutes.db").addMigrations(MIGRATION_2_3).build()
        CommuteRepository(database, CommuteSettingsStore(commutePreferences)) {
            ClockReading(
                now = Instant.now(),
                elapsedMillis = SystemClock.elapsedRealtime(),
                bootCount = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
                    .takeIf { it >= 0 },
                zoneId = ZoneId.systemDefault(),
            )
        }
    }
}

