package keyboard.core

/**
 * 文節ごとの変換（長い文を文節に分けて、文節ごとに候補を選ぶ。Mozc・Google 日本語入力と同じ方式）。
 * - 最初は文全体のいちばん良い並びを文節に分け、それぞれの文節の第1候補にする
 * - 選んでいる文節（focus）を ← → で移り、空白で次の候補、候補をタップで決める
 * - 区切りは「縮める」「伸ばす」で変える（そのあとの文節は分け直す）
 */
class SegmentSession(private val engine: CandidateEngine, val input: String, private val left: String = engine.leftContext) {
    class Segment(val start: Int, val length: Int, val candidates: List<Candidate>) {
        var chosen = 0
        val surface: String get() = candidates.getOrNull(chosen)?.surface.orEmpty()
    }

    val segments = ArrayList<Segment>()
    var focus = 0
        private set

    init {
        build(0, null)
    }

    /** start から後ろを分け直す（focusLen があれば、start の文節はその長さにする）。 */
    private fun build(start: Int, focusLen: Int?) {
        while (segments.isNotEmpty() && segments.last().start >= start) segments.removeAt(segments.size - 1)
        var pos = start
        if (focusLen != null) {
            segments += makeSegment(pos, focusLen, null)
            pos += focusLen
        }
        if (pos < input.length) {
            val rest = input.substring(pos)
            val path = engine.bestPath(rest, leftOf(pos))
            for (group in engine.segments(path)) {
                val len = group.sumOf { it.reading.length }
                segments += makeSegment(pos, len, group)
                pos += len
            }
            // 辞書で引けず並びが足りないときは、残りを1つの文節に
            if (pos < input.length) segments += makeSegment(pos, input.length - pos, null)
        }
    }

    /** その文節より前の文（確定前の文節の表記＋入力欄の前の文）。 */
    private fun leftOf(pos: Int): String = left + segments.filter { it.start < pos }.joinToString("") { it.surface }

    private fun makeSegment(start: Int, len: Int, words: List<Word>?): Segment {
        val r = input.substring(start, start + len)
        val list = ArrayList<Candidate>()
        if (words != null && words.isNotEmpty()) list += Candidate(words.joinToString("") { it.surface }, len, Candidate.Kind.CONVERSION, words)
        for (c in engine.segmentCandidates(r, len)) if (list.none { it.surface == c.surface }) list += c
        return Segment(start, len, list)
    }

    val focused: Segment get() = segments[focus]

    fun reading(s: Segment): String = input.substring(s.start, s.start + s.length)

    /** 今の表記（全部の文節をつなげたもの）。 */
    fun text(): String = segments.joinToString("") { it.surface }

    /** 選んでいる文節の、表記の中での位置。 */
    fun focusRange(): IntRange {
        val before = segments.take(focus).sumOf { it.surface.length }
        return before until before + focused.surface.length
    }

    fun nextCandidate() {
        val s = focused
        if (s.candidates.isNotEmpty()) s.chosen = (s.chosen + 1) % s.candidates.size
    }

    fun choose(i: Int) {
        if (i in focused.candidates.indices) focused.chosen = i
    }

    fun moveFocus(delta: Int): Boolean {
        val f = (focus + delta).coerceIn(0, segments.size - 1)
        if (f == focus) return false
        focus = f
        return true
    }

    /** 選んでいる文節の区切りを動かす（delta：-1 で1文字縮める、+1 で1文字伸ばす）。 */
    fun resize(delta: Int): Boolean {
        val s = focused
        val len = s.length + delta
        if (len < 1 || s.start + len > input.length) return false
        build(s.start, len)
        return true
    }

    val isLast: Boolean get() = focus == segments.size - 1
}
