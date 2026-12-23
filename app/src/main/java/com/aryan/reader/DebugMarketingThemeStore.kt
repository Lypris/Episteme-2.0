package com.aryan.reader

import android.content.Context
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.aryan.reader.shared.ui.DebugMarketingThemeState

/**
 * Debug-build persistence for the marketing screenshot theme.
 *
 * The shared switch decides what every surface renders; this host store only
 * restores it before first composition and refuses to enable it in release
 * builds, matching [DebugFpsStore]. It shares the FPS meter's debug-only
 * preferences file, so clearing that file resets both debug aids.
 */
object DebugMarketingThemePrefs {
    const val PREFS_NAME = "reader_debug_prefs"
    const val KEY_MARKETING_THEME = "marketing_theme_enabled"

    fun isEnabled(context: Context): Boolean {
        if (!BuildConfig.DEBUG) return false
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MARKETING_THEME, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MARKETING_THEME, enabled)
            .apply()
    }
}

/**
 * Draws the status/navigation bar icons for the theme shown by the app ([dark] or light).
 *
 * `enableEdgeToEdge()` otherwise resolves the icon style from the *system* dark setting, so a
 * light-mode device would draw dark icons over a dark theme's page background, and the reverse.
 * The scrims are androidx's own defaults, seen only behind three-button navigation.
 */
fun ComponentActivity.applyThemeSystemBars(dark: Boolean) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        navigationBarStyle = SystemBarStyle.auto(
            Color.argb(0xe6, 0xFF, 0xFF, 0xFF),
            Color.argb(0x80, 0x1b, 0x1b, 0x1b),
        ) { dark },
    )
}

object DebugMarketingThemeStore {
    @Volatile private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        DebugMarketingThemeState.setEnabled(DebugMarketingThemePrefs.isEnabled(context.applicationContext))
        initialized = true
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val next = BuildConfig.DEBUG && enabled
        DebugMarketingThemeState.setEnabled(next)
        if (BuildConfig.DEBUG) {
            DebugMarketingThemePrefs.setEnabled(context.applicationContext, next)
        }
    }
}
