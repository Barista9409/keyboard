package keyboard.core

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DateEmojiSegmentTest {
    private val now = LocalDateTime.of(2026, 11, 28, 9, 5)

    @Test
    fun dates() {
        val today = DateWords.candidates("きょう", now)
        assertEquals("2026/11/28", today.first())
        assertTrue("11月28日(土)" in today)
        assertTrue("令和8年11月28日" in today)
        assertEquals("2026/11/29", DateWords.candidates("あした", now).first())
        assertEquals("9:05", DateWords.candidates("いま", now).first())
        assertEquals(listOf("2026年", "令和8年"), DateWords.candidates("ことし", now))
        assertTrue(DateWords.candidates("ねこ", now).isEmpty())
    }

    @Test
    fun emojiAndDateInCandidates() {
        val e = CandidateEngine(userDictionary = UserDictionary())
        e.clock = { now }
        val data = EmojiData("# x\n😺\t顔\tかお ねこ えがお\n🐱\t動物\tねこ\n🏁\t旗\t\n")
        assertEquals(listOf("🐱", "😺"), data.byReading["ねこ"])
        assertEquals(listOf("顔", "動物", "旗"), data.groups.map { it.first })
        e.emoji = data.byReading
        e.emojiInConversion = true
        val c = e.candidates("ねこ").map { it.surface }
        assertTrue("🐱" in c && "😺" in c)
        assertTrue("2026/11/28" in e.candidates("きょう").map { it.surface })
        e.loadKatakanaEnglish("# x\nあんどろいど\tAndroid|android\n")
        val a = e.candidates("あんどろいど").map { it.surface }
        assertTrue("Android" in a && "android" in a)
        assertTrue("Android" in e.segmentCandidates("あんどろいど", 6).map { it.surface })
    }

    @Test
    fun segments() {
        val d = UserDictionary()
        d.add("今日", listOf("きょう"), DictGroup.NORMAL)
        d.add("歯医者", listOf("はいしゃ"), DictGroup.NORMAL)
        val e = CandidateEngine(userDictionary = d)
        val s = e.segmentCandidates("きょうはいしゃ", 3)
        assertEquals("今日", s.first().surface)
        assertTrue(s.all { it.readingLength == 3 })
        assertTrue("きょう" in s.map { it.surface } && "キョウ" in s.map { it.surface })
        assertEquals("きょうは", e.segmentCandidates("きょうはいしゃ", 4).first { it.kind == Candidate.Kind.HIRAGANA }.surface)
    }
}
