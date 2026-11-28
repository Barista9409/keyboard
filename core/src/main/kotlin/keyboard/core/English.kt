package keyboard.core

/**
 * 英字キーボードの予測変換。
 * 単語の一覧（よく使う順）から、打った文字で始まる単語を出す。確定した単語は覚えて上に出す。
 */
class EnglishEngine(words: List<Pair<String, Long>> = emptyList()) {
    /** 小文字の単語（アルファベット順）と回数。 */
    private var sorted: List<String> = emptyList()
    private var freq: Map<String, Long> = emptyMap()
    private val learned = LinkedHashMap<String, Int>()

    /** 学習。オフのときは覚えず、覚えた単語も使わない。 */
    var learningEnabled = true

    init {
        setWords(words)
    }

    fun setWords(words: List<Pair<String, Long>>) {
        freq = words.associate { (w, n) -> w.lowercase() to n }
        sorted = freq.keys.sorted()
    }

    /** en_words.tsv（単語<TAB>回数）を読む。 */
    fun loadTsv(text: String) {
        setWords(
            text.lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val c = line.split('\t')
                    c.getOrNull(1)?.toLongOrNull()?.let { c[0] to it }
                }.toList(),
        )
    }

    /**
     * 候補。最初は打ったそのまま、次に覚えた単語、次に一覧の単語（よく使う順）。
     * 打ち方に合わせて大文字にする（先頭が大文字なら先頭だけ、2文字以上すべて大文字なら全部）。
     */
    fun candidates(input: String, limit: Int = 12): List<String> {
        if (input.isEmpty()) return emptyList()
        val p = input.lowercase()
        val fromLearned = learned.entries.asSequence().filter { learningEnabled }
            .filter { it.key.startsWith(p) && it.key != p }
            .sortedByDescending { it.value }
            .map { it.key }
        val fromDict = dictPrefix(p).filter { it != p }
        val exactKnown = p in freq || (learningEnabled && p in learned)
        val words = buildList {
            add(input) // 打ったそのまま
            if (exactKnown && input != p) add(p)
            addAll(fromLearned.take(limit))
            addAll(fromDict.take(limit))
        }.map { adaptCase(it, input) }.distinct()
        return words.take(limit)
    }

    /** 一覧の単語で prefix で始まるもの（よく使う順）。 */
    private fun dictPrefix(prefix: String): Sequence<String> {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < prefix) lo = mid + 1 else hi = mid
        }
        val hits = ArrayList<String>()
        var i = lo
        while (i < sorted.size && sorted[i].startsWith(prefix) && hits.size < SCAN) {
            hits += sorted[i]
            i++
        }
        return hits.sortedByDescending { freq[it] ?: 0 }.asSequence()
    }

    private fun adaptCase(word: String, input: String): String = when {
        input.length >= 2 && input.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
        input.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase() }
        else -> word
    }

    /** 確定した単語を覚える。 */
    fun learn(word: String) {
        if (!learningEnabled) return
        val w = word.lowercase()
        if (w.length < 2 || !w.all { it.isLetter() || it == '\'' }) return
        learned[w] = (learned[w] ?: 0) + 1
        if (learned.size > MAX_LEARNED) learned.remove(learned.keys.first())
    }

    fun clearLearned() = learned.clear()

    fun serializeLearned(): String = learned.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    fun loadLearned(text: String) {
        learned.clear()
        for (line in text.lineSequence()) {
            val c = line.split('\t')
            val n = c.getOrNull(1)?.toIntOrNull() ?: continue
            learned[c[0]] = n
        }
    }

    companion object {
        private const val SCAN = 3000
        private const val MAX_LEARNED = 2000

        /** 単語の一部として予測の対象にする文字（英字とアポストロフィ）。 */
        fun isWordChar(s: String): Boolean = s.length == 1 && (s[0] in 'a'..'z' || s[0] in 'A'..'Z' || s[0] == '\'')
    }
}
