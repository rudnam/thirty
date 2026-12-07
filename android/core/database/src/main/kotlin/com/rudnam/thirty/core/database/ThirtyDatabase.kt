package com.rudnam.thirty.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import javax.inject.Singleton

/** A day as the phone has it: the source of truth for timing. Times are milliseconds since 1970. */
@Entity(tableName = "days")
data class DayEntity(
    /** YYYY-MM-DD, the phone's local date. */
    @PrimaryKey val date: String,
    val target: String,
    val at: String,
    val status: String,
    val elapsedMs: Long,
    val runStartedAt: Long?,
    val rolledFrom: String?,
    val completedAt: Long?,
    val line: String,
    val updatedAt: Long,
)

/** Null for a status this build doesn't know (written by a newer one). */
fun DayEntity.asModel(): Day? {
    val status = Status.of(status) ?: return null
    return Day(
        date = LocalDate.parse(date),
        target = target,
        at = When.of(at),
        status = status,
        elapsedMs = elapsedMs,
        runStartedAt = runStartedAt?.let(Instant::ofEpochMilli),
        rolledFrom = rolledFrom?.let(LocalDate::parse),
        completedAt = completedAt?.let(Instant::ofEpochMilli),
        line = line,
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )
}

fun Day.asEntity() = DayEntity(
    date = date.toString(),
    target = target,
    at = at.key,
    status = status.key,
    elapsedMs = elapsedMs,
    runStartedAt = runStartedAt?.toEpochMilli(),
    rolledFrom = rolledFrom?.toString(),
    completedAt = completedAt?.toEpochMilli(),
    line = line,
    updatedAt = updatedAt.toEpochMilli(),
)

/**
 * A day changed on the phone that the server doesn't have yet (the outbox).
 * Days go whole, so one entry per date is enough: whatever the day is when
 * it's sent. [error] is why the server refused it, if it did.
 */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val date: String,
    /** When it was first queued, for sending oldest first. */
    val queuedAt: Long,
    val error: String? = null,
)

/** How far the phone has read the server's changes (GET /api/days?since=). One row. */
@Entity(tableName = "sync")
data class SyncEntity(
    @PrimaryKey val id: Int = 0,
    val cursor: Long,
)

@Dao
interface DaysDao {
    @Query("SELECT * FROM days ORDER BY date DESC")
    fun observeDays(): Flow<List<DayEntity>>

    @Query("SELECT * FROM days")
    suspend fun days(): List<DayEntity>

    @Query("SELECT * FROM days WHERE date = :date")
    suspend fun day(date: String): DayEntity?

    @Upsert
    suspend fun upsert(days: List<DayEntity>)

    @Query("SELECT * FROM outbox ORDER BY queuedAt, date")
    suspend fun outbox(): List<OutboxEntity>

    @Query("SELECT * FROM outbox ORDER BY queuedAt, date")
    fun observeOutbox(): Flow<List<OutboxEntity>>

    @Query("INSERT OR IGNORE INTO outbox (date, queuedAt) VALUES (:date, :queuedAt)")
    suspend fun queueIfAbsent(date: String, queuedAt: Long)

    /** A change made after a refusal is worth trying again. */
    @Query("UPDATE outbox SET error = NULL WHERE date = :date")
    suspend fun clearError(date: String)

    @Query("UPDATE outbox SET error = :error WHERE date = :date")
    suspend fun refuse(date: String, error: String)

    @Query("DELETE FROM outbox WHERE date = :date")
    suspend fun unqueue(date: String)

    /** Days changed on the phone: kept, and queued for the server, in one step. */
    @Transaction
    suspend fun save(days: List<DayEntity>, queuedAt: Long) {
        upsert(days)
        for (d in days) {
            queueIfAbsent(d.date, queuedAt)
            clearError(d.date)
        }
    }

    /**
     * The server answered a PUT of [sent] with [stored]. If the day hasn't changed on the
     * phone meanwhile, the server's copy is kept (it is the newer one when they differ) and
     * the day leaves the outbox; otherwise the newer change on the phone waits to go next.
     */
    @Transaction
    suspend fun sent(sent: DayEntity, stored: DayEntity?) {
        val now = day(sent.date)
        if (now != null && now.updatedAt != sent.updatedAt) return
        if (stored != null && stored.updatedAt >= sent.updatedAt) upsert(listOf(stored))
        unqueue(sent.date)
    }

    /**
     * Days from the server: each is kept unless the phone has a newer change waiting to go,
     * and the cursor moves on, in one step.
     */
    @Transaction
    suspend fun received(days: List<DayEntity>, cursor: Long) {
        val waiting = outbox().mapTo(HashSet()) { it.date }
        val keep = days.filter { incoming ->
            val mine = day(incoming.date)
            when {
                mine == null -> true
                incoming.date in waiting -> incoming.updatedAt > mine.updatedAt
                else -> incoming.updatedAt >= mine.updatedAt
            }
        }
        upsert(keep)
        // The server's copy is newer than the one waiting: nothing to send for that day.
        keep.forEach { if (it.date in waiting) unqueue(it.date) }
        setCursor(SyncEntity(cursor = cursor))
    }

    @Query("SELECT cursor FROM sync WHERE id = 0")
    suspend fun cursor(): Long?

    @Upsert
    suspend fun setCursor(sync: SyncEntity)

    @Query("DELETE FROM days")
    suspend fun deleteDays()

    @Query("DELETE FROM outbox")
    suspend fun clearOutbox()

    @Query("DELETE FROM sync")
    suspend fun clearSync()

    /** Signing out: the next person starts from nothing. */
    @Transaction
    suspend fun clear() {
        deleteDays()
        clearOutbox()
        clearSync()
    }
}

@Database(entities = [DayEntity::class, OutboxEntity::class, SyncEntity::class], version = 1)
abstract class ThirtyDatabase : RoomDatabase() {
    abstract fun days(): DaysDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): ThirtyDatabase =
        Room.databaseBuilder(context, ThirtyDatabase::class.java, "thirty.db")
            // Only preview builds ever had another schema (the template's notes); a phone's days are
            // on the server too, so starting over loses nothing that was sent.
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun days(db: ThirtyDatabase): DaysDao = db.days()
}
