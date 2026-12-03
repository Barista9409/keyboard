package keyboard.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import keyboard.core.BinaryDictionary
import keyboard.core.CandidateEngine
import keyboard.core.ContextModel
import keyboard.core.EmojiData
import keyboard.core.EnglishEngine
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
    private const val EN_ASSET = "en_words.tsv"
    private const val SYMBOL_ASSET = "symbol.tsv"
    private const val EN_HISTORY_FILE = "en_history.tsv"
    private const val NEXT_FILE = "next_words.tsv"
    private const val PAIRS_FILE = "pairs.tsv"
    private const val BLOCKED_FILE = "blocked.txt"
    private const val EMOJI_ASSET = "emoji.tsv"
    private const val KATAKANA_EN_ASSET = "katakana_en.tsv"
    private const val CONTEXT_ASSET = "context.tsv"

    /** Android の標準バックアップに入れるファイル。 */
    val BACKUP_FILES = arrayOf(USER_FILE, HISTORY_FILE, EN_HISTORY_FILE, NEXT_FILE, PAIRS_FILE)

    /** 絵文字（パネルのグループ）。読み込む前は空。 */
    @Volatile
    var emoji: List<Pair<String, List<String>>> = emptyList()
        private set

    val engine = CandidateEngine()

    /** 英字キーボードの予測変換。 */
    val english = EnglishEngine()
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
            readFile(HISTORY_FILE)?.let { history.load(it) }
            // 前の版で覚えた長い文は消す（予測に長い文が出ないように）
            history.removeLong(CandidateEngine.MAX_LEARN_SENTENCE)
            readFile(NEXT_FILE)?.let { engine.next.load(it) }
            readFile(PAIRS_FILE)?.let { engine.pairs.load(it) }
            // 候補の長押しで消す機能はやめた（v0.9.9）。消していた候補は戻す
            File(app.filesDir, BLOCKED_FILE).delete()
        } catch (e: Exception) {
            CrashLog.note(app, "学習データを読めません", e)
        }
        // 顔文字（何万件）とユーザー辞書は、キーボードの起動を待たせないよう裏で読む
        Thread({ loadUserDictionary() }, "user-dict-loader").start()
        Thread({ loadSystemDictionary() }, "dict-loader").start()
        Thread({ loadEnglish() }, "en-loader").start()
        Thread({ loadEmoji() }, "emoji-loader").start()
    }

    private fun loadEmoji() {
        try {
            val data = EmojiData(app.assets.open(EMOJI_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
            val kataEn = runCatching {
                CandidateEngine.parseKatakanaEnglish(app.assets.open(KATAKANA_EN_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
            }.getOrNull()
            // 文脈のデータ（一緒に使われやすい言葉）
            val ctx = runCatching {
                ContextModel.parse(app.assets.open(CONTEXT_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
            }.onFailure { CrashLog.note(app, "文脈のデータを読めません", it) }.getOrNull()
            main.post {
                kataEn?.let { engine.english = it }
                ctx?.let { engine.context = it }
                emoji = data.groups
                engine.emoji = data.byReading
            }
        } catch (e: Exception) {
            CrashLog.note(app, "絵文字の一覧を読めません", e)
        }
    }

    private fun loadEnglish() {
        try {
            val words = app.assets.open(EN_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
            val learned = readFile(EN_HISTORY_FILE)
            main.post {
                english.loadTsv(words)
                learned?.let { english.loadLearned(it) }
            }
        } catch (e: Exception) {
            CrashLog.note(app, "英単語の辞書を読めません", e)
        }
    }

    /** ユーザー辞書（顔文字を含む）を読み込めたか。読み込む前は保存しない（登録した単語を消さないため）。 */
    @Volatile
    var userDictionaryReady = false
        private set

    private val readyListeners = mutableListOf<() -> Unit>()

    /** ユーザー辞書の読み込みが終わったら呼ぶ（もう終わっていればすぐ呼ぶ）。 */
    fun whenUserDictionaryReady(f: () -> Unit) {
        if (userDictionaryReady) f() else readyListeners += f
    }

    private fun loadUserDictionary() {
        val d = UserDictionary()
        try {
            d.loadBuiltinKaomoji(app.assets.open(KAOMOJI_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: Exception) {
            CrashLog.note(app, "顔文字の辞書を読めません", e)
        }
        try {
            readFile(USER_FILE)?.let { d.loadUserData(it) }
        } catch (e: Exception) {
            CrashLog.note(app, "ユーザー辞書を読めません", e)
        }
        val symbolTsv = try {
            app.assets.open(SYMBOL_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: Exception) {
            CrashLog.note(app, "記号の辞書を読めません", e)
            null
        }
        // 一度だけ：顔文字を使う人が選んだ一覧に入れ替えた（v0.13.0）。自分で登録した顔文字と、前の顔文字への変更を消す（通常の単語はそのまま）
        val migrations = app.getSharedPreferences("engine_migrations", Context.MODE_PRIVATE)
        if (!migrations.getBoolean("kaomoji_user_list", false)) {
            d.resetKaomoji()
            migrations.edit().putBoolean("kaomoji_user_list", true).apply()
            main.post { saveNow() }
        }
        // 一度だけ：自分で登録・取り込みした項目からも「にこ」「えがお」「かおもじ」の読みを外す（v0.9.8）
        val prefs = app.getSharedPreferences("engine_migrations", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("drop_common_kaomoji_readings", false)) {
            listOf("にこ", "えがお", "かおもじ").forEach { d.removeReading(it) }
            prefs.edit().putBoolean("drop_common_kaomoji_readings", true).apply()
            main.post { saveNow() }
        }
        d.kaomojiFor("") // 索引を裏で作っておく
        d.kaomojiCategories
        main.post {
            engine.userDictionary = d
            engine.refreshUserLexicon()
            symbolTsv?.let { engine.loadSymbols(it) }
            userDictionaryReady = true
            readyListeners.toList().forEach { it() }
            readyListeners.clear()
        }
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
        AndroidBackup.changed(app)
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
            if (userDictionaryReady) writeFile(USER_FILE, dictionary.serialize())
            writeFile(HISTORY_FILE, history.serialize())
            writeFile(EN_HISTORY_FILE, english.serializeLearned())
            writeFile(NEXT_FILE, engine.next.serialize())
            writeFile(PAIRS_FILE, engine.pairs.serialize())
        } catch (e: Exception) {
            Log.e(TAG, "保存できません", e)
        }
    }

    /** ユーザー辞書を変えたら呼ぶ。 */
    fun dictionaryChanged() {
        engine.userDictionaryChanged()
        saveNow()
    }

    /** 学習をリセット：日本語の変換・英語の予測で覚えた内容と、顔文字を使った回数を消す（お気に入り・登録した単語は残す）。 */
    /** バックアップ（設定・辞書・学習）を1つの JSON にする。 */
    fun exportBackup(context: Context): String {
        val o = org.json.JSONObject()
            .put("app", "mojimoji")
            .put("version", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("settings", Prefs.exportAll(context))
            .put("history", history.serialize())
            .put("englishHistory", english.serializeLearned())
            .put("nextWords", engine.next.serialize())
            .put("pairs", engine.pairs.serialize())
        if (userDictionaryReady) o.put("userDictionary", dictionary.serialize())
        return o.toString(1)
    }

    /** バックアップから戻す。戻せた項目の説明を返す。 */
    fun importBackup(context: Context, text: String): String {
        val o = org.json.JSONObject(text)
        require(o.optString("app") == "mojimoji") { "もじもじのバックアップではありません" }
        val done = mutableListOf<String>()
        o.optJSONObject("settings")?.let { Prefs.importAll(context, it); done += "設定" }
        if (o.has("userDictionary") && userDictionaryReady) {
            dictionary.loadUserData(o.getString("userDictionary"))
            engine.userDictionaryChanged()
            done += "辞書"
        }
        if (o.has("history")) {
            history.load(o.getString("history"))
            done += "変換の学習"
        }
        if (o.has("nextWords")) engine.next.load(o.getString("nextWords"))
        if (o.has("pairs")) engine.pairs.load(o.getString("pairs"))
        if (o.has("englishHistory")) {
            english.loadLearned(o.getString("englishHistory"))
            done += "英語の学習"
        }
        saveNow()
        return done.joinToString("・")
    }

    fun resetHistory() {
        history.clear()
        engine.next.clear()
        engine.pairs.clear()
        english.clearLearned()
        if (userDictionaryReady) dictionary.resetCounts()
        saveNow()
    }
}
