package com.aryan.reader.comics.panels

import android.content.Context
import androidx.core.content.edit
import com.aryan.reader.pdf.SETTINGS_PREFS_NAME

internal enum class PanelDim(val alpha: Float) { OFF(0f), MEDIUM(0.6f), STRONG(0.86f) }

internal enum class PanelSpeed(val travelMillis: Int) { SLOW(600), NORMAL(350), FAST(200), INSTANT(0) }

internal data class PanelReaderSettings(
    val wholePageFirst: Boolean = true,
    val rightToLeft: Boolean = false,
    val dim: PanelDim = PanelDim.STRONG,
    val speed: PanelSpeed = PanelSpeed.NORMAL,
)

/** The options of the guided reading; the reading direction belongs to each album. */
internal class PanelReaderPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

    fun load(bookId: String): PanelReaderSettings {
        val defaults = PanelReaderSettings()
        return PanelReaderSettings(
            wholePageFirst = prefs.getBoolean(WHOLE_PAGE, defaults.wholePageFirst),
            rightToLeft = prefs.getBoolean(RTL + bookId, defaults.rightToLeft),
            dim = prefs.getString(DIM, null).toEnum(defaults.dim),
            speed = prefs.getString(SPEED, null).toEnum(defaults.speed),
        )
    }

    fun save(bookId: String, settings: PanelReaderSettings) = prefs.edit {
        putBoolean(WHOLE_PAGE, settings.wholePageFirst)
        if (settings.rightToLeft) putBoolean(RTL + bookId, true) else remove(RTL + bookId)
        putString(DIM, settings.dim.name)
        putString(SPEED, settings.speed.name)
    }

    var hintShown: Boolean
        get() = prefs.getBoolean(HINT, false)
        set(value) = prefs.edit { putBoolean(HINT, value) }

    private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
        enumValues<T>().firstOrNull { it.name == this } ?: default

    private companion object {
        const val WHOLE_PAGE = "comics_panel_whole_page_first"
        const val RTL = "comics_panel_rtl_"
        const val DIM = "comics_panel_dim"
        const val SPEED = "comics_panel_speed"
        const val HINT = "comics_panel_hint_shown"
    }
}
