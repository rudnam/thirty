package com.rudnam.thirty.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** The reducer: what each action does to a day, and what it refuses. */
class DayTest {
    private val d = LocalDate.parse("2026-12-06")
    private val t0 = Instant.parse("2026-12-06T10:00:00Z")
    private fun at(min: Long, sec: Long = 0) = t0.plusSeconds(min * 60 + sec)

    /** Runs the steps in order, each at its own time, and returns the days. */
    private fun run(vararg steps: Pair<DayAction, Instant>, from: Map<LocalDate, Day> = emptyMap()): Map<LocalDate, Day> =
        steps.fold(from) { days, (action, now) -> days + reduce(days, action, now).associateBy { it.date } }

    @Test
    fun `choosing trims the target and keeps when`() {
        val days = run(DayAction.Choose(d, "  Call  Lola \n", When.At(Moment.AfterWork)) to t0)
        val day = days.getValue(d)
        assertEquals("Call Lola", day.target)
        assertEquals(When.At(Moment.AfterWork), day.at)
        assertEquals(Status.Set, day.status)
        assertEquals(t0, day.updatedAt)
    }

    @Test
    fun `an empty target chooses nothing, and a long one is cut at the server's limit`() {
        assertTrue(reduce(emptyMap(), DayAction.Choose(d, "   "), t0).isEmpty())
        val long = run(DayAction.Choose(d, "あ".repeat(200)) to t0).getValue(d)
        assertEquals(MAX_TARGET_LENGTH, long.target.length)
    }

    @Test
    fun `pause and resume bank the time, and the run ends thirty minutes of running later`() {
        val days = run(
            DayAction.Choose(d, "Sketch") to t0,
            DayAction.Start(d) to t0,
            DayAction.Pause(d) to at(10),
            DayAction.Start(d) to at(50),
        )
        val day = days.getValue(d)
        assertEquals(Status.Running, day.status)
        assertEquals(10 * 60_000L, day.elapsedMs)
        assertEquals(15 * 60_000L, day.remaining(at(55)))
        assertEquals(at(70), day.timeUpAt)
    }

    @Test
    fun `a run that reaches thirty minutes settles to time up, as of the moment it did`() {
        val days = run(DayAction.Choose(d, "Read") to t0, DayAction.Start(d) to t0)
        val settled = settle(days.values, at(300)).single()
        assertEquals(Status.TimeUp, settled.status)
        assertEquals(SESSION_MS, settled.elapsedMs)
        assertNull(settled.runStartedAt)
        // Every device that settles it later writes the same day.
        assertEquals(at(30), settled.updatedAt)
        assertTrue(settle(days.values, at(29, 59)).isEmpty())
    }

    @Test
    fun `keeping going runs past thirty, and never times up again`() {
        val days = run(
            DayAction.Choose(d, "Guitar") to t0,
            DayAction.Start(d) to t0,
            DayAction.Start(d) to at(31), // time up was settled first, at 30
            DayAction.Finish(d) to at(45),
        )
        val day = days.getValue(d)
        assertEquals(Status.Done, day.status)
        assertEquals(44 * 60_000L, day.elapsedMs)
        assertEquals(at(45), day.completedAt)
    }

    @Test
    fun `a running day past its time up with keep going settles nothing`() {
        val days = run(DayAction.Choose(d, "Walk") to t0, DayAction.Start(d) to t0, DayAction.Start(d) to at(40))
        assertTrue(settle(days.values, at(200)).isEmpty())
        assertEquals(190 * 60_000L, days.getValue(d).elapsed(at(200)))
    }

    @Test
    fun `finishing early is allowed, but not before beginning`() {
        val set = run(DayAction.Choose(d, "Walk") to t0)
        assertTrue(reduce(set, DayAction.Finish(d), at(1)).isEmpty())
        val done = run(DayAction.Start(d) to t0, DayAction.Finish(d) to at(12), from = set).getValue(d)
        assertEquals(Status.Done, done.status)
        assertEquals(12 * 60_000L, done.elapsedMs)
    }

