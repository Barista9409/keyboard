package keyboard.core

/**
 * 学習データ。確定した「読み → 表記」を覚え、次から上に出す。
 * 変換（ラティス）にもコストを下げた語として入るので、文の途中でも覚えた表記が選ばれやすくなる。
 */
class UserHistory(private val max: Int = 3000) : Lexicon {
    private class Entry(val reading: String, val surface: String, val lid: Int, val rid: Int, val cost: Int, var count: Int, var last: Long)

    private val entries = LinkedHashMap<String, Entry>()
    private var clock = 0L

    val size: Int get() = entries.size

    private fun key(reading: String, surface: String) = "$reading\t$surface"

    fun record(word: Word) {
        if (word.reading.isEmpty() || word.surface.isEmpty()) return
        val e = entries.getOrPut(key(word.reading, word.surface)) {
            Entry(word.reading, word.surface, word.lid, word.rid, word.cost, 0, 0)
        }
        e.count++
        e.last = ++clock
        if (entries.size > max) {
            entries.values.minByOrNull { it.last }?.let { entries.remove(key(it.reading, it.surface)) }
        }
    }

    /** 読みがちょうど reading の覚えた表記（最近使った順）。 */
    fun recent(reading: String): List<String> =
        entries.values.filter { it.reading == reading }.sortedByDescending { it.last }.map { it.surface }

    /** 読みが prefix で始まる覚えた語（最近使った順）。 */
    fun recentPrefix(prefix: String, limit: Int): List<Word> =
        entries.values.filter { it.reading.length > prefix.length && it.reading.startsWith(prefix) }
            .sortedByDescending { it.last }
            .take(limit)
            .map { it.toWord() }

    private fun Entry.toWord() = Word(reading, surface, lid, rid, maxOf(0, cost - BONUS - minOf(count, 10) * 100))

    override fun lookup(reading: String): List<Word> =
        entries.values.filter { it.reading == reading }.map { it.toWord() }.sortedBy { it.cost }

    fun clear() {
        entries.clear()
    }

    /** 覚えた表記の一覧（読み・表記・使った回数）。最近使った順。 */
    fun list(): List<Triple<String, String, Int>> =
        entries.values.sortedByDescending { it.last }.map { Triple(it.reading, it.surface, it.count) }

    /** 覚えた表記を1つ消す。 */
    fun remove(reading: String, surface: String): Boolean = entries.remove(key(reading, surface)) != null

    /** 表記が surface の覚えたものを全部消す。 */
    fun removeSurface(surface: String): Int {
        val keys = entries.filterValues { it.surface == surface }.keys.toList()
        keys.forEach { entries.remove(it) }
        return keys.size
    }

    /** 読みが maxReading 文字より長い覚えた表記（前に確定した長い文）を消す。消した数を返す。 */
    fun removeLong(maxReading: Int): Int {
        val keys = entries.filterValues { it.reading.length > maxReading }.keys.toList()
        keys.forEach { entries.remove(it) }
        return keys.size
    }

    /** 保存用の文字列（1行1語）。 */
    fun serialize(): String = buildString {
        for (e in entries.values.sortedBy { it.last }) {
            append(listOf(e.reading, e.surface, e.lid, e.rid, e.cost, e.count).joinToString("\t") { Tsv.escape(it.toString()) })
            append('\n')
        }
    }

    fun load(text: String) {
        entries.clear()
        clock = 0
        for (line in text.lineSequence()) {
            val c = line.split('\t').map { Tsv.unescape(it) }
            if (c.size < 6) continue
            val e = Entry(c[0], c[1], c[2].toIntOrNull() ?: continue, c[3].toIntOrNull() ?: continue, c[4].toIntOrNull() ?: continue, c[5].toIntOrNull() ?: 1, ++clock)
            entries[key(e.reading, e.surface)] = e
        }
    }

    companion object {
        /** 覚えた語のコストをどれだけ下げるか。 */
        private const val BONUS = 2500
    }
}

/** タブ区切りの保存形式で、タブ・改行・\ を逃がす。 */
object Tsv {
    fun escape(s: String): String = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    fun unescape(s: String): String {
        if ('\\' !in s) return s
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
