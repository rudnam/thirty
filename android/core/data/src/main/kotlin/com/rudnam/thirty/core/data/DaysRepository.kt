package com.rudnam.thirty.core.data

import com.rudnam.thirty.core.common.Dispatcher
import com.rudnam.thirty.core.common.ThirtyDispatchers
import com.rudnam.thirty.core.database.DaysDao
import com.rudnam.thirty.core.database.asEntity
import com.rudnam.thirty.core.database.asModel
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.reduce
import com.rudnam.thirty.core.model.settle
import com.rudnam.thirty.core.network.ThirtyNetwork
import com.rudnam.thirty.core.network.model.asModel
import com.rudnam.thirty.core.network.model.asNetwork
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The days, offline first. The phone is the source of truth for timing: an
 * action changes the phone's copy at once (through the reducer, core:model),
 * and the changed days wait in the outbox to go to the server whole, now if
 * they can, else once there's a connection ([OutboxWorker]). A PUT is
 * idempotent, so a retry is safe; the newest updated_at wins, and when the
 * server's copy is newer the phone adopts it.
 */
interface DaysRepository {
    /** Every day on the phone, newest first. */
    val days: Flow<List<Day>>

    /** Applies [action] now; returns the days it changed (none if it didn't apply). */
    suspend fun act(action: DayAction): List<Day>

    /** Running days that reached thirty minutes become time up; returns those. */
    suspend fun settle(): List<Day>

    /** Sends what's waiting, then reads what changed on the server since the last time. */
    suspend fun refresh(): Outcome<Unit>

    /** Sends the outbox, oldest first; stops at the first day that can't go yet. */
    suspend fun sendPending(): Outcome<Unit>
}

/**
 * What the phone does around the days, outside the app's screens: the alarm
 * at time up, the reminder at the chosen time, the notification while a
 * session runs (app's SystemEffects). Called after every change.
 */
interface DayEffects {
    /** [days] as they are now; [timedUp] just reached thirty minutes, for the time-up alert. */
    suspend fun update(days: List<Day>, timedUp: List<Day> = emptyList())
}

@Singleton
internal class OfflineFirstDaysRepository @Inject constructor(
    private val network: ThirtyNetwork,
    private val dao: DaysDao,
    private val scheduler: OutboxScheduler,
    private val effects: DayEffects,
    private val clock: Clock,
    @Dispatcher(ThirtyDispatchers.IO) private val io: CoroutineDispatcher,
) : DaysRepository {
    // One change at a time, so each reads the days the last one wrote.
    private val edits = Mutex()

    // One send or fetch at a time.
    private val sync = Mutex()

    override val days: Flow<List<Day>> = dao.observeDays().map { list -> list.mapNotNull { it.asModel() } }

    private suspend fun all(): List<Day> = dao.days().mapNotNull { it.asModel() }

    override suspend fun act(action: DayAction): List<Day> {
        val changed = edits.withLock {
            withContext(io) {
                val days = all().associateBy { it.date }
                reduce(days, action, clock.instant()).also { if (it.isNotEmpty()) dao.save(it.map { d -> d.asEntity() }, clock.millis()) }
            }
        }
        if (changed.isEmpty()) return changed
        effects.update(all())
        send()
        return changed
    }

    override suspend fun settle(): List<Day> {
        val timedUp = edits.withLock {
            withContext(io) {
                settle(all(), clock.instant()).also { if (it.isNotEmpty()) dao.save(it.map { d -> d.asEntity() }, clock.millis()) }
            }
        }
        effects.update(all(), timedUp)
        if (timedUp.isNotEmpty()) send()
        return timedUp
    }

    override suspend fun refresh(): Outcome<Unit> {
        val sent = sendPending()
        if (sent !is Outcome.Done) return sent
        val fetched = sync.withLock {
            outcome(io) {
                val page = network.days(dao.cursor())
                dao.received(page.days.mapNotNull { it.asModel()?.asEntity() }, page.cursor)
            }
        }
        if (fetched is Outcome.Done) effects.update(all())
        return fetched
    }

    /** Now if there's a connection; else the worker tries once there is. */
    private suspend fun send() {
        if (sendPending() == Outcome.Offline) scheduler.schedule()
    }

    override suspend fun sendPending(): Outcome<Unit> {
        var adopted = false
        val result: Outcome<Unit> = sync.withLock {
            for (waiting in withContext(io) { dao.outbox() }.filter { it.error == null }) {
                val day = withContext(io) { dao.day(waiting.date) } ?: run {
                    withContext(io) { dao.unqueue(waiting.date) }
                    null
                } ?: continue
                val model = day.asModel() ?: continue
                when (val o = outcome(io) { network.putDay(model.asNetwork()) }) {
                    is Outcome.Done -> withContext(io) {
                        val stored = o.value.asModel()?.asEntity()
                        if (stored != null && stored != day) adopted = true
                        dao.sent(day, stored)
                    }
                    // Refused (it never should be): it waits, with why, until the day changes again.
                    is Outcome.Refused -> withContext(io) { dao.refuse(waiting.date, o.message) }
                    Outcome.Offline -> return@withLock Outcome.Offline
                    Outcome.SignedOut -> return@withLock Outcome.SignedOut
                }
            }
            Outcome.Done(Unit) as Outcome<Unit>
        }
        // The server had a newer day (changed on another device): the phone follows it.
        if (adopted) effects.update(all())
        return result
    }
}
