package keyboard.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 変換の正解率を測る。KEYBOARD_DICT（辞書）を入れたときだけ動く（CI では毎回）。
 * - 問題：src/test/resources/eval.tsv（読み<TAB>正解）。例文データ（Tatoeba）にない、自分で作った文
 * - 文脈のデータ：data/dictionary/context.tsv（CTX で別のファイルにできる）
 * - TYPO_FILE に読みを1行ずつ書くと、タイプミスの候補を表示する（作業用）
 */
class ConversionEval {
    @Test
    fun eval() {
        val path = System.getenv("KEYBOARD_DICT") ?: return
        val ch = RandomAccessFile(File(path), "r").channel
        val dict = BinaryDictionary(ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()))
        val e = CandidateEngine(system = dict)
        val ctx = System.getenv("CTX")?.let { File(it) } ?: File("../data/dictionary/context.tsv")
        if (ctx.exists()) e.context = ContextModel.parse(ctx.readText())
        System.getenv("PERPMI")?.let { ContextModel.PER_PMI = it.toDouble() }
        System.getenv("PERLOG")?.let { ContextModel.PER_LOG = it.toDouble() }
        System.getenv("MAXB")?.let { ContextModel.MAX_BONUS = it.toInt() }
        val cases = (System.getenv("EVAL_FILE")?.let { File(it).readText() }
            ?: javaClass.getResource("/eval.tsv")!!.readText()).lines().filter { it.isNotBlank() }
        var ok = 0
        val t0 = System.nanoTime()
        for (line in cases) {
            val (r, want) = line.split('\t')
            val got = e.candidates(r).first().surface
            if (got == want) ok++ else println("NG $r\n   want $want\n   got  $got")
        }
        // 作業用：AI（zenz）に選ばせる候補を書き出す（プロンプト<TAB>正解<TAB>候補|候補…）
        System.getenv("ALT_OUT")?.let { out ->
            File(out).writeText(cases.joinToString("") { line ->
                val (r, want) = line.split('\t')
                val alts = e.sentenceAlternatives(r).map { l -> l.joinToString("") { it.surface } }
                "\uEE00" + KanaConvert.toKatakana(r) + "\uEE01\t" + want + "\t" + alts.joinToString("|") + "\n"
            })
        }
        // 作業用：文節の区切りを表示する
        System.getenv("SEG_FILE")?.let { File(it).readLines().filter { l -> l.isNotBlank() } }?.forEach { t ->
            val path = e.candidates(t).first().words
            println("SEG $t → " + e.segments(path).joinToString(" | ") { seg -> seg.joinToString("") { it.surface } } +
                "    [" + path.joinToString("/") { it.surface } + "]")
        }
        System.getenv("TYPO_FILE")?.let { File(it).readLines().filter { l -> l.isNotBlank() } }?.forEach { t ->
            println("TYPO $t → " + e.candidates(t).take(6).joinToString(" / ") { "${it.surface}(${it.kind.name.take(3)})" })
        }
        println("OK $ok / ${cases.size}  ${(System.nanoTime() - t0) / 1_000_000} ms")
        // 文脈のデータを入れる前は 31 / 45。下がったら気づけるように
        if (ctx.exists() && System.getenv("EVAL_FILE") == null) {
            assertTrue(ok >= 37, "正解 $ok / ${cases.size}")
            // 調整に使っていない別の40文（v0.12 で 35 / 40）
            val cases2 = javaClass.getResource("/eval2.tsv")!!.readText().lines().filter { it.isNotBlank() }
            val ok2 = cases2.count { line -> val (r, want) = line.split('\t'); e.candidates(r).first().surface == want }
            println("OK2 $ok2 / ${cases2.size}")
            assertTrue(ok2 >= 34, "正解（別の40文） $ok2 / ${cases2.size}")
            // 文脈のデータを作るときに除いた会話の例文300文（Tatoeba の10文に1文）と、Wikipedia の使っていない部分の300文
            for ((file, min) in listOf("/eval_talk300.tsv" to 200, "/eval_wiki300.tsv" to 150)) {
                val cs = javaClass.getResource(file)!!.readText().lines().filter { it.isNotBlank() }
                val k = cs.count { line -> val (r, want) = line.split('\t'); e.candidates(r).first().surface == want }
                println("OK $file $k / ${cs.size}")
                assertTrue(k >= min, "正解（$file） $k / ${cs.size}")
            }
        }
    }
}
