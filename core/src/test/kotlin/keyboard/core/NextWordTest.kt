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
}
