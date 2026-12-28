package keyboard.app

import android.graphics.RectF
import keyboard.core.Flick
import keyboard.core.KanaKey
import keyboard.core.KanaTable

/** 機能キーの種類。 */
enum class Action {
    SYMBOL,

    /** ← */
    LEFT,

    /** → */
    RIGHT,

    /** かな：入力していないとき「123」、入力中は「カナ」 */
    NUM_KANA,

    /** 英字の「123」 */
    NUMBER,

    /** 数字キーボードから かな／英字 に戻る */
    NUM_BACK,

    /** あA（かな ⇄ 英字） */
    MODE,

    /** 入力していないとき「^_^」、入力中は「小゛゜」 */
    FACE_MOD,
    BACKSPACE,

    /** かな：入力していないとき「空白」、入力中は「変換」 */
    SPACE_CONVERT,

    /** 英字・数字の空白 */
    SPACE,
    SHIFT,
    ENTER,
}

/** キーボードの種類。 */
enum class LayoutKind { KANA, ALPHA, NUMBER }

sealed class KeySpec {
    /** かなキー（未確定文字列に入る）。 */
    class Kana(val key: KanaKey, val label: String) : KeySpec() {
        val chars: Map<Flick, String> = Flick.entries.mapNotNull { d -> key.charFor(d)?.let { d to it } }.toMap()
    }

    /**
     * そのまま入力される文字キー（英字・数字）。
     * @param chars 方向ごとの文字（CENTER は必須）
     * @param letter 英字（⇧ で大文字になる）
     */
    class Text(val chars: Map<Flick, String>, val letter: Boolean = false, val funcStyle: Boolean = false) : KeySpec() {
        val center: String get() = chars.getValue(Flick.CENTER)
        fun charFor(d: Flick): String = chars[d] ?: center
    }

    class Func(val action: Action) : KeySpec()
}

/**
 * @param col 5列の格子のときの列（かな・数字）
 * @param ux 英字キーボードのときの左端（キー1個分を1とした単位）
 * @param uw 英字キーボードのときの幅（同じ単位）
 */
class Key(val spec: KeySpec, val row: Int, val col: Int = -1, val ux: Float = 0f, val uw: Float = 1f) {
    /** 描画する範囲。 */
    val rect = RectF()

    /** タッチを受け付ける範囲（キーの間のすき間も含む）。 */
    val hit = RectF()
}

/** 横向きのときの配置。 */
enum class LandscapeLayout { SPLIT_RIGHT, SPLIT_LEFT, CENTER }

/** 縦向きの片手入力：全幅／左寄／右寄。 */
enum class OneHand { FULL, LEFT, RIGHT }

object KeyLayout {
    const val COLS = 5
    const val ROWS = 4

    /** 片手入力のときの幅（画面の幅に対する割合）。 */
    const val ONE_HAND_RATIO = 0.8f

    /** 英字キーボードの1段の幅（キー1個分を1とした単位）。 */
    const val ALPHA_UNITS = 10f

    /** 縦向き：キー部分の高さ（画面の高さに対する割合）。 */
    const val PORTRAIT_HEIGHT_RATIO = 0.26f

    /** 横向き：キー部分の高さ（画面の高さに対する割合）。 */
    const val LANDSCAPE_HEIGHT_RATIO = 0.47f

    /** 横向き：1列の幅（画面の短い辺に対する割合）。縦向きのキーとほぼ同じ実寸。 */
    const val LANDSCAPE_COL_RATIO = 0.21f

    /** 横向きの空いた部分に出す、大文字の専用キー。 */
    private const val QUICK_LETTERS = "ABCD"

    /** 専用キーの幅がこれより狭くなる画面（1列の幅に対する割合）では出さない。 */
    private const val QUICK_MIN_RATIO = 0.45f

    fun keys(kind: LayoutKind): List<Key> = when (kind) {
        LayoutKind.KANA -> kanaKeys()
        LayoutKind.ALPHA -> alphaKeys()
        LayoutKind.NUMBER -> numberKeys()
    }

    private fun f(a: Action, c: Int, r: Int) = Key(KeySpec.Func(a), r, c)

    private fun flick(center: String, left: String? = null, up: String? = null, right: String? = null, down: String? = null) =
        buildMap {
            put(Flick.CENTER, center)
            left?.let { put(Flick.LEFT, it) }
            up?.let { put(Flick.UP, it) }
            right?.let { put(Flick.RIGHT, it) }
            down?.let { put(Flick.DOWN, it) }
        }

    fun kanaKeys(): List<Key> {
        fun k(key: KanaKey, label: String, c: Int, r: Int) = Key(KeySpec.Kana(key, label), r, c)
        return listOf(
            f(Action.SYMBOL, 0, 0), k(KanaTable.A, "あ", 1, 0), k(KanaTable.KA, "か", 2, 0), k(KanaTable.SA, "さ", 3, 0), f(Action.BACKSPACE, 4, 0),
            f(Action.LEFT, 0, 1), k(KanaTable.TA, "た", 1, 1), k(KanaTable.NA, "な", 2, 1), k(KanaTable.HA, "は", 3, 1), f(Action.RIGHT, 4, 1),
            f(Action.NUM_KANA, 0, 2), k(KanaTable.MA, "ま", 1, 2), k(KanaTable.YA, "や", 2, 2), k(KanaTable.RA, "ら", 3, 2), f(Action.SPACE_CONVERT, 4, 2),
            f(Action.MODE, 0, 3), f(Action.FACE_MOD, 1, 3), k(KanaTable.WA, "わ", 2, 3), k(KanaTable.PUNCT, "、。?!", 3, 3), f(Action.ENTER, 4, 3),
        )
    }

