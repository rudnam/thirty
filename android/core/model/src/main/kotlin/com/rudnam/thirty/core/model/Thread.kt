package com.rudnam.thirty.core.model

import java.time.LocalDate
import java.time.YearMonth

/**
 * The thread: the days, read back like a diary, a month at a time, newest
 * first. A day not done is a gap, and a gap is only a dot: no streaks, no
 * red, nothing to fail.
 */
data class ThreadMonth(
    val month: YearMonth,
    /** Days done this month. */
    val onPurpose: Int,
    /** Days that count so far: from the first day ever (or the 1st) to yesterday, and today once it's done. */
    val counted: Int,
    /** One mark per day of the month, the 1st first. */
    val marks: List<Mark>,
    /** Newest first. */
    val entries: List<Entry>,
)

/** A day in the month's thin bars. */
sealed interface Mark {
    val date: LocalDate

    /** Done, after [minutes]. */
    data class Done(override val date: LocalDate, val minutes: Long) : Mark

    /** Nothing done (yet): a dot. */
    data class Gap(override val date: LocalDate, val isToday: Boolean) : Mark

    /** Still to come, or before the first day. */
    data class Blank(override val date: LocalDate) : Mark
}

sealed interface Entry {
    /** A day done: its target and its line. */
    data class Lived(val day: Day) : Entry

    /** Today, chosen and not done yet. */
    data class Today(val day: Day) : Entry

    /** One or more days in a row with nothing done, [from] the earliest to [to]. */
    data class Gap(val from: LocalDate, val to: LocalDate) : Entry
}

/** The thread of [days] up to [today], newest month first. Empty until the first day. */
fun thread(days: Collection<Day>, today: LocalDate): List<ThreadMonth> {
    val byDate = days.filter { it.date <= today }.associateBy { it.date }
    val first = byDate.keys.minOrNull() ?: return emptyList()
    val months = generateSequence(YearMonth.from(today)) { it.minusMonths(1) }.takeWhile { it >= YearMonth.from(first) }
    return months.map { month ->
        val start = maxOf(month.atDay(1), first)
        val end = minOf(month.atEndOfMonth(), today)
        val marks = (1..month.lengthOfMonth()).map { n ->
            val date = month.atDay(n)
            val day = byDate[date]
            when {
                date < first || date > today -> Mark.Blank(date)
                day?.status == Status.Done -> Mark.Done(date, day.elapsedMs / 60_000)
                else -> Mark.Gap(date, date == today)
            }
        }
        val todayDone = byDate[today]?.status == Status.Done
        val counted = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.count { it < today || todayDone }
        val entries = mutableListOf<Entry>()
        var date = end
        while (date >= start) {
            val day = byDate[date]
            when {
                day?.status == Status.Done -> entries += Entry.Lived(day)
                date == today && day != null && day.status.open -> entries += Entry.Today(day)
                date == today -> {} // today isn't a gap yet
                else -> {
                    val last = entries.lastOrNull()
                    entries += if (last is Entry.Gap) {
                        entries.removeAt(entries.lastIndex)
                        Entry.Gap(date, last.to)
                    } else {
                        Entry.Gap(date, date)
                    }
                }
            }
            date = date.minusDays(1)
        }
        ThreadMonth(month, marks.count { it is Mark.Done }, counted, marks, entries)
    }.toList()
}
