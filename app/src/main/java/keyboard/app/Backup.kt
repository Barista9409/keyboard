package keyboard.app

import android.app.backup.BackupAgentHelper
import android.app.backup.BackupManager
import android.app.backup.FileBackupHelper
import android.app.backup.SharedPreferencesBackupHelper
import android.content.Context

/**
 * Android の標準バックアップ（Google のバックアップ・機種変更のデータ移行）に、設定・辞書・学習を入れる。
 *
 * キーボードは常に動いているので、アプリを止めて丸ごと保存する「自動バックアップ」ではなく、
 * 動いたまま保存できる「キー／値バックアップ」を使う。
 * 入れるもの：設定（settings）、ユーザー辞書、変換の学習、英単語の学習
 * 入れないもの：漢字変換の辞書（APK から作り直せる）、コピーの履歴、落ちたときの記録、更新のダウンロード
 */
class MojiBackupAgent : BackupAgentHelper() {
    override fun onCreate() {
        addHelper("prefs", SharedPreferencesBackupHelper(this, Prefs.FILE))
        addHelper("files", FileBackupHelper(this, *Engine.BACKUP_FILES))
    }
}

object AndroidBackup {
    /** 設定や辞書が変わったら呼ぶ（次のバックアップの対象にしてもらう）。 */
    fun changed(context: Context) {
        runCatching { BackupManager(context).dataChanged() }
    }
}
