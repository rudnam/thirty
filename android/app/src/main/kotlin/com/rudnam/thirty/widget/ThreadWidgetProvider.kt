package com.rudnam.thirty.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import com.rudnam.thirty.core.common.ApplicationScope
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.datastore.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Home screen widget showing the current month's thin day bars. */
@AndroidEntryPoint
class ThreadWidgetProvider : AppWidgetProvider() {
    @Inject lateinit var days: DaysRepository

    @Inject lateinit var preferences: UserPreferencesRepository

    @Inject lateinit var updater: WidgetUpdater

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                days.settle()
                val list = days.days.first()
                val moments = preferences.preferences.first().moments
                updater.updateThread(appWidgetManager, appWidgetIds, list, moments)
            } finally {
                pending.finish()
            }
        }
    }
}
