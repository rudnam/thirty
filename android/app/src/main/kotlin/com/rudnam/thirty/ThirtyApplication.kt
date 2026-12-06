package com.rudnam.thirty

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.rudnam.thirty.core.data.OutboxScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * The app. WorkManager makes its workers through Hilt (the manifest turns its
 * own start-up off), and whatever the outbox still holds is sent once there's
 * a connection.
 */
@HiltAndroidApp
class ThirtyApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var outbox: OutboxScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        outbox.schedule()
    }
}
