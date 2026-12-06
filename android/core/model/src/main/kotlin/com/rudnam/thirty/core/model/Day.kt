package com.rudnam.thirty.core.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

// A day in Thirty: the one thing chosen to do on purpose, when, how the half
// hour went, and the line written after (internal/days on the server). Pure
// Kotlin, so the rules are tested on the JVM; the phone is the source of
// truth for timing, so the timer runs from runStartedAt and works offline.

/** The floor: thirty minutes. Going past it is fine; it is never the goal. */
val SESSION: Duration = Duration.ofMinutes(30)
val SESSION_MS: Long = SESSION.toMillis()

/** The longest target and line the server takes (maxTargetLen, maxLineLen in internal/days). */
const val MAX_TARGET_LENGTH = 140
const val MAX_LINE_LENGTH = 280

/** The longest a session can run, as the server bounds elapsed_ms. */
private const val MAX_ELAPSED_MS = 24 * 60 * 60 * 1000L

enum class Status(val key: String) {
    Set("set"),
    Running("running"),
    Paused("paused"),
    TimeUp("timeup"),
    Done("done"),

    /** Moved to the next day. */
    Rolled("rolled"),
    ;

    /** Chosen, and not finished or moved on. */
    val open: Boolean get() = this == Set || this == Running || this == Paused || this == TimeUp

    /** The half hour has begun. */
    val started: Boolean get() = this == Running || this == Paused || this == TimeUp

    companion object {
        fun of(key: String): Status? = entries.firstOrNull { it.key == key }
    }
}

/** A named moment of the day; its clock time is the user's (Settings, [Moments]). */
enum class Moment(val key: String) {
    BeforeWork("before_work"),
    Lunch("lunch"),
    AfterWork("after_work"),
    BeforeBed("before_bed"),
}

/** When the user means to do it: any time, a named moment, or a time of day. */
sealed interface When {
    val key: String

    data object AnyTime : When {
        override val key = ""
    }

    data class At(val moment: Moment) : When {
        override val key get() = moment.key
    }

    data class Clock(val time: LocalTime) : When {
        override val key: String get() = "%02d:%02d".format(time.hour, time.minute)
    }

    /** The clock time it means, with the user's [moments]; null for any time. */
    fun time(moments: Moments): LocalTime? = when (this) {
        AnyTime -> null
        is At -> moments.of(moment)
        is Clock -> time
    }

    companion object {
        private val clock = Regex("""^([01][0-9]|2[0-3]):([0-5][0-9])$""")

        /** The API's `at`; anything unknown reads as any time. */
        fun of(key: String): When {
            Moment.entries.firstOrNull { it.key == key }?.let { return At(it) }
            val m = clock.matchEntire(key) ?: return AnyTime
            return Clock(LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()))
        }
    }
}

/** The clock times of the named moments: a setting on the phone. */
data class Moments(
    val beforeWork: LocalTime = LocalTime.of(7, 30),
    val lunch: LocalTime = LocalTime.of(12, 30),
    val afterWork: LocalTime = LocalTime.of(18, 0),
    val beforeBed: LocalTime = LocalTime.of(21, 30),
) {
    fun of(moment: Moment): LocalTime = when (moment) {
        Moment.BeforeWork -> beforeWork
        Moment.Lunch -> lunch
        Moment.AfterWork -> afterWork
        Moment.BeforeBed -> beforeBed
    }

    fun with(moment: Moment, time: LocalTime): Moments = when (moment) {
        Moment.BeforeWork -> copy(beforeWork = time)
        Moment.Lunch -> copy(lunch = time)
        Moment.AfterWork -> copy(afterWork = time)
        Moment.BeforeBed -> copy(beforeBed = time)
    }
}

/** One day. [date] and [rolledFrom] are the phone's local calendar dates. */
data class Day(
    val date: LocalDate,
    val target: String,
    val at: When = When.AnyTime,
    val status: Status = Status.Set,
    /** Time banked before the current run. */
    val elapsedMs: Long = 0,
    /** When the current run began; set exactly while [Status.Running]. */
    val runStartedAt: Instant? = null,
    val rolledFrom: LocalDate? = null,
    val completedAt: Instant? = null,
    /** The one optional sentence written afterwards. */
    val line: String = "",
    /** The phone's clock at the last change: the newest one wins everywhere. */
    val updatedAt: Instant,
) {
    /** Time spent so far, counting the current run. Not capped: going past thirty is allowed. */
    fun elapsed(now: Instant): Long {
        val live = if (status == Status.Running && runStartedAt != null) (now.toEpochMilli() - runStartedAt.toEpochMilli()).coerceAtLeast(0) else 0
        return (elapsedMs + live).coerceAtMost(MAX_ELAPSED_MS)
    }

    /** What's left of the thirty minutes; never below zero. */
    fun remaining(now: Instant): Long = (SESSION_MS - elapsed(now)).coerceAtLeast(0)

    /** This run reaches thirty minutes at this moment; null if it isn't running or already went past. */
    val timeUpAt: Instant?
        get() = if (status == Status.Running && runStartedAt != null && elapsedMs < SESSION_MS) runStartedAt.plusMillis(SESSION_MS - elapsedMs) else null

    /** Kept going after the thirty minutes. */
    val pastFloor: Boolean get() = elapsedMs >= SESSION_MS

    /**
     * The day as it is at [now]: a run that has reached thirty minutes becomes
     * [Status.TimeUp], with exactly thirty minutes, as of the moment it reached
     * them (so every device that settles it agrees).
     */
    fun settled(now: Instant): Day {
        val at = timeUpAt ?: return this
        if (now < at) return this
        return copy(status = Status.TimeUp, elapsedMs = SESSION_MS, runStartedAt = null, updatedAt = maxOf(at, updatedAt))
    }
}

