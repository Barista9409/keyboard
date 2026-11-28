package keyboard.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** GitHub のリリースに置かれた新しい版の情報（Keyboard.json）。 */
data class AppRelease(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val apk: String,
    val size: Long,
    val sha256: String,
) {
    val apkUrl: String get() = "https://github.com/${BuildConfig.UPDATE_REPO}/releases/download/v$versionName/$apk"

    companion object {
        fun parse(s: String): AppRelease {
            val o = JSONObject(s)
            return AppRelease(
                versionCode = o.getLong("versionCode"),
                versionName = o.getString("versionName"),
                notes = o.optString("notes"),
                apk = o.getString("apk"),
                size = o.optLong("size"),
                sha256 = o.optString("sha256").lowercase(),
            )
        }
    }
}

/**
 * アプリ内更新（PhotoHub と同じ仕組み）。
 *
 * GitHub リポジトリの最新リリースに置かれた Keyboard.json を読み、新しい版があれば APK をダウンロードして入れる。
 * インストールするのは、ハッシュがリリースの記載と一致し、パッケージ名が同じで、版が新しく、
 * 今入っているアプリと同じ鍵で署名されている APK だけ。
 *
 * 通信するのはこの更新の確認とダウンロードだけで、キーボードで入力した内容は一切送らない。
 */
