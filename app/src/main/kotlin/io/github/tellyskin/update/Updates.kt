package io.github.tellyskin.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.tellyskin.R
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread

private const val PAGE = "varunlakshmaiah/TellySkin/releases"
private const val APK = "TellySkin.apk"
private const val MAX_APK = 100_000_000L
private const val MAX_ANSWER = 1_000_000
private const val DAY_MS = 24 * 3_600_000L
private val VERSION = Regex("""\d{1,4}\.\d{1,2}\.\d{1,2}""")
private val SHA256 = Regex("[0-9a-f]{64}")

/** A finished version on GitHub, with what is needed to check its file. */
class Release(val version: String, val notes: String, val size: Long, val sha256: String) {
    /** Built here, so an answer cannot send the TV to another place. */
    val url get() = "https://github.com/$PAGE/download/v$version/$APK"

    companion object {
        /** Null when it is only a test version, or has no app that can be checked. */
        fun parse(json: String): Release? {
            val o = JSONObject(json)
            val version = o.getString("tag_name").removePrefix("v")
            if (!VERSION.matches(version) || o.optBoolean("prerelease") || o.optBoolean("draft")) return null
            val files = o.getJSONArray("assets")
            val app = (0 until files.length()).map(files::getJSONObject).find { it.getString("name") == APK } ?: return null
            val sha = app.optString("digest").removePrefix("sha256:")
            val size = app.getLong("size")
            if (!SHA256.matches(sha) || size !in 1..MAX_APK) return null
            return Release(version, plain(o.optString("body")), size, sha)
        }

        /** Release notes without the signs for headings, bold text and links. */
        private fun plain(markdown: String) = markdown.lines().map {
            it.trim().replace(Regex("^#+ *"), "").replace(Regex("^[-*] +"), "• ").replace(Regex("""\[([^]]*)]\([^)]*\)"""), "$1").replace(Regex("[*`]"), "")
        }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}

fun isNewer(version: String, than: String): Boolean {
    fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
    return parts(version).zip(parts(than)).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
}

/** Follows GitHub to its file server, and never leaves https. */
fun https(url: String): InputStream = (URL(url).openConnection() as HttpsURLConnection).run {
    connectTimeout = 15_000
    readTimeout = 30_000
    setRequestProperty("User-Agent", "TellySkin")
    if (responseCode == 404) { disconnect(); throw FileNotFoundException(url) }
    if (responseCode != 200) { disconnect(); throw IOException("GitHub answers $responseCode") }
    inputStream
}

/** Keeps [file] only when it is exactly the one that GitHub lists. */
fun save(from: InputStream, release: Release, file: File, progress: (Int) -> Unit) {
    val sum = MessageDigest.getInstance("SHA-256")
    var done = 0L
    var shown = -1
    try {
        from.use { input ->
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (done <= release.size) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    sum.update(buffer, 0, n)
                    done += n
                    val percent = (done * 100 / release.size).toInt().coerceAtMost(100)
                    if (percent / 5 != shown / 5 || shown < 0) { shown = percent; progress(percent) }
                }
            }
        }
        if (done != release.size || sum.digest().joinToString("") { "%02x".format(it) } != release.sha256) throw WrongFile()
    } catch (e: IOException) {
        file.delete()
        throw e
    }
}

class WrongFile : IOException("The file is not the one that GitHub lists")

