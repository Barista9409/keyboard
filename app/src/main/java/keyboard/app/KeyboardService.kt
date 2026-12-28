package keyboard.app

import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.UnderlineSpan
import keyboard.core.EmojiData
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.Toast
import keyboard.core.Candidate
import keyboard.core.Composer
import keyboard.core.SegmentSession
import keyboard.core.DictGroup
import keyboard.core.EnglishEngine
import keyboard.core.Flick
import keyboard.core.InputMode
import keyboard.core.ShiftState
import keyboard.core.Symbols

class KeyboardService : InputMethodService(), KeyboardView.Listener, ItemPanel.Listener {

    /** 画面に出すキーボード。 */
    private enum class Mode { KANA, ALPHA, NUMBER, SYMBOL, KAOMOJI }

    private val composer = Composer()
    private val shift = ShiftState()
    private var inputMode = InputMode.FLICK

    /** 今のキーボード。 */
    private var mode = Mode.KANA

    /** 文字のキーボード（かな か 英字）。数字・記号・顔文字から戻るときはここに戻る。 */
    private var textMode = Mode.KANA

    private var keyboardView: KeyboardView? = null
    private var candidateBar: CandidateBar? = null
    private var symbolPanel: ItemPanel? = null
    private var kaomojiPanel: ItemPanel? = null
    private var inlineBar: InlineBar? = null

    /** 今の入力に対する変換候補と、選んでいる候補（-1 = まだ選んでいない）。 */
    private var candidates: List<Candidate> = emptyList()
    private var selected = -1

    /** 英字キーボードで入力中の単語（予測変換用）。 */
    private val en = StringBuilder()

    /** 候補の一覧を開いているか。 */
    private var expanded = false

    /** 未確定文字列がアプリの入力欄のどこから始まっているか（不明なら -1）。 */
    private var composingStart = -1

    /** 文節ごとの変換をしているとき（長い文で空白を押したとき）。 */
    private var session: SegmentSession? = null

    /** 直前に確定した表記と読み（すぐ ⌫ を押すと、読みに戻して変換し直せる）。 */
    private var lastCommit: Pair<String, String>? = null

    /** 直前に確定した言葉（次の言葉の予測と、続けて確定した組み合わせの学習に使う）。 */
    private var prevWord: String? = null

    /** 確定したあとのカーソル位置。ここから動いたら（入力欄をタップしたなど）、取り消しと次の言葉をやめる。 */
    private var afterCommitAt = -1
    private var afterCommitPending = false

    private val engine get() = Engine.engine

    /** キーボードの下とナビゲーションバーの間の余白（誤タップ対策）。 */
    private val bottomGap get() = (4 * resources.displayMetrics.density).toInt()

    /** 認証コードが届いたら、キーボードが出ていれば候補に出す。 */
    private val otpListener: () -> Unit = { showOtp() }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { ClipHistory.onClip(this) }

    private fun showOtp() {
        val bar = inlineBar ?: return
        bar.setOtp(if (isShown) OtpStore.current(this) else null) { code ->
            currentInputConnection?.commitText(code.code, 1)
            OtpStore.consume(code)
            showOtp()
        }
        refresh()
    }

