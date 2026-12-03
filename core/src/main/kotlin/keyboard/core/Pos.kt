package keyboard.core

/**
 * 品詞ID（Mozc の id.def、コミット add20269）の分類。辞書のデータと同じコミットに合わせてある。
 * 辞書の版を変えたら、id.def から作り直す（tools/build_mozc_dict.py の MOZC_COMMIT と合わせる）。
 */
object Pos {
    /** 前の語にくっつく語：助詞・助動詞・動詞と形容詞の接尾／非自立・名詞の接尾／非自立。 */
    private val FUNCTION = arrayOf(29..576, 857..1840, 1936..2039, 2057..2390, 2473..2590)

    /** 接頭詞（あとの語がくっつく：お｜茶、ご｜連絡）。 */
    private val PREFIX = 2596..2642

    fun isFunction(id: Int): Boolean = FUNCTION.any { id in it }

    fun isPrefix(id: Int): Boolean = id in PREFIX
}
