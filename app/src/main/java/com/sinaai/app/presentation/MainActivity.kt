package com.sinaai.app.presentation

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale(base.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("language", "ar") ?: "ar"))
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF22D3EE), onPrimary = Color(0xFF04111F),
                secondary = Color(0xFF3B82F6), background = Color(0xFF050A17),
                surface = Color(0xFF0A1226), surfaceVariant = Color(0xFF14213D)
            )) {
                ChatScreen(onToggleLanguage = {
                    applyLanguage(if (resources.configuration.locales[0].language == "ar") "en" else "ar")
                })
            }
        }
    }

    /** The "ui" preference is the only source of the app language, read before the activity is created. */
    private fun applyLanguage(language: String) {
        getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("language", language).apply()
        recreate()
    }
}
