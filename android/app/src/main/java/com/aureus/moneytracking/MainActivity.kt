package com.aureus.moneytracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.aureus.moneytracking.ui.AureusApp
import com.aureus.moneytracking.ui.AureusViewModel
import com.aureus.moneytracking.update.AndroidUpdater
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private val model by viewModels<AureusViewModel>()
    private var intro by mutableStateOf<CompletableDeferred<Unit>?>(null)
    private var lightBars = true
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
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (savedInstanceState == null &&
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        ) {
            intro = CompletableDeferred()
        }
        updateSystemBarAppearance()
        splash.setOnExitAnimationListener { provider ->
            provider.remove()
            // Splash removal can restore the theme's bar colors and icon flags.
            updateSystemBarAppearance()
            intro?.complete(Unit)
        }
        val updater = AndroidUpdater.get(this)
        updater.bind(this)
        setContent { AureusApp(model, updater.state, intro, ::showApp) }
    }

    private fun showApp(light: Boolean) {
        if (intro == null && lightBars == light) return
        intro?.cancel()
        intro = null
        lightBars = light
        updateSystemBarAppearance()
    }

    private fun updateSystemBarAppearance() {
        if (intro != null) {
            // Let the navy frame paint under both bars, without a light navigation scrim.
            val overNavy = SystemBarStyle.dark(Color.TRANSPARENT)
            enableEdgeToEdge(overNavy, overNavy)
            return
        }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (intro != null && (!event.isSystem || event.keyCode == KeyEvent.KEYCODE_BACK)) return true
        return super.dispatchKeyEvent(event)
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
        showApp(lightBars)
        unregisterReceiver(clockChanges)
        super.onStop()
    }
}
