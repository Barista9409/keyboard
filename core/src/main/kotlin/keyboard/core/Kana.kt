package keyboard.core

/** フリックの方向。 */
enum class Flick { CENTER, LEFT, UP, RIGHT, DOWN }

/**
 * 12キーのかなキー1つ分。
 *
 * @param flick 方向ごとの文字（その方向に文字がなければ null）
 * @param toggle トグル入力で順番に切り替わる文字
 */
class KanaKey(
    val id: String,
    private val flick: Map<Flick, String>,
    val toggle: List<String>,
) {
    fun charFor(direction: Flick): String? = flick[direction]

    val center: String get() = flick.getValue(Flick.CENTER)

    companion object {
        /** 「あいうえお」のように中央・左・上・右・下の順で5文字並べた行から作る。 */
        fun row(id: String, chars: String, extraToggle: String = ""): KanaKey {
            val cs = chars.map { it.toString() }
            val flick = Flick.entries.zip(cs).toMap()
            return KanaKey(id, flick, cs + extraToggle.map { it.toString() })
        }
    }
}

object KanaTable {
    val A = KanaKey.row("a", "あいうえお", "ぁぃぅぇぉ")
    val KA = KanaKey.row("ka", "かきくけこ")
    val SA = KanaKey.row("sa", "さしすせそ")
    val TA = KanaKey.row("ta", "たちつてと", "っ")
    val NA = KanaKey.row("na", "なにぬねの")
    val HA = KanaKey.row("ha", "はひふへほ")
    val MA = KanaKey.row("ma", "まみむめも")
    val YA = KanaKey(
        "ya",
        mapOf(Flick.CENTER to "や", Flick.LEFT to "（", Flick.UP to "ゆ", Flick.RIGHT to "）", Flick.DOWN to "よ"),
        listOf("や", "ゆ", "よ", "ゃ", "ゅ", "ょ"),
    )
    val RA = KanaKey.row("ra", "らりるれろ")
    val WA = KanaKey(
        "wa",
        mapOf(Flick.CENTER to "わ", Flick.LEFT to "を", Flick.UP to "ん", Flick.RIGHT to "ー", Flick.DOWN to "〜"),
        listOf("わ", "を", "ん", "ゎ", "ー"),
    )
    val PUNCT = KanaKey(
        "punct",
        mapOf(Flick.CENTER to "、", Flick.LEFT to "。", Flick.UP to "？", Flick.RIGHT to "！", Flick.DOWN to "…"),
        listOf("、", "。", "？", "！", "…"),
    )

    /** 小文字・濁音・半濁音の切り替え順。 */
    private val modifierCycles: List<String> = listOf(
        "あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ",
        "かが", "きぎ", "くぐ", "けげ", "こご",
        "さざ", "しじ", "すず", "せぜ", "そぞ",
        "ただ", "ちぢ", "つっづ", "てで", "とど",
        "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ",
        "やゃ", "ゆゅ", "よょ", "わゎ",
    )

    private val modifierNext: Map<Char, Char> = buildMap {
        for (cycle in modifierCycles) {
            for (i in cycle.indices) put(cycle[i], cycle[(i + 1) % cycle.length])
        }
    }

    /** 小゛゜キーを押したときの次の文字。切り替えられない文字なら null。 */
    fun modify(c: Char): Char? = modifierNext[c]
}

object KanaConvert {
    /** ひらがなをカタカナにする（ひらがな以外はそのまま）。 */
    fun toKatakana(s: String): String = buildString(s.length) {
        for (c in s) append(if (c in 'ぁ'..'ゖ' || c == 'ゝ' || c == 'ゞ') c + 0x60 else c)
    }
}
