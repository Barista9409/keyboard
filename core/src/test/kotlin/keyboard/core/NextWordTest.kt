package keyboard.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NextWordTest {
    @Test
    fun builtinAndLearned() {
        val n = NextWord()
        assertEquals("ございます", n.predict("ありがとう").first())
        assertEquals("ございます", n.predict("本当にありがとう").first()) // 終わりで合わせる
        n.record("ありがとう", "ね")
        n.record("ありがとう", "ね")
        assertEquals("ね", n.predict("ありがとう").first())
        assertEquals("ございます", n.predict("ありがとう", useLearned = false).first())
        val copy = NextWord().apply { load(n.serialize()) }
        assertEquals("ね", copy.predict("ありがとう").first())
        assertTrue(n.predict("ねこ").isEmpty())
    }

    @Test
    fun composerSetAndSegmentFallback() {
        val c = Composer()
        c.set("きょう")
        assertEquals("きょう", c.text)
        // システム辞書がないときは全体を1文節とみなす
        assertEquals(7, CandidateEngine(userDictionary = UserDictionary()).firstSegmentLength("きょうはいしゃ"))
        val e = CandidateEngine(userDictionary = UserDictionary())
        e.predictionEnabled = false
        assertTrue(e.nextCandidates("ありがとう").isEmpty())
    }

    @Test
    fun longSentencesAreNotPredicted() {
        val h = UserHistory()
        h.record(Word("きょうはいいてんきですねほんとうに", "今日はいい天気ですね本当に", Converter.UNKNOWN_ID, Converter.UNKNOWN_ID, 100))
        h.record(Word("きょうと", "京都", Converter.UNKNOWN_ID, Converter.UNKNOWN_ID, 100))
        val e = CandidateEngine(history = h, userDictionary = UserDictionary())
        val c = e.candidates("きょう").map { it.surface }
        assertTrue("京都" in c)
        assertTrue("今日はいい天気ですね本当に" !in c)
        assertEquals(1, h.removeLong(CandidateEngine.MAX_LEARN_SENTENCE))
    }

    @Test
    fun blockAndEmojiFilter() {
        val h = UserHistory()
        h.record(Word("ねこ", "猫", Converter.UNKNOWN_ID, Converter.UNKNOWN_ID, 100))
        val e = CandidateEngine(history = h, userDictionary = UserDictionary())
        e.emoji = mapOf("ねこ" to listOf("🐱"))
        assertTrue("🐱" !in e.candidates("ねこ").map { it.surface }) // 既定は絵文字を出さない
        e.emojiInConversion = true
        assertTrue("🐱" in e.candidates("ねこ").map { it.surface })
        e.block("猫")
        assertTrue("猫" !in e.candidates("ねこ").map { it.surface })
        assertTrue(h.list().isEmpty()) // 学習からも消える
        assertTrue(CandidateEngine.hasEmoji("(^^)🌸") && !CandidateEngine.hasEmoji("★♪(^^)"))
    }

    @Test
    fun removeReadingIsSaved() {
        val d = UserDictionary()
        d.loadBuiltinKaomoji("# x\n(^^)\tわら にこ\t笑\tx\n")
        d.add("山田", listOf("やまだ", "にこ"), DictGroup.NORMAL)
        assertEquals(2, d.removeReading("にこ"))
        val d2 = UserDictionary().apply {
            loadBuiltinKaomoji("# x\n(^^)\tわら にこ\t笑\tx\n")
            loadUserData(d.serialize())
        }
        assertTrue(d2.kaomojiFor("にこ").isEmpty())
        assertEquals(listOf("(^^)"), d2.kaomojiFor("わら"))
        assertEquals(listOf("やまだ"), d2.find("山田", DictGroup.NORMAL)!!.readings)
    }

    @Test
    fun resetKaomojiKeepsNormalWords() {
        val tsv = "# x\n(^^)\tわら\t\tx\n"
        val d = UserDictionary().apply { loadBuiltinKaomoji(tsv) }
        d.add("山田", listOf("やまだ"), DictGroup.NORMAL)
        d.add("(T_T)", listOf("えーん"), DictGroup.KAOMOJI)
        d.find("(^^)", DictGroup.KAOMOJI)!!.hidden = true
        d.resetKaomoji()
        assertTrue(d.find("(T_T)", DictGroup.KAOMOJI) == null)
        assertTrue(d.find("山田", DictGroup.NORMAL) != null)
        assertEquals(listOf("(^^)"), d.kaomojiFor("わら"))
    }

    @Test
    fun deleteBuiltinIsSaved() {
        val tsv = "# x\n(^^)\tわら\t笑\tx\n(T_T)\tえーん\t悲\tx\n"
        val d = UserDictionary().apply { loadBuiltinKaomoji(tsv) }
        d.delete(d.find("(^^)", DictGroup.KAOMOJI)!!)
        val d2 = UserDictionary().apply { loadBuiltinKaomoji(tsv); loadUserData(d.serialize()) }
        assertTrue(d2.find("(^^)", DictGroup.KAOMOJI) == null)
        assertTrue(d2.find("(T_T)", DictGroup.KAOMOJI) != null)
    }

    @Test
    fun userPairsSaved() {
        val p = UserPairs()
        p.record("会議", "資料")
        p.record("会議", "資料")
        assertTrue(p.bonus("会議", "資料") > p.bonus("会議", "試料"))
        val q = UserPairs().apply { load(p.serialize()) }
        assertEquals(2, q.count("会議", "資料"))
    }
}
