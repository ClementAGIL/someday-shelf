package com.clementagil.somedayshelf

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.clementagil.somedayshelf.data.LibraryRepository
import com.clementagil.somedayshelf.reader.readium.NavigatorRestorationFactory
import com.clementagil.somedayshelf.reader.readium.removeRestoredNavigator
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

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must be set before super.onCreate, which restores fragments.
        supportFragmentManager.fragmentFactory = NavigatorRestorationFactory()
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        removeRestoredNavigator(supportFragmentManager)
        if (savedInstanceState == null) {
            // Pick up files added or removed while the app was closed; keeps an already queued scan.
            libraryRepository.requestScan(replaceRunning = false)
        }
        setContent {
            SomedayShelfTheme {
                SomedayShelfRoot()
            }
        }
    }
}
