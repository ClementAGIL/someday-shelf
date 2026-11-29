package com.clementagil.somedayshelf

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import com.clementagil.somedayshelf.data.LibraryRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.reader.readium.NavigatorRestorationFactory
import com.clementagil.somedayshelf.reader.readium.removeRestoredNavigator
import com.clementagil.somedayshelf.reminder.ReminderScheduler
import com.clementagil.somedayshelf.ui.navigation.DeepLinks
import com.clementagil.somedayshelf.ui.navigation.SomedayShelfRoot
import com.clementagil.somedayshelf.ui.theme.SomedayShelfTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single activity. It extends [AppCompatActivity] rather than ComponentActivity because
 * AppCompat's per-app locale API needs it to apply the in-app language, and Readium
 * navigators are Fragments that need a FragmentActivity host.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var libraryRepository: LibraryRepository

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var reminderScheduler: ReminderScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be set before super.onCreate, which restores fragments.
        supportFragmentManager.fragmentFactory = NavigatorRestorationFactory()
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        removeRestoredNavigator(supportFragmentManager)
        if (savedInstanceState == null) {
            // Pick up files added or removed while the app was closed; keeps an already queued scan.
            libraryRepository.requestScan(replaceRunning = false)
            DeepLinks.handle(intent)
            // Re-aim the reminder (time zone or clock may have changed since it was scheduled).
            lifecycleScope.launch { reminderScheduler.reschedule(settingsRepository.settings.first()) }
        }
        // Keep the splash until the theme is known, so a forced dark theme never flashes light.
        val settings = settingsRepository.settings.stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        splash.setKeepOnScreenCondition { settings.value == null }
        setContent {
            val themeMode = settings.collectAsStateWithLifecycle().value?.themeMode ?: return@setContent
            SomedayShelfTheme(themeMode) {
                SomedayShelfRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DeepLinks.handle(intent)
    }
}