class Updater private constructor(private val app: Context) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: AppRelease) : State
        data class Downloading(val release: AppRelease, val percent: Int) : State
        data class Ready(val release: AppRelease, val file: File) : State
        data object Installing : State
        data class Failed(val message: String) : State
    }

    data class Change(val version: String, val date: String, val notes: String)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<(State) -> Unit>()

    @Volatile
    var state: State = State.Idle
        private set

    private fun setState(s: State) {
        state = s
        main.post { listeners.toList().forEach { it(s) } }
    }

    fun addListener(l: (State) -> Unit) {
        listeners += l
        l(state)
    }

    fun removeListener(l: (State) -> Unit) {
        listeners -= l
    }

    val currentVersionCode: Long get() = pkgInfo()?.longVersionCode ?: 0
    val currentVersionName: String get() = pkgInfo()?.versionName ?: "?"

    private fun pkgInfo(): PackageInfo? = try {
        app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** 「このアプリからのインストールを許可」されているか（Android が一度だけ確認する）。 */
    fun canInstall(): Boolean = app.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ---- 通信 ----

    private fun get(url: String, accept: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        if (accept != null) c.setRequestProperty("Accept", accept)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }

    /** 最新リリースの情報。リリースがまだなければ null。 */
    private fun fetchLatest(): AppRelease? {
        val body = try {
            get("https://github.com/${BuildConfig.UPDATE_REPO}/releases/latest/download/$MANIFEST")
        } catch (e: IllegalStateException) {
            if (e.message == "HTTP 404") return null
            throw e
        }
        return AppRelease.parse(body)
    }

    /** 新しい版があるか確認する（結果は state に入る）。同じスレッドで結果を返す。 */
    fun checkBlocking(): AppRelease? {
        setState(State.Checking)
        return try {
            val r = fetchLatest()
            if (r == null || r.versionCode <= currentVersionCode) {
                setState(State.UpToDate)
                null
            } else {
                val f = apkFile(r)
                setState(if (f.exists() && sha256(f) == r.sha256) State.Ready(r, f) else State.Available(r))
                r
            }
        } catch (e: Exception) {
            setState(State.Failed("確認できません: ${e.message}"))
            null
        }
    }

    fun check() {
        io.execute { checkBlocking() }
    }

    private fun apkFile(r: AppRelease) =
        File(File(app.cacheDir, "updates").apply { mkdirs() }, "keyboard-${r.versionCode}.apk")

    fun downloadBlocking(r: AppRelease): File? {
        return try {
            val out = apkFile(r)
            out.parentFile?.listFiles()?.filter { it != out }?.forEach { it.delete() } // 古いダウンロード
            val tmp = File(out.path + ".part")
            val c = URL(r.apkUrl).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 120_000
            c.instanceFollowRedirects = true
            try {
                if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
                var done = 0L
                var lastPercent = -1
                tmp.outputStream().use { o ->
                    c.inputStream.use { i ->
                        val buf = ByteArray(1 shl 16)
                        while (true) {
                            val n = i.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            val p = if (total > 0) (done * 100 / total).toInt() else 0
                            if (p != lastPercent) {
                                lastPercent = p
                                setState(State.Downloading(r, p))
                            }
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
            verify(tmp, r)?.let {
                tmp.delete()
                throw IllegalStateException(it)
            }
            tmp.renameTo(out)
            setState(State.Ready(r, out))
            out
        } catch (e: Exception) {
            setState(State.Failed("ダウンロードできません: ${e.message}"))
            null
        }
    }

    fun download(r: AppRelease) {
        io.execute { downloadBlocking(r) }
    }

    /** null なら入れてよい。そうでなければ入れてはいけない理由。 */
    fun verify(file: File, r: AppRelease): String? {
        if (r.sha256.isBlank() || sha256(file) != r.sha256) return "ファイルが壊れています（ハッシュ不一致）"
        val info = app.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "APK として読めません"
        if (info.packageName != app.packageName) return "別のアプリの APK です"
        if (info.longVersionCode <= currentVersionCode) return "新しい版ではありません"
        val mine = signers(pkgInfo())
        if (mine.isEmpty() || mine != signers(info)) return "署名がインストール済みのアプリと違います"
        return null
    }

    private fun signers(info: PackageInfo?): Set<String> {
        val si = info?.signingInfo ?: return emptySet()
        val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        return sigs.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    /** Android のインストーラーに渡す。Android 12 以降は、自分自身の更新なら確認なしで入る。 */
    fun install(file: File) {
        setState(State.Installing)
        try {
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= 31) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("keyboard.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val pi = PendingIntent.getBroadcast(
                    app, id, Intent(app, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            setState(State.Failed("インストールできません: ${e.message}"))
        }
    }

    fun onInstallFailed(message: String) = setState(State.Failed(message))

    /** これまでの版の変更点（新しい順）。GitHub API を使うので画面を開いたときだけ読む。 */
    fun history(callback: (List<Change>?) -> Unit) {
        io.execute {
            val list = try {
                val arr = JSONArray(get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=100", "application/vnd.github+json"))
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    val tag = o.optString("tag_name")
                    if (!tag.startsWith("v")) return@mapNotNull null
                    Change(tag.removePrefix("v"), o.optString("published_at").take(10).replace('-', '/'), o.optString("body").trim())
                }
            } catch (_: Exception) {
                null
            }
            main.post { callback(list) }
        }
    }

    companion object {
        const val MANIFEST = "Keyboard.json"
        private const val CHANNEL = "updates"
        private const val NOTIFY_ID = 4201
        private const val JOB_ID = 4202

        @Volatile
        private var instance: Updater? = null

        fun get(context: Context): Updater =
            instance ?: synchronized(this) {
                instance ?: Updater(context.applicationContext).also { instance = it }
            }

        fun sha256(f: File): String = f.inputStream().use { i ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }

        fun sha256(b: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

        fun notify(ctx: Context, title: String, text: String, intent: Intent) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "アプリの更新", NotificationManager.IMPORTANCE_DEFAULT))
            val pi = PendingIntent.getActivity(
                ctx, 0, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try {
                nm.notify(NOTIFY_ID, n)
            } catch (_: SecurityException) {
                // 通知が許可されていない
            }
        }

        /** 12時間ごと・Wi-Fi のときに確認する（何度呼んでもよい）。 */
        fun schedule(ctx: Context) {
            // 予約できなくてもアプリは動くようにする（ネットワーク条件には ACCESS_NETWORK_STATE が必要）
            try {
                val js = ctx.getSystemService(JobScheduler::class.java) ?: return
                if (js.getPendingJob(JOB_ID) != null) return
                val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPeriodic(TimeUnit.HOURS.toMillis(12))
                    .build()
                js.schedule(job)
            } catch (e: Exception) {
                CrashLog.note(ctx, "自動更新の予約に失敗", e)
            }
        }
    }
}

/** バックグラウンドで新しい版を確認し、自動で入れる。 */
class UpdateJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!Prefs.autoUpdate(this)) return false
        Thread {
            val u = Updater.get(this)
            val r = u.checkBlocking()
            if (r != null) {
                val file = (u.state as? Updater.State.Ready)?.file ?: u.downloadBlocking(r)
                when {
                    file == null -> Unit
                    // 入力中に入れ替わるとキーボードが一瞬消えるので、表示中は次の機会にする
                    KeyboardService.isShown -> Unit
                    u.canInstall() -> u.install(file)
                    else -> Updater.notify(
                        this, "キーボード ${r.versionName} があります", "タップして更新してください",
                        Intent(this, SettingsActivity::class.java),
                    )
                }
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** インストールの結果。Android が確認を求めてきたら、確認画面を出す。 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                } ?: return
                try {
                    ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
                Updater.notify(ctx, "キーボードを更新します", "タップしてインストールを確認してください", confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // 新しい版で起動し直す
            else -> Updater.get(ctx).onInstallFailed(
                "インストールできません: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "不明"),
            )
        }
    }
}
