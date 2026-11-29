package keyboard.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.test.Test

/**
 * 変換の正解率を測る（作業用）。KEYBOARD_DICT（辞書）と EVAL_FILE（読み<TAB>正解 の行）を入れたときだけ動く。
 * CTX に context.tsv を入れると文脈のデータを使う。
 */
class ConversionEval {
    @Test
    fun eval() {
        val path = System.getenv("KEYBOARD_DICT") ?: return
        val ch = RandomAccessFile(File(path), "r").channel
        val dict = BinaryDictionary(ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()))
        val e = CandidateEngine(system = dict)
        System.getenv("CTX")?.let { e.context = ContextModel.parse(File(it).readText()) }
        System.getenv("BASE")?.let { ContextModel.BASE_BONUS = it.toInt() }
        System.getenv("PERLOG")?.let { ContextModel.PER_LOG = it.toDouble() }
        System.getenv("MAXB")?.let { ContextModel.MAX_BONUS = it.toInt() }
        val cases = File(System.getenv("EVAL_FILE")).readLines().filter { it.isNotBlank() }
        var ok = 0
        val t0 = System.nanoTime()
        for (line in cases) {
            val (r, want) = line.split('\t')
            val got = e.candidates(r).first().surface
            if (got == want) ok++ else println("NG $r\n   want $want\n   got  $got")
        }
        println("OK $ok / ${cases.size}  ${(System.nanoTime() - t0) / 1_000_000} ms")
    }
}