    /** 数字テンキー（Simeji と同じ配列）。下の段の @・0・# は左・上・右フリックで記号が入る。 */
    fun numberKeys(): List<Key> {
        fun d(c: Int, r: Int, digit: String) = Key(KeySpec.Text(flick(digit)), r, c)
        fun n(c: Int, r: Int, center: String, left: String, up: String, right: String) =
            Key(KeySpec.Text(flick(center, left, up, right)), r, c)
        fun g(c: Int, r: Int, ch: String) = Key(KeySpec.Text(flick(ch), funcStyle = true), r, c)
        return listOf(
            f(Action.SYMBOL, 0, 0), d(1, 0, "1"), d(2, 0, "2"), d(3, 0, "3"), f(Action.BACKSPACE, 4, 0),
            g(0, 1, ":"), d(1, 1, "4"), d(2, 1, "5"), d(3, 1, "6"), g(4, 1, "-"),
            f(Action.NUM_BACK, 0, 2), d(1, 2, "7"), d(2, 2, "8"), d(3, 2, "9"), f(Action.SPACE, 4, 2),
            f(Action.MODE, 0, 3), n(1, 3, "@", "&", "~", "…"), n(2, 3, "0", "+", "=", "%"), n(3, 3, "#", ".", "^", ","), f(Action.ENTER, 4, 3),
        )
    }

    /** 英字 QWERTY（Simeji と同じ配置）。小さい文字は上フリックか長押しで入る。 */
    fun alphaKeys(): List<Key> {
        val keys = mutableListOf<Key>()
        fun row(r: Int, start: Float, letters: String, ups: String) {
            for (i in letters.indices) {
                val spec = KeySpec.Text(flick(letters[i].toString(), up = ups[i].toString()), letter = letters[i].isLetter())
                keys += Key(spec, r, ux = start + i, uw = 1f)
            }
        }
        row(0, 0f, "qwertyuiop", "1234567890")
        row(1, 0f, "asdfghjkl\"", "@#%'*+-_[]")
        keys += Key(KeySpec.Func(Action.SHIFT), 2, ux = 0f, uw = 1.5f)
        row(2, 1.5f, "zxcvbnm", "/():;~^")
        keys += Key(KeySpec.Func(Action.BACKSPACE), 2, ux = 8.5f, uw = 1.5f)
        keys += Key(KeySpec.Func(Action.MODE), 3, ux = 0f, uw = 1.5f)
        keys += Key(KeySpec.Func(Action.NUMBER), 3, ux = 1.5f, uw = 1.5f)
        keys += Key(KeySpec.Text(flick(",", up = "!")), 3, ux = 3f, uw = 1f)
        keys += Key(KeySpec.Func(Action.SPACE), 3, ux = 4f, uw = 3f)
        keys += Key(KeySpec.Text(flick(".", up = "?")), 3, ux = 7f, uw = 1f)
        keys += Key(KeySpec.Func(Action.ENTER), 3, ux = 8f, uw = 2f)
        return keys
    }

    /** 横向きの かな・数字 で、空いた部分のいちばん上の段に並べる A B C D（⇧ に関係なくいつも大文字）。 */
    fun quickKeys(): List<Key> = QUICK_LETTERS.mapIndexed { i, c -> Key(KeySpec.Text(flick(c.toString())), 0, i) }

    /**
     * 専用キー（A B C D）の左端の x 座標と幅。空きが狭くて置けないときは null。
     * 分割のときは「記号」の列のとなり、まとめて中央のときは左の空きの左端から並べる。
     */
    fun quickColumns(width: Float, layout: LandscapeLayout, shortSide: Float): Pair<FloatArray, Float>? {
        val n = QUICK_LETTERS.length
        val (xs, colW) = columns(width, true, layout, shortSide)
        val space = if (layout == LandscapeLayout.CENTER) xs[0] else width - COLS * colW
        val w = minOf(colW, space / n)
        if (w < colW * QUICK_MIN_RATIO) return null
        val left = when (layout) {
            LandscapeLayout.SPLIT_RIGHT -> colW
            LandscapeLayout.SPLIT_LEFT -> xs[0] - n * w
            LandscapeLayout.CENTER -> 0f
        }
        return FloatArray(n) { left + it * w } to w
    }

    /**
     * 5列の格子（かな・数字）で、各列の左端の x 座標と列の幅を返す。
     *
     * @param shortSide 画面の短い辺の長さ（px）
     */
    fun columns(width: Float, landscape: Boolean, layout: LandscapeLayout, shortSide: Float): Pair<FloatArray, Float> {
        if (!landscape) {
            val w = width / COLS
            return FloatArray(COLS) { it * w } to w
        }
        val w = minOf(width / COLS, shortSide * LANDSCAPE_COL_RATIO)
        val xs = when (layout) {
            // 左端に「記号・←・123・あA」の列、右端に かな3列＋右の機能キー列
            LandscapeLayout.SPLIT_RIGHT -> FloatArray(COLS) { c -> if (c == 0) 0f else width - (COLS - c) * w }
            // 左右反転：左端に かな3列＋機能キー列、右端に「記号…」の列
            LandscapeLayout.SPLIT_LEFT -> FloatArray(COLS) { c -> if (c == 0) width - w else (c - 1) * w }
            LandscapeLayout.CENTER -> {
                val left = (width - COLS * w) / 2
                FloatArray(COLS) { c -> left + c * w }
            }
        }
        return xs to w
    }
}
