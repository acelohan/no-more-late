package com.acelohan.nomorelate.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.acelohan.nomorelate.domain.CommuteSession
import com.acelohan.nomorelate.domain.CommuteSettings
import com.acelohan.nomorelate.domain.CompletedTrip
import com.acelohan.nomorelate.domain.StreakDayStatus
import com.acelohan.nomorelate.domain.TravelMode
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "active_session")
data class ActiveSessionRow(
    val sessionId: String,
    val startedAt: String,
    val startedElapsedMillis: Long,
    val bootCount: Int?,
    val zoneId: String,
    val targetAt: String,
    val leaveAt: String,
    val prepAt: String?,
    @Embedded(prefix = "settings_") val settings: SessionSettings,
    @PrimaryKey val slot: Int = 1,
    @ColumnInfo(defaultValue = "0") val lastReminderRank: Int = 0,
    @ColumnInfo(defaultValue = "0") val deadlineSilenced: Boolean = false,
) {
    fun toDomain() = CommuteSession(
        id = sessionId,
        startedAt = Instant.parse(startedAt),
        startedElapsedMillis = startedElapsedMillis,
        bootCount = bootCount,
        zoneId = ZoneId.of(zoneId),
        targetAt = Instant.parse(targetAt),
        leaveAt = Instant.parse(leaveAt),
        prepAt = prepAt?.let(Instant::parse),
        settings = settings.toDomain(),
    )
}

data class SessionSettings(
    val origin: String,
    val destination: String,
    val travelMode: String,
    val prepMinutes: Int,
    val travelEstimateMinutes: Int,
    val targetTime: String,
    val isMuted: Boolean,
) {
    fun toDomain() = CommuteSettings(
        origin = origin,
        destination = destination,
        travelMode = TravelMode.valueOf(travelMode),
        prepMinutes = prepMinutes,
        travelEstimateMinutes = travelEstimateMinutes,
        targetTime = LocalTime.parse(targetTime),
        isMuted = isMuted,
    )
}

@Entity(tableName = "completed_trips", indices = [Index(value = ["sessionId"], unique = true)])
data class CompletedTripRow(
    val sessionId: String,
    val arrivedAt: String,
    val actualMillis: Long,
    val estimatedMinutes: Int,
    val onTime: Boolean,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
) {
    fun toDomain() = CompletedTrip(
        sessionId = sessionId,
        arrivedAt = Instant.parse(arrivedAt),
        actualMillis = actualMillis,
        estimatedMinutes = estimatedMinutes,
        onTime = onTime,
    )
}

internal fun CommuteSession.toRow() = ActiveSessionRow(
    sessionId = id,
    startedAt = startedAt.toString(),
    startedElapsedMillis = startedElapsedMillis,
    bootCount = bootCount,
    zoneId = zoneId.id,
    targetAt = targetAt.toString(),
    leaveAt = leaveAt.toString(),
    prepAt = prepAt?.toString(),
    settings = SessionSettings(
        origin = settings.origin,
        destination = settings.destination,
        travelMode = settings.travelMode.name,
        prepMinutes = settings.prepMinutes,
        travelEstimateMinutes = settings.travelEstimateMinutes,
        targetTime = settings.targetTime.toString(),
        isMuted = settings.isMuted,
    ),
)

internal fun CompletedTrip.toRow() = CompletedTripRow(
    sessionId = sessionId,
    arrivedAt = arrivedAt.toString(),
    actualMillis = actualMillis,
    estimatedMinutes = estimatedMinutes,
    onTime = onTime,
)

@Dao
interface CommuteDao {
    @Query("SELECT * FROM active_session WHERE slot = 1")
    fun observeActive(): Flow<ActiveSessionRow?>

    @Query("SELECT * FROM active_session WHERE slot = 1")
    suspend fun active(): ActiveSessionRow?

    @Insert
    suspend fun insertActive(row: ActiveSessionRow)

    @Query("DELETE FROM active_session WHERE slot = 1 AND sessionId = :sessionId")
    suspend fun deleteActive(sessionId: String): Int

    @Query(
        """
        UPDATE active_session SET lastReminderRank = :rank
        WHERE slot = 1 AND sessionId = :sessionId AND lastReminderRank < :rank
          AND (:isDeadline = 0 OR deadlineSilenced = 0)
        """,
    )
    suspend fun claimReminder(sessionId: String, rank: Int, isDeadline: Boolean): Int

    @Query("UPDATE active_session SET deadlineSilenced = 1 WHERE slot = 1 AND sessionId = :sessionId")
    suspend fun silenceDeadline(sessionId: String): Int

    @Insert
    suspend fun insertTrip(row: CompletedTripRow)

    @Query("SELECT * FROM completed_trips ORDER BY sequence DESC LIMIT 20")
    suspend fun recentTrips(): List<CompletedTripRow>

    @Query("SELECT onTime FROM completed_trips ORDER BY sequence DESC")
    suspend fun onTimeNewestFirst(): List<Boolean>

    @Query("DELETE FROM completed_trips")
    suspend fun clearHistory()
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `streak_days` (" +
                "`sequence` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`date` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`checkInAt` TEXT, " +
                "`deadlineAt` TEXT NOT NULL, " +
                "`zoneId` TEXT NOT NULL)"
        )
        database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_streak_days_date` ON `streak_days` (`date`)")
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `streak_freeze` (" +
                "`id` INTEGER NOT NULL, " +
                "`freezeCount` INTEGER NOT NULL, " +
                "`lastAwardDate` TEXT, " +
                "PRIMARY KEY(`id`))"
        )
    }
}
@Database(
    entities = [ActiveSessionRow::class, CompletedTripRow::class, StreakDayRow::class, StreakFreezeRow::class],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class CommuteDatabase : RoomDatabase() {
    abstract fun commuteDao(): CommuteDao
    abstract fun streakDao(): StreakDao
    abstract fun streakFreezeDao(): StreakFreezeDao

    companion object {
        /** Opens the app database with all required schema migrations attached. */
        fun open(context: Context, name: String = "commutes.db"): CommuteDatabase =
            Room.databaseBuilder(context, CommuteDatabase::class.java, name)
                .addMigrations(MIGRATION_2_3)
                .build()
    }
}










