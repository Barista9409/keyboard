package keyboard.app

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import org.json.JSONArray
import java.io.File

/**
 * コピーの履歴（記号パネルの「コピー」タブ）。
 * - キーボードが動いている間にコピーした文字を、新しい順に MAX 件まで覚える
 * - パスワードなど「見せない」印の付いたコピー（Android 13〜）は覚えない
 * - 端末の中（アプリの専用フォルダ）にだけ保存する。送信しない。バックアップにも入れない
 */
object ClipHistory {
    private const val FILE = "clip_history.json"
    private const val MAX = 30
    private const val MAX_LENGTH = 5000

    private var items: MutableList<String>? = null

    fun items(context: Context): List<String> = load(context).toList()

    /** コピーされたときに呼ぶ。 */
    fun onClip(context: Context) {
        if (!Prefs.clipHistory(context)) return
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        val desc = clip.description
        if (Build.VERSION.SDK_INT >= 33 && desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return
        if (Build.VERSION.SDK_INT < 33 && desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX_LENGTH) return
        val list = load(context)
        list.remove(text)
        list.add(0, text)
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(context)
    }

    fun remove(context: Context, text: String) {
        load(context).remove(text)
        save(context)
    }

    fun clear(context: Context) {
        load(context).clear()
        save(context)
    }

    private fun load(context: Context): MutableList<String> {
        items?.let { return it }
        val list = ArrayList<String>()
        runCatching {
            val f = File(context.filesDir, FILE)
            if (f.exists()) {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) list += a.getString(i)
            }
        }
        items = list
        return list
    }

    private fun save(context: Context) {
        val list = items ?: return
        runCatching { File(context.filesDir, FILE).writeText(JSONArray(list).toString()) }
    }
}
