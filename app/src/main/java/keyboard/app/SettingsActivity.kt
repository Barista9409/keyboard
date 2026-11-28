package keyboard.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import android.widget.Switch
import android.widget.TextView
import keyboard.core.InputMode

/** アプリの設定画面（ランチャーから開く）。 */
class SettingsActivity : Activity() {

    private val dp get() = resources.displayMetrics.density
    private lateinit var updater: Updater
    private lateinit var updateStatus: TextView
    private lateinit var updateButton: Button
    private lateinit var installPermissionButton: Button
    private val onUpdateState: (Updater.State) -> Unit = { showUpdateState(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "キーボードの設定"
        updater = Updater.get(this)
        Updater.schedule(this)
        Engine.init(this)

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

        col.addView(heading("2. キーボードの設定"))
        addKeyboardSection(col)

        col.addView(heading("3. 言語設定"))
        addLanguageSection(col)

        col.addView(heading("試し打ち"))
        col.addView(EditText(this).apply { hint = "ここをタップして入力" }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        col.addView(heading("辞書と学習"))
        col.addView(body("単語と顔文字の一覧（通常／顔文字のグループ）。追加・編集・非表示・一括取り込みができます。"))
        col.addView(button("辞書を開く") { startActivity(Intent(this, DictionaryActivity::class.java)) })

        col.addView(heading("変換学習"))
        col.addView(body("確定した変換・英単語・顔文字を覚えて、次から前に出します。オフにすると覚えず、覚えた内容も使いません（オンに戻すとまた使います）。"))
        col.addView(switchRow("学習する", Prefs.learning(this)) { Prefs.setLearning(this, it) })
        col.addView(button("学習をリセット") {
            AlertDialog.Builder(this)
                .setTitle("学習をリセット")
                .setMessage("日本語の変換で覚えた内容（${Engine.history.size} 件）、英語の予測で覚えた単語、顔文字を使った回数を消します。お気に入りと、辞書に登録した単語は消えません。")
                .setNegativeButton("やめる", null)
                .setPositiveButton("リセット") { _, _ ->
                    Engine.resetHistory()
                    android.widget.Toast.makeText(this, "学習をリセットしました", android.widget.Toast.LENGTH_SHORT).show()
                }
                .show()
        })

        addUpdateSection(col)

        col.addView(heading("ライセンス"))
        col.addView(button("使っているデータのライセンス") { showLicenses() })

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(col, MATCH_PARENT, WRAP_CONTENT)
        })

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        showNotesOnceAfterUpdate()
        showCrashLog()
    }

    override fun onStart() {
        super.onStart()
        updater.addListener(onUpdateState)
        updater.check()
    }

    override fun onStop() {
        updater.removeListener(onUpdateState)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        installPermissionButton.visibility = if (updater.canInstall()) View.GONE else View.VISIBLE
    }

    // ---- キーボードの設定（Simeji と同じ並び） ----

    private var landscapeTab = false
    private lateinit var orientationArea: LinearLayout

