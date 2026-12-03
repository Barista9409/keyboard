package keyboard.core

/** 辞書のグループ。 */
enum class DictGroup(val label: String) { NORMAL("通常"), KAOMOJI("顔文字") }

/**
 * 辞書の1項目。
 * @param builtin 最初から入っている項目（削除はできず、非表示にできる）
 * @param readings 読み（複数可）
 */
class DictEntry(
    val word: String,
    var readings: List<String>,
    val group: DictGroup,
    var category: String,
    val builtin: Boolean,
    var hidden: Boolean = false,
    var count: Int = 0,
    var favorite: Boolean = false,
    val order: Long = 0,
) {
    /** 最初から入っていた読み（追加した読みと区別するため）。 */
    var builtinReadings: List<String> = if (builtin) readings else emptyList()
        internal set

    /** 最初の分類（変えたかどうかを保存するため）。 */
    var builtinCategory: String = if (builtin) category else ""
        internal set
}

/**
 * ユーザー辞書。顔文字も「顔文字」グループの単語として扱う。
 * - 最初から入っている顔文字は data/dictionary/kaomoji.tsv から読む
 * - 自分で登録した単語・顔文字、非表示・使った回数・お気に入り・追加した読みは別のファイルに保存する
 */
class UserDictionary {
    private val entries = ArrayList<DictEntry>()

    /** 完全に削除した、最初から入っている項目（「D」の行で保存する。読み込み直しても出さない）。 */
    private val deletedBuiltin = LinkedHashSet<String>()
    private var orderSeq = 0L

    /** 読み → 顔文字の索引（何万件あっても速く引けるように）。中身を変えたら invalidate() する。 */
    private var kaomojiIndex: Map<String, List<DictEntry>>? = null
    private var categoryCache: List<String>? = null

    /** 項目を外から書き換えたら呼ぶ（読み・非表示など）。 */
    fun invalidate() {
        kaomojiIndex = null
        categoryCache = null
    }

    private fun index(): Map<String, List<DictEntry>> = kaomojiIndex ?: HashMap<String, MutableList<DictEntry>>().also { m ->
        for (e in entries) {
            if (e.group != DictGroup.KAOMOJI) continue
            for (r in e.readings.map { normalizeReading(it) }.distinct()) m.getOrPut(r) { ArrayList() }.add(e)
        }
        kaomojiIndex = m
    }

    val all: List<DictEntry> get() = entries

    fun entries(group: DictGroup): List<DictEntry> = entries.filter { it.group == group }

    /** 顔文字のカテゴリ（パネルのタブの順）。 */
    val kaomojiCategories: List<String>
        get() = categoryCache ?: entries.asSequence().filter { it.group == DictGroup.KAOMOJI }.map { it.category }.distinct()
            .toList()
            .also { categoryCache = it }

    /** 最初から入っている顔文字（kaomoji.tsv：顔文字・読み・カテゴリ・出典）を読む。 */
    fun loadBuiltinKaomoji(tsv: String) {
        invalidate()
        entries.removeAll { it.builtin }
        for (line in tsv.lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val c = line.split('\t')
            if (c.size < 3) continue
            entries += DictEntry(c[0], c[1].split(' ').filter { it.isNotEmpty() }, DictGroup.KAOMOJI, "", builtin = true, order = orderSeq++)
        }
    }

    /** 自分で変えた内容（serialize() の文字列）を読む。最初から入っている顔文字を読んだ後に呼ぶ。 */
    fun loadUserData(text: String) {
        invalidate()
        entries.removeAll { !it.builtin }
        deletedBuiltin.clear()
        val builtin = entries.filter { it.builtin }.associateBy { it.word }
        for (line in text.lineSequence()) {
            val c = line.split('\t').map { Tsv.unescape(it) }
            when (c.firstOrNull()) {
                // 自分で登録した項目
                "W" -> if (c.size >= 9) {
                    entries += DictEntry(
                        word = c[1], readings = c[2].split(' ').filter { it.isNotEmpty() },
                        group = runCatching { DictGroup.valueOf(c[3]) }.getOrDefault(DictGroup.NORMAL),
                        category = if (c[3] == DictGroup.KAOMOJI.name) "" else c[4], builtin = false, hidden = c[5] == "1",
                        count = c[6].toIntOrNull() ?: 0, favorite = c[7] == "1",
                        order = c[8].toLongOrNull() ?: orderSeq++,
                    )
                }
                // 最初から入っている項目への変更
                // 完全に削除した最初からの項目
                "D" -> if (c.size >= 2) {
                    deletedBuiltin += c[1]
                    builtin[c[1]]?.let { entries.remove(it) }
                }
                "B" -> if (c.size >= 6) builtin[c[1]]?.let { e ->
                    val extra = c[2].split(' ').filter { it.isNotEmpty() }
                    // 7列目：外した最初からの読み
                    val removed = c.getOrNull(6).orEmpty().split(' ').filter { it.isNotEmpty() }.toSet()
                    e.readings = (e.builtinReadings.filter { it !in removed } + extra).distinct()
                    e.hidden = c[3] == "1"
                    e.count = c[4].toIntOrNull() ?: 0
                    e.favorite = c[5] == "1"
                }
            }
        }
        orderSeq = maxOf(orderSeq, (entries.maxOfOrNull { it.order } ?: 0) + 1)
    }

