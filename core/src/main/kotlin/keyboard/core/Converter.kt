package keyboard.core

/**
 * かな漢字変換（ビタビ探索）。
 * 入力の各位置から辞書を引いて語の並び（ラティス）を作り、
 * 「語のコスト＋品詞の接続コスト」の合計がいちばん小さい並びを選ぶ。
 */
class Converter(
    private val lexicons: () -> List<Lexicon>,
    private val connection: Connection,
    /** 文脈のデータ（一緒に使われやすい言葉）。なければ使わない。 */
    private val context: ContextModel? = null,
    /** 自分が続けて確定した語の組み合わせ。なければ使わない。 */
    private val userPairs: UserPairs? = null,
) {
    /** a のあとに b が来るときに下げるコスト（例文のデータ＋自分の組み合わせ）。 */
    private fun pairBonus(a: String, b: String): Int =
        (context?.bonus(a, b) ?: 0) + (userPairs?.bonus(a, b) ?: 0)

    /**
     * 入力欄のカーソルの前の文（確定済み）の終わりと、最初の語との組み合わせのボーナス。
     * 前の文の区切りは分からないので、終わりの何文字かを語とみなして試す（川に｜はし → 橋）。
     * 終わりのひらがな（助詞）は外した形も試す（川に → 川）。
     */
    private fun leftBonus(leftKeys: List<String>, w: Word): Int =
        leftKeys.maxOfOrNull { pairBonus(it, w.surface) } ?: 0

    private fun leftKeys(left: String): List<String> {
        if (left.isEmpty()) return emptyList()
        val keys = LinkedHashSet<String>()
        for (k in 1..minOf(8, left.length)) keys += left.takeLast(k)
        val content = left.trimEnd { it in '\u3041'..'\u309f' }
        if (content.isNotEmpty() && content.length >= left.length - 3) {
            for (k in 1..minOf(8, content.length)) keys += content.takeLast(k)
        }
        return keys.toList()
    }
    private class Node(val word: Word, val start: Int, val end: Int) {
        var total = Int.MAX_VALUE
        var prev: Node? = null

        /** この語までで、いちばん近い漢字・カタカナのある語（助詞を挟んだ組み合わせに使う）。 */
        var content: String? = null
    }

    /** いちばん良い語の並び。辞書にない部分はひらがなのまま1文字ずつ入る。 */
    fun bestPath(input: String, left: String = ""): List<Word> {
        val n = input.length
        val leftKeys = leftKeys(left)
        if (n == 0) return emptyList()
        val ends = Array(n + 1) { ArrayList<Node>() }
        val bos = Node(Word("", "", 0, 0, 0), 0, 0).apply { total = 0 }
        ends[0] += bos
        val lex = lexicons()
        for (i in 0 until n) {
            if (ends[i].isEmpty()) continue
            for (len in 1..minOf(MAX_WORD_LENGTH, n - i)) {
                val reading = input.substring(i, i + len)
                val words = lex.flatMap { it.lookup(reading).take(PER_READING) }.toMutableList()
                if (len == 1) words += Word(reading, reading, UNKNOWN_ID, UNKNOWN_ID, UNKNOWN_COST)
                for (w in words) {
                    val node = Node(w, i, i + len)
                    val isContent = hasContent(w.surface)
                    for (p in ends[i]) {
                        var t = p.total + connection.cost(p.word.rid, w.lid) + w.cost
                        // 数のすぐあとに「強化」「確認」のような動作の名詞（サ変名詞）は来にくい（1強化 → 1教科）
                        if (p.word.rid in NUMBER_IDS && w.lid == SAHEN_NOUN_ID) t += NUMBER_SAHEN_PENALTY
                        if (p !== bos) {
                            t -= pairBonus(p.word.surface, w.surface)
                            val pc = p.content
                            if (isContent && pc != null && pc != p.word.surface) t -= pairBonus(pc, w.surface)
                        } else if (leftKeys.isNotEmpty()) {
                            t -= leftBonus(leftKeys, w)
                        }
                        if (t < node.total) {
                            node.total = t
                            node.prev = p
                            node.content = if (isContent) w.surface else if (isHiragana(w.surface)) p.content else null
                        }
                    }
                    ends[i + len] += node
                }
            }
        }
        val last = ends[n].minByOrNull { it.total + connection.cost(it.word.rid, 0) } ?: return emptyList()
        val path = ArrayList<Word>()
        var cur: Node? = last
        while (cur != null && cur !== bos) {
            path += cur.word
            cur = cur.prev
        }
        return path.asReversed()
    }

    private fun hasContent(s: String) = s.any { it in '\u3400'..'\u9fff' || it in '\u30a1'..'\u30fa' || it == '々' }

    private fun isHiragana(s: String) = s.all { it in '\u3041'..'\u309f' || it == 'ー' }

    companion object {
        /** 1語の読みの長さの上限。 */
        const val MAX_WORD_LENGTH = 24

        /** 1つの読みからラティスに入れる語の数の上限（速さのため）。 */
        private const val PER_READING = 30

        /** 数（アラビア数字・漢数字）とサ変接続の名詞の品詞ID（Mozc の id.def）。 */
        val NUMBER_IDS = setOf(2044, 2046)
        const val SAHEN_NOUN_ID = 1841
        private const val NUMBER_SAHEN_PENALTY = 3000

        /** 名詞・一般の品詞ID（辞書にない文字・ユーザー辞書の語に使う）。 */
        const val UNKNOWN_ID = 1851
        private const val UNKNOWN_COST = 12000
    }
}
