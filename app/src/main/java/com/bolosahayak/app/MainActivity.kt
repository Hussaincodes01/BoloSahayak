package com.bolosahayak.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.bolosahayak.app.core.designsystem.theme.BoloSahayakTheme
import com.bolosahayak.app.navigation.AppNavHost
import com.bolosahayak.app.navigation.LaunchRequests

/** Single activity. Everything else is a Compose destination in [AppNavHost]. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && !com.bolosahayak.app.core.ServerConfig.handle(this, intent)) LaunchRequests.handle(intent)
        addOnNewIntentListener { if (!com.bolosahayak.app.core.ServerConfig.handle(this, it)) LaunchRequests.handle(it) }
        setContent {
            BoloSahayakTheme {
                AppNavHost()
            }
        }
    }

    companion object {
        /** Notification → case deep link. */
        const val EXTRA_CASE_ID = "bs.case"

        /** Static shortcut payload: "listen", or a Topic name. */
        const val EXTRA_SHORTCUT = "bs.shortcut"
        const val ACTION_SHORTCUT = "com.bolosahayak.app.ACTION_SHORTCUT"
    }
}