    @Test
    fun `done is final, except for its line`() {
        val days = run(DayAction.Choose(d, "x") to t0, DayAction.Start(d) to t0, DayAction.Finish(d) to at(30))
        assertTrue(reduce(days, DayAction.Start(d), at(31)).isEmpty())
        assertTrue(reduce(days, DayAction.Choose(d, "y"), at(31)).isEmpty())
        assertTrue(reduce(days, DayAction.Rollover(d), at(31)).isEmpty())
        val lined = run(DayAction.WriteLine(d, " Lola told the typhoon story again.  ") to at(32), from = days).getValue(d)
        assertEquals("Lola told the typhoon story again.", lined.line)
        assertTrue(reduce(lined.let { mapOf(d to it) }, DayAction.WriteLine(d, "Lola told the typhoon story again."), at(33)).isEmpty())
    }

    @Test
    fun `a line waits until the day is done`() {
        val days = run(DayAction.Choose(d, "x") to t0)
        assertTrue(reduce(days, DayAction.WriteLine(d, "early"), at(1)).isEmpty())
    }

    @Test
    fun `moving to tomorrow freezes the day and carries the choice over`() {
        val days = run(
            DayAction.Choose(d, "Call Lola", When.Clock(LocalTime.of(19, 30))) to t0,
            DayAction.Start(d) to t0,
            DayAction.Rollover(d) to at(5),
        )
        val moved = days.getValue(d)
        assertEquals(Status.Rolled, moved.status)
        assertEquals(5 * 60_000L, moved.elapsedMs)
        assertNull(moved.runStartedAt)
        val next = days.getValue(d.plusDays(1))
        assertEquals(Status.Set, next.status)
        assertEquals("Call Lola", next.target)
        assertEquals(When.Clock(LocalTime.of(19, 30)), next.at)
        assertEquals(d, next.rolledFrom)
    }

    @Test
    fun `moving onto a day already chosen keeps that day's choice`() {
        val tomorrow = d.plusDays(1)
        val days = run(DayAction.Choose(d, "a") to t0, DayAction.Choose(tomorrow, "b") to t0, DayAction.Rollover(d) to at(1))
        assertEquals("b", days.getValue(tomorrow).target)
        assertEquals(Status.Rolled, days.getValue(d).status)
    }

    @Test
    fun `changing a choice not begun forgets where it was carried from`() {
        val days = run(DayAction.Choose(d, "a") to t0, DayAction.Rollover(d) to t0)
        val tomorrow = d.plusDays(1)
        val changed = run(DayAction.Choose(tomorrow, "b", When.At(Moment.Lunch)) to at(1), from = days).getValue(tomorrow)
        assertEquals("b", changed.target)
        assertNull(changed.rolledFrom)
        val sameTarget = run(DayAction.Choose(tomorrow, "a", When.At(Moment.Lunch)) to at(1), from = days).getValue(tomorrow)
        assertEquals(d, sameTarget.rolledFrom)
    }

    @Test
    fun `when reads the API's at and writes it back`() {
        for (key in listOf("", "before_work", "lunch", "after_work", "before_bed", "07:05", "23:59")) {
            assertEquals(key, When.of(key).key)
        }
        assertEquals(When.AnyTime, When.of("25:00"))
        assertEquals(LocalTime.of(18, 0), When.of("after_work").time(Moments()))
        assertEquals(LocalTime.of(6, 45), When.of("before_work").time(Moments(beforeWork = LocalTime.of(6, 45))))
    }

    @Test
    fun `a session running across midnight stays the current one`() {
        val days = run(DayAction.Choose(d, "late") to t0, DayAction.Start(d) to t0)
        assertEquals("late", current(days, d.plusDays(1))?.target)
        val paused = run(DayAction.Pause(d) to at(1), from = days)
        assertNull(current(paused, d.plusDays(1)))
    }

    @Test
    fun `recent targets put yesterday's open choice first, then each once, newest first`() {
        fun day(n: Long, target: String, status: Status) = Day(d.minusDays(n), target, status = status, updatedAt = t0)
        val days = listOf(
            day(1, "Call Lola", Status.Set),
            day(2, "Sketch", Status.Done),
            day(3, "sketch", Status.Done),
            day(4, "Moved one", Status.Rolled),
            day(5, "Read 30 pages", Status.Done),
        )
        assertEquals(listOf("Call Lola", "Sketch", "Read 30 pages"), recentTargets(days, d))
        assertEquals("Call Lola", leftOpen(days.associateBy { it.date }, d)?.target)
    }
}
