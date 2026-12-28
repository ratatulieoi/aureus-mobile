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
import com.aureus.moneytracking.ui.AureusApp
import com.aureus.moneytracking.ui.AureusViewModel
import com.aureus.moneytracking.update.AndroidUpdater
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred

// Older task bundles may contain serialized destinations that no longer exist.
private const val UI_STATE = "aureus.ui.v2"

class MainActivity : ComponentActivity() {
    private val model by viewModels<AureusViewModel>()
    private var intro by mutableStateOf<CompletableDeferred<Unit>?>(null)
    private var lightStatus = true
    private var lightNavigation = true
    private val clockChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Minute ticks only update the display. Never reconcile payments or alarms for them.
            if (intent.action == Intent.ACTION_TIME_TICK) model.updateThemeClock() else model.refresh()
        }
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
        val compatible = savedInstanceState?.takeIf { it.getBoolean(UI_STATE) }
        super.onCreate(compatible)
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (compatible == null &&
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(UI_STATE, true)
    }

    private fun showApp(status: Boolean, navigation: Boolean) {
        if (intro == null && lightStatus == status && lightNavigation == navigation) return
        intro?.cancel()
        intro = null
        lightStatus = status
        lightNavigation = navigation
        updateSystemBarAppearance()
    }

    private fun updateSystemBarAppearance() {
        if (intro != null) {
            // Let the navy frame paint under both bars, without a light navigation scrim.
            val overNavy = SystemBarStyle.dark(Color.TRANSPARENT)
            enableEdgeToEdge(overNavy, overNavy)
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { !lightStatus },
            navigationBarStyle = SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x801B1B1B.toInt()) { !lightNavigation },
        )
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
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
        showApp(lightStatus, lightNavigation)
        unregisterReceiver(clockChanges)
        super.onStop()
    }
}
