package com.rudnam.thirty.system

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rudnam.thirty.MainActivity
import com.rudnam.thirty.R
import com.rudnam.thirty.core.data.DayEffects
import com.rudnam.thirty.core.datastore.UserPreferencesRepository
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Moments
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.model.current
import com.rudnam.thirty.widget.WidgetUpdater
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/**
 * Keeps the phone in line with the days, outside the app's screens: the alarm
 * at time up, the reminder at the chosen time, and one quiet notification
 * while a session runs or waits paused.
 */
@Singleton
class SystemEffects @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val clock: Clock,
    private val widgets: WidgetUpdater,
) : DayEffects {
    override suspend fun update(days: List<Day>, timedUp: List<Day>) {
        channels()
        widgets.updateAll(days)
        val now = clock.instant()
        val today = LocalDate.now(clock)
        val day = current(days.associateBy { it.date }, today)

        alarm(TIME_UP, Intent(context, AlarmReceiver::class.java), days.firstNotNullOfOrNull { it.timeUpAt })
        alarm(REMINDER, Intent(context, ReminderReceiver::class.java), reminderAt(day, today, now))

        val notifications = NotificationManagerCompat.from(context)
        if (day?.status != Status.Set) notifications.cancel(REMINDER)
        val up = timedUp.firstOrNull()
        when {
            up != null -> post(SESSION, timeUp(up))
            day?.status == Status.Running -> post(SESSION, running(day, now))
            day?.status == Status.Paused -> post(SESSION, paused(day, now))
            day?.status == Status.TimeUp -> Unit // the time-up alert stays until it's answered
            else -> notifications.cancel(SESSION)
        }
    }

    /** The reminder alarm went off: says so if the day is still waiting to begin. */
    suspend fun remind(days: List<Day>) {
        channels()
        val day = days.firstOrNull { it.date == LocalDate.now(clock) } ?: return
        if (day.status != Status.Set || day.at == When.AnyTime) return
        post(REMINDER, reminder(day, moments()))
    }

    private suspend fun moments(): Moments = preferences.preferences.first().moments

    /** When today's chosen day should remind; null if it's any time, begun, or the time has passed. */
    private suspend fun reminderAt(day: Day?, today: LocalDate, now: Instant): Instant? {
        if (day == null || day.date != today || day.status != Status.Set) return null
        val time = day.at.time(moments()) ?: return null
        return today.atTime(time).atZone(clock.zone).toInstant().takeIf { it > now }
    }

    // ---- alarms ----

    private fun alarm(code: Int, intent: Intent, at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) {
            alarms.cancel(pending)
            return
        }
        // On the minute where the phone allows it; otherwise Android may hold it back a little.
        if (exactAlarms(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), pending)
        }
    }

    // ---- notifications ----

    private fun channels() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_TIME_UP) != null) return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_SESSION, context.getString(R.string.channel_session), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_REMINDER, context.getString(R.string.channel_reminder), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_TIME_UP, context.getString(R.string.channel_time_up), NotificationManager.IMPORTANCE_HIGH).apply {
                    // Gentle: the phone's ordinary notification sound and two short buzzes.
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build(),
                    )
                    vibrationPattern = longArrayOf(0, 160, 140, 160)
                    enableVibration(true)
                },
            ),
        )
    }

    private fun post(id: Int, builder: NotificationCompat.Builder) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    private fun base(channel: String, day: Day) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_thirty)
        .setColor(ContextCompat.getColor(context, R.color.accent))
        .setContentTitle(day.target)
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .setOnlyAlertOnce(true)

    private fun clockTime(at: Instant): String = DateFormat.getTimeFormat(context).format(Date(at.toEpochMilli()))

    private fun running(day: Day, now: Instant): NotificationCompat.Builder {
        val end = day.timeUpAt
        val builder = base(CHANNEL_SESSION, day)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .addAction(0, context.getString(R.string.action_pause), action(ActionReceiver.PAUSE, day.date))
            .addAction(0, context.getString(R.string.action_done), action(ActionReceiver.DONE, day.date))
        return if (end != null) {
            builder.setWhen(end.toEpochMilli()).setChronometerCountDown(true)
                .setContentText(context.getString(R.string.until_time, clockTime(end)))
        } else {
            // Kept going past thirty: counts up from where the session began.
            builder.setWhen(now.toEpochMilli() - day.elapsed(now))
                .setContentText(context.getString(R.string.past_thirty))
        }
    }

    private fun paused(day: Day, now: Instant): NotificationCompat.Builder {
        val text = if (day.pastFloor) {
            context.getString(R.string.paused_past, minutes(day.elapsed(now)))
        } else {
            context.getString(R.string.paused_left, minutes(day.remaining(now)))
        }
        return base(CHANNEL_SESSION, day)
            .setContentText(text)
            .setShowWhen(false)
            .setSilent(true)
            .addAction(0, context.getString(R.string.action_resume), action(ActionReceiver.RESUME, day.date))
            .addAction(0, context.getString(R.string.action_done), action(ActionReceiver.DONE, day.date))
    }

    private fun timeUp(day: Day) = base(CHANNEL_TIME_UP, day)
        .setContentText(context.getString(R.string.time_up_body))
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setOnlyAlertOnce(false)
        .setAutoCancel(true)
        .addAction(0, context.getString(R.string.action_done), action(ActionReceiver.DONE, day.date))
        .addAction(0, context.getString(R.string.action_keep_going), action(ActionReceiver.RESUME, day.date))

    private fun reminder(day: Day, moments: Moments): NotificationCompat.Builder {
        val at = day.at
        val name = when (at) {
            is When.At -> context.getString(momentName(at.moment))
            else -> at.time(moments)?.let { clockTime(day.date.atTime(it).atZone(clock.zone).toInstant()) }.orEmpty()
        }
        return base(CHANNEL_REMINDER, day)
            .setContentText(context.getString(R.string.reminder_body, name))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.action_begin), action(ActionReceiver.BEGIN, day.date))
            .addAction(0, context.getString(R.string.action_tomorrow), action(ActionReceiver.TOMORROW, day.date))
    }

    private fun momentName(moment: Moment): Int = when (moment) {
        Moment.BeforeWork -> R.string.reminder_before_work
        Moment.Lunch -> R.string.reminder_lunch
        Moment.AfterWork -> R.string.reminder_after_work
        Moment.BeforeBed -> R.string.reminder_before_bed
    }

    private fun minutes(ms: Long): Int = ceil(ms / 60_000.0).toInt().coerceAtLeast(1)

    private fun action(name: String, date: LocalDate): PendingIntent = PendingIntent.getBroadcast(
        context,
        name.hashCode(),
        Intent(context, ActionReceiver::class.java).setAction(name).putExtra(ActionReceiver.EXTRA_DATE, date.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val CHANNEL_SESSION = "session"
        private const val CHANNEL_TIME_UP = "time_up"
        private const val CHANNEL_REMINDER = "reminder"

        /** Notification ids, and the alarms' request codes. */
        const val SESSION = 1
        const val TIME_UP = 1
        const val REMINDER = 2

        /** The phone lets the app set alarms on the minute (Android 12+ asks the user). */
        fun exactAlarms(context: Context): Boolean =
            Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }
}
