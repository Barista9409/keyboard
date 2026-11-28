package keyboard.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 辞書の1語。lid / rid は品詞の左ID・右ID、cost は小さいほど出やすい。 */
data class Word(
    val reading: String,
    val surface: String,
    val lid: Int,
    val rid: Int,
    val cost: Int,
)

/** 読みから語を引く辞書。 */
interface Lexicon {
    /** 読みがちょうど reading の語（コストの小さい順）。 */
    fun lookup(reading: String): List<Word>

    /** 読みが prefix で始まる語（予測候補。コストの小さい順に最大 limit 語）。 */
    fun predict(prefix: String, limit: Int): List<Word> = emptyList()
}

/** 品詞のつながりやすさ（前の語の右ID → 次の語の左ID）。 */
fun interface Connection {
    fun cost(rid: Int, lid: Int): Int
}

/**
 * tools/build_mozc_dict.py が作るバイナリ辞書（Mozc の辞書データ）を読む。
 * ファイルを丸ごとメモリに読まず、ByteBuffer（mmap）から必要なところだけ読む。
 */
class BinaryDictionary(buffer: ByteBuffer) : Lexicon, Connection {
    private val b: ByteBuffer = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)

    val idCount: Int
    val readingCount: Int
    val wordCount: Int
    private val matrixPos: Int
    private val rOffPos: Int
    private val rCharPos: Int
    private val eStartPos: Int
    private val lidPos: Int
    private val ridPos: Int
    private val costPos: Int
    private val sOffPos: Int
    private val sCharPos: Int

    init {
        val magic = ByteArray(8)
        b.position(0)
        b.get(magic)
        require(String(magic, Charsets.US_ASCII) == "KBDIC001") { "辞書ファイルの形式が違います" }
        idCount = b.getInt(8)
        readingCount = b.getInt(12)
        wordCount = b.getInt(16)
        val rChars = b.getInt(20)
        matrixPos = 28
        rOffPos = matrixPos + idCount * idCount * 2
        rCharPos = rOffPos + (readingCount + 1) * 4
        eStartPos = rCharPos + rChars * 2
        lidPos = eStartPos + (readingCount + 1) * 4
        ridPos = lidPos + wordCount * 2
        costPos = ridPos + wordCount * 2
        sOffPos = costPos + wordCount * 2
        sCharPos = sOffPos + (wordCount + 1) * 4
    }

    override fun cost(rid: Int, lid: Int): Int {
        if (rid !in 0 until idCount || lid !in 0 until idCount) return 0
        return b.getShort(matrixPos + (rid * idCount + lid) * 2).toInt()
    }

    private fun rStart(i: Int) = b.getInt(rOffPos + i * 4)
    private fun rEnd(i: Int) = b.getInt(rOffPos + (i + 1) * 4)

    private fun readingAt(i: Int): String {
        val s = rStart(i)
        val e = rEnd(i)
        val sb = StringBuilder(e - s)
        for (k in s until e) sb.append(b.getChar(rCharPos + k * 2))
        return sb.toString()
    }

    /** i 番目の読みと key を比べる（UTF-16 の並び順）。 */
    private fun compareAt(i: Int, key: CharSequence): Int {
        val s = rStart(i)
        val len = rEnd(i) - s
        val n = minOf(len, key.length)
        for (k in 0 until n) {
            val c = b.getChar(rCharPos + (s + k) * 2)
            val d = key[k]
            if (c != d) return c.compareTo(d)
        }
        return len.compareTo(key.length)
    }

    /** key 以上になる最初の読みの番号。 */
    private fun lowerBound(key: CharSequence): Int {
        var lo = 0
        var hi = readingCount
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (compareAt(mid, key) < 0) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun startsWith(i: Int, prefix: CharSequence): Boolean {
        val s = rStart(i)
        if (rEnd(i) - s < prefix.length) return false
        for (k in prefix.indices) if (b.getChar(rCharPos + (s + k) * 2) != prefix[k]) return false
        return true
    }

    private fun surfaceAt(w: Int): String {
        val s = b.getInt(sOffPos + w * 4)
        val e = b.getInt(sOffPos + (w + 1) * 4)
        val sb = StringBuilder(e - s)
        for (k in s until e) sb.append(b.getChar(sCharPos + k * 2))
        return sb.toString()
    }

    private fun wordsOf(i: Int, reading: String, limit: Int = Int.MAX_VALUE): List<Word> {
        val from = b.getInt(eStartPos + i * 4)
        val end = b.getInt(eStartPos + (i + 1) * 4)
        val to = if (end - from > limit) from + limit else end
        return (from until to).map { w ->
            Word(
                reading, surfaceAt(w),
                b.getShort(lidPos + w * 2).toInt() and 0xFFFF,
                b.getShort(ridPos + w * 2).toInt() and 0xFFFF,
                b.getShort(costPos + w * 2).toInt(),
            )
        }
    }

    override fun lookup(reading: String): List<Word> {
        if (reading.isEmpty()) return emptyList()
        val i = lowerBound(reading)
        if (i >= readingCount || compareAt(i, reading) != 0) return emptyList()
        return wordsOf(i, reading)
    }

    override fun predict(prefix: String, limit: Int): List<Word> {
        if (prefix.isEmpty()) return emptyList()
        var i = lowerBound(prefix)
        val found = ArrayList<Word>()
        var scanned = 0
        // 読みが長すぎる語・同じ読みの2番目以降は出しすぎになるので、各読みの1番目だけを見る
        while (i < readingCount && scanned < PREDICT_SCAN && startsWith(i, prefix)) {
            val r = readingAt(i)
            if (r.length > prefix.length) found += wordsOf(i, r, limit = 1)
            i++
            scanned++
        }
        return found.sortedBy { it.cost }.take(limit)
    }

    companion object {
        /** 予測で調べる読みの数の上限（短い入力で全体をなめないように）。 */
        private const val PREDICT_SCAN = 4000
    }
}

/** メモリ上の小さな辞書（ユーザー辞書・学習・テスト用）。 */
class MapLexicon(words: Collection<Word>) : Lexicon {
    private val map: Map<String, List<Word>> = words.groupBy { it.reading }.mapValues { (_, v) -> v.sortedBy { it.cost } }
    private val sortedReadings = map.keys.sorted()

    override fun lookup(reading: String): List<Word> = map[reading].orEmpty()

    override fun predict(prefix: String, limit: Int): List<Word> =
        sortedReadings.asSequence()
            .dropWhile { it < prefix }
            .takeWhile { it.startsWith(prefix) }
            .filter { it.length > prefix.length }
            .flatMap { map.getValue(it).asSequence() }
            .sortedBy { it.cost }
            .take(limit)
            .toList()
}
