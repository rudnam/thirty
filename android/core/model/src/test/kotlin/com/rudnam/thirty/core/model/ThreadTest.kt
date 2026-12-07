package com.rudnam.thirty.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class ThreadTest {
    private val t = Instant.parse("2026-12-01T00:00:00Z")
    private fun done(date: String, min: Long = 30, line: String = "") =
        Day(LocalDate.parse(date), "x", status = Status.Done, elapsedMs = min * 60_000, line = line, updatedAt = t)

    @Test
    fun `counts days on purpose from the first day, and gaps in a row are one dot`() {
        val today = LocalDate.parse("2026-12-06")
        val days = listOf(
            done("2026-11-28"),
            done("2026-11-30", 42),
            done("2026-12-01"),
            // 2, 3, 4: nothing
            Day(LocalDate.parse("2026-12-05"), "Walk", status = Status.Set, updatedAt = t), // chosen, not done: a gap
            Day(today, "Call Lola", updatedAt = t),
        )
        val months = thread(days, today)
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), months.map { it.month })

        val dec = months[0]
        assertEquals(1, dec.onPurpose)
        assertEquals(5, dec.counted) // the 1st to the 5th; today isn't done yet
        assertEquals(
            listOf(
                Entry.Today(days[4]),
                Entry.Gap(LocalDate.parse("2026-12-02"), LocalDate.parse("2026-12-05")),
                Entry.Lived(days[2]),
            ),
            dec.entries,
        )
        assertTrue(dec.marks[5] is Mark.Gap && (dec.marks[5] as Mark.Gap).isToday)
        assertTrue(dec.marks[6] is Mark.Blank)

        val nov = months[1]
        assertEquals(2, nov.onPurpose)
        assertEquals(3, nov.counted) // from the first day, the 28th
        assertEquals(Mark.Done(LocalDate.parse("2026-11-30"), 42), nov.marks[29])
        assertTrue(nov.marks[0] is Mark.Blank)
        assertEquals(Entry.Gap(LocalDate.parse("2026-11-29"), LocalDate.parse("2026-11-29")), nov.entries[1])
    }

    @Test
    fun `today counts once it's done, and nothing at all is no thread`() {
        val today = LocalDate.parse("2026-12-06")
        assertTrue(thread(emptyList(), today).isEmpty())
        val month = thread(listOf(done("2026-12-06")), today).single()
        assertEquals(1, month.onPurpose)
        assertEquals(1, month.counted)
    }
}
