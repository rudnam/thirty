package com.rudnam.thirty.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.rudnam.thirty.R
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.component.Notice
import com.rudnam.thirty.core.designsystem.component.PrimaryButton
import com.rudnam.thirty.core.designsystem.component.SecondaryButton
import com.rudnam.thirty.core.model.AppUpdate
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.ui.Tab
import com.rudnam.thirty.core.ui.openWeb
import com.rudnam.thirty.feature.thread.navigation.ThreadRoute
import com.rudnam.thirty.feature.thread.navigation.threadScreen
import com.rudnam.thirty.feature.today.navigation.TodayRoute
import com.rudnam.thirty.feature.today.navigation.todayScreen
import com.rudnam.thirty.feature.signin.navigation.SignInRoute
import com.rudnam.thirty.feature.signin.navigation.signInScreen
import com.rudnam.thirty.ui.settings.SettingsRoute
import com.rudnam.thirty.ui.settings.settingsScreen
import kotlinx.coroutines.flow.StateFlow

/** What the notices above the pages show. */
data class ShellState(
    val me: Me? = null,
    val update: AppUpdate? = null,
    val confirmSent: Boolean = false,
)

interface ShellActions {
    val shell: StateFlow<ShellState>
    fun updateLater()
    fun resendConfirmation()
    fun leaveDemo()
}

/** The app: signing in, today, the thread and the settings, each a destination of the NavHost. */
@Composable
fun ThirtyApp(
    signedIn: Boolean,
    shell: ShellActions,
    /** Update tapped on a copy from the Play Store: Play's own update screen. */
    onPlayUpdate: () -> Unit = {},
) {
    val nav = rememberNavController()
    val state by shell.shell.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Leaving a demo for an account of one's own: sign-in opens on creating one.
    var signUpNext by rememberSaveable { mutableStateOf(false) }
    val leaveDemo = {
        signUpNext = true
        shell.leaveDemo()
    }

    // The app follows the session: the sign-in page without one, today with one.
    LaunchedEffect(signedIn) {
        val here = nav.currentBackStackEntry?.destination ?: return@LaunchedEffect
        if (signedIn != here.hasRoute(SignInRoute::class)) return@LaunchedEffect
        val route: Any = if (signedIn) TodayRoute else SignInRoute(if (signUpNext) "sign-up" else "sign-in")
        nav.navigate(route) { popUpTo(nav.graph.id) { inclusive = true } }
        signUpNext = false
    }

    // The tabs: today stays at the bottom of the stack, so Back from the thread or the settings returns to it.
    val toTab: (Tab) -> Unit = { tab ->
        when (tab) {
            Tab.Today -> nav.popBackStack(TodayRoute, inclusive = false)
            Tab.Thread -> nav.navigate(ThreadRoute) { popUpTo(TodayRoute); launchSingleTop = true }
            Tab.Settings -> nav.navigate(SettingsRoute) { popUpTo(TodayRoute); launchSingleTop = true }
        }
    }

    // Where the app starts, fixed when it opens; after that it follows the session by navigating.
    val start = remember { if (signedIn) TodayRoute else SignInRoute() }
    NavHost(
        nav,
        startDestination = start,
        modifier = Modifier.fillMaxSize(),
        // Today, the thread and the settings are tabs, side by side: one fades into the next.
        enterTransition = { fadeIn(tween(220, delayMillis = 60)) },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(220, delayMillis = 60)) },
        popExitTransition = { fadeOut(tween(120)) },
    ) {
        signInScreen()
        todayScreen(
            onThread = { toTab(Tab.Thread) },
            onSettings = { toTab(Tab.Settings) },
            banners = {
                Banners(
                    state,
                    onUpdate = { state.update?.let { if (it.fromPlay) onPlayUpdate() else context.openWeb(it.url) } },
                    shell = shell,
                    onLeaveDemo = leaveDemo,
                )
            },
        )
        threadScreen(onTab = toTab)
        settingsScreen(onTab = toTab, onLeaveDemo = leaveDemo)
    }
}

/** The notices above the day: a newer build, the demo, confirming the email. */
@Composable
private fun Banners(state: ShellState, onUpdate: () -> Unit, shell: ShellActions, onLeaveDemo: () -> Unit) {
    val me = state.me
    if (state.update == null && me?.demo != true && me?.confirmEmail != true) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.update?.let { UpdateNotice(it, onLater = shell::updateLater, onUpdate = onUpdate) }
        if (me?.demo == true) {
            Notice(actions = { SecondaryButton(stringResource(R.string.demo_create), onLeaveDemo) }) {
                Text(stringResource(R.string.demo_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.demo_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (me?.confirmEmail == true) {
            Notice(actions = { if (!state.confirmSent) LinkButton(stringResource(R.string.confirm_again), shell::resendConfirmation) }) {
                Text(stringResource(if (state.confirmSent) R.string.confirm_sent else R.string.confirm_email, me.email), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** A newer build. */
@Composable
internal fun UpdateNotice(update: AppUpdate, onLater: () -> Unit, onUpdate: () -> Unit) {
    Notice(actions = {
        LinkButton(stringResource(R.string.update_later), onLater, quiet = true)
        PrimaryButton(stringResource(R.string.update_now), onUpdate)
    }) {
        Text(
            if (update.name.isNotEmpty()) stringResource(R.string.update_named, update.name) else stringResource(R.string.update_unnamed),
            fontWeight = FontWeight.Bold,
        )
    }
}
