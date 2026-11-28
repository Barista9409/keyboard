package keyboard.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import keyboard.core.BinaryDictionary
import keyboard.core.CandidateEngine
import keyboard.core.UserDictionary
import keyboard.core.UserHistory
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * 変換エンジン・辞書・学習データをまとめて持つ（キーボードと設定画面で共有する）。
 *
 * - システム辞書（Mozc）：APK に圧縮して入っている mozc.dict を、初回だけアプリの領域に展開して mmap で読む
 * - 顔文字：APK の kaomoji.tsv（最初から入っている分）＋ user_dict.tsv（自分で変えた分）
 * - 学習：history.tsv
 */
object Engine {
    private const val TAG = "Engine"
    private const val DICT_ASSET = "mozc.dict"
    private const val KAOMOJI_ASSET = "kaomoji.tsv"
    private const val USER_FILE = "user_dict.tsv"
    private const val HISTORY_FILE = "history.tsv"

    val engine = CandidateEngine()
    val dictionary: UserDictionary get() = engine.userDictionary
    val history: UserHistory get() = engine.history

    private val main = Handler(Looper.getMainLooper())
    private var initialized = false
    private lateinit var app: Context

    /** システム辞書を読み込めたか。 */
    @Volatile
    var systemReady = false
        private set

    /** 何度呼んでもよい。 */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        app = context.applicationContext
        try {
            dictionary.loadBuiltinKaomoji(app.assets.open(KAOMOJI_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: Exception) {
            CrashLog.note(app, "顔文字の辞書を読めません", e)
        }
        try {
            readFile(USER_FILE)?.let { dictionary.loadUserData(it) }
            readFile(HISTORY_FILE)?.let { history.load(it) }
        } catch (e: Exception) {
            CrashLog.note(app, "辞書・学習データを読めません", e)
        }
        engine.userDictionaryChanged()
        Thread({ loadSystemDictionary() }, "dict-loader").start()
    }

    private fun loadSystemDictionary() {
        try {
            val file = extractDictionary() ?: return
            val ch = RandomAccessFile(file, "r").channel
            val buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size())
            val dict = BinaryDictionary(buf)
            main.post {
                engine.system = dict
                systemReady = true
            }
        } catch (e: Throwable) {
            CrashLog.note(app, "漢字変換の辞書を読めません", e)
        }
    }

    /** APK の辞書を展開する（版ごとに1回）。APK に辞書がなければ null。 */
    private fun extractDictionary(): File? {
        val stamp = try {
            app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        } catch (_: Exception) {
            0L
        }
        val dir = File(app.filesDir, "dict").apply { mkdirs() }
        val target = File(dir, "mozc-$stamp.dict")
        if (target.exists() && target.length() > 0) return target
        val tmp = File(dir, "mozc.part")
        try {
            app.assets.open(DICT_ASSET).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
        } catch (_: java.io.FileNotFoundException) {
            Log.w(TAG, "APK に辞書が入っていません（漢字変換なし）")
            return null
        }
        if (!tmp.renameTo(target)) return null
        dir.listFiles()?.filter { it != target }?.forEach { it.delete() } // 古い版の辞書
        return target
    }

    private fun readFile(name: String): String? {
        val f = File(app.filesDir, name)
        return if (f.exists()) f.readText() else null
    }

    private fun writeFile(name: String, text: String) {
        val f = File(app.filesDir, name)
        val tmp = File(app.filesDir, "$name.part")
        tmp.writeText(text)
        tmp.renameTo(f)
    }

    private val saveRunnable = Runnable { saveNow() }

    /** 少し待ってまとめて保存する（打つたびに書かないように）。 */
    fun saveSoon() {
        if (!initialized) return
        main.removeCallbacks(saveRunnable)
        main.postDelayed(saveRunnable, 3000)
    }

    fun saveNow() {
        if (!initialized) return
        main.removeCallbacks(saveRunnable)
        try {
            writeFile(USER_FILE, dictionary.serialize())
            writeFile(HISTORY_FILE, history.serialize())
        } catch (e: Exception) {
            Log.e(TAG, "保存できません", e)
        }
    }

    /** ユーザー辞書を変えたら呼ぶ。 */
    fun dictionaryChanged() {
        engine.userDictionaryChanged()
        saveNow()
    }

    fun resetHistory() {
        history.clear()
        saveNow()
    }
}
