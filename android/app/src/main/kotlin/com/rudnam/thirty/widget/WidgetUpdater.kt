package com.rudnam.thirty.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.rudnam.thirty.MainActivity
import com.rudnam.thirty.R
import com.rudnam.thirty.core.datastore.UserPreferencesRepository
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Mark
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Moments
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.ui.DayText
import com.rudnam.thirty.system.ActionReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Renders and pushes updates to all active Thirty home screen widgets. */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val clock: Clock,
) {
    suspend fun updateAll(days: List<Day>) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val todayIds = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
        val threadIds = manager.getAppWidgetIds(ComponentName(context, ThreadWidgetProvider::class.java))
        if (todayIds.isEmpty() && threadIds.isEmpty()) return

        val moments = preferences.preferences.first().moments
        if (todayIds.isNotEmpty()) updateToday(manager, todayIds, days, moments)
        if (threadIds.isNotEmpty()) updateThread(manager, threadIds, days, moments)
    }

    fun updateToday(manager: AppWidgetManager, ids: IntArray, days: List<Day>, moments: Moments) {
        val now = clock.instant()
        val today = LocalDate.now(clock)
        val model = buildTodayWidgetModel(days, today, now)
        val views = renderToday(model, moments)
        for (id in ids) manager.updateAppWidget(id, views)
    }

    fun updateThread(manager: AppWidgetManager, ids: IntArray, days: List<Day>, moments: Moments) {
        val now = clock.instant()
        val today = LocalDate.now(clock)
        val model = buildThreadWidgetModel(days, today, now, moments)
        val views = renderThread(model, today.year)
        for (id in ids) manager.updateAppWidget(id, views)
    }

    private fun renderToday(model: TodayWidgetModel, moments: Moments): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        val locale = Locale.getDefault()
        val is24h = DateFormat.is24HourFormat(context)
        val launch = launchIntent()
        views.setOnClickPendingIntent(R.id.widget_root, launch)

        val isSession = model is TodayWidgetModel.Running || model is TodayWidgetModel.Paused || model is TodayWidgetModel.TimeUp
        views.setInt(R.id.widget_root, "setBackgroundResource", if (isSession) R.drawable.widget_bg_session else R.drawable.widget_bg_paper)
        views.setViewVisibility(R.id.widget_paper, if (isSession) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_session, if (isSession) View.VISIBLE else View.GONE)

        when (model) {
            is TodayWidgetModel.Unchosen -> {
                views.setViewVisibility(R.id.widget_ember_dot, View.GONE)
                views.setTextViewText(R.id.widget_eyebrow, DayText.longDate(model.date, locale))
                views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_unchosen_title))
                views.setTextColor(R.id.widget_title, ContextCompat.getColor(context, R.color.widget_text))
                views.setViewVisibility(R.id.widget_subtitle, View.GONE)
                views.setViewVisibility(R.id.widget_line, View.GONE)
                views.setViewVisibility(R.id.widget_paper_actions, View.VISIBLE)
                views.setTextViewText(R.id.widget_paper_action, context.getString(R.string.widget_choose))
                views.setOnClickPendingIntent(R.id.widget_paper_action, launch)
            }
            is TodayWidgetModel.Chosen -> {
                views.setViewVisibility(R.id.widget_ember_dot, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_eyebrow,
                    context.getString(if (model.rolledFrom != null) R.string.widget_carried_eyebrow else R.string.widget_today_eyebrow),
                )
                views.setTextViewText(R.id.widget_title, model.target)
                views.setTextColor(R.id.widget_title, ContextCompat.getColor(context, R.color.widget_text))
                val whenLabel = whenText(model.at, moments, locale, is24h)
                if (whenLabel != null) {
                    views.setViewVisibility(R.id.widget_subtitle, View.VISIBLE)
                    views.setTextViewText(R.id.widget_subtitle, whenLabel)
                } else {
                    views.setViewVisibility(R.id.widget_subtitle, View.GONE)
                }
                views.setViewVisibility(R.id.widget_line, View.GONE)
                views.setViewVisibility(R.id.widget_paper_actions, View.VISIBLE)
                views.setTextViewText(R.id.widget_paper_action, context.getString(R.string.action_begin))
                views.setOnClickPendingIntent(R.id.widget_paper_action, actionIntent(ActionReceiver.BEGIN, model.date))
            }
            is TodayWidgetModel.Running -> {
                views.setTextViewText(R.id.widget_session_target, model.target)
                views.setViewVisibility(R.id.widget_chronometer, View.VISIBLE)
                views.setViewVisibility(R.id.widget_static_timer, View.GONE)
                val base = if (model.pastFloor) {
                    SystemClock.elapsedRealtime() - model.elapsedMs
                } else {
                    SystemClock.elapsedRealtime() + model.remainingMs
                }
                views.setChronometerCountDown(R.id.widget_chronometer, !model.pastFloor)
                views.setChronometer(R.id.widget_chronometer, base, null, true)
                views.setTextColor(R.id.widget_session_status, ContextCompat.getColor(context, R.color.widget_session_muted))
                views.setTextViewText(
                    R.id.widget_session_status,
                    context.getString(if (model.pastFloor) R.string.widget_session_past else R.string.widget_session_left),
                )
                views.setViewVisibility(R.id.widget_session_secondary, View.VISIBLE)
                views.setTextViewText(R.id.widget_session_secondary, context.getString(R.string.action_done))
                views.setOnClickPendingIntent(R.id.widget_session_secondary, actionIntent(ActionReceiver.DONE, model.date))
                views.setTextViewText(R.id.widget_session_primary, context.getString(if (model.pastFloor) R.string.action_done else R.string.action_pause))
                views.setOnClickPendingIntent(
                    R.id.widget_session_primary,
                    actionIntent(if (model.pastFloor) ActionReceiver.DONE else ActionReceiver.PAUSE, model.date),
                )
                if (model.pastFloor) {
                    views.setTextViewText(R.id.widget_session_secondary, context.getString(R.string.action_pause))
                    views.setOnClickPendingIntent(R.id.widget_session_secondary, actionIntent(ActionReceiver.PAUSE, model.date))
                }
            }
            is TodayWidgetModel.Paused -> {
                views.setTextViewText(R.id.widget_session_target, model.target)
                views.setViewVisibility(R.id.widget_chronometer, View.GONE)
                views.setViewVisibility(R.id.widget_static_timer, View.VISIBLE)
                views.setChronometer(R.id.widget_chronometer, SystemClock.elapsedRealtime(), null, false)
                views.setTextViewText(
                    R.id.widget_static_timer,
                    if (model.pastFloor) DayText.clockUp(model.elapsedMs) else DayText.clock(model.remainingMs),
                )
                views.setTextColor(R.id.widget_session_status, ContextCompat.getColor(context, R.color.widget_session_muted))
                views.setTextViewText(R.id.widget_session_status, context.getString(R.string.widget_session_paused))
                views.setViewVisibility(R.id.widget_session_secondary, View.VISIBLE)
                views.setTextViewText(R.id.widget_session_secondary, context.getString(R.string.action_done))
                views.setOnClickPendingIntent(R.id.widget_session_secondary, actionIntent(ActionReceiver.DONE, model.date))
                views.setTextViewText(R.id.widget_session_primary, context.getString(R.string.action_resume))
                views.setOnClickPendingIntent(R.id.widget_session_primary, actionIntent(ActionReceiver.RESUME, model.date))
            }
            is TodayWidgetModel.TimeUp -> {
                views.setTextViewText(R.id.widget_session_target, model.target)
                views.setViewVisibility(R.id.widget_chronometer, View.GONE)
                views.setViewVisibility(R.id.widget_static_timer, View.VISIBLE)
                views.setChronometer(R.id.widget_chronometer, SystemClock.elapsedRealtime(), null, false)
                views.setTextViewText(R.id.widget_static_timer, DayText.clock(com.rudnam.thirty.core.model.SESSION_MS))
                views.setTextColor(R.id.widget_session_status, ContextCompat.getColor(context, R.color.widget_session_ember))
                views.setTextViewText(R.id.widget_session_status, context.getString(R.string.widget_session_time_up))
                views.setViewVisibility(R.id.widget_session_secondary, View.VISIBLE)
                views.setTextViewText(R.id.widget_session_secondary, context.getString(R.string.action_keep_going))
                views.setOnClickPendingIntent(R.id.widget_session_secondary, actionIntent(ActionReceiver.RESUME, model.date))
                views.setTextViewText(R.id.widget_session_primary, context.getString(R.string.action_done))
                views.setOnClickPendingIntent(R.id.widget_session_primary, actionIntent(ActionReceiver.DONE, model.date))
            }
            is TodayWidgetModel.Done -> {
                views.setViewVisibility(R.id.widget_ember_dot, View.VISIBLE)
                views.setTextViewText(R.id.widget_eyebrow, context.getString(R.string.widget_done_minutes, model.minutes))
                views.setTextViewText(R.id.widget_title, model.target)
                views.setTextColor(R.id.widget_title, ContextCompat.getColor(context, R.color.widget_text))
                views.setViewVisibility(R.id.widget_subtitle, View.GONE)
                if (model.line.isNotEmpty()) {
                    views.setViewVisibility(R.id.widget_line, View.VISIBLE)
                    views.setTextViewText(R.id.widget_line, model.line)
                } else {
                    views.setViewVisibility(R.id.widget_line, View.GONE)
                }
                views.setViewVisibility(R.id.widget_paper_actions, View.GONE)
            }
            is TodayWidgetModel.Moved -> {
                views.setViewVisibility(R.id.widget_ember_dot, View.GONE)
                views.setTextViewText(R.id.widget_eyebrow, DayText.longDate(model.date, locale))
                views.setTextViewText(R.id.widget_title, model.target)
                views.setTextColor(R.id.widget_title, ContextCompat.getColor(context, R.color.widget_faint))
                views.setViewVisibility(R.id.widget_subtitle, View.VISIBLE)
                views.setTextViewText(R.id.widget_subtitle, context.getString(R.string.widget_moved))
                views.setViewVisibility(R.id.widget_line, View.GONE)
                views.setViewVisibility(R.id.widget_paper_actions, View.GONE)
            }
        }
        return views
    }

    private fun renderThread(model: ThreadWidgetModel, thisYear: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_thread)
        val locale = Locale.getDefault()
        views.setOnClickPendingIntent(R.id.widget_thread_root, launchIntent())
        views.setTextViewText(R.id.widget_thread_month, DayText.month(model.month, thisYear, locale))
        views.setTextViewText(
            R.id.widget_thread_count,
            if (model.counted > 0) context.getString(R.string.widget_thread_count, model.onPurpose, model.counted) else "",
        )
        views.setImageViewBitmap(R.id.widget_thread_bars, drawBarsBitmap(model.marks))
        val footer = when {
            model.todayTarget != null -> model.todayTarget
            model.marks.isEmpty() -> context.getString(R.string.widget_thread_empty)
            else -> context.getString(R.string.widget_unchosen_title)
        }
        views.setTextViewText(R.id.widget_thread_footer, footer)
        return views
    }

    private fun drawBarsBitmap(marks: List<Mark>): Bitmap {
        val width = 720
        val height = 120
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (marks.isEmpty()) return bitmap
        val canvas = Canvas(bitmap)
        val density = context.resources.displayMetrics.density
        val stroke = (2f * density).coerceAtLeast(3f)
        val dotRadius = (1.8f * density).coerceAtLeast(2.5f)
        val base = height - dotRadius - 2f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.widget_text)
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.widget_faint)
        }
        val todayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.widget_ember)
        }

        val slot = width.toFloat() / marks.size
        marks.forEachIndexed { i, mark ->
            val x = slot * i + slot / 2f
            when (mark) {
                is Mark.Done -> {
                    val f = (0.5f * (mark.minutes.coerceIn(5, 60) / 30f)).coerceAtMost(1f)
                    val h = (height - stroke * 2) * f
                    canvas.drawLine(x, base, x, base - h, barPaint)
                }
                is Mark.Gap -> canvas.drawCircle(x, base, dotRadius, if (mark.isToday) todayPaint else gapPaint)
                is Mark.Blank -> {}
            }
        }
        return bitmap
    }

    private fun whenText(at: When, moments: Moments, locale: Locale, is24h: Boolean): String? = when (at) {
        When.AnyTime -> null
        is When.At -> {
            val name = context.getString(
                when (at.moment) {
                    Moment.BeforeWork -> R.string.reminder_before_work
                    Moment.Lunch -> R.string.reminder_lunch
                    Moment.AfterWork -> R.string.reminder_after_work
                    Moment.BeforeBed -> R.string.reminder_before_bed
                },
            ).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
            "$name · ${DayText.time(moments.of(at.moment), locale, is24h)}"
        }
        is When.Clock -> DayText.time(at.time, locale, is24h)
    }

    private fun launchIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun actionIntent(action: String, date: LocalDate): PendingIntent = PendingIntent.getBroadcast(
        context,
        action.hashCode(),
        Intent(context, ActionReceiver::class.java).setAction(action).putExtra(ActionReceiver.EXTRA_DATE, date.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
