package keyboard.core

/**
 * 絵文字（data/dictionary/emoji.tsv：絵文字<TAB>グループ<TAB>読み）。
 * パネルのグループ分けと、読みからの変換に使う。
 */
class EmojiData(tsv: String) {
    /** グループ名と絵文字（Unicode の並び）。 */
    val groups: List<Pair<String, List<String>>>

    /** 読み → 絵文字（読みの少ない＝意味がはっきりした絵文字から）。 */
    val byReading: Map<String, List<String>>

    init {
        val g = LinkedHashMap<String, MutableList<String>>()
        val r = HashMap<String, MutableList<Pair<String, Int>>>()
        for (line in tsv.lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val c = line.split('\t')
            if (c.size < 2) continue
            g.getOrPut(c[1]) { ArrayList() }.add(c[0])
            val readings = c.getOrNull(2).orEmpty().split(' ').filter { it.isNotEmpty() }
            for (y in readings) r.getOrPut(y) { ArrayList() }.add(c[0] to readings.size)
        }
        groups = g.map { it.key to it.value }
        byReading = r.mapValues { (_, v) -> v.sortedBy { it.second }.map { it.first } }
    }

    companion object {
        /** パネルのタブの見出し（グループの代表の絵文字）。 */
        val GROUP_ICONS = mapOf(
            "顔" to "😀", "人" to "👋", "動物" to "🐶", "食べ物" to "🍙", "旅行" to "🚗",
            "活動" to "⚽", "物" to "💡", "記号" to "❤️", "旗" to "🏁",
        )
    }
}
