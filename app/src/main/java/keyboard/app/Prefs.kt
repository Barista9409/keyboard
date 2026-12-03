package keyboard.app

import android.content.Context
import keyboard.core.InputMode

object Prefs {
    const val FILE = "settings"
    const val KEY_INPUT_MODE = "input_mode"
    const val KEY_LANDSCAPE_LAYOUT = "landscape_layout"

    private fun sp(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** バックアップ用：設定を全部 JSON にする（型も一緒に）。 */
    fun exportAll(context: Context): org.json.JSONObject {
        val o = org.json.JSONObject()
        for ((k, v) in sp(context).all) {
            val t = when (v) {
                is Boolean -> "b"
                is Int -> "i"
                is Long -> "l"
                is Float -> "f"
                is String -> "s"
                else -> continue
            }
            o.put(k, org.json.JSONObject().put("t", t).put("v", v))
        }
        return o
    }

    /** バックアップから設定を戻す。 */
    fun importAll(context: Context, o: org.json.JSONObject) {
        val e = sp(context).edit()
        for (k in o.keys()) {
            val item = o.optJSONObject(k) ?: continue
            when (item.optString("t")) {
                "b" -> e.putBoolean(k, item.optBoolean("v"))
                "i" -> e.putInt(k, item.optInt("v"))
                "l" -> e.putLong(k, item.optLong("v"))
                "f" -> e.putFloat(k, item.optDouble("v").toFloat())
                "s" -> e.putString(k, item.optString("v"))
            }
        }
        e.apply()
    }

    /** 設定が変わったら知らせてもらう（listener は呼び出し側で持っておくこと。弱い参照で保持されるため）。 */
    fun listen(context: Context, listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp(context).registerOnSharedPreferenceChangeListener(listener)

    fun unlisten(context: Context, listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        sp(context).unregisterOnSharedPreferenceChangeListener(listener)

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

    /** 最近使った記号（新しい順）。 */
    fun recentSymbols(context: Context): List<String> =
        sp(context).getString("recent_symbols", null)?.split(SEP)?.filter { it.isNotEmpty() }.orEmpty()

    fun setRecentSymbols(context: Context, list: List<String>) {
        sp(context).edit().putString("recent_symbols", list.joinToString(SEP)).apply()
    }

    private const val SEP = "\u0001"

    // ---- フリックの詳細設定（たて・よこ共通） ----

    /** ポップアップ（押した文字を大きく表示）。 */
    fun showPopup(context: Context) = sp(context).getBoolean("show_popup", true)
    fun setShowPopup(context: Context, on: Boolean) = sp(context).edit().putBoolean("show_popup", on).apply()

    /** 長押ししたときだけポップアップを出す。 */
    fun longPressPopup(context: Context) = sp(context).getBoolean("long_press_popup", false)
    fun setLongPressPopup(context: Context, on: Boolean) = sp(context).edit().putBoolean("long_press_popup", on).apply()

    /** フリック中に上下左右の文字を十字に表示する。 */
    fun showFlick(context: Context) = sp(context).getBoolean("show_flick", true)
    fun setShowFlick(context: Context, on: Boolean) = sp(context).edit().putBoolean("show_flick", on).apply()

    /** フリック判定幅（dp）。これ以上動かしたらフリック。 */
    fun flickThresholdDp(context: Context) = sp(context).getInt("flick_threshold", 16)
    fun setFlickThresholdDp(context: Context, v: Int) = sp(context).edit().putInt("flick_threshold", v).apply()

    /** ケータイ入力で、この間隔（ミリ秒）をあけたら次の文字にする。 */
    fun toggleTimeoutMs(context: Context) = sp(context).getInt("toggle_timeout", 480)
    fun setToggleTimeoutMs(context: Context, v: Int) = sp(context).edit().putInt("toggle_timeout", v).apply()

    /** 変換学習（オフのときは覚えず、覚えた内容も使わない）。 */
    fun learning(context: Context) = sp(context).getBoolean("learning", true)
    fun setLearning(context: Context, on: Boolean) = sp(context).edit().putBoolean("learning", on).apply()

    // ---- パスワード入力 ----

    /** 変換に絵文字（🐱 や絵文字入りの顔文字）を出す。 */
    fun emojiInConversion(context: Context) = sp(context).getBoolean("emoji_in_conversion", false)
    fun setEmojiInConversion(context: Context, on: Boolean) = sp(context).edit().putBoolean("emoji_in_conversion", on).apply()

    /** タイプミスの許容（1文字だけ違う読みの語も候補に出す）。 */
    fun typo(context: Context) = sp(context).getBoolean("typo", true)
    fun setTypo(context: Context, on: Boolean) = sp(context).edit().putBoolean("typo", on).apply()

    /** 確定した直後の ⌫ で、確定前の読みに戻す（オフなら ⌫ はふつうに1文字消す）。 */
    fun undoCommit(context: Context) = sp(context).getBoolean("undo_commit", false)
    fun setUndoCommit(context: Context, on: Boolean) = sp(context).edit().putBoolean("undo_commit", on).apply()

    /** 変換ミスのメモ（1行に「読み<TAB>出てほしい表記」）。 */
    fun mistakes(context: Context) = sp(context).getString("mistakes", "") ?: ""
    fun setMistakes(context: Context, v: String) = sp(context).edit().putString("mistakes", v).apply()

    /** 設定画面の試し打ちを、閉じたら自動で消す。 */
    fun trialAutoClear(context: Context) = sp(context).getBoolean("trial_auto_clear", true)
    fun setTrialAutoClear(context: Context, on: Boolean) = sp(context).edit().putBoolean("trial_auto_clear", on).apply()

    /** コピーの履歴を覚える（記号パネルの「コピー」タブ）。 */
    fun clipHistory(context: Context) = sp(context).getBoolean("clip_history", true)
    fun setClipHistory(context: Context, on: Boolean) = sp(context).edit().putBoolean("clip_history", on).apply()

    /** 通知（SMS など）で届いた認証コードを候補バーに出す。 */
    fun otpFromNotifications(context: Context) = sp(context).getBoolean("otp_notifications", true)
    fun setOtpFromNotifications(context: Context, on: Boolean) = sp(context).edit().putBoolean("otp_notifications", on).apply()

    /** コピーした認証コードを候補バーに出す。 */
    fun otpFromClipboard(context: Context) = sp(context).getBoolean("otp_clipboard", true)
    fun setOtpFromClipboard(context: Context, on: Boolean) = sp(context).edit().putBoolean("otp_clipboard", on).apply()

    /** キーを押したときのバイブ（既定：オン）・タップ音（既定：オフ）。 */
    fun keyVibrate(context: Context) = sp(context).getBoolean("key_vibrate", true)
    fun setKeyVibrate(context: Context, on: Boolean) = sp(context).edit().putBoolean("key_vibrate", on).apply()
    fun keySound(context: Context) = sp(context).getBoolean("key_sound", false)
    fun setKeySound(context: Context, on: Boolean) = sp(context).edit().putBoolean("key_sound", on).apply()

    // ---- 見た目 ----

    fun theme(context: Context): ThemeChoice =
        runCatching { ThemeChoice.valueOf(sp(context).getString("theme", null)!!) }.getOrDefault(ThemeChoice.LIGHT)
    fun setTheme(context: Context, v: ThemeChoice) = sp(context).edit().putString("theme", v.name).apply()

    /** キーの文字の大きさ（％）。 */
    fun keyTextPercent(context: Context) = sp(context).getInt("key_text", 100)
    fun setKeyTextPercent(context: Context, v: Int) = sp(context).edit().putInt("key_text", v).apply()

    // ---- 言語設定 ----

    /** キーボードを開いたときの言語（true なら英語）。 */
    fun defaultEnglish(context: Context) = sp(context).getBoolean("default_english", false)
    fun setDefaultEnglish(context: Context, on: Boolean) = sp(context).edit().putBoolean("default_english", on).apply()

    /** 予測変換（日本語・英語）。 */
    fun prediction(context: Context) = sp(context).getBoolean("prediction", sp(context).getBoolean("english_prediction", true))
    fun setPrediction(context: Context, on: Boolean) = sp(context).edit().putBoolean("prediction", on).apply()

    // ---- たて・よこ別々 ----

    /** 高さ（％。100 が標準）。 */
    fun heightPercent(context: Context, landscape: Boolean) = sp(context).getInt(if (landscape) "height_land" else "height_port", 100)
    fun setHeightPercent(context: Context, landscape: Boolean, v: Int) =
        sp(context).edit().putInt(if (landscape) "height_land" else "height_port", v).apply()

    /** 縦向きの片手入力。 */
    fun oneHand(context: Context): OneHand =
        runCatching { OneHand.valueOf(sp(context).getString("one_hand", null)!!) }.getOrDefault(OneHand.FULL)
    fun setOneHand(context: Context, v: OneHand) = sp(context).edit().putString("one_hand", v.name).apply()

    fun landscapeLayout(context: Context): LandscapeLayout =
        runCatching { LandscapeLayout.valueOf(sp(context).getString(KEY_LANDSCAPE_LAYOUT, null)!!) }
            .getOrDefault(LandscapeLayout.SPLIT_RIGHT)

    fun setLandscapeLayout(context: Context, layout: LandscapeLayout) {
        sp(context).edit().putString(KEY_LANDSCAPE_LAYOUT, layout.name).apply()
    }
}
