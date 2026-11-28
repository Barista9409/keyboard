package keyboard.core

/**
 * かな漢字変換（ビタビ探索）。
 * 入力の各位置から辞書を引いて語の並び（ラティス）を作り、
 * 「語のコスト＋品詞の接続コスト」の合計がいちばん小さい並びを選ぶ。
 */
class Converter(
    private val lexicons: () -> List<Lexicon>,
    private val connection: Connection,
) {
    private class Node(val word: Word, val start: Int, val end: Int) {
        var total = Int.MAX_VALUE
        var prev: Node? = null
    }

    /** いちばん良い語の並び。辞書にない部分はひらがなのまま1文字ずつ入る。 */
    fun bestPath(input: String): List<Word> {
        val n = input.length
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
                    for (p in ends[i]) {
                        val t = p.total + connection.cost(p.word.rid, w.lid) + w.cost
                        if (t < node.total) {
                            node.total = t
                            node.prev = p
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

    companion object {
        /** 1語の読みの長さの上限。 */
        const val MAX_WORD_LENGTH = 24

        /** 1つの読みからラティスに入れる語の数の上限（速さのため）。 */
        private const val PER_READING = 30

        /** 名詞・一般の品詞ID（辞書にない文字・ユーザー辞書の語に使う）。 */
        const val UNKNOWN_ID = 1851
        private const val UNKNOWN_COST = 12000
    }
}
