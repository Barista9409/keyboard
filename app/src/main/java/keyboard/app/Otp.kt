package keyboard.app

import android.app.Notification
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import keyboard.core.OtpExtractor

/**
 * 認証コード（SMS などで届いたワンタイムパスワード・暗証番号）を一時的に覚えておく。
 * メモリの中だけに持ち、5 分たつか一度入力したら消す。保存も送信もしない。
 */
object OtpStore {
    data class Code(val code: String, val from: String, val at: Long)

    private const val VALID_MS = 5 * 60 * 1000L
    private val main = Handler(Looper.getMainLooper())
    private var latest: Code? = null
    private var usedClip: String? = null
    private val listeners = mutableListOf<() -> Unit>()

    fun set(code: String, from: String) {
        latest = Code(code, from, System.currentTimeMillis())
        main.post { listeners.toList().forEach { it() } }
    }

    /** 今出すコード（通知から届いたもの。なければコピーしたコード）。 */
    fun current(context: Context): Code? {
        val now = System.currentTimeMillis()
        if (Prefs.otpFromNotifications(context)) {
            latest?.takeIf { now - it.at < VALID_MS }?.let { return it }
        }
        if (Prefs.otpFromClipboard(context)) clipboardCode(context, now)?.let { return it }
        return null
    }

    private fun clipboardCode(context: Context, now: Long): Code? {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return null
        val at = clip.description?.timestamp ?: 0L
        if (now - at > VALID_MS) return null
        val text = clip.getItemAt(0)?.coerceToText(context)?.toString() ?: return null
        val code = OtpExtractor.fromClipboard(text) ?: return null
        if (code == usedClip) return null
        return Code(code, "コピー", at)
    }

    /** 入力したら消す。 */
    fun consume(code: Code) {
        if (latest == code) latest = null
        if (code.from == "コピー") usedClip = code.code
    }

    fun addListener(l: () -> Unit) {
        listeners += l
    }

    fun removeListener(l: () -> Unit) {
        listeners -= l
    }

    /** 「通知へのアクセス」が許可されているか。 */
    fun listenerAllowed(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        val me = ComponentName(context, OtpListenerService::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}

/**
 * 届いた通知から認証コードを探す（SMS・メッセージ・SNS アプリなど）。
 * 見るのはその場だけで、コード以外は何も覚えない。
 */
class OtpListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Prefs.otpFromNotifications(this) || sbn.packageName == packageName) return
        val e = sbn.notification?.extras ?: return
        // 本文のほか、まとめて表示された通知の行や、メッセージアプリの最新のメッセージも見る
        val lines = e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.toList().orEmpty()
        val messages = runCatching {
            @Suppress("DEPRECATION")
            e.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { (it as? android.os.Bundle)?.getCharSequence("text") }
        }.getOrNull().orEmpty()
        val text = (listOfNotNull(
            e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT),
        ) + messages.takeLast(1) + lines.takeLast(1)).joinToString("\n")
        val code = OtpExtractor.extract(text) ?: return
        val from = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault("通知")
        OtpStore.set(code, from)
    }
}