    fun serialize(): String = buildString {
        for (w in deletedBuiltin) append("D\t").append(Tsv.escape(w)).append('\n')
        for (e in entries) {
            val cols = if (e.builtin) {
                val extra = e.readings.filter { it !in e.builtinReadings }
                val removed = e.builtinReadings.filter { it !in e.readings }
                val cat = if (e.category != e.builtinCategory) e.category else ""
                if (!e.hidden && e.count == 0 && !e.favorite && extra.isEmpty() && removed.isEmpty() && cat.isEmpty()) continue
                listOf("B", e.word, extra.joinToString(" "), flag(e.hidden), e.count.toString(), flag(e.favorite), removed.joinToString(" "), cat)
            } else {
                listOf("W", e.word, e.readings.joinToString(" "), e.group.name, e.category, flag(e.hidden), e.count.toString(), flag(e.favorite), e.order.toString())
            }
            append(cols.joinToString("\t") { Tsv.escape(it) })
            append('\n')
        }
    }

    private fun flag(b: Boolean) = if (b) "1" else "0"

    fun add(word: String, readings: List<String>, group: DictGroup, category: String = ""): DictEntry {
        // 顔文字は分類しない
        val cat = if (group == DictGroup.KAOMOJI) "" else category
        val e = DictEntry(word, readings.filter { it.isNotBlank() }, group, cat, builtin = false, order = orderSeq++)
        entries += e
        invalidate()
        return e
    }

    /** 読み reading を、targets（なければ全部の項目）から外す。外した項目の数を返す。 */
    fun removeReading(reading: String, targets: Collection<DictEntry>? = null): Int {
        var n = 0
        for (e in targets ?: entries) {
            if (reading in e.readings) {
                e.readings = e.readings.filter { it != reading }
                n++
            }
        }
        if (n > 0) invalidate()
        return n
    }

    /** 自分で登録した項目を消す。最初から入っている項目は消せない（false）。 */
    fun remove(e: DictEntry): Boolean {
        if (e.builtin) return false
        invalidate()
        return entries.remove(e)
    }

    /**
     * 顔文字を最初の状態にする（自分で登録した顔文字を消し、最初からの顔文字の非表示・回数・お気に入り・読みの変更・削除を戻す）。
     * 「通常」の単語はさわらない。
     */
    fun resetKaomoji() {
        entries.removeAll { it.group == DictGroup.KAOMOJI && !it.builtin }
        deletedBuiltin.clear()
        for (e in entries) if (e.builtin) {
            e.hidden = false
            e.count = 0
            e.favorite = false
            e.readings = e.builtinReadings
            e.category = e.builtinCategory
        }
        invalidate()
    }

    /** 完全に削除する（最初から入っている項目も。一覧からも消え、戻せない）。 */
    fun delete(e: DictEntry) {
        if (e.builtin && e.group == DictGroup.KAOMOJI) deletedBuiltin += e.word
        entries.remove(e)
        invalidate()
    }

    fun find(word: String, group: DictGroup): DictEntry? = entries.firstOrNull { it.word == word && it.group == group }

