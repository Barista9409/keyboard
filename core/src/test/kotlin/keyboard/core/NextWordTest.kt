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
}
