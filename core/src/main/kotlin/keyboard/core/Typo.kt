package keyboard.core

/**
 * タイプミスの許容。12キーで起きやすい打ち間違いを1文字だけ直した読みを作る。
 * - 同じキーのほかの文字（フリックの向きの間違い：か ↔ き・く・け・こ）
 * - 濁点・半濁点・小さい字の付け忘れ・付けすぎ（は ↔ ば・ぱ、つ ↔ っ）
 * - のばす音「ー」の付け忘れ・付けすぎ
 */
object Typo {
    private val groups: List<String> = listOf(
        "あいうえおぁぃぅぇぉゔ", "かきくけこがぎぐげご", "さしすせそざじずぜぞ", "たちつてとだぢづでどっ",
        "なにぬねの", "はひふへほばびぶべぼぱぴぷぺぽ", "まみむめも", "やゆよゃゅょ", "らりるれろ", "わをんゎー",
    )

    private val groupOf: Map<Char, String> = buildMap { for (g in groups) for (c in g) put(c, g) }

    /** 濁点・小さい字の違いだけ（同じキーのほかの文字より起きやすい）。 */
    private val modifierGroups: Map<Char, String> = buildMap {
        for (g in listOf("あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ", "かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ",
            "ただ", "ちぢ", "つっづ", "てで", "とど", "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ", "やゃ", "ゆゅ", "よょ", "わゎ")) {
            for (c in g) put(c, g)
        }
    }

    /**
     * 1文字だけ直した読みと、その「ありえなさ」（コストに足す値）。
     * 濁点・小さい字の違いは軽く、同じキーのほかの文字は重く、ーの抜けは中くらい。
     */
    fun variants(reading: String): List<Pair<String, Int>> {
        val out = LinkedHashMap<String, Int>()
        fun add(s: String, penalty: Int) {
            if (s != reading && s.isNotEmpty()) out[s] = minOf(out[s] ?: Int.MAX_VALUE, penalty)
        }
        for (i in reading.indices) {
            val c = reading[i]
            val head = reading.substring(0, i)
            val tail = reading.substring(i + 1)
            modifierGroups[c]?.forEach { add(head + it + tail, MODIFIER_PENALTY) }
            groupOf[c]?.forEach { if (modifierGroups[c]?.contains(it) != true) add(head + it + tail, SAME_KEY_PENALTY) }
            if (c == 'ー') add(head + tail, LONG_PENALTY)
            if (i > 0 && c != 'ー' && reading[i - 1] != 'ー') add(head + "ー" + reading.substring(i), LONG_PENALTY)
        }
        if (reading.isNotEmpty() && reading.last() != 'ー') add(reading + "ー", LONG_PENALTY)
        return out.map { it.key to it.value }
    }

    const val MODIFIER_PENALTY = 1500
    const val SAME_KEY_PENALTY = 3000
    const val LONG_PENALTY = 2000
}