    /**
     * 一括取り込み。1行1件で「表記<TAB>読み（スペース区切り）<TAB>カテゴリ」。読み・カテゴリは省略できる。
     * 「#」で始まる行は読み飛ばす。既にある項目は読みを足すだけ。取り込んだ件数を返す。
     */
    fun import(text: String, group: DictGroup, category: String = "", extraReadings: List<String> = emptyList()): Int {
        val index = HashMap<String, DictEntry>()
        entries.filter { it.group == group }.forEach { index[it.word] = it }
        var n = 0
        for (line in text.lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val parts = line.split('\t')
            val word = parts[0].trim()
            if (word.isEmpty()) continue
            val readings = (parts.getOrNull(1)?.split(' ', '　')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty() + extraReadings).distinct()
            val cat = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: category
            val existing = index[word]
            if (existing != null) {
                existing.readings = (existing.readings + readings).distinct()
            } else {
                index[word] = add(word, readings, group, cat)
            }
            n++
        }
        invalidate()
        return n
    }

    /** 書き出し（import と同じ形式）。 */
    fun export(group: DictGroup): String =
        entries(group).filter { !it.hidden }.joinToString("\n") { "${it.word}\t${it.readings.joinToString(" ")}" }

    /**
     * 英字キーボード用：「通常」グループで、読みが prefix で始まる単語（大文字・小文字は区別しない）。
     * 読みがちょうど同じもの → よく使うもの の順。
     */
    fun normalByReadingPrefix(prefix: String, limit: Int = 10): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val p = prefix.lowercase()
        return entries.asSequence()
            .filter { it.group == DictGroup.NORMAL && !it.hidden }
            .mapNotNull { e ->
                val rs = e.readings.map { it.lowercase() }
                when {
                    rs.any { it == p } -> e to 0
                    rs.any { it.startsWith(p) } -> e to 1
                    else -> null
                }
            }
            .sortedWith(compareBy<Pair<DictEntry, Int>> { it.second }.thenByDescending { it.first.count }.thenBy { it.first.order })
            .map { it.first.word }
            .distinct()
            .take(limit)
            .toList()
    }

    /** 使った回数をすべて 0 に戻す（お気に入りは残す）。 */
    fun resetCounts() {
        entries.forEach { it.count = 0 }
    }

    fun used(word: String, group: DictGroup) {
        find(word, group)?.let { it.count++ }
    }

    // ---- 変換・パネル用 ----

    /** 変換に使う「通常」グループの語（名詞として扱う）。 */
    fun normalLexicon(): Lexicon = MapLexicon(
        entries.asSequence().filter { it.group == DictGroup.NORMAL && !it.hidden }
            .flatMap { e -> e.readings.asSequence().map { r -> Word(r, e.word, Converter.UNKNOWN_ID, Converter.UNKNOWN_ID, USER_WORD_COST) } }
            .toList(),
    )

    /** 読みがちょうど reading の顔文字（お気に入り → よく使う順）。 */
    fun kaomojiFor(reading: String, limit: Int = 200): List<String> =
        index()[normalizeReading(reading)].orEmpty().asSequence()
            .filter { !it.hidden }
            .sortedWith(usageOrder)
            .take(limit)
            .map { it.word }
            .toList()

    /** 顔文字パネルの「よく使う」：お気に入りと使ったことのある顔文字。まだなければ笑顔の先頭から。 */
    fun frequentKaomoji(limit: Int = 60): List<String> {
        val used = entries.asSequence()
            .filter { it.group == DictGroup.KAOMOJI && !it.hidden && (it.favorite || it.count > 0) }
            .sortedWith(usageOrder)
            .take(limit)
            .map { it.word }
            .toList()
        return used.ifEmpty { kaomojiIn(kaomojiCategories.firstOrNull() ?: "").take(30) }
    }

    fun kaomojiIn(category: String): List<String> =
        entries.filter { it.group == DictGroup.KAOMOJI && !it.hidden && it.category == category }.map { it.word }

    companion object {
        private const val USER_WORD_COST = 2000

        private val SMALL_TO_LARGE = mapOf('ぁ' to 'あ', 'ぃ' to 'い', 'ぅ' to 'う', 'ぇ' to 'え', 'ぉ' to 'お', 'ゎ' to 'わ', '〜' to 'ー', '～' to 'ー')

        /** 顔文字の読みの揺れをそろえる（うぇーい と うえーい を同じに）。 */
        fun normalizeReading(r: String): String = buildString(r.length) { for (c in r) append(SMALL_TO_LARGE[c] ?: c) }
        private val usageOrder = compareByDescending<DictEntry> { it.favorite }.thenByDescending { it.count }.thenBy { it.order }
    }
}
