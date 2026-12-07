package com.rudnam.thirty.feature.today

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.SESSION_MS
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.testing.Samples
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

/** Every moment of the day at phone size, light, dark and Japanese, into build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class TodayScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val actions = object : TodayActions {
        override fun setDraft(text: String) {}
        override fun again(target: String) {}
        override fun askWhen() {}
        override fun pickWhen(at: When) {}
        override fun back() {}
        override fun choose() {}
        override fun change() {}
        override fun begin() {}
        override fun pause() {}
        override fun finish() {}
        override fun moveToTomorrow() {}
        override fun setLine(text: String) {}
        override fun keepLine() {}
        override fun skipLine() {}
        override fun editLine() {}
        override fun tick() {}
        override fun refresh() {}
    }

    private val today = Samples.today
    private fun at(time: String): Instant = Instant.parse("${today}T$time:00Z")

    private val japanese get() = Locale.getDefault().language == "ja"
    private val past get() = if (japanese) Samples.pastJa else Samples.past
    private val chosen get() = if (japanese) Samples.chosenJa else Samples.chosen
    private val line get() = if (japanese) Samples.LINE_JA else Samples.LINE

    /** The state the app would show with [day] as today's, on top of the sample month. */
    private fun state(day: Day?): TodayUiState = todayState(past + listOfNotNull(day), today)

    private fun shot(name: String, state: TodayUiState, now: Instant, dark: Boolean = false) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        compose.setContent {
            ThirtyTheme(darkTheme = dark) {
                Page { TodayScreen(state, actions, now, onThread = {}, onSettings = {}, zone = ZoneOffset.UTC) }
            }
        }
        val suffix = when {
            japanese -> "ja"
            dark -> "dark"
            else -> "light"
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/today-$name-$suffix.png")
    }

    // Each moment, drawn three ways.
    private fun what(dark: Boolean = false) = shot("1-choose", state(null), at("08:05"), dark)
    private fun choosing(dark: Boolean = false) = shot("2-when", state(null).copy(draft = chosen.target, askingWhen = true, draftAt = When.At(Moment.AfterWork)), at("08:06"), dark)
    private fun chosen(dark: Boolean = false) = shot("3-chosen", state(chosen), at("08:06"), dark)

    private val started get() = chosen.copy(status = Status.Running, runStartedAt = at("18:02"), updatedAt = at("18:02"))
    private fun running(dark: Boolean = false) = shot("4-running", state(started), at("18:02").plusSeconds(5 * 60 + 50), dark)
    private fun paused(dark: Boolean = false) =
        shot("5-paused", state(started.copy(status = Status.Paused, runStartedAt = null, elapsedMs = 11 * 60_000L + 24_000)), at("18:20"), dark)
    private fun timeUp(dark: Boolean = false) = shot("6-time-up", state(started), at("18:33"), dark)
    private fun pastThirty(dark: Boolean = false) =
        shot("7-past-thirty", state(started.copy(elapsedMs = SESSION_MS, runStartedAt = at("18:40"))), at("18:44").plusSeconds(12), dark)

    private val done get() = chosen.copy(status = Status.Done, elapsedMs = 34 * 60_000L, completedAt = at("18:36"), updatedAt = at("18:36"))
    private fun line(dark: Boolean = false) = shot("8-line", state(done).copy(lineDraft = line), at("18:37"), dark)
    private fun lineEmpty(dark: Boolean = false) = shot("8-line-empty", state(done), at("18:37"), dark)
    private fun finished(dark: Boolean = false) = shot("9-finished", state(done.copy(line = line)), at("18:40"), dark)
    private fun moved(dark: Boolean = false) = shot("10-moved", state(chosen.copy(status = Status.Rolled)), at("21:00"), dark)

    /** The first day ever: nothing to reuse, nothing to look back on. */
    @Test fun firstDay() = shot("0-first-day", todayState(emptyList(), today), at("08:05"))

    @Test fun choose() = what()
    @Test fun chooseDark() = what(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun chooseJa() = what()

    @Test fun whenStep() = choosing()
    @Test fun whenDark() = choosing(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun whenJa() = choosing()

    @Test fun chosenDay() = chosen()
    @Test fun chosenFirstDay() = shot("3-chosen-first-day", todayState(listOf(chosen), today), at("08:06"))
    @Test fun runningAway() = shot("4-running-away", state(started).copy(away = true), at("18:02").plusSeconds(5 * 60 + 50))
    @Test fun finishedEarly() = shot("9-finished-early", todayState(past + done.copy(elapsedMs = 12 * 60_000L, line = ""), today, lineSkipped = today), at("18:20"))
    @Test fun chosenDark() = chosen(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun chosenJa() = chosen()

    @Test fun sessionRunning() = running()
    @Test fun sessionRunningDark() = running(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun sessionRunningJa() = running()

    @Test fun sessionPaused() = paused()
    @Test fun sessionPausedDark() = paused(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun sessionPausedJa() = paused()

    @Test fun sessionTimeUp() = timeUp()
    @Test fun sessionTimeUpDark() = timeUp(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun sessionTimeUpJa() = timeUp()

    @Test fun sessionPastThirty() = pastThirty()
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun sessionPastThirtyJa() = pastThirty()

    @Test fun oneLine() = line()
    @Test fun oneLineDark() = line(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun oneLineJa() = line()
    @Test fun oneLineEmpty() = lineEmpty()

    @Test fun finishedDay() = finished()
    @Test fun finishedDark() = finished(dark = true)
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun finishedJa() = finished()

    @Test fun movedDay() = moved()
    @Test @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi") fun movedJa() = moved()
}
