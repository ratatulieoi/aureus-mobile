package com.aureus.moneytracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.ThemeMode
import com.aureus.moneytracking.ui.AureusApp
import com.aureus.moneytracking.ui.AureusViewModel
import com.aureus.moneytracking.update.AndroidUpdater
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val model by viewModels<AureusViewModel>()
    private val clockChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.refresh()
    }

    override fun attachBaseContext(newBase: Context) {
        // Override only the activity locale. Keep the device's text scale and other configuration.
        val language = Configuration().apply {
            fontScale = 0f // Undefined in an override, so Android supplies the current system scale.
            setLocale(Locale.forLanguageTag("id-ID"))
        }
        super.attachBaseContext(newBase.createConfigurationContext(language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateSystemBarAppearance()
        splash.setOnExitAnimationListener { provider ->
            // Splash removal can restore theme flags after Compose has set the selected appearance.
            provider.remove()
            updateSystemBarAppearance()
        }
        val updater = AndroidUpdater.get(this)
        updater.bind(this)
        setContent { AureusApp(model, updater.state, window) }
    }

    private fun updateSystemBarAppearance() {
        val theme = (model.state.value.frame.ledger as? LedgerState.Ready)?.snapshot?.theme ?: ThemeMode.SYSTEM
        val dark = when (theme) {
            ThemeMode.SYSTEM -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        AndroidUpdater.get(this).onIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, clockChanges, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    override fun onStop() {
        unregisterReceiver(clockChanges)
        super.onStop()
    }
}
