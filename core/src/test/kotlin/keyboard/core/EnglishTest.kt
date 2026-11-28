package keyboard.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnglishTest {
    private val e = EnglishEngine(listOf("the" to 100L, "there" to 50L, "then" to 70L, "thanks" to 60L, "hello" to 10L))

    @Test
    fun typedWordFirstThenFrequentWords() {
        assertEquals(listOf("th", "the", "then", "thanks", "there"), e.candidates("th"))
    }

    @Test
    fun followsCaseOfInput() {
        assertEquals(listOf("The", "Then", "There"), e.candidates("The"))
        assertEquals("THERE", e.candidates("THER")[1])
    }

    @Test
    fun learnedWordsComeFirst() {
        e.learn("there")
        e.learn("there")
        assertEquals("there", e.candidates("th")[1])
        val copy = EnglishEngine().apply { loadLearned(e.serializeLearned()) }
        assertTrue("there" in copy.candidates("th"))
    }

    @Test
    fun userDictionaryWordsByEnglishReading() {
        val d = UserDictionary()
        d.add("taro@example.com", listOf("mail"), DictGroup.NORMAL)
        d.add("Mail", listOf("ma"), DictGroup.NORMAL)
        d.add("やまだ", listOf("やまだ"), DictGroup.NORMAL)
        assertEquals(listOf("Mail", "taro@example.com"), d.normalByReadingPrefix("Ma"))
        assertEquals(listOf("taro@example.com"), d.normalByReadingPrefix("mai"))
    }

    @Test
    fun realWordList() {
        val f = File("../data/dictionary/en_words.tsv")
        if (!f.exists()) return
        val real = EnglishEngine().apply { loadTsv(f.readText()) }
        assertEquals(listOf("hel", "help", "hello", "hell"), real.candidates("hel").take(4))
    }
}