/** Looks for a newer TellySkin on GitHub and gives it to Android to install. Android itself refuses one that is not signed with our key. Everything here is used from the main thread. */
class Updates(context: Context, private val saved: SharedPreferences, private val changed: () -> Unit) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    val installed: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0"

    var release: Release? = null
        private set
    /** What to tell the user now. */
    var state: String? = null
        private set
    var busy = false
        private set

    var daily: Boolean
        get() = saved.getBoolean("updateDaily", true)
        set(on) = saved.edit().putBoolean("updateDaily", on).apply()

    fun due(now: Long) = daily && now - saved.getLong("updateChecked", 0) !in 0 until DAY_MS

    /** [found] is told about a version it has not been told about before. Only for the daily look, which stays silent otherwise. */
    fun check(found: ((String) -> Unit)? = null) = work(if (found == null) R.string.update_checking else null) {
        val new = try {
            fetch("https://api.github.com/repos/$PAGE/latest").use { input ->
                // One byte over the limit cuts the answer, and then it cannot be read.
                val answer = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (answer.size() <= MAX_ANSWER) { val n = input.read(buffer); if (n < 0) break; answer.write(buffer, 0, n) }
                Release.parse(answer.toByteArray().decodeToString())
            }
        } catch (e: FileNotFoundException) {
            null // Nothing is published yet.
        } catch (e: IOException) {
            Log.w(TAG, "Cannot look for updates", e)
            return@work if (found == null) finish(R.string.update_offline) else finish(null)
        } catch (e: JSONException) {
            Log.w(TAG, "Cannot read GitHub's answer", e)
            return@work if (found == null) finish(R.string.update_offline) else finish(null)
        }?.takeIf { isNewer(it.version, installed) }
        main.post {
            saved.edit().putLong("updateChecked", System.currentTimeMillis()).apply()
            release = new
            if (found != null && new != null && saved.getString("updateTold", null) != new.version) {
                saved.edit().putString("updateTold", new.version).apply()
                found(new.version)
            }
        }
        finish(if (new == null) R.string.update_none else null)
    }

    /** Android asks the user once more, then closes TellySkin and replaces it. */
    fun install(release: Release) = work(R.string.update_downloading) {
        val file = File(app.cacheDir, APK)
        try {
            save(fetch(release.url), release, file) { percent -> main.post { state = app.getString(R.string.update_percent, percent); changed() } }
            if (!isOurs(file)) return@work finish(R.string.update_wrong)
            finish(R.string.update_confirm)
            hand(file)
        } catch (e: WrongFile) {
            finish(R.string.update_wrong)
        } catch (e: IOException) {
            Log.w(TAG, "Cannot get the update", e)
            finish(R.string.update_failed)
        } finally {
            file.delete()
        }
    }

    private fun work(text: Int?, job: () -> Unit) {
        if (busy) return
        busy = true
        if (text != null) { state = app.getString(text); changed() }
        thread(name = "updates") {
            try {
                job()
            } catch (e: RuntimeException) { // Android's installer differs between TVs. An update must never stop the home screen.
                Log.w(TAG, "The update failed", e)
                finish(R.string.update_failed)
            }
        }
    }

    private fun finish(text: Int?) { main.post { busy = false; state = text?.let(app::getString); changed() } }

    private fun isOurs(file: File): Boolean {
        val new = app.packageManager.getPackageArchiveInfo(file.path, 0) ?: return false
        return new.packageName == app.packageName && code(new) > code(app.packageManager.getPackageInfo(app.packageName, 0))
    }

    @Suppress("DEPRECATION")
    private fun code(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    private fun hand(file: File) {
        val installer = app.packageManager.packageInstaller
        // Left from an update that was stopped half way.
        installer.mySessions.forEach { try { installer.abandonSession(it.sessionId) } catch (_: SecurityException) {} }
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file.length())
        })
        installer.openSession(id).use { session ->
            session.openWrite("app", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            listen()
            // The button service reads this when the new version starts, and opens TellySkin again.
            saved.edit().putLong(STARTED, System.currentTimeMillis()).commit()
            // Android adds its answer to this, so it has to be changeable. Only our own app gets it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            session.commit(PendingIntent.getBroadcast(app, 0, Intent(ANSWER).setPackage(app.packageName), flags).intentSender)
        }
    }

    private fun listen() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    @Suppress("DEPRECATION") val question = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    return app.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                app.unregisterReceiver(this)
                saved.edit().remove(STARTED).apply()
                Log.w(TAG, "Android answers $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                finish(when (status) {
                    PackageInstaller.STATUS_SUCCESS -> R.string.update_none
                    PackageInstaller.STATUS_FAILURE_ABORTED -> R.string.update_stopped
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.update_other_key
                    PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.update_full
                    else -> R.string.update_failed
                })
            }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, IntentFilter(ANSWER), Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(receiver, IntentFilter(ANSWER), INSTALLER, null)
    }

    companion object {
        private const val TAG = "TellySkin"
        private const val ANSWER = "io.github.tellyskin.UPDATE"
        /** Before Android 13 a receiver cannot be closed to other apps, so the sender must hold what only we can. */
        private const val INSTALLER = "io.github.tellyskin.UPDATE"
        private const val STARTED = "updateStarted"

        /** Tests replace it. */
        internal var fetch: (String) -> InputStream = ::https

        /** True once, right after an update that the user started. */
        fun justInstalled(saved: SharedPreferences, now: Long): Boolean {
            val at = saved.getLong(STARTED, 0)
            if (at != 0L) saved.edit().remove(STARTED).apply()
            return now - at in 0 until 10 * 60_000
        }
    }
}
