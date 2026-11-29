package com.clementagil.somedayshelf

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.clementagil.somedayshelf.gamification.GamificationRepository
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class SomedayShelfApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var gamification: GamificationRepository

    // WorkManager's default initializer is removed in the manifest so Hilt workers can be injected.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Release builds log nothing.
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        // XP, levels and streaks follow the session history in every process (UI, player, workers).
        gamification.start()
    }
}
