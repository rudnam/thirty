package com.rudnam.thirty.feature.today

import com.rudnam.thirty.core.data.Outcome
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.MAX_TARGET_LENGTH
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.testing.FakeDaysRepository
import com.rudnam.thirty.core.testing.MainDispatcherRule
import com.rudnam.thirty.core.testing.Samples
import com.rudnam.thirty.core.testing.TestClock
import com.rudnam.thirty.core.testing.TestPreferences
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TodayViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val clock = TestClock(Samples.morning)
    private val repo = FakeDaysRepository(clock, Samples.past)
    private val preferences = TestPreferences.repository()

    private fun TestScope.viewModel() = TodayViewModel(repo, preferences, clock).also { vm ->
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
    }

    @Test
    fun `the morning asks what, offers past choices, and remembers the last days`() = runTest {
        val vm = viewModel()
        val s = vm.state.value
        assertEquals(TodayScreen.What, s.screen)
        assertEquals(listOf("Sketch", "Walk, no phone", "Read 30 pages", "Guitar", "Fix the bike chain", "Cook something new"), s.again)
        assertEquals(Samples.today.minusDays(1), s.recent.last().first)
        assertEquals("Sketch", s.recent.last().second?.target)
        assertNull(s.recent[3].second) // Friday the 4th: a gap
        assertEquals(1, repo.refreshes)
    }

    @Test
    fun `choosing goes what, then when, then the day is set`() = runTest {
        val vm = viewModel()
        assertFalse(vm.state.value.canGoOn)
        vm.askWhen()
        assertEquals(TodayScreen.What, vm.state.value.screen) // nothing typed yet

        vm.setDraft("Call Lola")
        vm.askWhen()
        assertEquals(TodayScreen.When, vm.state.value.screen)
        vm.pickWhen(When.At(Moment.Lunch))
        vm.pickWhen(When.At(Moment.AfterWork))
        vm.back()
        assertEquals(TodayScreen.What, vm.state.value.screen)
        vm.askWhen()
        vm.choose()

        val day = vm.state.value.day!!
        assertEquals("Call Lola", day.target)
        assertEquals(When.At(Moment.AfterWork), day.at)
        assertEquals(TodayScreen.Chosen, vm.state.value.screen)
        assertEquals("", vm.state.value.draft)
    }

    @Test
    fun `one tap on a past choice fills it in, and tapping a moment twice leaves it open`() = runTest {
        val vm = viewModel()
        vm.again("Walk, no phone")
        assertEquals(TodayScreen.What, vm.state.value.screen)
        vm.askWhen()
        assertEquals(TodayScreen.When, vm.state.value.screen)
        vm.pickWhen(When.At(Moment.Lunch))
        vm.pickWhen(When.At(Moment.Lunch))
        vm.choose()
        assertEquals(DayAction.Choose(Samples.today, "Walk, no phone", When.AnyTime), repo.actions.last())
    }

    @Test
    fun `a choice not begun can be changed, keeping its when`() = runTest {
        val vm = viewModel()
        vm.again("Sketch")
        vm.pickWhen(When.At(Moment.BeforeBed))
        vm.choose()
        vm.change()
        assertEquals(TodayScreen.What, vm.state.value.screen)
        assertEquals("Sketch", vm.state.value.draft)
        assertEquals(When.At(Moment.BeforeBed), vm.state.value.draftAt)
        vm.back()
        assertEquals(TodayScreen.Chosen, vm.state.value.screen)
    }

    @Test
    fun `the half hour - begin, pause, resume, time up, keep going, done`() = runTest {
        val vm = viewModel()
        vm.again("Guitar")
        vm.choose()
        vm.begin()
        assertEquals(TodayScreen.Session, vm.state.value.screen)
        clock.advance(minutes = 10)
        vm.pause()
        assertEquals(Status.Paused, vm.state.value.day?.status)
        clock.advance(minutes = 5)
        vm.begin()
        clock.advance(minutes = 21)
        vm.tick()
        assertEquals(Status.TimeUp, vm.state.value.day?.status)
        vm.begin() // keep going
        clock.advance(minutes = 12)
        vm.finish()
        val day = vm.state.value.day!!
        assertEquals(Status.Done, day.status)
        assertEquals(42 * 60_000L, day.elapsedMs)
        assertEquals(TodayScreen.Line, vm.state.value.screen)
    }

    @Test
    fun `the line is kept, or skipped and not asked again, and can be written later`() = runTest {
        val vm = viewModel()
        vm.again("Read 30 pages")
        vm.choose()
        vm.begin()
        clock.advance(minutes = 18)
        vm.finish()
        assertEquals(TodayScreen.Line, vm.state.value.screen)

        vm.skipLine()
        assertEquals(TodayScreen.Finished, vm.state.value.screen)
        assertEquals(5, vm.state.value.onPurpose) // today counts now it's done
        assertEquals(6, vm.state.value.counted)

        vm.editLine()
        assertEquals(TodayScreen.Line, vm.state.value.screen)
        vm.setLine("Underlined more than I meant to.\n")
        vm.keepLine()
        assertEquals("Underlined more than I meant to.", vm.state.value.day?.line)
        assertEquals(TodayScreen.Finished, vm.state.value.screen)
    }

    @Test
    fun `start now chooses and begins at once, for any time today`() = runTest {
        val vm = viewModel()
        vm.startNow()
        assertEquals(TodayScreen.What, vm.state.value.screen) // nothing typed yet

        vm.again("Call Lola")
        assertEquals(TodayScreen.What, vm.state.value.screen) // one tap fills it in
        assertEquals("Call Lola", vm.state.value.draft)
        vm.startNow()
        val day = vm.state.value.day!!
        assertEquals("Call Lola", day.target)
        assertEquals(When.AnyTime, day.at)
        assertEquals(Status.Running, day.status)
        assertEquals(TodayScreen.Session, vm.state.value.screen)
    }

    @Test
    fun `what's typed is never longer than the server takes, and offline says so quietly`() = runTest {
        repo.next = Outcome.Offline
        val vm = viewModel()
        vm.setDraft("x".repeat(MAX_TARGET_LENGTH + 10))
        assertEquals(MAX_TARGET_LENGTH, vm.state.value.draft.length)
        assertEquals(Outcome.Offline, vm.state.value.problem)
        assertTrue(vm.state.value.again.isNotEmpty())
    }
}