    override fun onCreate() {
        super.onCreate()
        OtpStore.addListener(otpListener)
        Prefs.listen(this, settingsListener)
        Engine.init(this)
        Updater.schedule(this)
        runCatching { getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener) }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        isShown = true
        showOtp()
    }

    override fun onWindowHidden() {
        isShown = false
        super.onWindowHidden()
    }

    override fun onDestroy() {
        OtpStore.removeListener(otpListener)
        runCatching { getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener) }
        Prefs.unlisten(this, settingsListener)
        isShown = false
        Engine.saveNow()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        // テーマの色を先に決めてから作る（パネルは作るときの色を使うため）
        Theme.use(Theme.resolve(this, Prefs.theme(this)))
        val kv = KeyboardView(this, this)
        val bar = CandidateBar(this, { commitCandidate(it) }, { toggleExpand() })
        val symbols = ItemPanel(this, this, itemTextSp = 20f).apply {
            wideCategories = setOf(CLIP_TAB)
            emptyMessages = mapOf(CLIP_TAB to "コピーした文字がここに出ます（長押しで消す）")
            categoriesProvider = {
                val clips = if (Prefs.clipHistory(this@KeyboardService)) listOf(CLIP_TAB to ClipHistory.items(this@KeyboardService)) else emptyList()
                listOf("最近" to Prefs.recentSymbols(this@KeyboardService).ifEmpty { Symbols.defaultRecent }) + clips +
                    Engine.emoji.map { (g, list) -> (EmojiData.GROUP_ICONS[g] ?: g) to list } +
                    Symbols.categories.map { it.name to it.items }
            }
        }
        val kaomoji = ItemPanel(this, this, itemTextSp = 16f).apply {
            categoriesProvider = {
                val d = Engine.dictionary
                // 顔文字は分類しない：よく使う（お気に入り・使った回数）とすべて
                listOf("よく使う" to d.frequentKaomoji(), "すべて" to d.kaomojiIn(""))
            }
        }
        val inline = InlineBar(this)
        keyboardView = kv
        candidateBar = bar
        inlineBar = inline
        symbolPanel = symbols
        kaomojiPanel = kaomoji
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val match = LinearLayout.LayoutParams.MATCH_PARENT
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.background)
            addView(inline, LinearLayout.LayoutParams(match, wrap))
            addView(bar, LinearLayout.LayoutParams(match, wrap))
            addView(kv, LinearLayout.LayoutParams(match, wrap))
            addView(symbols, LinearLayout.LayoutParams(match, wrap))
            addView(kaomoji, LinearLayout.LayoutParams(match, wrap))
            // Android 15 では画面の下のナビゲーションバー（∨・横線の帯）の裏まで広がるので、その分だけ上にずらす
            setOnApplyWindowInsetsListener { v, insets ->
                val types = WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement() or WindowInsets.Type.displayCutout()
                val i = insets.getInsets(types)
                v.setPadding(i.left, 0, i.right, i.bottom + bottomGap)
                insets
            }
        }
    }

    /** 横向きでも全画面入力にしない。 */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        composer.clear()
        clearCandidates()
        composingStart = -1
        shift.reset()
        if (!restarting) {
            // 設定の「キーボードのデフォルト言語」
            textMode = if (Prefs.defaultEnglish(this)) Mode.ALPHA else Mode.KANA
            mode = initialMode(info)
        }
        en.setLength(0)
        forgetCommit()
        keyboardView?.cancel()
        applySettings()
    }

    /** 設定を読み込んでキーボードに反映する。 */
    private fun applySettings() {
        // テーマが変わったら、開いているキーボードを作り直して色を変える
        if (Theme.use(Theme.resolve(this, Prefs.theme(this))) && keyboardView != null) {
            setInputView(onCreateInputView())
        }
        inputMode = Prefs.inputMode(this)
        val learning = Prefs.learning(this)
        Engine.engine.learningEnabled = learning
        Engine.engine.predictionEnabled = Prefs.prediction(this)
        Engine.engine.typoEnabled = Prefs.typo(this)
        Engine.engine.emojiInConversion = Prefs.emojiInConversion(this)
        Engine.english.learningEnabled = learning
        composer.toggleTimeoutMs = Prefs.toggleTimeoutMs(this).toLong()
        keyboardView?.let {
            val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            it.inputMode = inputMode
            it.landscapeLayout = Prefs.landscapeLayout(this)
            it.oneHand = Prefs.oneHand(this)
            it.heightScale = Prefs.heightPercent(this, landscape) / 100f
            it.showPopup = Prefs.showPopup(this)
            it.longPressPopup = Prefs.longPressPopup(this)
            it.showFlick = Prefs.showFlick(this)
            it.flickThreshold = Prefs.flickThresholdDp(this) * resources.displayMetrics.density
            it.textScale = Prefs.keyTextPercent(this) / 100f
            it.vibrate = Prefs.keyVibrate(this)
            it.sound = Prefs.keySound(this)
        }
        refresh()
    }

    /** 設定画面で値を変えたら、開いているキーボードにもすぐ反映する（閉じて開き直さなくてよい）。 */
    private val settingsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applySettings()
    }

    /** 入力欄の種類から最初のキーボードを決める（数字欄は数字、メール・URL・パスワードは英字）。 */
    private fun initialMode(info: EditorInfo): Mode {
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return when {
            cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME -> Mode.NUMBER
            cls == InputType.TYPE_CLASS_TEXT && variation in ALPHA_VARIATIONS -> {
                textMode = Mode.ALPHA
                Mode.ALPHA
            }
            else -> textMode
        }
    }

    /** パスワード欄では学習しない。 */
    private val isPassword: Boolean
        get() {
            val t = currentInputEditorInfo?.inputType ?: return false
            val v = t and InputType.TYPE_MASK_VARIATION
            return (t and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
                (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        }

    override fun onFinishInputView(finishingInput: Boolean) {
        inlineBar?.clear()
        commitRaw()
        commitEnglishRaw()
        keyboardView?.cancel()
        Engine.saveNow()
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composer.isEmpty && en.isEmpty()) {
            // 確定した直後の位置を覚え、そこから動いたら「次の言葉」と取り消しをやめる
            if (afterCommitPending) {
                afterCommitPending = false
                afterCommitAt = newSelStart
            } else if (afterCommitAt >= 0 && (newSelStart != afterCommitAt || newSelEnd != newSelStart)) {
                forgetCommit()
                if (candidates.isNotEmpty()) {
                    clearCandidates()
                    refresh()
                }
            }
            return
        }
        if (candidatesStart >= 0) composingStart = candidatesStart
        // 入力欄をタップするなどしてカーソルが未確定文字列の外に出たら、そのまま確定する
        val outside = candidatesStart < 0 || newSelStart != newSelEnd ||
            newSelStart < candidatesStart || newSelStart > candidatesEnd
        if (outside) {
            session = null
            composer.clear()
            en.setLength(0)
            clearCandidates()
            composingStart = -1
            currentInputConnection?.finishComposingText()
            refresh()
        }
    }

    // ---- キー操作 ----

    override fun onKana(spec: KeySpec.Kana, direction: Flick) {
        // 候補を選んだ後に続けて打ったら、選んだ候補で確定してから入力する
        if (session != null) commitSession() else if (selected >= 0) commitCandidate(selected)
        lastCommit = null
        if (composer.isEmpty) {
            dropNext()
            // 入力欄のカーソルの前の文を、変換の文脈にする（改行より後ろ・20文字まで）
            engine.leftContext = currentInputConnection?.getTextBeforeCursor(20, 0)?.toString()?.substringAfterLast('\n').orEmpty()
        }
        composer.flick(spec.key, direction, inputMode, SystemClock.uptimeMillis())
        textChanged()
    }

    /** 英字・数字キー。英字キーボードの英字は予測変換のため入力中にし、それ以外はそのまま入力する。 */
    override fun onText(spec: KeySpec.Text, direction: Flick) {
        val c = spec.charFor(direction)
        val text = if (spec.letter && direction == Flick.CENTER) shift.apply(c) else c
        if (spec.letter) shift.afterInput()
        if (composer.isEmpty && en.isEmpty()) {
            dropNext()
            forgetCommit()
        }
        if (mode == Mode.ALPHA && Prefs.prediction(this) && !isPassword && EnglishEngine.isWordChar(text)) {
            en.append(text)
            englishChanged()
            return
        }
        commitPending()
        // かなの入力中に横向きの A B C D を押したとき：確定で出た「次の言葉」と、確定の取り消しをやめる
        dropNext()
        forgetCommit()
        currentInputConnection?.commitText(text, 1)
        refresh()
    }

    /** 英字の入力中の単語が変わった：予測候補を作り直す。 */
    private fun englishChanged() {
        val ic = currentInputConnection ?: return
        val word = en.toString()
        // 打ったそのまま → 辞書に登録した単語（読みが打った文字で始まるもの）→ 英単語の予測
        val predicted = Engine.english.candidates(word)
        val user = if (Engine.userDictionaryReady) Engine.dictionary.normalByReadingPrefix(word) else emptyList()
        candidates = (predicted.take(1).map { Candidate(it, word.length, Candidate.Kind.PREDICTION) } +
            user.map { Candidate(it, word.length, Candidate.Kind.USER) } +
            predicted.drop(1).map { Candidate(it, word.length, Candidate.Kind.PREDICTION) })
            .distinctBy { it.surface }
            .filter { it.surface == word || it.surface !in engine.blocked }
        selected = -1
        if (word.isEmpty()) {
            ic.setComposingText("", 1)
            ic.finishComposingText()
        } else {
            ic.setComposingText(word, 1)
        }
        refresh()
    }

    /** 英字の入力中の単語をそのまま確定する。 */
    private fun commitEnglishRaw() {
        if (en.isEmpty()) return
        currentInputConnection?.commitText(en.toString(), 1)
        en.setLength(0)
        clearCandidates()
        refresh()
    }

    override fun onItem(panel: ItemPanel, item: String) {
        commitPending()
        dropNext()
        forgetCommit()
        currentInputConnection?.commitText(item, 1)
        if (panel === kaomojiPanel) {
            if (Prefs.learning(this)) Engine.dictionary.used(item, DictGroup.KAOMOJI)
            Engine.saveSoon()
        } else if (panel.currentCategory == CLIP_TAB) {
            // コピーの履歴は「最近」に入れない
        } else {
            Prefs.setRecentSymbols(this, Symbols.pushRecent(Prefs.recentSymbols(this), item))
        }
    }

    /** 顔文字の長押し：お気に入りにする／外す。 */
    override fun onItemLongPress(panel: ItemPanel, item: String): Boolean {
        if (panel === symbolPanel && panel.currentCategory == CLIP_TAB) {
            ClipHistory.remove(this, item)
            Toast.makeText(this, "履歴から消しました", Toast.LENGTH_SHORT).show()
            panel.refresh()
            return true
        }
        if (panel !== kaomojiPanel) return false
        val e = Engine.dictionary.find(item, DictGroup.KAOMOJI) ?: return false
        e.favorite = !e.favorite
        Engine.saveSoon()
        Toast.makeText(this, if (e.favorite) "お気に入りにしました" else "お気に入りから外しました", Toast.LENGTH_SHORT).show()
        kaomojiPanel?.refresh()
        return true
    }

    override fun onAction(action: Action) {
        val ic = currentInputConnection ?: return
        // 「次の言葉」の候補を出しているときに、⌫ 以外を押したら候補を消す
        if (action != Action.BACKSPACE && composer.isEmpty && en.isEmpty() && candidates.isNotEmpty()) {
            dropNext()
            forgetCommit()
        }
        when (action) {
            Action.BACKSPACE -> when {
                en.isNotEmpty() -> {
                    en.deleteCharAt(en.length - 1)
                    englishChanged()
                }
                session != null -> textChanged() // 文節ごとの変換をやめて、読みに戻す
                selected >= 0 -> unselect() // 候補を選んでいたら、まず選ぶ前に戻す
                composer.backspace() -> textChanged()
                undoCommit() -> Unit
                else -> {
                    dropNext()
                    forgetCommit()
                    sendKey(KeyEvent.KEYCODE_DEL)
                }
            }
            Action.LEFT -> if (session != null) {
                if (session!!.moveFocus(-1)) showSession()
            } else if (!resizeSegment(-1)) {
                commitEnglishRaw()
                if (selected >= 0) unselect()
                if (composer.moveLeft()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
            }
            Action.RIGHT -> if (session != null) {
                if (session!!.moveFocus(1)) showSession()
            } else if (!resizeSegment(1)) {
                commitEnglishRaw()
                if (selected >= 0) unselect()
                if (composer.moveRight()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            }
            Action.NUM_KANA -> if (!composer.isEmpty) {
                if (session != null) textChanged()
                val i = candidates.indexOfFirst { it.kind == Candidate.Kind.KATAKANA }
                if (i >= 0) commitCandidate(i) else commitRaw()
            } else {
                switchTo(Mode.NUMBER)
            }
            Action.NUMBER -> switchTo(Mode.NUMBER)
            Action.NUM_BACK -> switchTo(textMode)
            Action.MODE -> {
                textMode = if (textMode == Mode.KANA) Mode.ALPHA else Mode.KANA
                switchTo(textMode)
            }
            Action.SYMBOL -> switchTo(Mode.SYMBOL)
            Action.SHIFT -> {
                shift.tap(SystemClock.uptimeMillis())
                refresh()
            }
            Action.SPACE_CONVERT -> if (!composer.isEmpty) {
                composer.endToggle()
                when {
                    // 文節ごとの変換中：選んでいる文節の次の候補
                    session != null -> {
                        session!!.nextCandidate()
                        showSession()
                    }
                    // 初めての変換で、文節が2つ以上ある長い文なら、文節ごとの変換にする
                    selected < 0 && startSession() -> Unit
                    // 変換：次の候補を選ぶ
                    candidates.isNotEmpty() -> {
                        selected = (selected + 1) % candidates.size
                        updateComposing()
                    }
                }
            } else {
                ic.commitText(" ", 1)
            }
            Action.SPACE -> {
                commitPending()
                ic.commitText(" ", 1)
            }
            Action.ENTER -> when {
                en.isNotEmpty() -> commitEnglishRaw()
                session != null -> commitSession()
                selected >= 0 -> commitCandidate(selected)
                !composer.isEmpty -> commitRaw()
                else -> performEnter()
            }
            Action.FACE_MOD -> if (!composer.isEmpty) {
                if (session != null) textChanged()
                if (selected >= 0) unselect()
                if (composer.modify()) textChanged()
            } else {
                switchTo(Mode.KAOMOJI)
            }
        }
    }

    // ---- 文節ごとの変換 ----

    /** 文節が2つ以上あれば、文節ごとの変換を始める。始めたら true。 */
    private fun startSession(): Boolean {
        if (composer.text.length < SESSION_MIN_LENGTH) return false
        val ss = SegmentSession(engine, composer.text)
        if (ss.segments.size < 2) return false
        session = ss
        showSession()
        return true
    }

    /** 候補バー：「＜ 縮める」「伸ばす ＞」と、選んでいる文節の候補。 */
    private fun showSession() {
        val ss = session ?: return
        val f = ss.focused
        candidates = listOf(
            Candidate("＜ 縮める", 0, Candidate.Kind.SHRINK),
            Candidate("伸ばす ＞", 0, Candidate.Kind.EXTEND),
        ) + f.candidates
        selected = f.chosen + SESSION_OFFSET
        expanded = false
        updateComposing()
    }

    /** 文節ごとの変換を全部確定する（文節ごとに覚える）。 */
    private fun commitSession() {
        val ss = session ?: return
        val ic = currentInputConnection ?: return
        val text = ss.text()
        val start = composingStart
        session = null
        ic.commitText(text, 1)
        if (!isPassword) {
            for (seg in ss.segments) seg.candidates.getOrNull(seg.chosen)?.let { engine.learn(ss.reading(seg), it) }
            prevWord?.let { engine.learnNext(it, text) }
            Engine.saveSoon()
        }
        composer.clear()
        composingStart = -1
        expanded = false
        prevWord = text
        lastCommit = text to ss.input
        afterCommitAt = if (start >= 0) start + text.length else -1
        afterCommitPending = afterCommitAt < 0
        showNext(text)
        updateComposing()
    }

    // ---- 確定の取り消し・次の言葉 ----

    /** 「あA」の長押し：配置を切り替える（たて：全幅 → 右手用 → 左手用、よこ：分割・右手用 → 分割・左手用 → 中央）。 */
    private fun cycleLayout() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val name = if (land) {
            val next = when (Prefs.landscapeLayout(this)) {
                LandscapeLayout.SPLIT_RIGHT -> LandscapeLayout.SPLIT_LEFT
                LandscapeLayout.SPLIT_LEFT -> LandscapeLayout.CENTER
                LandscapeLayout.CENTER -> LandscapeLayout.SPLIT_RIGHT
            }
            Prefs.setLandscapeLayout(this, next)
            when (next) {
                LandscapeLayout.SPLIT_RIGHT -> "分割・右手用"
                LandscapeLayout.SPLIT_LEFT -> "分割・左手用"
                LandscapeLayout.CENTER -> "まとめて中央"
            }
        } else {
            val next = when (Prefs.oneHand(this)) {
                OneHand.FULL -> OneHand.RIGHT
                OneHand.RIGHT -> OneHand.LEFT
                OneHand.LEFT -> OneHand.FULL
            }
            Prefs.setOneHand(this, next)
            when (next) {
                OneHand.FULL -> "全幅"
                OneHand.RIGHT -> "右手用"
                OneHand.LEFT -> "左手用"
            }
        }
        Toast.makeText(this, "配置：$name", Toast.LENGTH_SHORT).show()
    }

    /** 「記号」の長押し：入力欄で選んだ文字を辞書に登録する（辞書の画面を開く）。 */
    private fun registerSelectedWord() {
        val word = currentInputConnection?.getSelectedText(0)?.toString()?.trim().orEmpty()
        if (word.isEmpty() || word.length > 50) {
            Toast.makeText(this, "登録したい文字を選んでから「記号」を長押ししてください", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            startActivity(Intent(this, DictionaryActivity::class.java)
                .putExtra(DictionaryActivity.EXTRA_WORD, word)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** 確定した直後の ⌫：確定した表記を消して、読みに戻す（変換し直せる）。 */
    private fun undoCommit(): Boolean {
        val (surface, reading) = lastCommit ?: return false
        if (!Prefs.undoCommit(this)) return false
        val ic = currentInputConnection ?: return false
        lastCommit = null
        if (ic.getTextBeforeCursor(surface.length, 0)?.toString() != surface) return false
        ic.deleteSurroundingText(surface.length, 0)
        prevWord = null
        afterCommitAt = -1
        composer.set(reading)
        textChanged()
        return true
    }

    /** 確定したあと：次の言葉の候補を出す。 */
    private fun showNext(prev: String) {
        candidates = if (isPassword) emptyList() else engine.nextCandidates(prev)
        selected = -1
        expanded = false
    }

    private fun dropNext() {
        if (composer.isEmpty && en.isEmpty() && candidates.isNotEmpty()) clearCandidates()
    }

    private fun forgetCommit() {
        engine.resetContext()
        lastCommit = null
        prevWord = null
        afterCommitAt = -1
        afterCommitPending = false
    }

    /** 空白キーを横になぞった：カーソルを1文字動かす。 */
    override fun onCursor(right: Boolean) {
        commitEnglishRaw()
        if (selected >= 0) unselect()
        val moved = if (right) composer.moveRight() else composer.moveLeft()
        if (moved) updateComposing() else sendKey(if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }

    /**
     * 文節の区切り直し：変換中（候補を選んでいるとき）に ← → で、前から変換する読みの長さを1文字ずつ変える。
     * 選んだ候補を確定すると、残りの読みは入力中のまま残る。
     */
    private fun resizeSegment(delta: Int): Boolean {
        if (selected < 0 || en.isNotEmpty() || composer.isEmpty) return false
        val c = candidates.getOrNull(selected) ?: return false
        val n = composer.text.length
        val len = if (delta < 0 && c.readingLength >= n) {
            // 文全体を選んでいるときの最初の ←：最初の文節まで縮める
            engine.firstSegmentLength(composer.text).takeIf { it < n } ?: (n - 1)
        } else {
            c.readingLength + delta
        }.coerceIn(1, n)
        if (len != c.readingLength) {
            candidates = engine.segmentCandidates(composer.text, len)
            selected = 0
            updateComposing()
        }
        return true
    }

    override fun onLongPress(action: Action): Boolean {
        when (action) {
            Action.MODE -> {
                cycleLayout()
                return true
            }
            Action.SYMBOL -> if (composer.isEmpty && en.isEmpty()) {
                registerSelectedWord()
                return true
            }
            else -> Unit
        }
        // 小゛゜の長押し：トグルを逆順に戻す（う → い → あ）
        if (action == Action.FACE_MOD && !composer.isEmpty) {
            if (selected >= 0) unselect()
            if (composer.reverseToggle()) textChanged()
            return true
        }
        return false
    }

    private fun switchTo(m: Mode) {
        commitPending()
        if (m != Mode.ALPHA) shift.reset()
        mode = m
        if (m == Mode.SYMBOL) symbolPanel?.refresh()
        if (m == Mode.KAOMOJI) kaomojiPanel?.refresh()
        refresh()
    }

    private fun toggleExpand() {
        expanded = !expanded
        refresh()
    }

    // ---- 変換 ----

    /** 入力中の文字が変わった：候補を作り直す。 */
    private fun textChanged() {
        session = null
        candidates = if (composer.isEmpty) emptyList() else engine.candidates(composer.text)
        selected = -1
        updateComposing()
    }

    private fun clearCandidates() {
        candidates = emptyList()
        selected = -1
        expanded = false
    }

    private fun unselect() {
        selected = -1
        updateComposing()
    }

    /** 候補を確定する。候補が読みの前の部分だけなら、残りは入力中のまま。 */
    private fun commitCandidate(index: Int) {
        val c = candidates.getOrNull(index) ?: return
        val ic = currentInputConnection ?: return
        session?.let { ss ->
            // 文節ごとの変換：区切りを変えるか、選んでいる文節の候補を決めて次の文節へ（最後なら全部確定）
            when (c.kind) {
                Candidate.Kind.SHRINK -> ss.resize(-1)
                Candidate.Kind.EXTEND -> ss.resize(1)
                else -> {
                    ss.choose(index - SESSION_OFFSET)
                    if (ss.isLast) {
                        commitSession()
                        return
                    }
                    ss.moveFocus(1)
                }
            }
            showSession()
            return
        }
        if (en.isNotEmpty()) {
            // 英語の予測候補：単語のあとに空白を入れて確定し、覚える
            ic.commitText(c.surface + " ", 1)
            if (!isPassword && Prefs.learning(this)) {
                if (c.kind == Candidate.Kind.USER) Engine.dictionary.used(c.surface, DictGroup.NORMAL)
                Engine.english.learn(c.surface)
                Engine.saveSoon()
            }
            en.setLength(0)
            clearCandidates()
            refresh()
            return
        }
        val input = composer.text
        val start = composingStart
        if (isBracketPair(c.surface)) {
            // 括弧の組は、カーソルを内側に置く（「|」）
            ic.commitText(c.surface.substring(0, 1), 1)
            ic.commitText(c.surface.substring(1), 0)
        } else {
            ic.commitText(c.surface, 1)
        }
        // 変換で使った顔文字は、お気に入りにする（パネルの「よく使う」の先頭に。お気に入り以外を非表示にしても残る）
        if (c.kind == Candidate.Kind.KAOMOJI && Engine.userDictionaryReady) {
            Engine.dictionary.find(c.surface, DictGroup.KAOMOJI)?.let { if (!it.favorite) it.favorite = true }
        }
        if (!isPassword) {
            engine.learn(input, c)
            prevWord?.let { engine.learnNext(it, c.surface) }
            Engine.saveSoon()
        }
        composingStart = -1
        composer.consume(c.readingLength)
        expanded = false
        prevWord = c.surface
        if (composer.isEmpty) {
            // 全部確定した：⌫ で取り消せるようにし、次の言葉の候補を出す
            lastCommit = if (c.kind == Candidate.Kind.NEXT) null else c.surface to input.substring(0, c.readingLength)
            // 確定したあとのカーソル位置（括弧の組は内側）。わからなければ次の通知の位置を使う
            val bracket = isBracketPair(c.surface)
            val end = if (bracket) 1 else c.surface.length
            afterCommitAt = if (start >= 0 && c.kind != Candidate.Kind.NEXT) start + end else -1
            afterCommitPending = afterCommitAt < 0
            showNext(c.surface)
            updateComposing()
        } else {
            lastCommit = null
            textChanged()
        }
    }

    /** 入力したまま（ひらがなで）確定する。 */
    private fun commitRaw() {
        if (composer.isEmpty) return
        val raw = composer.commit()
        currentInputConnection?.commitText(raw, 1)
        composingStart = -1
        clearCandidates()
        lastCommit = null
        prevWord = raw
        refresh()
    }

    /** 別のキーボードや文字に移る前に、入力中のものを確定する（候補を選んでいればその候補）。 */
    private fun commitPending() {
        if (session != null) commitSession()
        while (selected >= 0 && !composer.isEmpty) commitCandidate(selected)
        commitRaw()
        commitEnglishRaw()
    }

    // ---- 入力欄への反映 ----

    private fun sendKey(code: Int) {
        sendDownUpKeyEvents(code)
    }

    private fun updateComposing() {
        val ic = currentInputConnection ?: return
        val ss = session
        if (ss != null && !composer.isEmpty) {
            // 文節ごとの変換：全部の文節をつなげて表示し、選んでいる文節に色を付ける
            val text = ss.text()
            val sp = SpannableString(text)
            val r = ss.focusRange()
            if (!r.isEmpty()) sp.setSpan(BackgroundColorSpan(SEGMENT_COLOR), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(UnderlineSpan(), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ic.setComposingText(sp, 1)
            refresh()
            return
        }
        if (composer.isEmpty) {
            ic.setComposingText("", 1)
            ic.finishComposingText()
            composingStart = -1
        } else {
            val c = candidates.getOrNull(selected)
            val text = if (c != null) c.surface + composer.text.substring(c.readingLength) else composer.text
            ic.beginBatchEdit()
            if (c != null && c.readingLength < composer.text.length) {
                // 区切って変換しているときは、変換する部分に色を付ける
                val sp = SpannableString(text)
                sp.setSpan(BackgroundColorSpan(SEGMENT_COLOR), 0, c.surface.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sp.setSpan(UnderlineSpan(), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ic.setComposingText(sp, 1)
            } else {
                ic.setComposingText(text, 1)
            }
            // カーソルが未確定文字列の途中にあるときは、その位置に動かす
            if (c == null && composer.cursor < text.length && composingStart >= 0) {
                val pos = composingStart + composer.cursor
                ic.setSelection(pos, pos)
            }
            ic.endBatchEdit()
        }
        refresh()
    }

    private fun performEnter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = enterAction(info)
        if (action != null) ic.performEditorAction(action) else sendKey(KeyEvent.KEYCODE_ENTER)
    }

    /** ⏎ で実行するアクション（改行するときは null）。 */
    private fun enterAction(info: EditorInfo?): Int? {
        if (info == null) return null
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        if (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) return null
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return when (action) {
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_PREVIOUS -> action
            else -> null
        }
    }

    private fun enterLabel(info: EditorInfo?): String? = when (enterAction(info)) {
        EditorInfo.IME_ACTION_GO -> "Go"
        EditorInfo.IME_ACTION_SEARCH -> "検索"
        EditorInfo.IME_ACTION_SEND -> "送信"
        EditorInfo.IME_ACTION_NEXT -> "次へ"
        EditorInfo.IME_ACTION_DONE -> "完了"
        EditorInfo.IME_ACTION_PREVIOUS -> "前へ"
        else -> null
    }

    /** キーボード・パネル・候補の表示を今の状態に合わせる。 */
    private fun refresh() {
        val kv = keyboardView ?: return
        val backLabel = if (textMode == Mode.KANA) "あいう" else "abc"
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (candidates.isEmpty()) expanded = false
        kv.kind = when (mode) {
            Mode.ALPHA -> LayoutKind.ALPHA
            Mode.NUMBER -> LayoutKind.NUMBER
            else -> LayoutKind.KANA
        }
        kv.composing = !composer.isEmpty
        kv.shifted = shift.upper
        kv.capsLock = shift.mode == ShiftState.Mode.LOCK
        kv.backLabel = backLabel
        kv.enterLabel = enterLabel(currentInputEditorInfo)
        val panelMode = mode == Mode.SYMBOL || mode == Mode.KAOMOJI
        kv.visibility = if (panelMode || expanded) View.GONE else View.VISIBLE
        symbolPanel?.let {
            it.visibility = if (mode == Mode.SYMBOL && !expanded) View.VISIBLE else View.GONE
            it.panelHeight = kv.keyboardHeight()
            it.columns = if (landscape) 12 else 8
            it.backLabel = backLabel
        }
        kaomojiPanel?.let {
            it.visibility = if (mode == Mode.KAOMOJI && !expanded) View.VISIBLE else View.GONE
            it.panelHeight = kv.keyboardHeight()
            it.columns = if (landscape) 5 else 3
            it.backLabel = backLabel
        }
        inlineBar?.let {
            // ログイン情報の候補は、変換候補がないときだけ（同じ場所に出す）
            it.barHeight = (kv.rowHeight() * CANDIDATE_BAR_RATIO).toInt()
            it.visibility = if (it.hasSuggestions && candidates.isEmpty() && !expanded) View.VISIBLE else View.GONE
        }
        candidateBar?.let {
            val barH = (kv.rowHeight() * CANDIDATE_BAR_RATIO).toInt()
            it.barHeight = barH
            it.expandedHeight = barH + kv.keyboardHeight()
            it.set(candidates.map { c -> c.surface }, selected, expanded)
        }
    }

    companion object {
        /** キーボードが画面に出ているか（出ている間は自動更新でインストールしない）。 */
        @Volatile
        var isShown = false
            private set

        /** 括弧の組の始まり（この字で始まる2文字の記号は、カーソルを内側に置く）。 */
        private const val OPEN_BRACKETS = "（〔［〘〚｛〈《«‹「『【‘“〝([{<"
        private const val CLOSE_BRACKETS = "）〕］〙〛｝〉》»›」』】’”〟)]}>"

        /** 括弧の組（（）「」 など）か。どの種類の候補でも、確定したらカーソルを内側に置く。 */
        fun isBracketPair(s: String): Boolean {
            if (s.length != 2) return false
            val i = OPEN_BRACKETS.indexOf(s[0])
            return i >= 0 && CLOSE_BRACKETS.getOrNull(i) == s[1]
        }

        /** 記号パネルの「コピー」タブの名前。 */
        private const val CLIP_TAB = "コピー"

        /** 文節ごとの変換：候補バーの前に置く「縮める」「伸ばす」の数と、始める読みの長さ。 */
        private const val SESSION_OFFSET = 2
        private const val SESSION_MIN_LENGTH = 6

        /** 区切って変換している部分の色。 */
        private const val SEGMENT_COLOR = 0x5582A0FF

        /** 候補バーの高さ（キー1段の高さに対する割合）。 */
        private const val CANDIDATE_BAR_RATIO = 0.75f

        /** 英字キーボードで始める入力欄の種類。 */
        private val ALPHA_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )
    }
}
