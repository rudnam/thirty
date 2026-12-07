package com.rudnam.thirty.feature.today

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import kotlinx.coroutines.delay
import java.time.Instant

@Composable
internal fun TodayDestination(
    onThread: () -> Unit,
    onSettings: () -> Unit,
    banners: @Composable () -> Unit,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val running = state.day?.status == Status.Running
    // The clock the screen reads: every second while the time runs, otherwise every half minute.
    val now by produceState(Instant.now(), running) {
        while (true) {
            value = Instant.now()
            delay(if (running) 1_000L - value.toEpochMilli() % 1_000 else 30_000L)
        }
    }
    // The moment a run reaches thirty minutes, it's time up (the alarm does the same in the background).
    val reached = state.day?.timeUpAt?.let { now >= it } == true
    LaunchedEffect(reached) { if (reached) viewModel.tick() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.tick()
        viewModel.refresh()
    }

    // The reminder and the time-up alert are notifications: ask once, when they're first wanted.
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val askFirst: (() -> Unit) -> () -> Unit = { then ->
        {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            then()
        }
    }
    val actions = object : TodayActions by viewModel {
        override fun choose() = if (state.draftAt != When.AnyTime) askFirst(viewModel::choose)() else viewModel.choose()
        override fun begin() = askFirst(viewModel::begin)()
        override fun startNow() = askFirst(viewModel::startNow)()
    }
    TodayScreen(state, actions, now, onThread, onSettings, banners)
}
