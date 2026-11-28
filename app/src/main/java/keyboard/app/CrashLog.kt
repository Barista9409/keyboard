package keyboard.app

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** アプリ全体の初期化。落ちたときの記録を仕掛ける。 */
class KeyboardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Prefs.listen(this, prefsBackup)
    }

    /** 設定が変わったら、Android の標準バックアップに知らせる。 */
    private val prefsBackup = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        AndroidBackup.changed(this)
    }
}

/**
 * 落ちたとき・失敗したときの記録。
 * 次に設定画面を開くと内容を表示し、コピーして送れるようにする（実機の不具合を調べるため）。
 */
object CrashLog {
    private const val FILE = "crash.txt"
    private const val MAX = 20_000

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                write(app, "アプリが停止しました（${thread.name}）", e)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, e)
        }
    }

    /** 落ちはしないが記録しておきたい失敗。 */
    fun note(context: Context, title: String, e: Throwable) {
        Log.w("CrashLog", title, e)
        try {
            write(context.applicationContext, title, e)
        } catch (_: Throwable) {
        }
    }

    private fun write(context: Context, title: String, e: Throwable) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.JAPAN).format(Date())
        val entry = "■ $time　$title\n版 $version / Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）/ ${Build.MODEL}\n$sw\n"
        val f = File(context.filesDir, FILE)
        val old = if (f.exists()) f.readText() else ""
        f.writeText((entry + old).take(MAX))
    }

    /** 記録があれば返す（読んだら消すのは clear で）。 */
    fun read(context: Context): String? {
        val f = File(context.filesDir, FILE)
        return if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }
}
