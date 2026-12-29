package io.github.tellyskin.share

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.text.format.Formatter
import android.util.Log
import android.view.View
import io.github.tellyskin.R
import io.github.tellyskin.home.HomeActivity
import io.github.tellyskin.home.Row
import io.github.tellyskin.theme.ThemeError
import io.github.tellyskin.theme.ThemePackage
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.SecureRandom

/** Takes a theme from a phone, shows it, and asks before adding it. Or a picture, for the wallpapers of one theme. */
class ThemeImport(private val home: HomeActivity) {
    private var server: ImportServer? = null
    private var waiting: View? = null
    private var asking: View? = null
    private var checked: ThemePackage.Checked? = null
    /** Shows the question about the file that was just checked. */
    @Volatile private var question: () -> Unit = {}

    fun open() = listen("theme", R.string.add_theme, R.string.add_theme_note, ::received)

    /** Settings > Wallpaper > Add your own picture. The page makes the picture as large as the screen before it sends it. */
    fun openForPicture(theme: String) = listen("picture", R.string.add_wallpaper, R.string.add_wallpaper_note) { file ->
        try {
            val key = home.themes.addWallpaper(theme, file)
            question = { if (home.ready) { home.closeDownTo(null); home.chooseWallpaper(key) } }
            null
        } catch (e: ThemeError) {
            e.message
        } catch (e: IOException) {
            Log.w(TAG, "Cannot save the picture", e)
            home.getString(R.string.cannot_save_picture)
        }
    }

    private fun listen(kind: String, title: Int, note: Int, onFile: (File) -> String?) {
        val address = localAddress() ?: return home.message(R.string.no_network)
        val code = "%06d".format(java.util.Locale.ROOT, SecureRandom().nextInt(1_000_000))
        val server = try {
            val page = home.assets.open("import.html").use { it.readBytes() }.decodeToString().replace("data-kind=\"theme\"", "data-kind=\"$kind\"")
            ImportServer(address, code, page.toByteArray(), home.cacheDir,
                onFile = onFile, onDone = ::askNow, onLocked = { home.runOnUiThread { if (home.isOnTop(waiting)) home.pop(); home.message(R.string.too_many_codes) } })
        } catch (e: IOException) {
            Log.w(TAG, "Cannot start the import page", e)
            return home.message(R.string.no_network)
        }
        val url = "http://${address.hostAddress}:${server.port}/"
        this.server = server.apply { start() }
        waiting = home.panel(
            home.getString(title), listOf(Row(home.getString(R.string.stop)) { home.pop() }),
            home.getString(note, url.removeSuffix("/"), code.chunked(3).joinToString(" ")),
            picture = qr("$url#$code"),
        ).apply { keepScreenOn = true }
    }

    /** A `.tvtheme` file opened from a file manager. Called away from the main thread. */
    fun openFile(uri: Uri) {
        var copy: File? = null
        val refusal = try {
            // Inside, because this already fails on a full TV.
            val copy = File.createTempFile("import", null, home.cacheDir).also { copy = it }
            home.contentResolver.openInputStream(uri)!!.use { input ->
                copy.outputStream().use { out ->
                    // One byte over the limit is enough for the check to refuse it.
                    val buffer = ByteArray(64 * 1024)
                    while (copy.length() <= 12L * 1024 * 1024) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
                }
            }
            received(copy).also { if (it == null) askNow() }
        } catch (e: Exception) { // Another app's file: it may be gone, or not allowed.
            Log.w(TAG, "Cannot read the file", e)
            home.getString(R.string.cannot_read_file)
        } finally {
            copy?.delete()
        }
        if (refusal != null) home.runOnUiThread { home.message(refusal) }
    }

    /** Stops everything that belongs to [overlay], which is being closed. */
    fun closed(overlay: View) {
        if (overlay == waiting) { server?.close(); server = null; waiting = null }
        if (overlay == asking) { checked?.discard(); checked = null; asking = null }
    }

    fun onStop() { waiting?.let(::closed); asking?.let(::closed) }

    /** Runs away from the main thread. Returns why the file is refused, or null when the TV is asking about it. */
    private fun received(file: File): String? {
        val size = file.length()
        val new = try {
            home.themes.check(file)
        } catch (e: ThemeError) {
            return e.message
        } catch (e: Exception) {
            Log.w(TAG, "Cannot check the theme", e)
            return home.getString(R.string.cannot_read_file)
        }
        val old = home.themes.all().find { it.id == new.spec.id }
        question = { ask(new, size, old?.version) }
        return null
    }

    private fun askNow() = home.runOnUiThread(question)

    private fun ask(new: ThemePackage.Checked, size: Long, oldVersion: Int?) {
        if (!home.ready) return new.discard()
        val fromSettings = home.isOnTop(waiting)
        home.closeDownTo(null) // Also closes the question about an earlier file.
        checked = new
        val spec = new.spec
        fun back() { home.pop(); if (fromSettings) home.settings(HomeActivity.Part.THEMES) }
        asking = home.tryPanel(
            home.getString(if (oldVersion == null) R.string.add_this_theme else R.string.replace_this_theme),
            listOf(
                Row(home.getString(if (oldVersion == null) R.string.add_and_use else R.string.replace_and_use)) {
                    try {
                        home.themes.add(new)
                        checked = null
                        home.useTried(spec.id)
                    } catch (e: IOException) {
                        Log.w(TAG, "Cannot save the theme", e)
                        back()
                        home.message(R.string.cannot_save)
                    }
                },
                Row(home.getString(R.string.no_thanks)) { back() },
            ),
            listOfNotNull(
                home.getString(R.string.theme_details, spec.name, spec.author, spec.version, Formatter.formatShortFileSize(home, size)),
                oldVersion?.let { home.getString(R.string.have_version, it) },
                home.getString(R.string.try_note),
            ).joinToString("\n"),
            onClose = ::back,
        )
        home.tryTheme(spec, new.folder)
    }

    /** The TV's address on the home network. Never one that the internet can reach. */
    private fun localAddress(): InetAddress? = try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .sortedBy { !it.name.startsWith("wlan") && !it.name.startsWith("eth") }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
    } catch (e: IOException) {
        null
    }

    private fun qr(text: String): Bitmap {
        val code = Qr.encode(text)
        val size = (code.size + 2 * QUIET) * DOT
        val pixels = IntArray(size * size) { i ->
            if (code.getOrNull(i / size / DOT - QUIET)?.getOrNull(i % size / DOT - QUIET) == true) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
    }

    private companion object {
        const val TAG = "TellySkin"
        const val DOT = 16
        /** Cameras need this many white dots around the code. */
        const val QUIET = 4
    }
}
