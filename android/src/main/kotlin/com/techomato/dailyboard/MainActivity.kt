package com.techomato.dailyboard

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import java.lang.ref.WeakReference

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DailyBoardApp
        app.platform.activity = WeakReference(this)
        setContent {
            // status and navigation bar icons follow the app's theme, not the phone's
            val system = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            // the splash follows the phone, the app its own setting
            val dark = if (!app.ui.splashDone) system else when (app.store.state?.theme) { "light" -> false; "system" -> system; else -> true }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
            }
            BackHandler(app.ui.depth > 0) { app.ui.stepBack() }
            App(app.store, app.ui) // composed after the handler above, so anything inside that handles back wins
        }
    }

    override fun onStart() { super.onStart(); (application as DailyBoardApp).platform.onForeground(true) }
    override fun onStop() { (application as DailyBoardApp).platform.onForeground(false); super.onStop() }
}
