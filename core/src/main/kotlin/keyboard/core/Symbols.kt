package keyboard.core

/** 記号パネルのカテゴリ。 */
class SymbolCategory(val name: String, val items: List<String>)

object Symbols {
    private fun split(s: String) = s.split(' ').filter { it.isNotEmpty() }

    /** 「最近」タブに、まだ何も使っていないときに出す記号。 */
    val defaultRecent: List<String> = split("、 。 ！ ？ ・ ー 〜 … 「 」 （ ） ♪ ☆ → ※")

    val categories: List<SymbolCategory> = listOf(
        SymbolCategory("全角", split("、 。 ， ． ・ ： ； ？ ！ ゛ ゜ ー 〜 … ‥ ＿ ／ ＼ ｜ ＠ ＃ ＄ ％ ＆ ＊ ＋ － ＝ ＜ ＞ ＾ ｀ ＇ ＂ 々 〆 〃 仝")),
        SymbolCategory("半角", split("! ? @ # $ % & * ( ) - _ = + [ ] { } ; : ' \" , . / \\ | ~ ^ ` < >")),
        SymbolCategory("括弧", split("「 」 『 』 （ ） 【 】 〔 〕 ［ ］ ｛ ｝ 〈 〉 《 》 “ ” ‘ ’ ( ) [ ] { } < >")),
        SymbolCategory("矢印・図形", split("→ ← ↑ ↓ ⇒ ⇔ ↗ ↘ ↙ ↖ ○ ● ◎ △ ▲ ▽ ▼ □ ■ ◇ ◆ ☆ ★ ♪ ♫ ♡ ♥ ♢ ♤ ♧ ※ 〒 ✓ ✕")),
        SymbolCategory("数学・単位", split("＋ － × ÷ ± ＝ ≠ ≒ ≦ ≧ ＜ ＞ ∞ ∴ ∵ √ ∑ ° ℃ ％ ‰ ¥ ＄ € £ ¢ ㎜ ㎝ ㎞ ㎎ ㎏ ㎡ ㏄ № ℡")),
    )

    /** 最近使った記号のリストに s を足す（先頭に入れ、重複を除き、max 件まで）。 */
    fun pushRecent(recent: List<String>, s: String, max: Int = 32): List<String> =
        (listOf(s) + recent.filter { it != s }).take(max)
}
