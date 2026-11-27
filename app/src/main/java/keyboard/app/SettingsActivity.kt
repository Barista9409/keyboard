package keyboard.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import keyboard.core.InputMode

/** アプリの設定画面（ランチャーから開く）。 */
class SettingsActivity : Activity() {

    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "キーボードの設定"

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * dp).toInt()
            setPadding(p, p, p, p)
        }

        col.addView(heading("1. キーボードを使えるようにする"))
        col.addView(body("「キーボードを有効にする」で、このキーボードをオンにしてください。地球儀ボタン（入力方法の切り替え）が出ないよう、ほかのキーボードと Google 音声入力はオフにするのがおすすめです。"))
        col.addView(button("キーボードを有効にする") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        col.addView(button("使うキーボードを選ぶ") {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        })

        col.addView(heading("2. 入力方式"))
        col.addView(radioGroup(
            listOf(
                InputMode.FLICK to "フリック",
                InputMode.FLICK_TOGGLE to "フリック＋トグル",
                InputMode.TOGGLE to "トグルのみ",
            ),
            Prefs.inputMode(this),
        ) { Prefs.setInputMode(this, it) })

        col.addView(heading("3. 横向きの配置"))
        col.addView(radioGroup(
            listOf(
                LandscapeLayout.SPLIT_RIGHT to "分割・右手用",
                LandscapeLayout.SPLIT_LEFT to "分割・左手用",
                LandscapeLayout.CENTER to "まとめて中央",
            ),
            Prefs.landscapeLayout(this),
        ) { Prefs.setLandscapeLayout(this, it) })

        col.addView(heading("試し打ち"))
        col.addView(EditText(this).apply { hint = "ここをタップして入力" }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(col, MATCH_PARENT, WRAP_CONTENT)
        })
    }

    private fun heading(s: String) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setPadding(0, (20 * dp).toInt(), 0, (8 * dp).toInt())
    }

    private fun body(s: String) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s
        setOnClickListener { onClick() }
    }

    private fun <T> radioGroup(options: List<Pair<T, String>>, current: T, onChange: (T) -> Unit) =
        RadioGroup(this).apply {
            for ((value, label) in options) {
                val rb = RadioButton(this@SettingsActivity).apply {
                    text = label
                    id = View.generateViewId()
                    setOnCheckedChangeListener { _, checked -> if (checked) onChange(value) }
                }
                addView(rb)
                if (value == current) rb.isChecked = true
            }
        }
}
