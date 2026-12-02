package com.acelohan.nomorelate.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.acelohan.nomorelate.domain.StreakDay
import com.acelohan.nomorelate.domain.StreakDayStatus
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "streak_days", indices = [Index(value = ["date"], unique = true)])
data class StreakDayRow(
    val date: String,
    val status: StreakDayStatus,
    val checkInAt: String?,
    val deadlineAt: String,
    val zoneId: String,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
) {
    fun toDomain() = StreakDay(
        date = LocalDate.parse(date),
        status = status,
        checkInAt = checkInAt?.let(ZonedDateTime::parse),
        deadlineAt = ZonedDateTime.parse(deadlineAt),
    )
}

@Entity(tableName = "streak_freeze")
data class StreakFreezeRow(
    val freezeCount: Int,
    val lastAwardDate: String?,
    @PrimaryKey val id: Int = 1,
)

@Dao
interface StreakDao {
    @Query("SELECT * FROM streak_days ORDER BY date ASC")
    fun observeAll(): Flow<List<StreakDayRow>>

    @Query("SELECT * FROM streak_days ORDER BY date ASC")
    suspend fun all(): List<StreakDayRow>

    @Query("SELECT * FROM streak_days WHERE date = :date LIMIT 1")
    suspend fun byDate(date: String): StreakDayRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: StreakDayRow)

    @Query("DELETE FROM streak_days")
    suspend fun clear()
}

@Dao
interface StreakFreezeDao {
    @Query("SELECT * FROM streak_freeze WHERE id = 1")
    fun observe(): Flow<StreakFreezeRow?>

    @Query("SELECT * FROM streak_freeze WHERE id = :id")
    suspend fun byId(id: Int): StreakFreezeRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: StreakFreezeRow)

    @Query("DELETE FROM streak_freeze")
    suspend fun clearAll()
}






