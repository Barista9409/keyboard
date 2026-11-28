package keyboard.app

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.Toast
import keyboard.core.Composer
import keyboard.core.Flick
import keyboard.core.InputMode
import keyboard.core.ShiftState
import keyboard.core.Symbols

class KeyboardService : InputMethodService(), KeyboardView.Listener, SymbolPanel.Listener {

    /** 画面に出すキーボード。 */
    private enum class Mode { KANA, ALPHA, NUMBER, SYMBOL }

    private val composer = Composer()
    private val shift = ShiftState()
    private var inputMode = InputMode.FLICK

    /** 今のキーボード。 */
    private var mode = Mode.KANA

    /** 文字のキーボード（かな か 英字）。数字・記号から戻るときはここに戻る。 */
    private var textMode = Mode.KANA

    private var keyboardView: KeyboardView? = null
    private var candidateBar: CandidateBar? = null
    private var symbolPanel: SymbolPanel? = null

    /** 未確定文字列がアプリの入力欄のどこから始まっているか（不明なら -1）。 */
    private var composingStart = -1

    override fun onCreate() {
        super.onCreate()
        Updater.schedule(this)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        isShown = true
    }

    override fun onWindowHidden() {
        isShown = false
        super.onWindowHidden()
    }

    override fun onDestroy() {
        isShown = false
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val kv = KeyboardView(this, this)
        val bar = CandidateBar(this) { onCandidate(it) }
        val panel = SymbolPanel(this, this)
        keyboardView = kv
        candidateBar = bar
        symbolPanel = panel
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val match = LinearLayout.LayoutParams.MATCH_PARENT
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.background)
            addView(bar, LinearLayout.LayoutParams(match, wrap))
            addView(kv, LinearLayout.LayoutParams(match, wrap))
            addView(panel, LinearLayout.LayoutParams(match, wrap))
        }
    }

    /** 横向きでも全画面入力にしない。 */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        composer.clear()
        composingStart = -1
        shift.reset()
        inputMode = Prefs.inputMode(this)
        if (!restarting) mode = initialMode(info)
        keyboardView?.let {
            it.inputMode = inputMode
            it.landscapeLayout = Prefs.landscapeLayout(this)
            it.cancel()
        }
        refresh()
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

    override fun onFinishInputView(finishingInput: Boolean) {
        commitComposing()
        keyboardView?.cancel()
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composer.isEmpty) return
        if (candidatesStart >= 0) composingStart = candidatesStart
        // 入力欄をタップするなどしてカーソルが未確定文字列の外に出たら、そのまま確定する
        val outside = candidatesStart < 0 || newSelStart != newSelEnd ||
            newSelStart < candidatesStart || newSelStart > candidatesEnd
        if (outside) {
            composer.clear()
            composingStart = -1
            currentInputConnection?.finishComposingText()
            refresh()
        }
    }

    // ---- キー操作 ----

    override fun onKana(spec: KeySpec.Kana, direction: Flick) {
        // 候補（カタカナなど）を選んだ後に続けて打ったら、選んだ候補で確定してから入力する
        if (composer.selected != 0) commitComposing()
        composer.flick(spec.key, direction, inputMode)
        updateComposing()
    }

    /** 英字・数字キー：そのまま入力する。 */
    override fun onText(spec: KeySpec.Text, direction: Flick) {
        commitComposing()
        val c = spec.charFor(direction)
        val text = if (spec.letter && direction == Flick.CENTER) shift.apply(c) else c
        currentInputConnection?.commitText(text, 1)
        if (spec.letter) shift.afterInput()
        refresh()
    }

    override fun onSymbol(s: String) {
        commitComposing()
        currentInputConnection?.commitText(s, 1)
        Prefs.setRecentSymbols(this, Symbols.pushRecent(Prefs.recentSymbols(this), s))
    }

    override fun recentSymbols(): List<String> =
        Prefs.recentSymbols(this).ifEmpty { Symbols.defaultRecent }

    override fun onAction(action: Action) {
        val ic = currentInputConnection ?: return
        when (action) {
            Action.BACKSPACE -> if (composer.backspace()) updateComposing() else sendKey(KeyEvent.KEYCODE_DEL)
            Action.LEFT -> if (composer.moveLeft()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
            Action.RIGHT -> if (composer.moveRight()) updateComposing() else sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            Action.NUM_KANA -> if (!composer.isEmpty) {
                ic.commitText(composer.commitKatakana(), 1)
                composingStart = -1
                refresh()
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
                composer.nextCandidate()
                updateComposing()
            } else {
                ic.commitText(" ", 1)
            }
            Action.SPACE -> ic.commitText(" ", 1)
            Action.ENTER -> if (!composer.isEmpty) commitComposing() else performEnter()
            Action.FACE_MOD -> if (!composer.isEmpty) {
                if (composer.modify()) updateComposing()
            } else {
                notYet("顔文字はステップ③で対応します")
            }
        }
    }

    override fun onLongPress(action: Action): Boolean {
        // 小゛゜の長押し：トグルを逆順に戻す（う → い → あ）
        if (action == Action.FACE_MOD && !composer.isEmpty) {
            if (composer.reverseToggle()) updateComposing()
            return true
        }
        return false
    }

    private fun switchTo(m: Mode) {
        commitComposing()
        if (m != Mode.ALPHA) shift.reset()
        mode = m
        if (m == Mode.SYMBOL) symbolPanel?.refresh()
        refresh()
    }

    private fun onCandidate(index: Int) {
        composer.select(index)
        commitComposing()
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
            val text = composer.display()
            ic.beginBatchEdit()
            ic.setComposingText(text, 1)
            // カーソルが未確定文字列の途中にあるときは、その位置に動かす
            if (composer.selected == 0 && composer.cursor < text.length && composingStart >= 0) {
                val pos = composingStart + composer.cursor
                ic.setSelection(pos, pos)
            }
            ic.endBatchEdit()
        }
        refresh()
    }

    private fun commitComposing() {
        if (composer.isEmpty) return
        currentInputConnection?.commitText(composer.commit(), 1)
        composingStart = -1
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

    /** キーボード・記号パネル・候補バーの表示を今の状態に合わせる。 */
    private fun refresh() {
        val kv = keyboardView ?: return
        val backLabel = if (textMode == Mode.KANA) "あいう" else "abc"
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
        kv.visibility = if (mode == Mode.SYMBOL) View.GONE else View.VISIBLE
        symbolPanel?.let {
            it.visibility = if (mode == Mode.SYMBOL) View.VISIBLE else View.GONE
            it.panelHeight = kv.keyboardHeight()
            it.columns = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 12 else 8
            it.backLabel = backLabel
        }
        candidateBar?.let {
            it.barHeight = (kv.rowHeight() * CANDIDATE_BAR_RATIO).toInt()
            it.set(composer.candidates(), composer.selected)
        }
    }

    private fun notYet(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** キーボードが画面に出ているか（出ている間は自動更新でインストールしない）。 */
        @Volatile
        var isShown = false
            private set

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
