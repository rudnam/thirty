package com.rudnam.thirty.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.rudnam.thirty.core.common.ApplicationScope
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.model.DayAction
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Runs [work] past onReceive, as the system allows a receiver to. */
private fun BroadcastReceiver.later(scope: CoroutineScope, work: suspend () -> Unit) {
    val pending = goAsync()
    scope.launch {
        try {
            work()
        } finally {
            pending.finish()
        }
    }
}

/** Thirty minutes are up: settling the day raises the time-up alert. */
@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var days: DaysRepository

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) = later(scope) { days.settle() }
}

/** The chosen time came: a quiet nudge, if the day hasn't begun. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var days: DaysRepository

    @Inject lateinit var effects: SystemEffects

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) = later(scope) {
        days.settle()
        effects.remind(days.days.first())
    }
}

/** The notifications' buttons. */
@AndroidEntryPoint
class ActionReceiver : BroadcastReceiver() {
    @Inject lateinit var days: DaysRepository

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val date = intent.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val action = when (intent.action) {
            BEGIN, RESUME -> DayAction.Start(date)
            PAUSE -> DayAction.Pause(date)
            DONE -> DayAction.Finish(date)
            TOMORROW -> DayAction.Rollover(date)
            else -> return
        }
        if (intent.action == BEGIN || intent.action == TOMORROW) NotificationManagerCompat.from(context).cancel(SystemEffects.REMINDER)
        later(scope) {
            days.settle()
            // Nothing changed (the day moved on elsewhere): the notification is out of date.
            if (days.act(action).isEmpty()) NotificationManagerCompat.from(context).cancel(SystemEffects.SESSION)
        }
    }

    companion object {
        const val EXTRA_DATE = "date"
        const val BEGIN = "com.rudnam.thirty.BEGIN"
        const val PAUSE = "com.rudnam.thirty.PAUSE"
        const val RESUME = "com.rudnam.thirty.RESUME"
        const val DONE = "com.rudnam.thirty.DONE"
        const val TOMORROW = "com.rudnam.thirty.TOMORROW"
    }
}

/** Alarms don't survive a restart or an update of the app: set them again. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var days: DaysRepository

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESTARTS) return
        later(scope) { days.settle() }
    }

    private companion object {
        val RESTARTS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}
