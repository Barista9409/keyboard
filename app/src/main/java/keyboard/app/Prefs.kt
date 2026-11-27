package keyboard.app

import android.content.Context
import keyboard.core.InputMode

object Prefs {
    private const val FILE = "settings"
    const val KEY_INPUT_MODE = "input_mode"
    const val KEY_LANDSCAPE_LAYOUT = "landscape_layout"

    private fun sp(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun inputMode(context: Context): InputMode =
        runCatching { InputMode.valueOf(sp(context).getString(KEY_INPUT_MODE, null)!!) }
            .getOrDefault(InputMode.FLICK)

    fun setInputMode(context: Context, mode: InputMode) {
        sp(context).edit().putString(KEY_INPUT_MODE, mode.name).apply()
    }

    fun landscapeLayout(context: Context): LandscapeLayout =
        runCatching { LandscapeLayout.valueOf(sp(context).getString(KEY_LANDSCAPE_LAYOUT, null)!!) }
            .getOrDefault(LandscapeLayout.SPLIT_RIGHT)

    fun setLandscapeLayout(context: Context, layout: LandscapeLayout) {
        sp(context).edit().putString(KEY_LANDSCAPE_LAYOUT, layout.name).apply()
    }
}
