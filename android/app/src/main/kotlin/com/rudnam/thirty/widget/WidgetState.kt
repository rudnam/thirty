package com.rudnam.thirty.widget

import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Mark
import com.rudnam.thirty.core.model.Moments
import com.rudnam.thirty.core.model.SESSION_MS
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.model.current
import com.rudnam.thirty.core.model.thread
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Pure UI state for the Today home screen widget. */
sealed interface TodayWidgetModel {
    val date: LocalDate

    data class Unchosen(override val date: LocalDate) : TodayWidgetModel

    data class Chosen(
        override val date: LocalDate,
        val target: String,
        val at: When,
        val rolledFrom: LocalDate?,
    ) : TodayWidgetModel

    data class Running(
        override val date: LocalDate,
        val target: String,
        val pastFloor: Boolean,
        val remainingMs: Long,
        val elapsedMs: Long,
    ) : TodayWidgetModel

    data class Paused(
        override val date: LocalDate,
        val target: String,
        val pastFloor: Boolean,
        val remainingMs: Long,
        val elapsedMs: Long,
    ) : TodayWidgetModel

    data class TimeUp(
        override val date: LocalDate,
        val target: String,
    ) : TodayWidgetModel

    data class Done(
        override val date: LocalDate,
        val target: String,
        val minutes: Int,
        val line: String,
    ) : TodayWidgetModel

    data class Moved(
        override val date: LocalDate,
        val target: String,
    ) : TodayWidgetModel
}

/** Pure UI state for the Thread month home screen widget. */
data class ThreadWidgetModel(
    val month: YearMonth,
    val onPurpose: Int,
    val counted: Int,
    val marks: List<Mark>,
    val todayTarget: String?,
    val todayDone: Boolean,
)

fun buildTodayWidgetModel(days: Collection<Day>, today: LocalDate, now: Instant): TodayWidgetModel {
    val byDate = days.associateBy { it.date }
    val day = current(byDate, today)?.settled(now) ?: return TodayWidgetModel.Unchosen(today)
    return when (day.status) {
        Status.Set -> TodayWidgetModel.Chosen(
            date = day.date,
            target = day.target,
            at = day.at,
            rolledFrom = day.rolledFrom,
        )
        Status.Running -> {
            val past = day.pastFloor
            TodayWidgetModel.Running(
                date = day.date,
                target = day.target,
                pastFloor = past,
                remainingMs = if (past) 0L else day.remaining(now),
                elapsedMs = day.elapsed(now),
            )
        }
        Status.Paused -> {
            val past = day.pastFloor
            TodayWidgetModel.Paused(
                date = day.date,
                target = day.target,
                pastFloor = past,
                remainingMs = if (past) 0L else day.remaining(now),
                elapsedMs = day.elapsed(now),
            )
        }
        Status.TimeUp -> TodayWidgetModel.TimeUp(date = day.date, target = day.target)
        Status.Done -> TodayWidgetModel.Done(
            date = day.date,
            target = day.target,
            minutes = (day.elapsedMs / 60_000L).coerceAtLeast(1L).toInt(),
            line = day.line,
        )
        Status.Rolled -> TodayWidgetModel.Moved(date = day.date, target = day.target)
    }
}

fun buildThreadWidgetModel(days: Collection<Day>, today: LocalDate, now: Instant, moments: Moments = Moments()): ThreadWidgetModel {
    val settled = days.map { it.settled(now) }
    val currentMonth = thread(settled, today).firstOrNull()
    val todayDay = current(settled.associateBy { it.date }, today)
    return if (currentMonth != null) {
        ThreadWidgetModel(
            month = currentMonth.month,
            onPurpose = currentMonth.onPurpose,
            counted = currentMonth.counted,
            marks = currentMonth.marks,
            todayTarget = todayDay?.target,
            todayDone = todayDay?.status == Status.Done,
        )
    } else {
        ThreadWidgetModel(
            month = YearMonth.from(today),
            onPurpose = 0,
            counted = 0,
            marks = emptyList(),
            todayTarget = todayDay?.target,
            todayDone = false,
        )
    }
}
