package com.rudnam.thirty.core.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Moments
import com.rudnam.thirty.core.model.When
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Dates, times and durations as Thirty writes them, in English and Japanese. */
object DayText {
    private fun ja(locale: Locale) = locale.language == "ja"

    /** "Sunday, December 6" (12月6日 日曜日): the top of the day. */
    fun longDate(date: LocalDate, locale: Locale): String =
        date.format(DateTimeFormatter.ofPattern(if (ja(locale)) "M月d日 EEEE" else "EEEE, MMMM d", locale))

    /** "Sun 6" (6 日): a day in the thread. */
    fun shortDate(date: LocalDate, locale: Locale): String =
        if (ja(locale)) "${date.dayOfMonth} ${date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)}"
        else "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${date.dayOfMonth}"

    /** "November" (11月), with the year when it isn't this one. */
    fun month(month: YearMonth, thisYear: Int, locale: Locale): String {
        val withYear = month.year != thisYear
        val pattern = when {
            ja(locale) -> if (withYear) "yyyy年M月" else "M月"
            withYear -> "MMMM yyyy"
            else -> "MMMM"
        }
        return month.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    /** "7:30 pm" or "19:30": the phone's 24-hour setting, and always 24 hours in Japanese. */
    fun time(time: LocalTime, locale: Locale, is24Hour: Boolean): String =
        if (is24Hour || ja(locale)) "%d:%02d".format(time.hour, time.minute)
        else time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)).lowercase(Locale.ENGLISH)

    /** "24:10": minutes and seconds, rounding up so a fresh run reads 30:00 and the last second 00:01. */
    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        return "%02d:%02d".format(s / 60, s % 60)
    }

    /** "34:12" counting up: past thirty, the time spent. */
    fun clockUp(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }
}

/** Whether the phone writes times in 24 hours. */
val is24Hour: Boolean
    @Composable @ReadOnlyComposable
    get() = android.text.format.DateFormat.is24HourFormat(LocalContext.current)

@Composable
fun momentName(moment: Moment): String = stringResource(momentNameRes(moment))

fun momentNameRes(moment: Moment): Int = when (moment) {
    Moment.BeforeWork -> R.string.moment_before_work
    Moment.Lunch -> R.string.moment_lunch
    Moment.AfterWork -> R.string.moment_after_work
    Moment.BeforeBed -> R.string.moment_before_bed
}

/** "After work · 6:00 pm", "7:30 pm", or null for any time. */
fun whenText(context: Context, at: When, moments: Moments, locale: Locale, is24Hour: Boolean): String? = when (at) {
    When.AnyTime -> null
    is When.At -> context.getString(R.string.moment_at, context.getString(momentNameRes(at.moment)), DayText.time(moments.of(at.moment), locale, is24Hour))
    is When.Clock -> DayText.time(at.time, locale, is24Hour)
}

@Composable
fun whenText(at: When, moments: Moments): String? = whenText(LocalContext.current, at, moments, currentLocale, is24Hour)

/** "In 2 h 20 min", "In 5 min", "In under a minute". */
@Composable
fun inDuration(d: Duration): String {
    val minutes = (d.toSeconds() + 59) / 60
    return when {
        minutes <= 1 -> stringResource(R.string.in_a_minute)
        minutes < 60 -> stringResource(R.string.in_minutes, minutes)
        minutes % 60 == 0L -> stringResource(R.string.in_hours, minutes / 60)
        else -> stringResource(R.string.in_hours_minutes, minutes / 60, minutes % 60)
    }
}

/** "34 min", "1 h 12 min". */
@Composable
fun minutesText(minutes: Long): String = when {
    minutes < 60 -> stringResource(R.string.minutes, minutes)
    minutes % 60 == 0L -> stringResource(R.string.hours, minutes / 60)
    else -> stringResource(R.string.hours_minutes, minutes / 60, minutes % 60)
}