    private fun addKeyboardSection(col: LinearLayout) {
        // たて／よこ の切り替え
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val port = Button(this)
        val land = Button(this)
        fun mark() {
            port.text = (if (!landscapeTab) "● " else "") + "たて"
            land.text = (if (landscapeTab) "● " else "") + "よこ"
        }
        port.setOnClickListener { landscapeTab = false; mark(); buildOrientationArea() }
        land.setOnClickListener { landscapeTab = true; mark(); buildOrientationArea() }
        mark()
        tabs.addView(port, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        tabs.addView(land, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        col.addView(tabs)

        // フリックの詳細設定（たてよこ共通。開閉できる）
        val detail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val toggleHeader = TextView(this).apply {
            text = "フリックの詳細設定　∨"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            val p = (12 * dp).toInt()
            setPadding(0, p, 0, p)
            setOnClickListener {
                val open = detail.visibility != View.VISIBLE
                detail.visibility = if (open) View.VISIBLE else View.GONE
                text = "フリックの詳細設定　" + if (open) "∧" else "∨"
            }
        }
        col.addView(toggleHeader)
        detail.addView(switchRow("ケータイ入力を併用", Prefs.inputMode(this) != InputMode.FLICK) {
            Prefs.setInputMode(this, if (it) InputMode.FLICK_TOGGLE else InputMode.FLICK)
        })
        detail.addView(switchRow("ポップアップを表示", Prefs.showPopup(this)) { Prefs.setShowPopup(this, it) })
        detail.addView(switchRow("長押しでポップアップ", Prefs.longPressPopup(this)) { Prefs.setLongPressPopup(this, it) })
        detail.addView(switchRow("フリックを表示", Prefs.showFlick(this)) { Prefs.setShowFlick(this, it) })
        detail.addView(sliderRow("フリック判定幅", 4, 60, Prefs.flickThresholdDp(this)) { Prefs.setFlickThresholdDp(this, it) })
        detail.addView(sliderRow("ケータイ確定する間隔（ミリ秒）", 100, 2000, Prefs.toggleTimeoutMs(this)) { Prefs.setToggleTimeoutMs(this, it) })
        col.addView(detail)

        // たて・よこ別々の設定
        orientationArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(orientationArea)
        buildOrientationArea()
    }

    private fun buildOrientationArea() {
        val area = orientationArea
        area.removeAllViews()
        val land = landscapeTab
        area.addView(sliderRow("高さ調整（${if (land) "よこ" else "たて"}）", 50, 150, Prefs.heightPercent(this, land)) {
            Prefs.setHeightPercent(this, land, it)
        })
        if (!land) {
            area.addView(body("片手入力"))
            area.addView(radioGroup(
                listOf(OneHand.FULL to "全幅", OneHand.LEFT to "左寄", OneHand.RIGHT to "右寄"),
                Prefs.oneHand(this), horizontal = true,
            ) { Prefs.setOneHand(this, it) })
        } else {
            area.addView(body("横向きの配置"))
            area.addView(radioGroup(
                listOf(
                    LandscapeLayout.SPLIT_RIGHT to "分割・右手用",
                    LandscapeLayout.SPLIT_LEFT to "分割・左手用",
                    LandscapeLayout.CENTER to "まとめて中央",
                ),
                Prefs.landscapeLayout(this),
            ) { Prefs.setLandscapeLayout(this, it) })
        }
    }

    private fun switchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        isChecked = checked
        val p = (10 * dp).toInt()
        setPadding(0, p, 0, p)
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }

    private fun sliderRow(label: String, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * dp).toInt(), 0, (4 * dp).toInt())
        }
        box.addView(body(label))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        val valueText = TextView(this).apply {
            text = value.toString()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            minWidth = (48 * dp).toInt()
            gravity = android.view.Gravity.END
        }
        val bar = android.widget.SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    valueText.text = (p + min).toString()
                    if (fromUser) onChange(p + min)
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) = Unit
            })
        }
        row.addView(bar, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(valueText)
        box.addView(row)
        return box
    }

    // ---- 言語設定（Simeji と同じ並び） ----

    private fun addLanguageSection(col: LinearLayout) {
        col.addView(body("追加済み"))
        col.addView(languageRow("日本語", "フリック"))
        col.addView(languageRow("英語", "QWERTYキーボード"))
        col.addView(switchRow("英語の予測変換", Prefs.englishPrediction(this)) { Prefs.setEnglishPrediction(this, it) })
        col.addView(body("キーボードのデフォルト言語"))
        col.addView(radioGroup(
            listOf(false to "日本語", true to "英語"),
            Prefs.defaultEnglish(this), horizontal = true,
        ) { Prefs.setDefaultEnglish(this, it) })
    }

    private fun languageRow(name: String, layout: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        val p = (10 * dp).toInt()
        setPadding(0, p, 0, p)
        addView(TextView(this@SettingsActivity).apply {
            text = name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(TextView(this@SettingsActivity).apply {
            text = layout
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        })
    }

    // ---- アプリの更新 ----

    private fun addUpdateSection(col: LinearLayout) {
        col.addView(heading("アプリの更新"))
        col.addView(body("今の版：${updater.currentVersionName}"))
        updateStatus = body("")
        col.addView(updateStatus)
        updateButton = button("更新を確認") { onUpdateButton() }
        col.addView(updateButton)
        installPermissionButton = button("このアプリからのインストールを許可する") {
            startActivity(updater.installPermissionIntent())
        }
        col.addView(installPermissionButton)
        col.addView(Switch(this).apply {
            text = "Wi-Fi のとき自動で更新する"
            isChecked = Prefs.autoUpdate(this@SettingsActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setAutoUpdate(this@SettingsActivity, on) }
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        })
        col.addView(button("変更履歴") { showHistory() })
        col.addView(body("更新の確認では GitHub にだけ接続します。キーボードで入力した内容は送信しません。"))
    }

    private fun onUpdateButton() {
        when (val s = updater.state) {
            is Updater.State.Available -> updater.download(s.release)
            is Updater.State.Ready -> {
                if (updater.canInstall()) updater.install(s.file) else startActivity(updater.installPermissionIntent())
            }
            is Updater.State.Checking, is Updater.State.Downloading, is Updater.State.Installing -> Unit
            else -> updater.check()
        }
    }

    private fun showUpdateState(s: Updater.State) {
        val (status, label) = when (s) {
            Updater.State.Idle -> "" to "更新を確認"
            Updater.State.Checking -> "確認しています…" to "更新を確認"
            Updater.State.UpToDate -> "最新の版です" to "更新を確認"
            is Updater.State.Available -> "新しい版 ${s.release.versionName} があります\n${s.release.notes}" to "ダウンロードして更新"
            is Updater.State.Downloading -> "ダウンロードしています… ${s.percent}%" to "ダウンロード中"
            is Updater.State.Ready -> "新しい版 ${s.release.versionName} の準備ができました\n${s.release.notes}" to "インストールする"
            Updater.State.Installing -> "インストールしています…" to "インストール中"
            is Updater.State.Failed -> s.message to "もう一度確認"
        }
        updateStatus.text = status
        updateButton.text = label
        updateButton.isEnabled = s !is Updater.State.Checking && s !is Updater.State.Downloading && s !is Updater.State.Installing
    }

    private fun showHistory() {
        updater.history { list ->
            if (isFinishing) return@history
            val text = list?.takeIf { it.isNotEmpty() }?.joinToString("\n\n") { c ->
                "${c.version}　${c.date}\n${c.notes.ifBlank { "（変更点の記載はありません）" }}"
            } ?: "${updater.currentVersionName}\n${BuildConfig.RELEASE_NOTES.ifBlank { "（変更点の記載はありません）" }}"
            AlertDialog.Builder(this)
                .setTitle("変更履歴")
                .setMessage(text)
                .setPositiveButton("閉じる", null)
                .show()
        }
    }

    private fun showLicenses() {
        val text = try {
            assets.open("licenses.txt").use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (_: Exception) {
            "（ライセンス文を読めません）"
        }
        val tv = TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val p = (16 * dp).toInt()
            setPadding(p, p, p, p)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this)
            .setTitle("ライセンス")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("閉じる", null)
            .show()
    }

    /** 前回落ちたときの記録があれば見せる（コピーして送れる）。 */
    private fun showCrashLog() {
        val log = CrashLog.read(this) ?: return
        val tv = TextView(this).apply {
            text = log
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            val p = (16 * dp).toInt()
            setPadding(p, p, p, p)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this)
            .setTitle("前回のエラーの記録")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("コピーして消す") { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("エラーの記録", log))
                CrashLog.clear(this)
                android.widget.Toast.makeText(this, "コピーしました。Claude に貼り付けて送ってください", android.widget.Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("消す") { _, _ -> CrashLog.clear(this) }
            .setNeutralButton("閉じる", null)
            .show()
    }

    /** 更新した後、最初に開いたときだけ この版の変更点を見せる。 */
    private fun showNotesOnceAfterUpdate() {
        val current = updater.currentVersionCode
        val seen = Prefs.lastSeenVersionCode(this)
        Prefs.setLastSeenVersionCode(this, current)
        if (seen == 0L || seen >= current || BuildConfig.RELEASE_NOTES.isBlank()) return
        AlertDialog.Builder(this)
            .setTitle("${updater.currentVersionName} に更新しました")
            .setMessage(BuildConfig.RELEASE_NOTES)
            .setPositiveButton("閉じる", null)
            .show()
    }

    // ---- 部品 ----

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

    private fun <T> radioGroup(options: List<Pair<T, String>>, current: T, horizontal: Boolean = false, onChange: (T) -> Unit) =
        RadioGroup(this).apply {
            orientation = if (horizontal) RadioGroup.HORIZONTAL else RadioGroup.VERTICAL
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
