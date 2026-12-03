package keyboard.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import keyboard.core.InputMode

/**
 * アプリの設定画面（ランチャーから開く）。
 * 内容ごとにカードにまとめる：キーボードの準備／入力と変換／キーの操作／大きさ・配置／辞書／アプリ
 */
class SettingsActivity : Activity() {

    private val dp get() = resources.displayMetrics.density
    private lateinit var updater: Updater
    private lateinit var updateStatus: TextView
    private lateinit var updateButton: Button
    private lateinit var installPermissionRow: View
    private val onUpdateState: (Updater.State) -> Unit = { showUpdateState(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "もじもじの設定"
        updater = Updater.get(this)
        Updater.schedule(this)
        Engine.init(this)

        section = intent.getStringExtra(EXTRA_SECTION)?.let { id -> Section.entries.firstOrNull { it.name == id } }
        section?.let { title = it.label }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (12 * dp).toInt()
            setPadding(p, p, p, (32 * dp).toInt())
        }
        // メニューから開いた画面：いちばん上に「〈 項目名」。タップでメニューに戻る
        section?.let {
            actionBar?.hide()
            root.addView(backHeader(this, it.label))
        }
        when (section) {
            null -> Unit // メニューは onResume で作る（戻ってきたとき、今の設定の説明を新しくするため）
            Section.INPUT -> buildInput(root)
            Section.LOOK -> buildLook(root)
            Section.KEYS -> buildKeys(root)
            Section.SIZE -> buildSize(root)
            Section.AUTOFILL -> buildAutofill(root)
            Section.DICT -> buildDict(root)
            Section.APP -> buildApp(root)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(root, MATCH_PARENT, WRAP_CONTENT)
        }
        setContentView(android.widget.FrameLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(BG)
            addView(scroll, MATCH_PARENT, MATCH_PARENT)
            if (section == Section.SIZE) {
                // 大きさ・配置：画面の下に見本のキーボードを出し、操作するとすぐ変わる
                addView(previewHolder, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
                previewHolder.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    if (scroll.paddingBottom != v.height) scroll.setPadding(0, 0, 0, v.height)
                }
                updatePreview()
            }
        })

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        if (section == null) {
            showNotesOnceAfterUpdate()
            // エラーの記録は自動では出さない（設定 → アプリ →「エラーの記録」で見る）
        }
    }

    @Deprecated("Activity の古い API だが、追加のライブラリなしで使えるのでこれを使う")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQUEST_EXPORT -> runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(Engine.exportBackup(this).toByteArray()) }
            }.onSuccess { Toast.makeText(this, "バックアップを書き出しました", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this, "書き出せません: ${it.message}", Toast.LENGTH_LONG).show() }
            REQUEST_IMPORT -> {
                val text = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                if (text == null) {
                    Toast.makeText(this, "ファイルを読めません", Toast.LENGTH_LONG).show()
                    return
                }
                AlertDialog.Builder(this)
                    .setTitle("バックアップから戻す")
                    .setMessage("今の設定・辞書・学習が、バックアップの内容に入れ替わります。よろしいですか？")
                    .setNegativeButton("やめる", null)
                    .setPositiveButton("戻す") { _, _ ->
                        runCatching { Engine.importBackup(this, text) }
                            .onSuccess { Toast.makeText(this, "戻しました（$it）", Toast.LENGTH_LONG).show(); recreate() }
                            .onFailure { Toast.makeText(this, "戻せません: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                    .show()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        updater.addListener(onUpdateState)
        updater.check()
    }

    override fun onStop() {
        updater.removeListener(onUpdateState)
        // 試し打ち：アプリを閉じたら消す（設定の別の画面を開いただけなら残す）
        if (section == null && !openingOwnScreen && !isChangingConfigurations && Prefs.trialAutoClear(this)) {
            trialInput.setText("")
        }
        openingOwnScreen = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (section == null) buildMenu()
        if (section == Section.AUTOFILL && autofillBuilt) { root.removeAllViews(); root.addView(backHeader(this, Section.AUTOFILL.label)); buildAutofill(root) }
        if (section == Section.AUTOFILL) autofillBuilt = true
        if (::installPermissionRow.isInitialized) findSubText(installPermissionRow)?.text = installPermissionText()
        // インストールの許可から戻ってきたら、続きを進める
        if (autoProceed && updater.canInstall()) proceed(updater.state)
    }

    /** 変換ミスのメモ：一覧・追加・コピー・全部消す。 */
    private fun mistakesDialog() {
        val lines = Prefs.mistakes(this).lines().filter { it.isNotBlank() }
        val text = if (lines.isEmpty()) "まだありません" else lines.joinToString("\n") { l ->
            "・" + l.substringBefore('\t') + " → " + l.substringAfter('\t')
        }
        AlertDialog.Builder(this)
            .setTitle("変換ミスのメモ（${lines.size} 件）")
            .setMessage(text)
            .setPositiveButton("＋ 追加") { _, _ -> addMistakeDialog() }
            .setNeutralButton("コピー") { _, _ ->
                val all = "もじもじの変換ミス（読み → 出てほしい表記）\n" + lines.joinToString("\n") { it.replace("\t", " → ") }
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("変換ミス", all))
                Toast.makeText(this, "コピーしました。Claude に貼り付けて送ってください", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("全部消す") { _, _ ->
                if (lines.isNotEmpty()) {
                    AlertDialog.Builder(this)
                        .setMessage("メモを全部消しますか？")
                        .setPositiveButton("消す") { _, _ -> Prefs.setMistakes(this, "") }
                        .setNegativeButton("キャンセル", null)
                        .show()
                }
            }
            .show()
    }

    private fun addMistakeDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val reading = EditText(this).apply { hint = "読み（例：きのうともだちと）"; setSingleLine() }
        val want = EditText(this).apply { hint = "出てほしい表記（例：昨日友達と）"; setSingleLine() }
        box.addView(reading)
        box.addView(want)
        AlertDialog.Builder(this)
            .setTitle("変換ミスをメモ")
            .setView(box)
            .setPositiveButton("メモする") { _, _ ->
                val r = reading.text.toString().trim()
                val w = want.text.toString().trim()
                if (r.isNotEmpty() && w.isNotEmpty()) {
                    val old = Prefs.mistakes(this).trimEnd('\n')
                    Prefs.setMistakes(this, (if (old.isEmpty()) "" else "$old\n") + "$r\t$w")
                    Toast.makeText(this, "メモしました", Toast.LENGTH_SHORT).show()
                }
                mistakesDialog()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun confirmResetLearning() {
        AlertDialog.Builder(this)
            .setTitle("学習をリセット")
            .setMessage("日本語の変換で覚えた内容（${Engine.history.size} 件）、英語で覚えた単語、顔文字を使った回数を消します。お気に入りと、辞書に登録した単語は消えません。")
            .setNegativeButton("やめる", null)
            .setPositiveButton("リセット") { _, _ ->
                Engine.resetHistory()
                Toast.makeText(this, "学習をリセットしました", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun buildInput(col: LinearLayout) {
        col.addView(card {
            addView(choiceRow(
                "日本語の入力方法",
                listOf(InputMode.FLICK to "フリック", InputMode.TOGGLE to "ケータイ入力", InputMode.FLICK_TOGGLE to "フリック＋ケータイ"),
                { Prefs.inputMode(this@SettingsActivity) },
                "ケータイ入力：同じキーを続けて押して文字を選ぶ（あ→い→う）",
            ) { Prefs.setInputMode(this@SettingsActivity, it) })
            addView(divider())
            addView(valueRow("英語の入力方法", "QWERTY"))
            addView(divider())
            addView(choiceRow(
                "キーボードのデフォルト言語",
                listOf(false to "日本語", true to "英語"),
                { Prefs.defaultEnglish(this@SettingsActivity) },
            ) { Prefs.setDefaultEnglish(this@SettingsActivity, it) })
            addView(divider())
            addView(switchRow("予測変換", "打った読みの続きを予測した候補を出す（日本語・英語）", Prefs.prediction(this@SettingsActivity)) {
                Prefs.setPrediction(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("変換学習", "確定した変換・英単語・顔文字を覚えて前に出す", Prefs.learning(this@SettingsActivity)) {
                Prefs.setLearning(this@SettingsActivity, it)
            })
            addView(divider())
            addView(linkRow("学習をリセット", "覚えた変換・英単語と顔文字を使った回数を消す") { confirmResetLearning() })
            addView(divider())
            addView(switchRow("変換に絵文字を出す", "オフ：🐱 や、絵文字の入った顔文字を変換の候補に出さない（記号の絵文字パネルは使える）", Prefs.emojiInConversion(this@SettingsActivity)) {
                Prefs.setEmojiInConversion(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("タイプミスを直す", "濁点・小さい字の付け忘れや、フリックの向きの間違いを1文字まで直した候補も出す", Prefs.typo(this@SettingsActivity)) {
                Prefs.setTypo(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("確定の取り消し", "確定した直後の ⌫ で、確定前の読みに戻す（オフ：⌫ は1文字消す）", Prefs.undoCommit(this@SettingsActivity)) {
                Prefs.setUndoCommit(this@SettingsActivity, it)
            })
        })
        col.addView(sectionTitle("変換ミスのメモ"))
        col.addView(card {
            addView(linkRow("変換ミスをメモする", "読みと出てほしい漢字を書きためて、まとめてコピーして送れる") { mistakesDialog() })
        })
        col.addView(sectionTitle("コピーの履歴"))
        col.addView(card {
            addView(switchRow("コピーの履歴", "記号 →「コピー」タブに出す（パスワードは覚えない）", Prefs.clipHistory(this@SettingsActivity)) {
                Prefs.setClipHistory(this@SettingsActivity, it)
                if (!it) ClipHistory.clear(this@SettingsActivity)
            })
            addView(divider())
            addView(linkRow("履歴を消す") {
                ClipHistory.clear(this@SettingsActivity)
                Toast.makeText(this@SettingsActivity, "コピーの履歴を消しました", Toast.LENGTH_SHORT).show()
            })
        })
        col.addView(sectionTitle("使い方"))
        col.addView(card {
            addView(rowText(
                "・「確定の取り消し」がオンなら、確定した直後の ⌫ で確定前の読みに戻す\n" +
                    "・変換中の ← で前の文節だけに。← → で区切りを1文字ずつ変える\n" +
                    "・確定したあと、続きそうな言葉を候補に出す（ありがとう → ございます）\n" +
                    "・空白キーを長押しして左右になぞると、カーソルが動く\n" +
                    "・「あA」の長押しで配置（全幅・右手用・左手用）を切り替え\n" +
                    "・入力欄で文字を選んで「記号」を長押しすると、辞書に登録\n" +
                    "・「きょう」「いま」「ことし」で日付・時刻に変換",
                14f,
            ).apply { setPadding(pad, pad, pad, pad); setLineSpacing(0f, 1.3f) })
        })
    }

    private fun buildLook(col: LinearLayout) {
        col.addView(sectionTitle("テーマ"))
        col.addView(card { addView(themeGrid()) })
        col.addView(sectionTitle("文字"))
        col.addView(card {
            addView(choiceRow(
                "キーの文字の大きさ",
                listOf(85 to "小さめ", 100 to "標準", 115 to "大きめ"),
                { Prefs.keyTextPercent(this@SettingsActivity) },
            ) { Prefs.setKeyTextPercent(this@SettingsActivity, it) })
        })
    }

    /** テーマの見本を2列で並べる。押すと選ぶ。選んでいるものは枠で囲む。 */
    private fun themeGrid(): View {
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad / 2, pad / 2, pad / 2, pad / 2)
        }
        val cells = mutableListOf<Pair<ThemeChoice, LinearLayout>>()
        fun mark() {
            val cur = Prefs.theme(this)
            cells.forEach { (t, v) ->
                v.background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setStroke((if (t == cur) 3 else 1) * dp.toInt().coerceAtLeast(1), if (t == cur) ACCENT else Color.rgb(0xE2, 0xE0, 0xEA))
                    setColor(Color.WHITE)
                }
            }
        }
        ThemeChoice.entries.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { t ->
                val preview = when (t) {
                    ThemeChoice.SYSTEM -> ThemePreviewView(this, Theme.LIGHT, Theme.DARK)
                    else -> ThemePreviewView(this, Theme.resolve(this, t))
                }
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    val p = (6 * dp).toInt()
                    setPadding(p, p, p, p)
                    addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                    addView(rowText(t.label, 14f).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, (6 * dp).toInt(), 0, 0)
                    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                    setOnClickListener {
                        Prefs.setTheme(this@SettingsActivity, t)
                        mark()
                    }
                }
                cells += t to cell
                row.addView(cell, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    val m = (4 * dp).toInt()
                    setMargins(m, m, m, m)
                })
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            grid.addView(row)
        }
        mark()
        return grid
    }

    private fun buildKeys(col: LinearLayout) {
        col.addView(card {
            addView(switchRow("バイブ", "キーを押したときに短く振動する", Prefs.keyVibrate(this@SettingsActivity)) {
                Prefs.setKeyVibrate(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("タップ音", "キーを押したときに音を鳴らす（端末の音量に合わせる）", Prefs.keySound(this@SettingsActivity)) {
                Prefs.setKeySound(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("ポップアップを表示", "いま入力される文字を色付きで強調（フリック表示がオフならキーの上に大きく）", Prefs.showPopup(this@SettingsActivity)) {
                Prefs.setShowPopup(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("長押しでポップアップ", "十字やポップアップを、少し押し続けたときだけ出す", Prefs.longPressPopup(this@SettingsActivity)) {
                Prefs.setLongPressPopup(this@SettingsActivity, it)
            })
            addView(divider())
            addView(switchRow("フリックを表示", "押したとき、上下左右に入る文字を十字に出す", Prefs.showFlick(this@SettingsActivity)) {
                Prefs.setShowFlick(this@SettingsActivity, it)
            })
            addView(divider())
            addView(sliderRow("フリック判定幅", "これ以上指を動かしたらフリック", 4, 60, Prefs.flickThresholdDp(this@SettingsActivity)) {
                Prefs.setFlickThresholdDp(this@SettingsActivity, it)
            })
            addView(divider())
            addView(sliderRow("ケータイ確定する間隔（ミリ秒）", "同じキーをこれ以上あけて押すと次の文字", 100, 2000, Prefs.toggleTimeoutMs(this@SettingsActivity)) {
                Prefs.setToggleTimeoutMs(this@SettingsActivity, it)
            })
        })
    }

    private fun buildSize(col: LinearLayout) {
        col.addView(card {
            addView(orientationTabs())
            orientationArea = LinearLayout(this@SettingsActivity).apply { orientation = LinearLayout.VERTICAL }
            addView(orientationArea)
            buildOrientationArea()
        })
    }

    private fun buildAutofill(col: LinearLayout) {
        val allowed = OtpStore.listenerAllowed(this)
        col.addView(card {
            addView(switchRow(
                "通知のコードを出す",
                null,
                Prefs.otpFromNotifications(this@SettingsActivity),
            ) { on ->
                Prefs.setOtpFromNotifications(this@SettingsActivity, on)
                // オンにしたとき、まだ許可していなければ Android の許可の画面を開く
                if (on && !OtpStore.listenerAllowed(this@SettingsActivity)) showNotificationAccessHelp()
            })
            // 許可したあとも消さない（取り消したいときに Android の設定を開けるように）
            addView(divider())
            addView(linkRow("通知へのアクセス", if (allowed) "許可済み" else "未許可（タップして許可）") {
                if (allowed) {
                    runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                } else {
                    showNotificationAccessHelp()
                }
            })
            addView(divider())
            addView(switchRow(
                "コピーしたコードを出す",
                null,
                Prefs.otpFromClipboard(this@SettingsActivity),
            ) { Prefs.setOtpFromClipboard(this@SettingsActivity, it) })
        })
    }

    /**
     * 通知へのアクセスの許可の案内。Play ストア以外から入れたアプリは、Android 13 以降
     * 「制限付き設定」でブロックされるので、先にアプリ情報で解除してもらう。
     */
    private fun showNotificationAccessHelp() {
        AlertDialog.Builder(this)
            .setTitle("通知へのアクセス")
            .setMessage(
                "「アクセスを拒否されました」と出るときは：\n\n" +
                    "1. 「アプリ情報」を開く\n" +
                    "2. 右上の「︙」→「制限付き設定を許可」\n" +
                    "3. 戻って「通知へのアクセス」で「もじもじの認証コード入力」をオン",
            )
            .setPositiveButton("通知へのアクセス") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
            .setNeutralButton("アプリ情報") { _, _ ->
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
                }
            }
            .setNegativeButton("閉じる", null)
            .show()
    }

    private fun buildDict(col: LinearLayout) {
        col.addView(card {
            addView(linkRow("辞書を開く", "単語と顔文字の一覧。追加・編集・非表示・取り込み") {
                startActivity(Intent(this@SettingsActivity, DictionaryActivity::class.java))
            })
        })
    }

    private fun buildApp(col: LinearLayout) {
        col.addView(card { addUpdateRows(this) })
    }

    // ---- メニュー（グループの一覧） ----

    /** 設定のグループ。メニューから開く。 */
    private enum class Section(val label: String) {
        INPUT("入力と変換"),
        LOOK("見た目"),
        KEYS("キーの操作"),
        SIZE("大きさ・配置"),
        AUTOFILL("認証コード"),
        DICT("辞書"),
        APP("アプリ"),
    }

    private var section: Section? = null
    private var autofillBuilt = false
    private lateinit var root: LinearLayout
    private var menuAppSub: TextView? = null

    private fun open(s: Section) {
        openingOwnScreen = true
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(EXTRA_SECTION, s.name))
    }

    /** メニュー：グループごとの行に、今の設定を小さく出す。 */
    private fun buildMenu() {
        root.removeAllViews()
        val c = this
        val modeLabel = when (Prefs.inputMode(c)) {
            InputMode.FLICK -> "フリック"
            InputMode.TOGGLE -> "ケータイ入力"
            InputMode.FLICK_TOGGLE -> "フリック＋ケータイ"
        }
        fun onOff(b: Boolean) = if (b) "オン" else "オフ"
        root.addView(card { addView(readyRow()) })
        root.addView(sectionTitle("設定"))
        root.addView(card {
            addView(linkRow(Section.INPUT.label, "$modeLabel・予測変換${onOff(Prefs.prediction(c))}・学習${onOff(Prefs.learning(c))}") { open(Section.INPUT) })
            addView(divider())
            addView(linkRow(Section.LOOK.label, "${Prefs.theme(c).label}・文字の大きさ ${Prefs.keyTextPercent(c)}%") { open(Section.LOOK) })
            addView(divider())
            addView(linkRow(Section.KEYS.label, "バイブ${onOff(Prefs.keyVibrate(c))}・タップ音${onOff(Prefs.keySound(c))}・ポップアップ${onOff(Prefs.showPopup(c))}") { open(Section.KEYS) })
            addView(divider())
            addView(linkRow(Section.SIZE.label, "高さ たて${Prefs.heightPercent(c, false)}%・よこ${Prefs.heightPercent(c, true)}%") { open(Section.SIZE) })
            addView(divider())
            addView(linkRow(Section.AUTOFILL.label, "通知${onOff(Prefs.otpFromNotifications(c))}・コピー${onOff(Prefs.otpFromClipboard(c))}") { open(Section.AUTOFILL) })
        })
        root.addView(sectionTitle("辞書とアプリ"))
        root.addView(card {
            addView(linkRow(Section.DICT.label, "単語と顔文字の一覧・追加・取り込み") {
                openingOwnScreen = true
                startActivity(Intent(this@SettingsActivity, DictionaryActivity::class.java))
            })
            addView(divider())
            val appRow = linkRow(Section.APP.label, "今の版 ${updater.currentVersionName}") { open(Section.APP) }
            addView(appRow)
            menuAppSub = findSubText(appRow)
        })
        root.addView(sectionTitle("試し打ち"))
        root.addView(trialCard())
        showMenuUpdate(updater.state)
    }

    // ---- 試し打ち ----

    /** 試し打ちの欄。メニューを作り直しても書いた文字が残るよう、1つだけ作って使い回す。 */
    private val trialInput by lazy {
        EditText(this).apply {
            hint = "ここをタップして入力"
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
    }

    private val trialBox by lazy {
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(trialInput, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, pad / 2, pad, 0) })
            val bar = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            bar.addView(Switch(this@SettingsActivity).apply {
                text = "閉じたら自動で消す"
                isChecked = Prefs.trialAutoClear(this@SettingsActivity)
                setOnCheckedChangeListener { _, on -> Prefs.setTrialAutoClear(this@SettingsActivity, on) }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            bar.addView(Button(this@SettingsActivity).apply {
                text = "クリア"
                setOnClickListener { trialInput.setText("") }
            })
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, pad / 2) })
        }
    }

    private fun trialCard(): View {
        (trialBox.parent as? android.view.ViewGroup)?.removeView(trialBox)
        return card { addView(trialBox) }
    }

    /** 設定の別の画面や辞書を開くとき（アプリを閉じたのではない）。 */
    private var openingOwnScreen = false

    /** 行のタイトルの文字。 */
    private fun findTitleText(row: View): TextView? =
        ((row as? LinearLayout)?.getChildAt(0) as? LinearLayout)?.getChildAt(0) as? TextView

    /** メニューのいちばん上：使える状態なら ✓ だけ、まだなら次にすることを1行で。 */
    private fun readyRow(): View {
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm?.enabledInputMethodList?.any { it.packageName == packageName } == true
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        return when {
            enabled && current.startsWith("$packageName/") ->
                row("✓ もじもじを使っています", "タップで画面キーボードの設定（ほかのキーボードのオン・オフ）", chevron()) {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                }.also { findTitleText(it)?.setTextColor(ACCENT) }
            enabled -> linkRow("もじもじに切り替える", "使うキーボードに選んでください") {
                imm?.showInputMethodPicker()
            }
            else -> linkRow("もじもじを有効にする", "オンにしたら、ほかのキーボードはオフに（地球儀ボタンが出なくなります）") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        }
    }

    /** 行の説明文（2つめの文字）を探す。 */
    private fun findSubText(row: View): TextView? =
        ((row as? LinearLayout)?.getChildAt(0) as? LinearLayout)?.getChildAt(1) as? TextView

    /** メニューの「アプリ」の行に、新しい版があることを出す。 */
    private fun showMenuUpdate(s: Updater.State) {
        val sub = menuAppSub ?: return
        sub.text = when (s) {
            is Updater.State.Available, is Updater.State.Ready -> "新しい版があります（今の版 ${updater.currentVersionName}）"
            else -> "今の版 ${updater.currentVersionName}"
        }
        sub.setTextColor(if (s is Updater.State.Available || s is Updater.State.Ready) ACCENT else UiColors.subText)
    }

    // ---- 大きさ・配置 ----

    private var landscapeTab = false
    private lateinit var orientationArea: LinearLayout

    private fun orientationTabs(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad / 2)
        }
        val port = segment("たて")
        val land = segment("よこ")
        fun mark() {
            listOf(port to !landscapeTab, land to landscapeTab).forEach { (v, on) ->
                v.background = rounded(if (on) ACCENT else Color.rgb(0xEE, 0xEC, 0xF5), 18 * dp)
                v.setTextColor(if (on) Color.WHITE else UiColors.text)
            }
        }
        port.setOnClickListener { landscapeTab = false; mark(); buildOrientationArea() }
        land.setOnClickListener { landscapeTab = true; mark(); buildOrientationArea() }
        mark()
        box.addView(port, LinearLayout.LayoutParams(0, (36 * dp).toInt(), 1f).apply { marginEnd = (4 * dp).toInt() })
        box.addView(land, LinearLayout.LayoutParams(0, (36 * dp).toInt(), 1f).apply { marginStart = (4 * dp).toInt() })
        return box
    }

    private fun segment(label: String) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    }

    // ---- 大きさの見本 ----

    private val previewHolder by lazy {
        android.widget.FrameLayout(this).apply { setBackgroundColor(BG) }
    }
    private var realPreview: KeyboardView? = null
    private var screenPreview: ScreenPreviewView? = null

    /**
     * 見本を今の設定にする。選んだ向き（たて／よこ）が今の画面の向きと同じなら本物のキーボード、
     * 違えば縮めた画面の図。
     */
    private fun updatePreview() {
        if (section != Section.SIZE) return
        Theme.use(Theme.resolve(this, Prefs.theme(this)))
        val land = landscapeTab
        val deviceLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val view: View = if (land == deviceLand) {
            (realPreview ?: KeyboardView(this, object : KeyboardView.Listener {
                override fun onKana(spec: KeySpec.Kana, direction: keyboard.core.Flick) = Unit
                override fun onText(spec: KeySpec.Text, direction: keyboard.core.Flick) = Unit
                override fun onAction(action: Action) = Unit
                override fun onLongPress(action: Action) = false
            }).also { realPreview = it }).apply {
                heightScale = Prefs.heightPercent(this@SettingsActivity, land) / 100f
                oneHand = Prefs.oneHand(this@SettingsActivity)
                landscapeLayout = Prefs.landscapeLayout(this@SettingsActivity)
                textScale = Prefs.keyTextPercent(this@SettingsActivity) / 100f
            }
        } else {
            (screenPreview?.takeIf { (it.tag as? Boolean) == land } ?: ScreenPreviewView(this, land).also {
                it.tag = land
                screenPreview = it
            }).apply {
                heightScale = Prefs.heightPercent(this@SettingsActivity, land) / 100f
                oneHand = Prefs.oneHand(this@SettingsActivity)
                layout = Prefs.landscapeLayout(this@SettingsActivity)
            }
        }
        if (view.parent !== previewHolder) {
            previewHolder.removeAllViews()
            previewHolder.addView(view, MATCH_PARENT, WRAP_CONTENT)
        }
        view.requestLayout()
        view.invalidate()
    }

    private fun buildOrientationArea() {
        updatePreview()
        val area = orientationArea
        area.removeAllViews()
        val land = landscapeTab
        area.addView(sliderRow("高さ調整", "100 が標準", 50, 150, Prefs.heightPercent(this, land)) {
            Prefs.setHeightPercent(this, land, it)
            updatePreview()
        })
        area.addView(divider())
        if (!land) {
            area.addView(choiceRow(
                "配置",
                listOf(OneHand.FULL to "全幅", OneHand.LEFT to "左手用（左に寄せる）", OneHand.RIGHT to "右手用（右に寄せる）"),
                { Prefs.oneHand(this) },
            ) { Prefs.setOneHand(this, it); updatePreview() })
        } else {
            area.addView(choiceRow(
                "配置",
                listOf(
                    LandscapeLayout.SPLIT_RIGHT to "分割・右手用",
                    LandscapeLayout.SPLIT_LEFT to "分割・左手用",
                    LandscapeLayout.CENTER to "まとめて中央",
                ),
                { Prefs.landscapeLayout(this) },
            ) { Prefs.setLandscapeLayout(this, it); updatePreview() })
        }
    }

    // ---- アプリの更新 ----

    private fun addUpdateRows(box: LinearLayout) {
        box.addView(valueRow("今の版", updater.currentVersionName))
        box.addView(divider())
        updateStatus = rowText("", 14f).apply { setPadding(pad, pad / 2, pad, 0) }
        box.addView(updateStatus)
        updateButton = Button(this).apply {
            text = "更新を確認"
            setOnClickListener { onUpdateButton() }
        }
        box.addView(updateButton, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, pad / 2) })
        installPermissionRow = linkRow("アプリのインストールの許可", installPermissionText()) {
            startActivity(updater.installPermissionIntent())
        }
        box.addView(installPermissionRow)
        box.addView(divider())
        box.addView(switchRow("Wi-Fi のとき自動で更新", "GitHub にだけ接続します。入力した内容は送りません", Prefs.autoUpdate(this)) {
            Prefs.setAutoUpdate(this, it)
        })
        box.addView(divider())
        box.addView(row("Android のバックアップ", "設定・辞書・学習は、Android のバックアップ（Google）にも自動で入ります。機種変更のときは、データの移行で戻ります", null))
        box.addView(divider())
        box.addView(linkRow("バックアップを書き出す", "設定・辞書・学習を1つのファイルに保存（機種変更や入れ直しのときに）") {
            val name = "mojimoji-backup-" + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.JAPAN).format(java.util.Date()) + ".json"
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, name)
            }, REQUEST_EXPORT)
        })
        box.addView(divider())
        box.addView(linkRow("バックアップから戻す", "書き出したファイルを選ぶと、今の設定・辞書・学習と入れ替わる") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }, REQUEST_IMPORT)
        })
        box.addView(divider())
        box.addView(linkRow("変更履歴") { showHistory() })
        box.addView(divider())
        box.addView(linkRow("使っているデータのライセンス") { showLicenses() })
        box.addView(divider())
        box.addView(linkRow("エラーの記録", CrashLog.summary(this) ?: "なし") {
            if (CrashLog.read(this) == null) {
                android.widget.Toast.makeText(this, "エラーの記録はありません", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                showCrashLog()
            }
        })
    }

    private fun installPermissionText() = if (updater.canInstall()) "許可済み" else "未許可（更新に必要。タップして許可）"

    /** 更新ボタンを押したら、確認 → ダウンロード → インストールまで続けて進める。 */
    private var autoProceed = false

    private fun onUpdateButton() {
        autoProceed = true
        when (updater.state) {
            // まだ確認していない・最新・失敗 → もう一度確認し、新しい版があればそのまま続ける
            Updater.State.Idle, Updater.State.UpToDate, is Updater.State.Failed -> updater.check()
            else -> proceed(updater.state)
        }
    }

    private fun proceed(s: Updater.State) {
        if (!autoProceed) return
        when (s) {
            is Updater.State.Available -> updater.download(s.release)
            is Updater.State.Ready -> if (updater.canInstall()) {
                autoProceed = false
                updater.install(s.file)
            } else {
                // 許可して戻ってきたら onResume で続きを進める
                startActivity(updater.installPermissionIntent())
            }
            is Updater.State.Checking, is Updater.State.Downloading, is Updater.State.Installing -> Unit
            // 最新だった・失敗した → ここで止める（次に押すまで勝手に進めない）
            is Updater.State.UpToDate, is Updater.State.Failed -> autoProceed = false
            Updater.State.Idle -> Unit
        }
    }

    private fun showUpdateState(s: Updater.State) {
        showMenuUpdate(s)
        if (!::updateStatus.isInitialized) return
        val (status, label) = when (s) {
            Updater.State.Idle -> "" to "更新を確認"
            Updater.State.Checking -> "確認しています…" to "更新を確認"
            Updater.State.UpToDate -> "最新の版です" to "更新を確認"
            is Updater.State.Available -> "新しい版 ${s.release.versionName} があります\n${s.release.notes}" to "更新する"
            is Updater.State.Downloading -> "ダウンロードしています… ${s.percent}%" to "ダウンロード中"
            is Updater.State.Ready -> "新しい版 ${s.release.versionName} の準備ができました\n${s.release.notes}" to "更新する"
            Updater.State.Installing -> "インストールしています…" to "インストール中"
            is Updater.State.Failed -> s.message to "もう一度確認"
        }
        updateStatus.text = status
        updateButton.text = label
        updateButton.isEnabled = s !is Updater.State.Checking && s !is Updater.State.Downloading && s !is Updater.State.Installing
        proceed(s)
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
            .setTitle("エラーの記録")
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

    private val pad get() = (16 * dp).toInt()

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun sectionTitle(s: String) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(ACCENT)
        setPadding((8 * dp).toInt(), (20 * dp).toInt(), 0, (6 * dp).toInt())
    }

    /** 白い角丸のカード。 */
    private fun card(build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 14 * dp)
        build()
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(Color.rgb(0xEC, 0xEA, 0xF0))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { marginStart = pad }
    }

    private fun rowText(s: String, sp: Float, color: Int = UiColors.text) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
    }

    /** 項目名（＋説明）を左、部品を右に置いた1行。 */
    private fun row(title: String, sub: String?, right: View?, onClick: (() -> Unit)? = null) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(pad, (12 * dp).toInt(), pad, (12 * dp).toInt())
        minimumHeight = (52 * dp).toInt()
        val texts = LinearLayout(this@SettingsActivity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(rowText(title, 16f))
        if (!sub.isNullOrBlank()) texts.addView(rowText(sub, 12f, UiColors.subText))
        addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        right?.let { addView(it) }
        if (onClick != null) {
            isClickable = true
            val tv = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            setOnClickListener { onClick() }
        }
    }

    private fun chevron() = rowText("›", 22f, UiColors.subText).apply { setPadding((8 * dp).toInt(), 0, 0, 0) }

    private fun linkRow(title: String, sub: String? = null, onClick: () -> Unit) = row(title, sub, chevron(), onClick)

    private fun valueRow(title: String, value: String) = row(title, null, rowText(value, 15f, UiColors.subText))

    /** 今の値を右に出し、タップで選ぶ1行。 */
    private fun <T> choiceRow(title: String, options: List<Pair<T, String>>, current: () -> T, sub: String? = null, onChange: (T) -> Unit): View {
        val value = rowText("", 15f, UiColors.subText)
        fun show() {
            value.text = options.firstOrNull { it.first == current() }?.second.orEmpty()
        }
        show()
        val right = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(value)
            addView(chevron())
        }
        return row(title, sub, right) {
            val idx = options.indexOfFirst { it.first == current() }
            AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(options.map { it.second }.toTypedArray(), idx) { d, which ->
                    onChange(options[which].first)
                    show()
                    d.dismiss()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
    }

    private fun switchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        return row(title, sub, sw) { sw.toggle() }
    }

    private fun sliderRow(title: String, sub: String?, min: Int, max: Int, value: Int, onChange: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, (8 * dp).toInt())
        }
        val valueText = rowText(value.toString(), 15f, UiColors.subText)
        box.addView(row(title, sub, valueText))
        box.addView(SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    valueText.text = (p + min).toString()
                    if (fromUser) onChange(p + min)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad / 2, 0, pad / 2, 0) })
        return box
    }

    companion object {
        /** 「〈 項目名」の見出し。タップで画面を閉じて前（メニュー）に戻る。 */
        fun backHeader(activity: Activity, label: String): TextView = TextView(activity).apply {
            val dp = activity.resources.displayMetrics.density
            text = "〈  $label"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(UiColors.text)
            setPadding((8 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            isClickable = true
            val tv = TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            contentDescription = "戻る"
            setOnClickListener { activity.finish() }
        }

        private const val EXTRA_SECTION = "section"
        private const val REQUEST_EXPORT = 11
        private const val REQUEST_IMPORT = 12
        private val BG = Color.rgb(0xF4, 0xF3, 0xF8)
        private val ACCENT = Color.rgb(0x6A, 0x5C, 0xFF)
    }
}
