package com.rudnam.thirty.feature.thread

import com.rudnam.thirty.core.data.Outcome
import com.rudnam.thirty.core.testing.FakeDaysRepository
import com.rudnam.thirty.core.testing.MainDispatcherRule
import com.rudnam.thirty.core.testing.Samples
import com.rudnam.thirty.core.testing.TestClock
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.YearMonth

class ThreadViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val clock = TestClock(Samples.morning)

    @Test
    fun `the thread is the phone's days, by month, brought up to date when it opens`() = runTest {
        val repo = FakeDaysRepository(clock, Samples.past)
        val vm = ThreadViewModel(repo, clock)
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        assertEquals(1, repo.refreshes)
        val months = vm.state.value.months
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), months.map { it.month })
        assertEquals(4, months[0].onPurpose)
        assertEquals(5, months[0].counted)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `nothing yet, and offline, is an empty thread rather than a wait`() = runTest {
        val repo = FakeDaysRepository(clock).apply { next = Outcome.Offline }
        val vm = ThreadViewModel(repo, clock)
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.months.isEmpty())
    }
}
