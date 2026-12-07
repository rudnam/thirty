package com.rudnam.thirty.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.thirty.core.datastore.Appearance
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.ui.settings.SettingsActions
import com.rudnam.thirty.ui.settings.SettingsScreen
import com.rudnam.thirty.ui.settings.SettingsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime

/** The settings page at phone size, into build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val actions = object : SettingsActions {
        override fun setAppearance(appearance: Appearance) {}
        override fun setMoment(moment: Moment, time: LocalTime) {}
        override fun signOut() {}
        override fun askToDelete() {}
        override fun cancelDelete() {}
        override fun delete(confirmation: String) {}
    }

    private val ada = SettingsUiState(me = Me("ada@example.com"))

    private fun shot(name: String, state: SettingsUiState, dark: Boolean = false, exactAlarms: Boolean = true) {
        compose.setContent {
            ThirtyTheme(darkTheme = dark) {
                Page {
                    SettingsScreen(state, actions, onBack = {}, onLeaveDemo = {}, onLanguage = {}, onExactAlarms = if (exactAlarms) null else ({}), version = "1.0.12")
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings-$name.png")
    }

    @Test
    fun light() = shot("light", ada)

    @Test
    fun dark() = shot("dark", ada.copy(appearance = Appearance.Dark), dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("ja", ada)

    /** Android 14 left alarms on the minute off: the page offers to allow them. */
    @Test
    fun exactAlarmsOff() = shot("alarms-off", ada, exactAlarms = false)

    @Test
    fun demo() = shot("demo", SettingsUiState(me = Me("demo@example.com", demo = true)))
}
