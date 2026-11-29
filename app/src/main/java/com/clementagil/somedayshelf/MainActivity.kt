package com.clementagil.somedayshelf

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.clementagil.somedayshelf.ui.navigation.SomedayShelfRoot
import com.clementagil.somedayshelf.ui.theme.SomedayShelfTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single activity. It extends [AppCompatActivity] rather than ComponentActivity because
 * AppCompat's per-app locale API needs it to apply the in-app language, and Readium
 * navigators are Fragments that need a FragmentActivity host.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SomedayShelfTheme {
                SomedayShelfRoot()
            }
        }
    }
}
