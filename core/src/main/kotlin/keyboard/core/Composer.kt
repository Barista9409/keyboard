package keyboard.core

/** 日本語入力の方式。 */
enum class InputMode {
    /** フリックのみ（タップは中央の文字）。 */
    FLICK,

    /** フリック＋トグル。 */
    FLICK_TOGGLE,

    /** トグルのみ（フリックしてもタップ扱い）。 */
    TOGGLE,
    ;

    val toggleEnabled: Boolean get() = this != FLICK
    val flickEnabled: Boolean get() = this != TOGGLE
}

/**
 * 入力中（未確定）の文字列を管理する。Android には依存しない。
 */
class Composer {
    private val buf = StringBuilder()

    /** 未確定文字列の中のカーソル位置（0..length）。 */
    var cursor: Int = 0
        private set

    /** トグル中のキー（同じキーをもう一度タップすると次の文字に変わる）。 */
    private var toggleKey: KanaKey? = null
    private var toggleIndex: Int = 0

    /** 選ばれている候補の番号（0 = 入力したまま）。 */
    var selected: Int = 0
        private set

    val text: String get() = buf.toString()
    val isEmpty: Boolean get() = buf.isEmpty()

    /** 変換候補（ステップ①では ひらがな／カタカナ のみ）。 */
    fun candidates(): List<String> {
        if (isEmpty) return emptyList()
        return listOf(text, KanaConvert.toKatakana(text)).distinct()
    }

    /** 画面に表示する未確定文字列（候補を選んでいればその候補）。 */
    fun display(): String = candidates().getOrElse(selected) { text }

    /** かなキーのタップ。 */
    fun tap(key: KanaKey, mode: InputMode) {
        if (mode.toggleEnabled && toggleKey === key && cursor > 0) {
            toggleIndex = (toggleIndex + 1) % key.toggle.size
            replaceBeforeCursor(key.toggle[toggleIndex])
        } else {
            insert(key.center)
            if (mode.toggleEnabled) {
                toggleKey = key
                toggleIndex = 0
            }
        }
        selected = 0
    }

    /** かなキーのフリック。 */
    fun flick(key: KanaKey, direction: Flick, mode: InputMode) {
        if (!mode.flickEnabled || direction == Flick.CENTER) {
            tap(key, mode)
            return
        }
        val c = key.charFor(direction) ?: return
        insert(c)
        endToggle()
        selected = 0
    }

    /** トグルを逆順に戻す（う → い → あ）。 */
    fun reverseToggle(): Boolean {
        val key = toggleKey ?: return false
        if (cursor == 0) return false
        toggleIndex = (toggleIndex - 1 + key.toggle.size) % key.toggle.size
        replaceBeforeCursor(key.toggle[toggleIndex])
        selected = 0
        return true
    }

    /** 小゛゜：カーソルの直前の文字を 小文字・濁音・半濁音 に切り替える。 */
    fun modify(): Boolean {
        if (cursor == 0) return false
        val next = KanaTable.modify(buf[cursor - 1]) ?: return false
        buf.setCharAt(cursor - 1, next)
        endToggle()
        selected = 0
        return true
    }

    /** 1文字削除。入力中でなければ false（アプリ側の文字を消す）。 */
    fun backspace(): Boolean {
        if (isEmpty) return false
        if (cursor > 0) {
            buf.deleteCharAt(cursor - 1)
            cursor--
        }
        endToggle()
        selected = 0
        return true
    }

    /** ←。入力中でなければ false。 */
    fun moveLeft(): Boolean {
        if (isEmpty) return false
        endToggle()
        if (cursor > 0) cursor--
        return true
    }

    /** →。トグル中ならトグルを終わらせるだけ（同じ行の文字を続けて打つため）。入力中でなければ false。 */
    fun moveRight(): Boolean {
        if (isEmpty) return false
        if (toggleKey != null) {
            endToggle()
            return true
        }
        if (cursor < buf.length) cursor++
        return true
    }

    /** 変換キー：次の候補を選ぶ。 */
    fun nextCandidate() {
        val n = candidates().size
        if (n == 0) return
        endToggle()
        selected = (selected + 1) % n
    }

    fun select(index: Int) {
        if (index in candidates().indices) selected = index
    }

    /** 確定して文字列を返し、空にする。 */
    fun commit(): String {
        val s = display()
        clear()
        return s
    }

    /** カタカナで確定する。 */
    fun commitKatakana(): String {
        val s = KanaConvert.toKatakana(text)
        clear()
        return s
    }

    fun clear() {
        buf.setLength(0)
        cursor = 0
        selected = 0
        endToggle()
    }

    fun endToggle() {
        toggleKey = null
        toggleIndex = 0
    }

    private fun insert(s: String) {
        buf.insert(cursor, s)
        cursor += s.length
    }

    private fun replaceBeforeCursor(s: String) {
        buf.replace(cursor - 1, cursor, s)
    }
}
