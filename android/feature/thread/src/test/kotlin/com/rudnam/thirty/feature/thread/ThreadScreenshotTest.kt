package com.rudnam.thirty.feature.thread

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.thirty.core.designsystem.component.Page
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.model.thread
import com.rudnam.thirty.core.testing.Samples
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The thread at phone size, with gaps, into build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ThreadScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean = false, tall: Boolean = false) {
        val ja = Locale.getDefault().language == "ja"
        val days = (if (ja) Samples.pastJa else Samples.past) + (if (ja) Samples.chosenJa else Samples.chosen)
        val state = ThreadUiState(Samples.today, loading = false, months = thread(days, Samples.today))
        compose.setContent { ThirtyTheme(darkTheme = dark) { Page { ThreadScreen(state, onBack = {}) } } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/thread-$name.png")
    }

    @Test
    fun light() = shot("light")

    @Test
    fun dark() = shot("dark", dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("ja")

    /** Tall enough to see a month turn into the one before. */
    @Test
    @Config(qualifiers = "w411dp-h2400dp-xxhdpi")
    fun months() = shot("months")

    @Test
    fun empty() {
        compose.setContent { ThirtyTheme { Page { ThreadScreen(ThreadUiState(Samples.today, loading = false), onBack = {}) } } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/thread-empty.png")
    }
}
