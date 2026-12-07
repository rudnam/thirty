package com.rudnam.thirty.widget

import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Mark
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.SESSION_MS
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class WidgetStateTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val now = Instant.parse("2026-12-06T08:05:00Z")

    private fun day(
        date: LocalDate = today,
        target: String = "Call Lola",
        at: When = When.At(Moment.AfterWork),
        status: Status = Status.Set,
        elapsedMs: Long = 0L,
        runStartedAt: Instant? = null,
        rolledFrom: LocalDate? = null,
        line: String = "",
    ) = Day(
        date = date,
        target = target,
        at = at,
        status = status,
        elapsedMs = elapsedMs,
        runStartedAt = runStartedAt,
        rolledFrom = rolledFrom,
        completedAt = null,
        line = line,
        updatedAt = now,
    )

    @Test
    fun unchosenWhenNoToday() {
        val model = buildTodayWidgetModel(emptyList(), today, now)
        assertEquals(TodayWidgetModel.Unchosen(today), model)
    }

    @Test
    fun chosenState() {
        val d = day(rolledFrom = today.minusDays(1))
        val model = buildTodayWidgetModel(listOf(d), today, now) as TodayWidgetModel.Chosen
        assertEquals("Call Lola", model.target)
        assertEquals(When.At(Moment.AfterWork), model.at)
        assertEquals(today.minusDays(1), model.rolledFrom)
    }

    @Test
    fun runningBeforeAndPastThirty() {
        val running = day(status = Status.Running, elapsedMs = 5 * 60_000L, runStartedAt = now.minusSeconds(60))
        val model = buildTodayWidgetModel(listOf(running), today, now) as TodayWidgetModel.Running
        assertFalse(model.pastFloor)
        assertEquals(24 * 60_000L, model.remainingMs)
        assertEquals(6 * 60_000L, model.elapsedMs)

        val past = day(status = Status.Running, elapsedMs = SESSION_MS + 60_000L, runStartedAt = now.minusSeconds(120))
        val pastModel = buildTodayWidgetModel(listOf(past), today, now) as TodayWidgetModel.Running
        assertTrue(pastModel.pastFloor)
        assertEquals(0L, pastModel.remainingMs)
        assertEquals(SESSION_MS + 180_000L, pastModel.elapsedMs)
    }

    @Test
    fun runningSettlesToTimeUp() {
        val running = day(status = Status.Running, elapsedMs = 25 * 60_000L, runStartedAt = now.minusSeconds(600))
        val model = buildTodayWidgetModel(listOf(running), today, now)
        assertEquals(TodayWidgetModel.TimeUp(today, "Call Lola"), model)
    }

    @Test
    fun pausedDoneAndMoved() {
        val paused = day(status = Status.Paused, elapsedMs = 10 * 60_000L)
        val pausedModel = buildTodayWidgetModel(listOf(paused), today, now) as TodayWidgetModel.Paused
        assertEquals(20 * 60_000L, pausedModel.remainingMs)

        val done = day(status = Status.Done, elapsedMs = 34 * 60_000L, line = "Good call.")
        val doneModel = buildTodayWidgetModel(listOf(done), today, now) as TodayWidgetModel.Done
        assertEquals(34, doneModel.minutes)
        assertEquals("Good call.", doneModel.line)

        val moved = day(status = Status.Rolled)
        assertEquals(TodayWidgetModel.Moved(today, "Call Lola"), buildTodayWidgetModel(listOf(moved), today, now))
    }

    @Test
    fun threadWidgetSummarizesCurrentMonth() {
        val d1 = day(date = today.minusDays(2), target = "Walk", status = Status.Done, elapsedMs = 30 * 60_000L)
        val d2 = day(date = today, target = "Call Lola", status = Status.Set)
        val model = buildThreadWidgetModel(listOf(d1, d2), today, now)
        assertEquals(YearMonth.of(2026, 12), model.month)
        assertEquals(1, model.onPurpose)
        assertEquals(2, model.counted)
        assertEquals("Call Lola", model.todayTarget)
        assertFalse(model.todayDone)
        assertTrue(model.marks.any { it is Mark.Done && it.date == d1.date })
        assertTrue(model.marks.any { it is Mark.Gap && it.isToday })
    }
}
