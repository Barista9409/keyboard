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

    /** Wi-Fi のとき自動で更新するか（既定：する）。 */
    fun autoUpdate(context: Context): Boolean = sp(context).getBoolean("auto_update", true)

    fun setAutoUpdate(context: Context, on: Boolean) {
        sp(context).edit().putBoolean("auto_update", on).apply()
    }

    /** 変更点を最後に見せた版（更新後に一度だけ変更点を出すため）。 */
    fun lastSeenVersionCode(context: Context): Long = sp(context).getLong("last_seen_version", 0)

    fun setLastSeenVersionCode(context: Context, code: Long) {
        sp(context).edit().putLong("last_seen_version", code).apply()
    }

    fun landscapeLayout(context: Context): LandscapeLayout =
        runCatching { LandscapeLayout.valueOf(sp(context).getString(KEY_LANDSCAPE_LAYOUT, null)!!) }
            .getOrDefault(LandscapeLayout.SPLIT_RIGHT)

    fun setLandscapeLayout(context: Context, layout: LandscapeLayout) {
        sp(context).edit().putString(KEY_LANDSCAPE_LAYOUT, layout.name).apply()
    }
}
