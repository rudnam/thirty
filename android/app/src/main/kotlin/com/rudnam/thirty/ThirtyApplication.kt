package com.rudnam.thirty

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.rudnam.thirty.core.common.ApplicationScope
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.data.OutboxScheduler
import com.rudnam.thirty.core.datastore.UserPreferencesRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The app. WorkManager makes its workers through Hilt (the manifest turns its
 * own start-up off), and whatever the outbox still holds is sent once there's
 * a connection. The alarms are set again whenever the day's moments change
 * (a reminder "after work" follows what after work means), and once at start.
 */
@HiltAndroidApp
class ThirtyApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var outbox: OutboxScheduler

    @Inject lateinit var days: DaysRepository

    @Inject lateinit var preferences: UserPreferencesRepository

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        outbox.schedule()
        scope.launch {
            preferences.preferences.map { it.moments }.distinctUntilChanged().collect { days.settle() }
        }
    }
}