/** What can happen to a day. */
sealed interface DayAction {
    val date: LocalDate

    /** Chooses what (and when) for a day that isn't chosen yet, or changes a choice not begun. */
    data class Choose(override val date: LocalDate, val target: String, val at: When = When.AnyTime) : DayAction

    /** Begins, resumes, or keeps going past thirty. */
    data class Start(override val date: LocalDate) : DayAction

    data class Pause(override val date: LocalDate) : DayAction

    /** Done: at time up, past it, or early. */
    data class Finish(override val date: LocalDate) : DayAction

    /** Moves an open day to [to] (by default the next day). */
    data class Rollover(override val date: LocalDate, val to: LocalDate = date.plusDays(1)) : DayAction

    /** The optional line, written (or changed) once the day is done. */
    data class WriteLine(override val date: LocalDate, val line: String) : DayAction
}

/** Freezes a run: the time so far is banked. */
private fun Day.frozen(now: Instant) = copy(elapsedMs = elapsed(now), runStartedAt = null)

/** Text as the server keeps it: trimmed, on one line, at most [max] characters. */
fun clean(text: String, max: Int): String {
    val oneLine = text.replace(Regex("\\s+"), " ").trim()
    if (oneLine.codePointCount(0, oneLine.length) <= max) return oneLine
    return oneLine.substring(0, oneLine.offsetByCodePoints(0, max)).trim()
}

/**
 * The days changed by [action] at [now], given the days there are: empty
 * when it doesn't apply. Days are settled first, so a run that reached thirty
 * minutes is time up before anything else happens to it.
 */
fun reduce(days: Map<LocalDate, Day>, action: DayAction, now: Instant): List<Day> {
    val date = action.date
    val day = days[date]?.settled(now)
    val settledChange = if (day != null && day != days[date]) listOf(day) else emptyList()
    fun change(d: Day) = listOf(d.copy(updatedAt = maxOf(now, d.updatedAt)))

    val changed: List<Day> = when (action) {
        is DayAction.Choose -> {
            val target = clean(action.target, MAX_TARGET_LENGTH)
            when {
                target.isEmpty() -> emptyList()
                day == null -> listOf(Day(date, target, action.at, updatedAt = now))
                day.status != Status.Set -> emptyList()
                day.target == target && day.at == action.at -> emptyList()
                else -> change(day.copy(target = target, at = action.at, rolledFrom = day.rolledFrom.takeIf { day.target == target }))
            }
        }
        is DayAction.Start ->
            if (day == null || (day.status != Status.Set && day.status != Status.Paused && day.status != Status.TimeUp)) emptyList()
            else change(day.copy(status = Status.Running, runStartedAt = now))
        is DayAction.Pause ->
            if (day?.status != Status.Running) emptyList() else change(day.frozen(now).copy(status = Status.Paused))
        is DayAction.Finish ->
            if (day == null || !day.status.started) emptyList()
            else change(day.frozen(now).copy(status = Status.Done, completedAt = now))
        is DayAction.Rollover -> {
            if (day == null || !day.status.open || action.to <= date) {
                emptyList()
            } else {
                val moved = change(day.frozen(now).copy(status = Status.Rolled))
                val next = if (days[action.to] == null) listOf(Day(action.to, day.target, day.at, rolledFrom = date, updatedAt = now)) else emptyList()
                moved + next
            }
        }
        is DayAction.WriteLine -> {
            val line = clean(action.line, MAX_LINE_LENGTH)
            if (day?.status != Status.Done || day.line == line) emptyList() else change(day.copy(line = line))
        }
    }
    // A settled day that the action then left alone still changed.
    return if (changed.any { it.date == date }) changed else settledChange + changed
}

/** Every running day that has reached thirty minutes by [now], as time up. */
fun settle(days: Collection<Day>, now: Instant): List<Day> =
    days.mapNotNull { d -> d.settled(now).takeIf { it != d } }

/**
 * The day the main screen is about: a session still running from an earlier
 * day (it crossed midnight) wins; otherwise today's.
 */
fun current(days: Map<LocalDate, Day>, today: LocalDate): Day? =
    days.values.filter { it.status == Status.Running && it.date < today }.maxByOrNull { it.date } ?: days[today]

/**
 * Things chosen before, newest first and each once, for one-tap reuse on hard
 * days: yesterday's unfinished one first, then what was done most.
 */
fun recentTargets(days: Collection<Day>, today: LocalDate, limit: Int = 6): List<String> {
    val past = days.filter { it.date < today }.sortedByDescending { it.date }
    val seen = HashSet<String>()
    val out = mutableListOf<String>()
    past.firstOrNull()?.takeIf { it.date == today.minusDays(1) && it.status.open }?.let { if (seen.add(it.target.lowercase())) out += it.target }
    for (d in past) {
        if (out.size >= limit) break
        if (d.status == Status.Rolled) continue
        if (seen.add(d.target.lowercase())) out += d.target
    }
    return out.take(limit)
}

/** Yesterday's choice, if it was left open and today has none yet: offered to carry over. */
fun leftOpen(days: Map<LocalDate, Day>, today: LocalDate): Day? {
    if (days[today] != null) return null
    return days[today.minusDays(1)]?.takeIf { it.status.open && it.status != Status.Running }
}
