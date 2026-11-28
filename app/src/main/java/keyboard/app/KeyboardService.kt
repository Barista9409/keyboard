package keyboard.app

import android.content.ClipboardManager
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
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.LinearLayout
import android.widget.Toast
import keyboard.core.Candidate
import keyboard.core.Composer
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

    private val engine get() = Engine.engine

    /** キーボードの下とナビゲーションバーの間の余白（誤タップ対策）。 */
    private val bottomGap get() = (4 * resources.displayMetrics.density).toInt()

    /** 認証コードが届いたら、キーボードが出ていれば候補に出す。 */
    private val otpListener: () -> Unit = { showOtp() }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { ClipHistory.onClip(this) }

    /** パスワード欄なら「🔒 Bitwarden」などのボタンを出す（自動入力の候補が来なくても開けるように）。 */
    private fun showPasswordHelper() {
        val bar = inlineBar ?: return
        val which = Prefs.passwordButton(this)
        val label = when {
            !isPassword || !isShown -> null
            which == "bitwarden" -> "🔒 Bitwarden"
            which == "google" -> "🔒 Google パスワード"
            else -> null
        }
        bar.setHelper(label) { openPasswordManager(which) }
        refresh()
    }

    private fun openPasswordManager(which: String) {
        val intent = when (which) {
            "bitwarden" -> packageManager.getLaunchIntentForPackage("com.x8bit.bitwarden")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.x8bit.bitwarden"))
            else -> Intent(Intent.ACTION_VIEW, Uri.parse("https://passwords.google.com"))
        }
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Toast.makeText(this, "開けません: ${it.message}", Toast.LENGTH_SHORT).show() }
    }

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
        showPasswordHelper()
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
                listOf("よく使う" to d.frequentKaomoji()) + d.kaomojiCategories.map { it to d.kaomojiIn(it) }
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

    // ---- インライン自動入力（Bitwarden・Google パスワード マネージャーなどのログイン情報） ----

    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? =
        if (Prefs.inlineAutofill(this)) InlineAutofill.request(this) else null

    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val bar = inlineBar ?: return false
        bar.show(response.inlineSuggestions) { refresh() }
        return true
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
        keyboardView?.cancel()
        applySettings()
        // キーボードを出したまま別の欄に移ったときも、パスワード欄のボタンを付け外しする
        if (isShown) showPasswordHelper()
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
        if (composer.isEmpty && en.isEmpty()) return
        if (candidatesStart >= 0) composingStart = candidatesStart
        // 入力欄をタップするなどしてカーソルが未確定文字列の外に出たら、そのまま確定する
        val outside = candidatesStart < 0 || newSelStart != newSelEnd ||
            newSelStart < candidatesStart || newSelStart > candidatesEnd
        if (outside) {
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
        if (selected >= 0) commitCandidate(selected)
        composer.flick(spec.key, direction, inputMode, SystemClock.uptimeMillis())
        textChanged()
    }

    /** 英字・数字キー。英字キーボードの英字は予測変換のため入力中にし、それ以外はそのまま入力する。 */
    override fun onText(spec: KeySpec.Text, direction: Flick) {
        val c = spec.charFor(direction)
        val text = if (spec.letter && direction == Flick.CENTER) shift.apply(c) else c
        if (spec.letter) shift.afterInput()
        if (mode == Mode.ALPHA && Prefs.prediction(this) && !isPassword && EnglishEngine.isWordChar(text)) {
            en.append(text)
            englishChanged()
            return
        }
        commitPending()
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
        when (action) {
            Action.BACKSPACE -> when {
                en.isNotEmpty() -> {
                    en.deleteCharAt(en.length - 1)
                    englishChanged()
                }
                selected >= 0 -> unselect() // 候補を選んでいたら、まず選ぶ前に戻す
                composer.backspace() -> textChanged()
                else -> sendKey(KeyEvent.KEYCODE_DEL)
            }
            Action.LEFT -> if (!resizeSegment(-1)) {
                commitEnglishRaw()
                if (selected >= 0) unselect()
                if (composer.moveLeft()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
            }
            Action.RIGHT -> if (!resizeSegment(1)) {
                commitEnglishRaw()
                if (selected >= 0) unselect()
                if (composer.moveRight()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            }
            Action.NUM_KANA -> if (!composer.isEmpty) {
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
                // 変換：次の候補を選ぶ
                if (candidates.isNotEmpty()) {
                    composer.endToggle()
                    selected = (selected + 1) % candidates.size
                    updateComposing()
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
                selected >= 0 -> commitCandidate(selected)
                !composer.isEmpty -> commitRaw()
                else -> performEnter()
            }
            Action.FACE_MOD -> if (!composer.isEmpty) {
                if (selected >= 0) unselect()
                if (composer.modify()) textChanged()
            } else {
                switchTo(Mode.KAOMOJI)
            }
        }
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
        val len = (c.readingLength + delta).coerceIn(1, n)
        if (len != c.readingLength) {
            candidates = engine.segmentCandidates(composer.text, len)
            selected = 0
            updateComposing()
        }
        return true
    }

    override fun onLongPress(action: Action): Boolean {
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
        if (c.kind == Candidate.Kind.SYMBOL && c.surface.length == 2 && c.surface[0] in OPEN_BRACKETS) {
            // 括弧の組は、カーソルを内側に置く（「|」）
            ic.commitText(c.surface.substring(0, 1), 1)
            ic.commitText(c.surface.substring(1), 0)
        } else {
            ic.commitText(c.surface, 1)
        }
        if (!isPassword) {
            engine.learn(input, c)
            Engine.saveSoon()
        }
        composingStart = -1
        composer.consume(c.readingLength)
        expanded = false
        textChanged()
    }

    /** 入力したまま（ひらがなで）確定する。 */
    private fun commitRaw() {
        if (composer.isEmpty) return
        currentInputConnection?.commitText(composer.commit(), 1)
        composingStart = -1
        clearCandidates()
        refresh()
    }

    /** 別のキーボードや文字に移る前に、入力中のものを確定する（候補を選んでいればその候補）。 */
    private fun commitPending() {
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

        /** 記号パネルの「コピー」タブの名前。 */
        private const val CLIP_TAB = "コピー"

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
