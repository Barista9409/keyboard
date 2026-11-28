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
    private var lastTapAt: Long = 0

    /** トグル入力で、同じキーをこの時間（ミリ秒）以上あけて押したら次の文字にする。0 なら時間では区切らない。 */
    var toggleTimeoutMs: Long = 0

    val text: String get() = buf.toString()
    val isEmpty: Boolean get() = buf.isEmpty()

    /** かなキーのタップ。 */
    fun tap(key: KanaKey, mode: InputMode, now: Long = 0) {
        val expired = toggleTimeoutMs > 0 && now - lastTapAt >= toggleTimeoutMs
        lastTapAt = now
        if (mode.toggleEnabled && toggleKey === key && cursor > 0 && !expired) {
            toggleIndex = (toggleIndex + 1) % key.toggle.size
            replaceBeforeCursor(key.toggle[toggleIndex])
        } else {
            insert(key.center)
            if (mode.toggleEnabled) {
                toggleKey = key
                toggleIndex = 0
            }
        }
    }

    /** かなキーのフリック。 */
    fun flick(key: KanaKey, direction: Flick, mode: InputMode, now: Long = 0) {
        if (!mode.flickEnabled || direction == Flick.CENTER) {
            tap(key, mode, now)
            return
        }
        val c = key.charFor(direction) ?: return
        insert(c)
        endToggle()
    }

    /** トグルを逆順に戻す（う → い → あ）。 */
    fun reverseToggle(): Boolean {
        val key = toggleKey ?: return false
        if (cursor == 0) return false
        toggleIndex = (toggleIndex - 1 + key.toggle.size) % key.toggle.size
        replaceBeforeCursor(key.toggle[toggleIndex])
        return true
    }

    /** 小゛゜：カーソルの直前の文字を 小文字・濁音・半濁音 に切り替える。 */
    fun modify(): Boolean {
        if (cursor == 0) return false
        val next = KanaTable.modify(buf[cursor - 1]) ?: return false
        buf.setCharAt(cursor - 1, next)
        endToggle()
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

    /** 入力したまま確定して文字列を返し、空にする。 */
    fun commit(): String {
        val s = text
        clear()
        return s
    }

    /** 先頭の length 文字を取り除く（前の部分だけ変換して確定したとき。残りは入力中のまま）。 */
    fun consume(length: Int) {
        val n = length.coerceIn(0, buf.length)
        buf.delete(0, n)
        cursor = (cursor - n).coerceAtLeast(0)
        if (buf.isEmpty()) cursor = 0
        endToggle()
    }

    /** カタカナで確定する。 */
    fun commitKatakana(): String {
        val s = KanaConvert.toKatakana(text)
        clear()
        return s
    }

    /** 読みを丸ごと入れ直す（確定の取り消しで、確定前の読みに戻すとき）。 */
    fun set(reading: String) {
        clear()
        insert(reading)
    }

    fun clear() {
        buf.setLength(0)
        cursor = 0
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
