package com.aureus.moneytracking

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import com.aureus.moneytracking.ui.AureusApp
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(Configuration().apply {
            fontScale = 0f
            setLocale(Locale.forLanguageTag("id-ID"))
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = LedgerRepositoryFactory.create(applicationContext)
        setContent { AureusApp(repository) }
    }
}
