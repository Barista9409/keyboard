package keyboard.core

/**
 * 英字キーボードの ⇧ の状態。
 * - 1回押す：次の1文字だけ大文字（ONCE）
 * - すばやく2回押す：大文字を固定（LOCK）
 * - もう一度押す：解除（OFF）
 */
class ShiftState(private val doubleTapMs: Long = 400) {
    enum class Mode { OFF, ONCE, LOCK }

    var mode: Mode = Mode.OFF
        private set

    private var lastTap = Long.MIN_VALUE / 2

    val upper: Boolean get() = mode != Mode.OFF

    fun tap(now: Long) {
        mode = when (mode) {
            Mode.OFF -> Mode.ONCE
            Mode.ONCE -> if (now - lastTap <= doubleTapMs) Mode.LOCK else Mode.OFF
            Mode.LOCK -> Mode.OFF
        }
        lastTap = now
    }

    /** 1文字入力した後に呼ぶ。ONCE なら解除する。 */
    fun afterInput() {
        if (mode == Mode.ONCE) mode = Mode.OFF
    }

    fun reset() {
        mode = Mode.OFF
    }

    /** 英字なら今の状態に合わせて大文字・小文字にする。 */
    fun apply(s: String): String = if (upper) s.uppercase() else s.lowercase()
}
