package keyboard.core

import kotlin.math.ln
import kotlin.math.min

/**
 * 文脈のデータ：一緒に使われやすい言葉の組み合わせと回数（data/dictionary/context.tsv：語1<TAB>語2<TAB>回数）。
 * 変換のとき、この組み合わせになる並びのコストを下げる（箸で食べる・雨が降る など）。
 *
 * 何十万件もあるので、1つの文字列にまとめて並べ替え、二分探索で引く（メモリを使いすぎないように）。
 */
class ContextModel private constructor(
    private val text: String,
    private val starts: IntArray, // 各行の「語1<TAB>語2」の始まり
    private val ends: IntArray, // 「語1<TAB>語2」の終わり
    private val counts: IntArray,
) {
    val size: Int get() = starts.size

    fun count(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        val key = "$a\t$b"
        var lo = 0
        var hi = starts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = compare(mid, key)
            when {
                c < 0 -> lo = mid + 1
                c > 0 -> hi = mid - 1
                else -> return counts[mid]
            }
        }
        return 0
    }

    /** a のあとに b が来るときに下げるコスト。 */
    fun bonus(a: String, b: String): Int {
        val n = count(a, b)
        if (n <= 0) return 0
        return min(MAX_BONUS, BASE_BONUS + (PER_LOG * ln(n.toDouble())).toInt())
    }

    private fun compare(i: Int, key: String): Int {
        val s = starts[i]
        val len = ends[i] - s
        val n = min(len, key.length)
        for (k in 0 until n) {
            val d = text[s + k] - key[k]
            if (d != 0) return d
        }
        return len - key.length
    }

    companion object {
        var BASE_BONUS = 600
        var PER_LOG = 400.0
        var MAX_BONUS = 3000

        fun parse(tsv: String): ContextModel {
            val rows = ArrayList<Pair<String, Int>>()
            for (line in tsv.lineSequence()) {
                if (line.isEmpty() || line.startsWith("#")) continue
                val t = line.lastIndexOf('\t')
                if (t <= 0) continue
                rows += line.substring(0, t) to (line.substring(t + 1).toIntOrNull() ?: continue)
            }
            rows.sortWith { x, y -> x.first.compareTo(y.first) }
            val sb = StringBuilder()
            val starts = IntArray(rows.size)
            val ends = IntArray(rows.size)
            val counts = IntArray(rows.size)
            rows.forEachIndexed { i, (k, c) ->
                starts[i] = sb.length
                sb.append(k)
                ends[i] = sb.length
                counts[i] = c
            }
            return ContextModel(sb.toString(), starts, ends, counts)
        }
    }
}
