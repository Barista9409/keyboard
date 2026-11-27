package keyboard.app

import android.graphics.RectF
import keyboard.core.KanaKey
import keyboard.core.KanaTable

/** 機能キーの種類。 */
enum class Action {
    SYMBOL,

    /** ← */
    LEFT,

    /** → */
    RIGHT,

    /** 入力していないとき「123」、入力中は「カナ」 */
    NUM_KANA,

    /** あA */
    MODE,

    /** 入力していないとき「^_^」、入力中は「小゛゜」 */
    FACE_MOD,
    BACKSPACE,

    /** 入力していないとき「空白」、入力中は「変換」 */
    SPACE_CONVERT,
    ENTER,
}

sealed class KeySpec {
    class Kana(val key: KanaKey, val label: String) : KeySpec()
    class Func(val action: Action) : KeySpec()
}

class Key(val spec: KeySpec, val col: Int, val row: Int) {
    /** 描画する範囲。 */
    val rect = RectF()

    /** タッチを受け付ける範囲（キーの間のすき間も含む）。 */
    val hit = RectF()
}

/** 横向きのときの配置。 */
enum class LandscapeLayout { SPLIT_RIGHT, SPLIT_LEFT, CENTER }

object KeyLayout {
    const val COLS = 5
    const val ROWS = 4

    /** 縦向き：キー部分の高さ（画面の高さに対する割合）。 */
    const val PORTRAIT_HEIGHT_RATIO = 0.26f

    /** 横向き：キー部分の高さ（画面の高さに対する割合）。 */
    const val LANDSCAPE_HEIGHT_RATIO = 0.47f

    /** 横向き：1列の幅（画面の短い辺に対する割合）。縦向きのキーとほぼ同じ実寸。 */
    const val LANDSCAPE_COL_RATIO = 0.21f

    fun kanaKeys(): List<Key> {
        fun k(key: KanaKey, label: String, c: Int, r: Int) = Key(KeySpec.Kana(key, label), c, r)
        fun f(a: Action, c: Int, r: Int) = Key(KeySpec.Func(a), c, r)
        return listOf(
            f(Action.SYMBOL, 0, 0), k(KanaTable.A, "あ", 1, 0), k(KanaTable.KA, "か", 2, 0), k(KanaTable.SA, "さ", 3, 0), f(Action.BACKSPACE, 4, 0),
            f(Action.LEFT, 0, 1), k(KanaTable.TA, "た", 1, 1), k(KanaTable.NA, "な", 2, 1), k(KanaTable.HA, "は", 3, 1), f(Action.RIGHT, 4, 1),
            f(Action.NUM_KANA, 0, 2), k(KanaTable.MA, "ま", 1, 2), k(KanaTable.YA, "や", 2, 2), k(KanaTable.RA, "ら", 3, 2), f(Action.SPACE_CONVERT, 4, 2),
            f(Action.MODE, 0, 3), f(Action.FACE_MOD, 1, 3), k(KanaTable.WA, "わ", 2, 3), k(KanaTable.PUNCT, "、。?!", 3, 3), f(Action.ENTER, 4, 3),
        )
    }

    /**
     * 各列の左端の x 座標と列の幅を返す。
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
