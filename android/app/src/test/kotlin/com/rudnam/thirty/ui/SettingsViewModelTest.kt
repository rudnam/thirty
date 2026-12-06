package com.rudnam.thirty.ui

import com.rudnam.thirty.core.data.Outcome
import com.rudnam.thirty.core.datastore.Appearance
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.testing.FakeUserRepository
import com.rudnam.thirty.core.testing.MainDispatcherRule
import com.rudnam.thirty.core.testing.TestPreferences
import com.rudnam.thirty.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalTime

class SettingsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val user = FakeUserRepository()

    private fun viewModel() = SettingsViewModel(user, TestPreferences.repository())

    @Test
    fun `the appearance is kept`() = runTest {
        val vm = viewModel()
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        vm.setAppearance(Appearance.Dark)
        assertEquals(Appearance.Dark, vm.state.value.appearance)
    }

    @Test
    fun `the day's moments are this phone's own, and kept`() = runTest {
        val vm = viewModel()
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        assertEquals(LocalTime.of(18, 0), vm.state.value.moments.of(Moment.AfterWork))
        vm.setMoment(Moment.AfterWork, LocalTime.of(19, 15))
        assertEquals(LocalTime.of(19, 15), vm.state.value.moments.of(Moment.AfterWork))
        assertEquals(LocalTime.of(12, 30), vm.state.value.moments.of(Moment.Lunch))
    }

    @Test
    fun `deleting asks for the password, and a wrong one keeps the dialog open with why`() = runTest {
        val vm = viewModel()
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        vm.askToDelete()
        user.next = Outcome.Refused("the password is incorrect")
        vm.delete("nope")
        assertTrue(vm.state.value.deleting)
        assertEquals(Outcome.Refused("the password is incorrect"), vm.state.value.problem)

        user.next = Outcome.Done(Unit)
        vm.delete("correct horse")
        assertEquals("correct horse" to null, user.deletedWith)
        assertFalse(vm.state.value.deleting)
        assertNull(vm.state.value.me)
    }

    @Test
    fun `an account without a password is deleted with its email typed out`() = runTest {
        user.meFlow.value = Me("ada@example.com", hasPassword = false)
        val vm = viewModel()
        backgroundScope.launch(main.dispatcher) { vm.state.collect {} }
        vm.askToDelete()
        vm.delete(" ada@example.com ")
        assertEquals(null to "ada@example.com", user.deletedWith)
    }
}
