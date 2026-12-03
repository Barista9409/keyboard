package keyboard.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConversionTest {
    private fun w(r: String, s: String, cost: Int, id: Int = 1) = Word(r, s, id, id, cost)

    private val small = MapLexicon(
        listOf(
            w("きょう", "今日", 100), w("きょう", "京", 300),
            w("は", "は", 50, id = 2), w("は", "葉", 400),
            w("いい", "良い", 200), w("いい", "いい", 150),
            w("てんき", "天気", 100), w("てん", "点", 300), w("き", "木", 300),
        ),
    )

    @Test
    fun viterbiPicksCheapestPath() {
        val conv = Converter({ listOf(small) }, Connection { _, _ -> 0 })
        assertEquals("今日はいい天気", conv.bestPath("きょうはいいてんき").joinToString("") { it.surface })
    }

    @Test
    fun unknownCharsStayAsIs() {
        val conv = Converter({ listOf(small) }, Connection { _, _ -> 0 })
        assertEquals("今日ぬ", conv.bestPath("きょうぬ").joinToString("") { it.surface })
    }

    @Test
    fun historyRaisesLearnedWord() {
        val h = UserHistory()
        h.record(w("きょう", "京", 300))
        assertEquals(listOf("京"), h.recent("きょう"))
        val conv = Converter({ listOf(small, h) }, Connection { _, _ -> 0 })
        assertEquals("京", conv.bestPath("きょう").single().surface)
        val h2 = UserHistory().apply { load(h.serialize()) }
        assertEquals(listOf("京"), h2.recent("きょう"))
    }

    @Test
    fun symbolsByReading() {
        val e = CandidateEngine(userDictionary = UserDictionary())
        e.loadSymbols("# x\n、\t、 てん\n・\tなかぐろ 、\n「」\tかっこ\n（）\tかっこ\n")
        assertEquals(listOf("、", "・"), e.candidates("、").filter { it.kind == Candidate.Kind.SYMBOL || it.surface == "、" }.map { it.surface }.distinct())
        assertTrue(e.candidates("かっこ").map { it.surface }.containsAll(listOf("「」", "（）")))
    }

    @Test
    fun learningOffNeitherLearnsNorUsesHistory() {
        val h = UserHistory().apply { record(w("きょう", "京", 300)) }
        val e = CandidateEngine(history = h, userDictionary = UserDictionary())
        assertEquals("京", e.candidates("きょう").first().surface)
        e.learningEnabled = false
        assertTrue("京" !in e.candidates("きょう").map { it.surface }) // 覚えた「京」を使わない
        e.learn("きょう", Candidate("今日", 3, Candidate.Kind.WORD, listOf(w("きょう", "今日", 100))))
        assertEquals(listOf("京"), h.recent("きょう")) // 覚えない
    }

    @Test
    fun userDictionaryGroupsKaomojiAndPersistence() {
        val d = UserDictionary()
        d.loadBuiltinKaomoji("# 顔文字\t読み\tカテゴリ\t出典\n(^^)\tにこ かおもじ\t笑\tmozc\n(T_T)\tえーん かおもじ\t悲\tmozc\n")
        d.add("山田", listOf("やまだ"), DictGroup.NORMAL)
        assertEquals(listOf("(^^)"), d.kaomojiFor("にこ"))
        assertEquals(listOf("感情/喜び", "感情/哀しみ"), d.kaomojiCategories)

        val tears = d.find("(T_T)", DictGroup.KAOMOJI)!!
        tears.favorite = true
        d.used("(^^)", DictGroup.KAOMOJI)
        d.used("(^^)", DictGroup.KAOMOJI)
        assertEquals(listOf("(T_T)", "(^^)"), d.frequentKaomoji())
        assertFalse(d.remove(tears)) // 最初から入っているものは消せない
        tears.hidden = true
        assertTrue(d.kaomojiFor("えーん").isEmpty())

        val saved = d.serialize()
        val d2 = UserDictionary().apply {
            loadBuiltinKaomoji("(^^)\tにこ かおもじ\t笑顔\tmozc\n(T_T)\tえーん かおもじ\t泣き\tmozc\n")
            loadUserData(saved)
        }
        assertEquals(2, d2.find("(^^)", DictGroup.KAOMOJI)!!.count)
        assertTrue(d2.find("(T_T)", DictGroup.KAOMOJI)!!.hidden)
        assertEquals(listOf("やまだ"), d2.find("山田", DictGroup.NORMAL)!!.readings)
    }

    @Test
    fun kaomojiReadingVariantsAndImportWithCommonReading() {
        val d = UserDictionary()
        assertEquals(2, d.import("ヽ(๑ὢ๑ヽ)\n٩( ᐖ )۶\n\n", DictGroup.KAOMOJI, "笑", extraReadings = listOf("うぇーい")))
        assertEquals(2, d.kaomojiFor("うぇーい").size)
        assertEquals(2, d.kaomojiFor("うえーい").size) // 小さい文字でも大きい文字でも引ける
    }

    @Test
    fun importAddsReadingsToExisting() {
        val d = UserDictionary()
        assertEquals(2, d.import("(｀・ω・´)\tきり しゃきーん\n(*´ω｀*)\n", DictGroup.KAOMOJI, "笑顔"))
        assertEquals(1, d.import("(｀・ω・´)\tどや", DictGroup.KAOMOJI))
        assertEquals(listOf("きり", "しゃきーん", "どや"), d.find("(｀・ω・´)", DictGroup.KAOMOJI)!!.readings)
        assertEquals("(｀・ω・´)\tきり しゃきーん どや\n(*´ω｀*)\t", d.export(DictGroup.KAOMOJI))
    }

    @Test
    fun engineWithoutSystemDictionaryStillOffersKanaAndKaomoji() {
        val d = UserDictionary().apply { loadBuiltinKaomoji("(^^)\tにこ\t笑顔\tmozc\n") }
        val e = CandidateEngine(userDictionary = d)
        val c = e.candidates("にこ").map { it.surface }
        assertEquals(listOf("(^^)", "にこ", "ニコ"), c)
    }

    /**
     * 実際の Mozc 辞書での確認。KEYBOARD_DICT に tools/build_mozc_dict.py で作った辞書のパスを入れたときだけ動く。
     */
    @Test
    fun realDictionary() {
        val path = System.getenv("KEYBOARD_DICT") ?: return
        val ch = RandomAccessFile(File(path), "r").channel
        val dict = BinaryDictionary(ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()))
        val engine = CandidateEngine(system = dict)
        val cases = mapOf(
            "きょうはいいてんきです" to "今日はいい天気です",
            "わたしのなまえはなかのです" to "私の名前は中野です",
            "ありがとうございます" to "ありがとうございます",
            "こーひーをのむ" to "コーヒーを飲む",
        )
        val t0 = System.nanoTime()
        for ((input, expected) in cases) {
            val list = engine.candidates(input)
            println("$input → ${list.take(8).joinToString(" / ") { it.surface }}")
            assertEquals(expected, list.first().surface, input)
        }
        // 「感じ変換」になっても、「漢字」を選べば次から「漢字変換」になる（学習）
        val kanji = engine.candidates("かんじへんかん").first { it.surface == "漢字" && it.readingLength == 3 }
        engine.learn("かんじへんかん", kanji)
        assertEquals("漢字変換", engine.candidates("かんじへんかん").first().surface)
        // 顔文字は前の方（4番目から）に出る
        val ud = UserDictionary().apply { loadBuiltinKaomoji("(^^)\tわら\t笑\tx\n(≧▽≦)\tわら\t笑\tx\n") }
        val e2 = CandidateEngine(system = dict, userDictionary = ud)
        assertEquals(3, e2.candidates("わら").indexOfFirst { it.kind == Candidate.Kind.KAOMOJI })
        // 数＋名詞（1強化・市強化 にしない）と、ふつうの語はそのまま
        for ((r, want) in listOf("いちきょうか" to "一教科", "ごきょうか" to "五教科", "いちだんらく" to "一段落", "にほん" to "日本", "いちば" to "市場")) {
            assertEquals(want, engine.candidates(r).first().surface, r)
        }
        // 入力欄の前の文を見る：「川に」のあとの「はし」は橋、「ご飯を食べる」の前なら箸
        val ctxEngine = CandidateEngine(system = dict).apply {
            context = ContextModel.parse(File("../data/dictionary/context.tsv").readText())
        }
        println("左の文脈「川に」→ " + ctxEngine.bestPath("はしがある", "川に").joinToString("") { it.surface })
        // 組み合わせの学習：一度「会議の資料」と確定すれば、次から「しりょう」は資料
        val learner = CandidateEngine(system = dict)
        learner.learn("かいぎ", learner.candidates("かいぎ").first { it.surface == "会議" })
        learner.learn("しりょう", learner.candidates("しりょう").first { it.surface == "試料" })
        assertEquals(1, learner.pairs.count("会議", "試料"))
        assertEquals("試料", learner.bestPath("しりょう", "会議").joinToString("") { it.surface })
        // 文節ごとの変換：分ける・移る・区切りを変える
        val ss = SegmentSession(engine, "わたしはがっこうにいきます", "")
        assertEquals(listOf("私は", "学校に", "行きます"), ss.segments.map { it.surface })
        assertTrue(ss.moveFocus(1))
        assertEquals("学校に", ss.focused.surface)
        assertTrue(ss.resize(-1)) // 学校｜に行きます
        assertEquals("がっこう", ss.reading(ss.focused))
        assertEquals("わたしはがっこうにいきます".length, ss.segments.sumOf { it.length })
        println("区切りを縮めた → " + ss.segments.joinToString("｜") { it.surface })
        // 区切りの初めの位置は文節（助詞までまとめる）
        assertEquals(4, engine.firstSegmentLength("きょうはいいてんきです")) // 今日は｜いい天気です
        assertEquals(4, engine.firstSegmentLength("わたしのなまえはなかのです")) // 私の｜名前は…
        println("予測「あり」→ " + engine.candidates("あり").filter { it.kind == Candidate.Kind.PREDICTION }.take(5).joinToString(" ") { it.surface })
        println("${cases.size} 文: ${(System.nanoTime() - t0) / 1_000_000} ms")
    }
}
