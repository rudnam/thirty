package com.rudnam.thirty.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

class DayTextTest {
    private val en = Locale.US
    private val ja = Locale.JAPANESE
    private val sunday = LocalDate.parse("2026-12-06")

    @Test
    fun `dates in the app's language`() {
        assertEquals("Sunday, December 6", DayText.longDate(sunday, en))
        assertEquals("12月6日 日曜日", DayText.longDate(sunday, ja))
        assertEquals("Sun 6", DayText.shortDate(sunday, en))
        assertEquals("6 日", DayText.shortDate(sunday, ja))
        assertEquals("November", DayText.month(YearMonth.of(2026, 11), 2026, en))
        assertEquals("2025年11月", DayText.month(YearMonth.of(2025, 11), 2026, ja))
    }

    @Test
    fun `times follow the phone's 24-hour setting, and Japanese always uses 24 hours`() {
        assertEquals("7:30 pm", DayText.time(LocalTime.of(19, 30), en, is24Hour = false))
        assertEquals("19:30", DayText.time(LocalTime.of(19, 30), en, is24Hour = true))
        assertEquals("7:05", DayText.time(LocalTime.of(7, 5), ja, is24Hour = false))
    }

    @Test
    fun `the clock rounds up counting down, and down counting up`() {
        assertEquals("30:00", DayText.clock(30 * 60_000L))
        assertEquals("00:01", DayText.clock(1))
        assertEquals("24:10", DayText.clock(24 * 60_000L + 9_500))
        assertEquals("34:12", DayText.clockUp(34 * 60_000L + 12_900))
        assertEquals("1:02:03", DayText.clockUp(3_723_000))
    }
}
