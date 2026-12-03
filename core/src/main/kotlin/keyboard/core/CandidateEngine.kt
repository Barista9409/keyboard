package keyboard.core

/**
 * 変換候補。
 * @param readingLength この候補が使う読みの長さ。入力より短いときは、確定した後に残りの読みが入力中のまま残る
 * @param words 学習に使う語の並び
 */
data class Candidate(
    val surface: String,
    val readingLength: Int,
    val kind: Kind,
    val words: List<Word> = emptyList(),
) {
    enum class Kind { HISTORY, CONVERSION, WORD, PREDICTION, USER, KAOMOJI, SYMBOL, DATE, EMOJI, ENGLISH, TYPO, NEXT, SHRINK, EXTEND, SEGMENT, HIRAGANA, KATAKANA }
}

/**
 * 入力中の読みから候補を並べる。
 * 並び順：覚えた表記 → 文全体の変換 → 読みが同じ語（ここまでの3つの後ろに よく使う顔文字を3つ）→ 予測 → ユーザー辞書
 * → 顔文字の残り → 前の部分だけの変換 → ひらがな・カタカナ
 */
class CandidateEngine(
    /** システム辞書（Mozc）。まだ読み込めていなければ null。 */
    var system: BinaryDictionary? = null,
    val history: UserHistory = UserHistory(),
    var userDictionary: UserDictionary = UserDictionary(),
) {
    private var userLexicon: Lexicon = userDictionary.normalLexicon()

    /** 記号の変換（読み → 記号）。「、」→ 、，・、「かっこ」→ （）「」… */
    var symbols: Map<String, List<String>> = emptyMap()

    /** 次の言葉の予測（確定したあとに出す）。 */
    val next = NextWord()

    /** 確定したあとに出す「次の言葉」の候補。予測変換がオフなら出さない。 */
    fun nextCandidates(prev: String): List<Candidate> =
        if (!predictionEnabled) emptyList()
        else next.predict(prev, learningEnabled).map { Candidate(it, 0, Candidate.Kind.NEXT) }.filter { visible(it) }

    /** 候補を消す：学習から消し、これからは出さない。 */
    fun block(surface: String) {
        history.removeSurface(surface)
        blocked += surface
    }

    /** 続けて確定した言葉を覚える（次の言葉の予測に使う）。 */
    fun learnNext(prev: String, surface: String) {
        if (learningEnabled) next.record(prev, surface)
    }

    /**
     * 文全体の変換の「別の案」：いちばん良い並びの語を1つずつ、同じ読みの別の語に入れ替えた文。
     * AI（zenz）にどれが自然か選んでもらうための候補（箸／橋、精度／制度 など）。
     */
    fun sentenceAlternatives(input: String, base: List<Word>? = null, perWord: Int = 3, limit: Int = 16): List<List<Word>> {
        val best = base ?: bestPath(input)
        if (best.isEmpty()) return emptyList()
        val lex = lexicons()
        val out = ArrayList<List<Word>>()
        out += best
        for (i in best.indices) {
            val w = best[i]
            val others = lex.flatMap { it.lookup(w.reading) }.sortedBy { standalone(it) }
                .distinctBy { it.surface }.filter { it.surface != w.surface }.take(perWord)
            for (o in others) out += best.toMutableList().also { it[i] = o }
        }
        // 文全体を1つにまとめた変換（文脈のデータなし）も入れる
        return out.distinctBy { l -> l.joinToString("") { it.surface } }.take(limit)
    }

    /**
     * 読みが「数＋名詞1語」のときの候補（漢数字・アラビア数字）。いちきょうか → 一教科・1教科。
     * 数の読みは辞書の「数」の語で、名詞は一般の名詞か助数詞。
     */
    private fun numberNounCandidates(input: String, lex: List<Lexicon>): List<Candidate> {
        val n = input.length
        for (len in minOf(n - 2, 10) downTo 1) {
            val nums = lex.flatMap { it.lookup(input.substring(0, len)) }.filter { it.lid in Converter.NUMBER_IDS }
            if (nums.isEmpty()) continue
            val nouns = lex.flatMap { it.lookup(input.substring(len)) }
                .filter { it.lid == Converter.UNKNOWN_ID || it.lid in COUNTER_IDS }
                .sortedBy { it.cost }.distinctBy { it.surface }.take(1)
            if (nouns.isEmpty()) continue
            val kanji = nums.filter { it.lid == KANJI_NUMBER_ID }.minByOrNull { it.cost }
            val arabic = nums.filter { it.lid == ARABIC_ID }.minByOrNull { it.cost }
            return nouns.flatMap { noun -> listOfNotNull(kanji, arabic).map { num -> listOf(num, noun) } }
                .map { Candidate(it.joinToString("") { w -> w.surface }, n, Candidate.Kind.CONVERSION, it) }
        }
        return emptyList()
    }

    /** 語の並びのコスト（文の始まり・終わりとのつながりを含む）。 */
    private fun pathCost(words: List<Word>): Int {
        val c = system ?: return words.sumOf { it.cost }
        var t = 0
        var rid = 0
        for (w in words) {
            t += c.cost(rid, w.lid) + w.cost
            rid = w.rid
        }
        return t + c.cost(rid, 0)
    }

    /** 文の中の数を、アラビア数字 ↔ 漢数字 に入れ替えた並び（入れ替えられる数がなければ null）。 */
    private fun numberStyleVariant(path: List<Word>, lex: List<Lexicon>): List<Word>? {
        var changed = false
        val out = path.map { w ->
            if (w.lid !in Converter.NUMBER_IDS) return@map w
            val want = if (w.lid == ARABIC_ID) KANJI_NUMBER_ID else ARABIC_ID
            val o = lex.flatMap { it.lookup(w.reading) }.filter { it.lid == want }.minByOrNull { it.cost } ?: return@map w
            changed = true
            o
        }
        return out.takeIf { changed }
    }

    /** タイプミスの許容（1文字だけ違う読みの語も候補に出す）。 */
    var typoEnabled = true

    /** 候補から消した表記（長押しで消したもの。辞書の画面で戻せる）。 */
    val blocked: MutableSet<String> = LinkedHashSet()

    /** 変換に絵文字（🐱 や、絵文字の入った顔文字）を出すか。 */
    var emojiInConversion = false

    /** 出さない候補を除く（消した候補、オフのときは絵文字入り）。ひらがな・カタカナはいつも残す。 */
    private fun visible(c: Candidate): Boolean {
        if (c.kind == Candidate.Kind.HIRAGANA || c.kind == Candidate.Kind.KATAKANA ||
            c.kind == Candidate.Kind.SHRINK || c.kind == Candidate.Kind.EXTEND) return true
        if (c.surface in blocked) return false
        if (!emojiInConversion && hasEmoji(c.surface)) return false
        return true
    }

    /** 1文字だけ直した読みに当たる、よく使う語（コストの低い順）。 */
    private fun typoCandidates(input: String, lex: List<Lexicon>): List<Candidate> {
        val n = input.length
        val found = ArrayList<Pair<Word, Int>>()
        for ((v, penalty) in Typo.variants(input)) {
            val addsSmall = v.count { it in SMALL_VOWELS } > input.count { it in SMALL_VOWELS }
            for (l in lex) for (w in l.lookup(v).take(3)) {
                // ひらがなの小さい ぁぃぅぇぉ が入った表記は出さない（ありがとぅ などが出るだけなので。スマートフォン はよい）
                if (addsSmall && w.surface.any { it in SMALL_VOWELS }) continue
                // よく使う語に限る（語のコストで判断）。並べるのは文の始まり・終わりとのつながりも入れたコストで
                if (w.cost + penalty <= TYPO_MAX_COST) found += w to standalone(w) + penalty
            }
        }
        return found.sortedBy { it.second }.distinctBy { it.first.surface }.take(TYPO_LIMIT)
            .map { Candidate(it.first.surface, n, Candidate.Kind.TYPO, listOf(it.first)) }
    }

    /**
     * 最初の文節の読みの長さ。文全体の変換を語に分け、
     * 漢字やカタカナのない短い語（は・に・です など）は前の語にくっつける（今日｜は → 今日は）。
     */
    fun firstSegmentLength(input: String): Int {
        val path = bestPath(input)
        if (path.isEmpty()) return input.length
        return segments(path).first().sumOf { it.reading.length }.coerceIn(1, input.length)
    }

    /**
     * 語の並びを文節に分ける。品詞で決める（Mozc の id.def）：
     * 助詞・助動詞・接尾・非自立の語は前の語にくっつけ、接頭詞のあとの語はその接頭詞にくっつける。
     * 例：今日｜は｜いい｜天気｜です → 今日は｜いい｜天気です
     */
    fun segments(path: List<Word>): List<List<Word>> {
        val out = ArrayList<MutableList<Word>>()
        for (w in path) {
            val prev = out.lastOrNull()?.lastOrNull()
            // 前の文節が助詞などだけ（文の頭の「に」など）なら、次の語もそこにくっつける
            val onlyFunction = out.lastOrNull()?.all { Pos.isFunction(it.lid) || isFunctionWord(it) } == true
            val attach = prev != null && (Pos.isFunction(w.lid) || Pos.isPrefix(prev.rid) || isFunctionWord(w) || onlyFunction)
            if (attach) out.last() += w else out += mutableListOf(w)
        }
        return out
    }

    /** 辞書の品詞が分からない語（ユーザー辞書など）は、ひらがなの助詞・助動詞の表で判断する。 */
    private fun isFunctionWord(w: Word): Boolean = w.lid == Converter.UNKNOWN_ID && w.surface == w.reading && w.reading in FUNCTION_WORDS

    /** カタカナ語の英字表記（読み → 英字。あんどろいど → Android）。 */
    var english: Map<String, List<String>> = emptyMap()

    /** data/dictionary/katakana_en.tsv（読み<TAB>英字|英字…）を読む。 */
    fun loadKatakanaEnglish(tsv: String) {
        english = parseKatakanaEnglish(tsv)
    }

    /** 絵文字の変換（読み → 絵文字）。 */
    var emoji: Map<String, List<String>> = emptyMap()

    /** 日付・時刻の変換に使う今の時刻（テストで差し替える）。 */
    var clock: () -> java.time.LocalDateTime = { java.time.LocalDateTime.now() }

    /** data/dictionary/symbol.tsv（記号<TAB>読み）を読む。 */
    fun loadSymbols(tsv: String) {
        val m = LinkedHashMap<String, MutableList<String>>()
        for (line in tsv.lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val c = line.split('\t')
            if (c.size < 2) continue
            for (r in c[1].split(' ').filter { it.isNotEmpty() }) m.getOrPut(r) { ArrayList() }.add(c[0])
        }
        symbols = m
    }

    /** ユーザー辞書を変えたら呼ぶ。 */
    fun userDictionaryChanged() {
        userDictionary.invalidate()
        refreshUserLexicon()
    }

    /** 変換に使う「通常」グループの語を作り直す（索引は消さない）。 */
    fun refreshUserLexicon() {
        userLexicon = userDictionary.normalLexicon()
    }

    /** 変換学習。オフのときは覚えず、覚えた内容も使わない。 */
    var learningEnabled = true

    /** 予測変換（読みの続きを予測した候補）。オフのときは出さない。 */
    var predictionEnabled = true

    /** 1語だけで文になるときのコスト（語のコスト＋文の始まり・終わりとのつながり）。派し より 橋 を前に。 */
    private fun standalone(w: Word): Int {
        val c = system ?: return w.cost
        return w.cost + c.cost(0, w.lid) + c.cost(w.rid, 0)
    }

    private fun lexicons(): List<Lexicon> = listOfNotNull(system, userLexicon, history.takeIf { learningEnabled })

    /** 文脈のデータ（一緒に使われやすい言葉）。 */
    var context: ContextModel? = null

    /** 自分が続けて確定した語の組み合わせ（学習）。 */
    val pairs = UserPairs()

    /**
     * 入力欄のカーソルの前の文（確定済み）。変換の最初の語との組み合わせを見るのに使う。
     * キーボード側が入力のたびに入れる。
     */
    var leftContext: String = ""

    /** 直前に確定した最後の語（続けて確定した組み合わせを覚えるため）。 */
    private var lastWord: String? = null

    /** カーソルを動かしたなど、前の文とのつながりが切れたときに呼ぶ。 */
    fun resetContext() {
        lastWord = null
    }

    private val converter: Converter?
        get() = system?.let { sys -> Converter({ lexicons() }, sys, context, pairs.takeIf { learningEnabled }) }

    /** いちばん良い語の並び（入力欄の前の文も見る）。 */
    fun bestPath(input: String, left: String = leftContext): List<Word> = converter?.bestPath(input, left).orEmpty()

    fun candidates(input: String): List<Candidate> {
        if (input.isEmpty()) return emptyList()
        val n = input.length
        val out = LinkedHashMap<Pair<String, Int>, Candidate>()
        fun add(c: Candidate) {
            if (c.surface.isNotEmpty()) out.putIfAbsent(c.surface to c.readingLength, c)
        }
        val lex = lexicons()
        val wordFor = { surface: String -> lex.firstNotNullOfOrNull { l -> l.lookup(input).firstOrNull { it.surface == surface } } }

        // 1. 覚えた表記
        if (learningEnabled) for (s in history.recent(input)) add(Candidate(s, n, Candidate.Kind.HISTORY, listOfNotNull(wordFor(s))))

        // 2. 文全体の変換
        val conv = converter
        val best = conv?.bestPath(input, leftContext).orEmpty()
        // 数＋名詞（いち＋きょうか → 一教科・1教科）。文全体の変換が数で始まっていなければ、いちばん前に出す
        val counted = numberNounCandidates(input, lex)
        val startsWithNumber = best.firstOrNull()?.lid in Converter.NUMBER_IDS
        // 比べる相手は、数の品詞で始まる語（読みの怪しい 一橋家 など）を除いた1語
        val plainExact = lex.flatMap { it.lookup(input) }.filter { it.lid !in Converter.NUMBER_IDS }
        val exactBest = plainExact.minOfOrNull { standalone(it) } ?: Int.MAX_VALUE
        if (!startsWithNumber && counted.isNotEmpty()) {
            // 「五教科」のように数で始まる1語が辞書にあり、ほかの同じ読みの語よりよく使うなら、それを先に
            val numeric = plainExact.filter { it.surface.first() in NUMERALS }.minByOrNull { standalone(it) }
            if (numeric != null && standalone(numeric) <= exactBest) add(Candidate(numeric.surface, n, Candidate.Kind.WORD, listOf(numeric)))
            if (pathCost(counted.first().words) < exactBest) counted.forEach { add(it) }
        }
        if (best.isNotEmpty()) {
            add(Candidate(best.joinToString("") { it.surface }, n, Candidate.Kind.CONVERSION, best))
            // 数の書き方を変えた案（1教科 ↔ 一教科）
            numberStyleVariant(best, lex)?.let { add(Candidate(it.joinToString("") { w -> w.surface }, n, Candidate.Kind.CONVERSION, it)) }
        }

        // 3. 読みが同じ語（上位）
        val exact = lex.flatMap { it.lookup(input) }.sortedBy { standalone(it) }.distinctBy { it.surface }
        exact.take(3).forEach { add(Candidate(it.surface, n, Candidate.Kind.WORD, listOf(it))) }

        // 顔文字（よく使う順に少しだけ前に出す。候補バーをスクロールしなくても見えるように）
        val kaomoji = userDictionary.kaomojiFor(input)
        val syms = symbols[input].orEmpty()
        val dates = DateWords.candidates(input, clock())
        val emojis = if (emojiInConversion) emoji[input].orEmpty() else emptyList()
        val englishWords = english[input].orEmpty()
        val front = out.size.coerceAtMost(KAOMOJI_AFTER)
        if (kaomoji.isNotEmpty() || syms.isNotEmpty() || dates.isNotEmpty() || emojis.isNotEmpty() || englishWords.isNotEmpty()) {
            // すでに並んだ候補のうち前の KAOMOJI_AFTER 個の後ろに、記号（「、」→ ・，、「かっこ」→ 「」（）…）と顔文字を差し込む
            val head = out.values.take(front)
            val tail = out.values.drop(front)
            out.clear()
            head.forEach { add(it) }
            dates.forEach { add(Candidate(it, n, Candidate.Kind.DATE)) }
            englishWords.forEach { add(Candidate(it, n, Candidate.Kind.ENGLISH)) }
            syms.forEach { add(Candidate(it, n, Candidate.Kind.SYMBOL)) }
            emojis.take(EMOJI_FRONT).forEach { add(Candidate(it, n, Candidate.Kind.EMOJI)) }
            kaomoji.take(KAOMOJI_FRONT).forEach { add(Candidate(it, n, Candidate.Kind.KAOMOJI)) }
            tail.forEach { add(it) }
        }

        // 4. 予測（覚えた語を先に）
        // 長すぎる予測（曲名のような長い語句、前に確定した長い文）は出さない
        fun shortEnough(w: Word) = w.surface.length <= MAX_PREDICT_SURFACE && w.reading.length <= n + MAX_PREDICT_EXTRA &&
            !PHRASE.containsMatchIn(w.surface) && !(w.lid == PROPER_GENERAL_ID && w.surface.length >= 5)
        if (learningEnabled && predictionEnabled) {
            for (w in history.recentPrefix(input, 20).filter { shortEnough(it) }.take(5)) {
                add(Candidate(w.surface, n, Candidate.Kind.PREDICTION, listOf(w.copy(reading = w.reading))))
            }
        }
        if (predictionEnabled) {
            val predicted = (system?.predict(input, PREDICT_LIMIT * 3).orEmpty().filter { shortEnough(it) }.take(PREDICT_LIMIT) +
                userLexicon.predict(input, 5)).sortedBy { it.cost }
            predicted.forEach { add(Candidate(it.surface, n, Candidate.Kind.PREDICTION, listOf(it))) }
        }

        // タイプミスを直した語。打った読みに当たる語がないときは、文全体の変換のすぐ後ろに出す
        if (typoEnabled && n >= TYPO_MIN_LENGTH) {
            val typos = typoCandidates(input, lex)
            if (typos.isNotEmpty()) {
                if (exact.isEmpty() && userLexicon.lookup(input).isEmpty()) {
                    val head = out.values.take(1)
                    val tail = out.values.drop(1)
                    out.clear()
                    head.forEach { add(it) }
                    typos.take(TYPO_FRONT).forEach { add(it) }
                    tail.forEach { add(it) }
                    typos.drop(TYPO_FRONT).forEach { add(it) }
                } else {
                    typos.forEach { add(it) }
                }
            }
        }

        // 数＋名詞（前に出さなかったとき）
        counted.forEach { add(it) }

        // 5. ユーザー辞書（通常）
        userLexicon.lookup(input).forEach { add(Candidate(it.surface, n, Candidate.Kind.USER, listOf(it))) }

        // 6. 絵文字・顔文字の残り
        emojis.drop(EMOJI_FRONT).take(EMOJI_LIMIT).forEach { add(Candidate(it, n, Candidate.Kind.EMOJI)) }
        kaomoji.forEach { add(Candidate(it, n, Candidate.Kind.KAOMOJI)) }

        // 読みが同じ語の残り
        exact.drop(3).take(30).forEach { add(Candidate(it.surface, n, Candidate.Kind.WORD, listOf(it))) }

        // 7. 前の部分だけの変換（文全体の変換の最初の語の長さから順に）
        if (conv != null && n > 1) {
            val firstLen = firstSegmentLength(input)
            val lengths = (listOf(firstLen) + (minOf(n - 1, Converter.MAX_WORD_LENGTH) downTo 1)).distinct().filter { it in 1 until n }
            var count = 0
            for (len in lengths) {
                val r = input.substring(0, len)
                for (w in lex.flatMap { it.lookup(r) }.sortedBy { it.cost }.distinctBy { it.surface }.take(SEGMENT_PER_LENGTH)) {
                    add(Candidate(w.surface, len, Candidate.Kind.SEGMENT, listOf(w)))
                    if (++count >= SEGMENT_LIMIT) break
                }
                if (count >= SEGMENT_LIMIT) break
            }
        }

        // 8. ひらがな・カタカナ
        add(Candidate(input, n, Candidate.Kind.HIRAGANA))
        add(Candidate(KanaConvert.toKatakana(input), n, Candidate.Kind.KATAKANA))
        return out.values.filter { visible(it) }
    }

    /**
     * 文節の区切り直し：読みの前から len 文字だけを変換した候補。
     * 選ぶと、残りの読みは入力中のまま残る。
     */
    fun segmentCandidates(input: String, len: Int): List<Candidate> {
        val n = len.coerceIn(1, input.length)
        val r = input.substring(0, n)
        val out = LinkedHashMap<String, Candidate>()
        fun add(c: Candidate) {
            if (c.surface.isNotEmpty()) out.putIfAbsent(c.surface, c)
        }
        val lex = lexicons()
        val words = lex.flatMap { it.lookup(r) }.sortedBy { standalone(it) }.distinctBy { it.surface }
        if (learningEnabled) for (s in history.recent(r)) add(Candidate(s, n, Candidate.Kind.HISTORY, listOfNotNull(words.firstOrNull { it.surface == s })))
        words.take(1).forEach { add(Candidate(it.surface, n, Candidate.Kind.WORD, listOf(it))) }
        val best = bestPath(r)
        if (best.isNotEmpty()) add(Candidate(best.joinToString("") { it.surface }, n, Candidate.Kind.CONVERSION, best))
        words.drop(1).take(40).forEach { add(Candidate(it.surface, n, Candidate.Kind.WORD, listOf(it))) }
        DateWords.candidates(r, clock()).forEach { add(Candidate(it, n, Candidate.Kind.DATE)) }
        english[r].orEmpty().forEach { add(Candidate(it, n, Candidate.Kind.ENGLISH)) }
        symbols[r].orEmpty().forEach { add(Candidate(it, n, Candidate.Kind.SYMBOL)) }
        emoji[r].orEmpty().take(EMOJI_LIMIT).forEach { add(Candidate(it, n, Candidate.Kind.EMOJI)) }
        add(Candidate(r, n, Candidate.Kind.HIRAGANA))
        add(Candidate(KanaConvert.toKatakana(r), n, Candidate.Kind.KATAKANA))
        return out.values.filter { visible(it) }
    }

    /** 候補を確定したときに呼ぶ（学習する）。 */
    fun learn(input: String, c: Candidate) {
        if (!learningEnabled) return
        when (c.kind) {
            Candidate.Kind.KAOMOJI -> userDictionary.used(c.surface, DictGroup.KAOMOJI)
            // 日付は毎日変わるので覚えない。絵文字も読みが広いので覚えない
            Candidate.Kind.DATE, Candidate.Kind.EMOJI, Candidate.Kind.NEXT -> Unit
            // タイプミスを直した語は、打った読みで覚える（次から同じ打ち方でも前に出る）
            Candidate.Kind.TYPO -> c.words.firstOrNull()?.let {
                history.record(Word(input.substring(0, c.readingLength), it.surface, it.lid, it.rid, it.cost))
            }
            Candidate.Kind.HIRAGANA, Candidate.Kind.KATAKANA ->
                history.record(Word(input.substring(0, c.readingLength), c.surface, Converter.UNKNOWN_ID, Converter.UNKNOWN_ID, 5000))
            else -> {
                if (c.kind == Candidate.Kind.USER) userDictionary.used(c.surface, DictGroup.NORMAL)
                // 文全体なら、文全体の表記と、語ごとの表記の両方を覚える
                val reading = input.substring(0, c.readingLength)
                val first = c.words.firstOrNull()
                // 文全体の表記を覚えるのは短いものだけ（長い文が予測に出てこないように）
                if ((c.words.size > 1 || first == null || first.reading != reading) && reading.length <= MAX_LEARN_SENTENCE) {
                    history.record(Word(reading, c.surface, first?.lid ?: Converter.UNKNOWN_ID, c.words.lastOrNull()?.rid ?: Converter.UNKNOWN_ID, c.words.sumOf { it.cost }.coerceAtMost(30000)))
                }
                c.words.forEach { history.record(it) }
            }
        }
        learnPairs(c)
    }

    /** 続けて確定した語の組み合わせを覚える（直前に確定した語 → この候補の語 → …）。 */
    private fun learnPairs(c: Candidate) {
        val words = c.words.map { it.surface }.ifEmpty { listOf(c.surface) }
        if (c.kind in NO_PAIR_KINDS) {
            lastWord = null
            return
        }
        var prev = lastWord
        for (w in words) {
            if (prev != null) pairs.record(prev, w)
            prev = w
        }
        lastWord = prev
    }

    companion object {
        /** katakana_en.tsv を読み → 英字の表に（重いので裏のスレッドで呼ぶ）。 */
        fun parseKatakanaEnglish(tsv: String): Map<String, List<String>> {
            val m = HashMap<String, List<String>>()
            for (line in tsv.lineSequence()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val i = line.indexOf('\t')
                if (i <= 0) continue
                m[line.substring(0, i)] = line.substring(i + 1).split('|').filter { it.isNotEmpty() }
            }
            return m
        }

        private const val PREDICT_LIMIT = 10

        /** 組み合わせを覚えない候補（日付・絵文字・顔文字・記号・次の言葉）。 */
        private val NO_PAIR_KINDS = setOf(
            Candidate.Kind.DATE, Candidate.Kind.EMOJI, Candidate.Kind.KAOMOJI, Candidate.Kind.SYMBOL, Candidate.Kind.NEXT,
        )

        /** 絵文字（サロゲートペアの絵文字・異体字セレクタ付き）が入っているか。★♪ のような記号は含めない。 */
        fun hasEmoji(s: String): Boolean {
            var i = 0
            while (i < s.length) {
                val cp = s.codePointAt(i)
                if (cp in 0x1F000..0x1FAFF || cp == 0xFE0F || cp in 0x1F1E6..0x1F1FF) return true
                i += Character.charCount(cp)
            }
            return false
        }

        /** 予測に出す語の長さの上限（表記の文字数）と、打った読みより何文字長い読みまでか。 */
        private const val MAX_PREDICT_SURFACE = 10
        private const val MAX_PREDICT_EXTRA = 6

        /** 文全体の表記を覚える読みの長さの上限。 */
        const val MAX_LEARN_SENTENCE = 12

        /** 「二十四時間の情事」のような、助詞で語をつないだ長い語句（題名など）。 */
        private val PHRASE = Regex("""[^ぁ-ゖ][のをがとにへ][^ぁ-ゖ].{2,}|.{2,}[^ぁ-ゖ][のをがとにへ][^ぁ-ゖ]""")

        /** 固有名詞・一般（番組名・商品名など。長いものは予測に出さない）。 */
        private const val PROPER_GENERAL_ID = 1920
        private const val ARABIC_ID = 2044
        private const val KANJI_NUMBER_ID = 2046

        /** 助数詞の品詞ID（Mozc の id.def：名詞,接尾,助数詞）。 */
        private val COUNTER_IDS = 2011..2019

        private const val NUMERALS = "0123456789一二三四五六七八九十百千万壱弐参"

        /** タイプミスを直すのは何文字以上か、前に出す数・全部の数、よく使う語に限るためのコストの上限。 */
        private const val TYPO_MIN_LENGTH = 3
        private const val SMALL_VOWELS = "ぁぃぅぇぉ"
        private const val TYPO_FRONT = 2
        private const val TYPO_LIMIT = 5
        private const val TYPO_MAX_COST = 10000

        /** 前の語にくっつけて1つの文節にする語（助詞・助動詞など）。 */
        private val FUNCTION_WORDS = (
            "は が を に で と も の へ や か ね よ な わ ぞ さ から まで より って けど けれど だけ しか など ほど くらい ぐらい " +
                "ので のに ても でも ては では には とは へは からは までは にも でも とも のは のが のを のも " +
                "だ です でした でしょう ます まし ませ ません た て ない なかっ たい たく れる られる せる させる う よう " +
                "ば だろう らしい みたい"
            ).split(' ').filter { it.isNotEmpty() }.toSet()

        /** 顔文字を何個目の候補の後ろに出すか、そこに何個出すか。 */
        private const val KAOMOJI_AFTER = 3
        private const val KAOMOJI_FRONT = 3
        private const val EMOJI_FRONT = 2
        private const val EMOJI_LIMIT = 20
        private const val SEGMENT_PER_LENGTH = 6
        private const val SEGMENT_LIMIT = 40
    }
}
