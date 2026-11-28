package keyboard.core

/**
 * 次の言葉の予測。確定した言葉のあとに、続きそうな言葉を出す（例：ありがとう → ございます）。
 * - 最初から入っている組み合わせ（あいさつ・定型文）
 * - 続けて確定した組み合わせを覚えたもの（使った回数の多い順・最近の順）
 */
class NextWord(private val max: Int = 3000) {
    private class Entry(var count: Int, var last: Long)

    /** 前の言葉 → (次の言葉 → 回数) */
    private val learned = LinkedHashMap<String, LinkedHashMap<String, Entry>>()
    private var clock = 0L
    private var size = 0

    /** 覚える（前の言葉 prev のすぐあとに next を確定した）。 */
    fun record(prev: String, next: String) {
        if (prev.isEmpty() || next.isEmpty() || prev.length > MAX_LEN || next.length > MAX_LEN) return
        val m = learned.getOrPut(prev) { LinkedHashMap() }
        val e = m.getOrPut(next) { size++; Entry(0, 0) }
        e.count++
        e.last = ++clock
        if (size > max) dropOldest()
    }

    private fun dropOldest() {
        var oldest: Pair<String, String>? = null
        var t = Long.MAX_VALUE
        for ((p, m) in learned) for ((n, e) in m) if (e.last < t) { t = e.last; oldest = p to n }
        val (p, n) = oldest ?: return
        learned[p]?.remove(n)
        if (learned[p]?.isEmpty() == true) learned.remove(p)
        size--
    }

    /** prev のあとに出す候補（覚えたもの → 最初から入っているもの）。 */
    fun predict(prev: String, useLearned: Boolean = true, limit: Int = 8): List<String> {
        if (prev.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        if (useLearned) {
            learned[prev]?.entries?.sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.count }.thenByDescending { it.value.last })
                ?.forEach { out += it.key }
        }
        builtin(prev).forEach { out += it }
        return out.take(limit)
    }

    private fun builtin(prev: String): List<String> {
        BUILTIN[prev]?.let { return it }
        // 終わりの部分で合わせる（例：「本当にありがとう」→「ありがとう」の続き）
        for (len in minOf(prev.length - 1, 8) downTo 2) {
            BUILTIN[prev.substring(prev.length - len)]?.let { return it }
        }
        return emptyList()
    }

    fun clear() {
        learned.clear()
        size = 0
    }

    fun serialize(): String = buildString {
        val all = learned.flatMap { (p, m) -> m.map { (n, e) -> Triple(p, n, e) } }.sortedBy { it.third.last }
        for ((p, n, e) in all) {
            append(Tsv.escape(p)).append('\t').append(Tsv.escape(n)).append('\t').append(e.count).append('\n')
        }
    }

    fun load(text: String) {
        clear()
        clock = 0
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val c = line.split('\t')
            if (c.size < 3) continue
            val m = learned.getOrPut(Tsv.unescape(c[0])) { LinkedHashMap() }
            val e = m.getOrPut(Tsv.unescape(c[1])) { size++; Entry(0, 0) }
            e.count = c[2].toIntOrNull() ?: 1
            e.last = ++clock
        }
    }

    companion object {
        private const val MAX_LEN = 30

        private fun m(vararg pairs: Pair<String, String>) = pairs.associate { (k, v) -> k to v.split(' ') }

        /** 最初から入っている組み合わせ（前の言葉 → 続き）。 */
        val BUILTIN: Map<String, List<String>> = m(
            "ありがとう" to "ございます ございました",
            "おはよう" to "ございます",
            "よろしく" to "お願いします お願いいたします",
            "宜しく" to "お願いします お願いいたします",
            "お疲れ" to "様です さまです 様でした",
            "おつかれ" to "さまです さまでした",
            "お世話に" to "なっております なりました なります",
            "お願い" to "します いたします",
            "失礼" to "します いたします しました",
            "了解" to "です しました！ しました",
            "承知" to "しました いたしました",
            "かしこまり" to "ました",
            "お待ち" to "しております ください",
            "申し訳" to "ございません ありません",
            "すみません" to "でした 。",
            "ごめん" to "なさい ね",
            "おめでとう" to "ございます",
            "お大事に" to "してください",
            "いつも" to "ありがとうございます お世話になっております",
            "引き続き" to "よろしくお願いします",
            "今後とも" to "よろしくお願いいたします",
            "ご確認" to "ください お願いします よろしくお願いします",
            "ご検討" to "ください よろしくお願いします",
            "どうぞ" to "よろしくお願いします",
            "ちょっと" to "待って",
            "また" to "ね あとで 明日",
            "おやすみ" to "なさい",
            "いただき" to "ます",
            "ごちそう" to "さまでした",
            "行って" to "きます らっしゃい",
            "ただいま" to "！",
            "お帰り" to "なさい",
            "おかえり" to "なさい",
        )
    }
}
