package keyboard.core

import kotlin.math.ln
import kotlin.math.min

/**
 * 自分が続けて確定した語の組み合わせ（会議→資料）。変換のとき、この並びを強く選びやすくする。
 * 文脈のデータ（例文から作ったもの）より強く効く。自分の書き方に合っていく。
 */
class UserPairs(private val max: Int = 5000) {
    private val counts = LinkedHashMap<String, Int>(16, 0.75f, true) // 使った順（古いものから消す）

    val size: Int get() = counts.size

    fun record(a: String, b: String) {
        if (a.isEmpty() || b.isEmpty() || a.length > 20 || b.length > 20) return
        val k = "$a\t$b"
        counts[k] = (counts[k] ?: 0) + 1
        while (counts.size > max) counts.remove(counts.keys.first())
    }

    fun count(a: String, b: String): Int = counts["$a\t$b"] ?: 0

    /** a のあとに b が来るときに下げるコスト。 */
    fun bonus(a: String, b: String): Int {
        val n = count(a, b)
        if (n <= 0) return 0
        return min(MAX_BONUS, BASE + (PER_LOG * ln(n.toDouble())).toInt())
    }

    fun clear() = counts.clear()

    fun serialize(): String = buildString {
        for ((k, v) in counts) append(Tsv.escape(k.substringBefore('\t'))).append('\t')
            .append(Tsv.escape(k.substringAfter('\t'))).append('\t').append(v).append('\n')
    }

    fun load(text: String) {
        counts.clear()
        for (line in text.lineSequence()) {
            val c = line.split('\t')
            if (c.size < 3) continue
            counts["${Tsv.unescape(c[0])}\t${Tsv.unescape(c[1])}"] = c[2].toIntOrNull() ?: 1
        }
    }

    companion object {
        private const val BASE = 2500
        private const val PER_LOG = 600.0
        private const val MAX_BONUS = 5000
    }
}
